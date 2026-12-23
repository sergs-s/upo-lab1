package ru.vka.upo.model;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Журнал обучающихся: по одному файлу на обучающегося в папке «БД» рядом
 * с программой (запасное имя латиницей – db).
 *
 * Зачем он нужен. Если программа вылетела или её закрыли, обучающийся,
 * уже получивший на входном контроле положительную оценку, при повторном
 * входе контроль заново не проходит и продолжает работу с того места,
 * где остановился. Получивший неудовлетворительную оценку к контролю
 * повторно не допускается, пока преподаватель не удалит его запись.
 *
 * Имя файла – шестнадцатеричный SHA-256 от ключа обучающегося (фамилия
 * с инициалами и группа, см. {@link #key}) с расширением .properties:
 * фамилии в именах файлов нет. Содержимое – читаемый текст «ключ =
 * значение» в UTF-8. Запись атомарная: во временный файл в той же папке,
 * затем перемещение с заменой.
 *
 * Оценка хранится зашифрованной: блок «оценка, ключ обучающегося, время
 * создания» шифруется AES ключом, полученным из пароля преподавателя,
 * и снабжается проверочным кодом HMAC-SHA256. Подставить оценку, переписать
 * её на другого человека или скопировать файл под именем другого
 * обучающегося без пароля преподавателя нельзя. При смене пароля прежние
 * записи не расшифровываются и удаляются.
 *
 * Запись удаляется при подтверждённом повреждении данных. Ошибка доступа
 * запрещает новый вход под тем же именем до успешного чтения файла.
 * Ошибки записи возвращаются признаком неуспеха. Удаляются только файлы записей:
 * саму папку и посторонние файлы в ней журнал не трогает.
 *
 * @author ssv
 */
public final class Journal {

    /** Имя папки журнала. */
    public static final String FOLDER_NAME = "БД";

    /** Запасное имя папки на случай, если система не умеет русские имена. */
    public static final String FOLDER_NAME_ASCII = "db";

    /** Записи, не менявшиеся дольше этого срока, удаляются при запуске, дни. */
    public static final int MAX_AGE_DAYS = 30;
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    /** Постоянная «соль» программы при получении ключа из пароля. */
    private static final String SALT = "upo-lab1: журнал обучающихся, ВКА им. А.Ф. Можайского";

    /** Имя файла записи: 64 шестнадцатеричные цифры и расширение. */
    private static final String FILE_PATTERN = "[0-9a-f]{64}\\.properties";

    private static final long DAY = 24L * 60 * 60 * 1000;

    private final Path folder;
    private final byte[] cipherKey;
    private final byte[] macKey;

    /**
     * Связывает журнал с каталогом и подготавливает ключи для проверки записей.
     *
     * @param folder   папка журнала (создаётся при первой записи)
     * @param password пароль преподавателя, из которого получается ключ
     */
    public Journal(Path folder, String password) {
        this.folder = folder;
        byte[] base = sha256((SALT + "\n" + (password == null ? "" : password))
                .getBytes(StandardCharsets.UTF_8));
        this.cipherKey = Arrays.copyOf(sha256(concat(base, "шифр")), 16);
        this.macKey = sha256(concat(base, "проверка"));
    }

    /**
     * Журнал программы: папка рядом с программой, ключ из пароля
     * преподавателя (его хэша); null, если журнал отключён настройкой
     * test.journal или пароль преподавателя не задан – без него оценку
     * защитить нечем.
     *
     * @return журнал программы или null при отключённом режиме
     */
    public static Journal standard() {
        String secret = Settings.teacherSecret();
        if (!Settings.journal() || secret == null) {
            return null;
        }
        return new Journal(defaultFolder(), secret);
    }

    /**
     * Папка журнала рядом с программой.
     *
     * Как и у настроечного файла (см. {@link Settings}), русское имя может
     * оказаться непредставимым в кодировке имён файлов системы. Тогда
     * ищется уже существующая папка с записями журнала просмотром текущего
     * каталога, а если её нет – берётся запасное имя латиницей.
     *
     * @return путь к стандартному каталогу записей
     */
    public static Path defaultFolder() {
        Path here = Paths.get("").toAbsolutePath();
        Path ascii = here.resolve(FOLDER_NAME_ASCII);
        if (Files.isDirectory(ascii)) {
            return ascii;
        }
        try {
            return here.resolve(FOLDER_NAME);
        } catch (InvalidPathException e) {
            // имя непредставимо: ищем папку, где уже лежат записи журнала
        }
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(here)) {
            for (Path d : dirs) {
                if (Files.isDirectory(d) && hasRecords(d)) {
                    return d;
                }
            }
        } catch (IOException | RuntimeException e) {
            // каталог недоступен для просмотра
        }
        return ascii;
    }

    /**
     * Ищет файлы с именами записей журнала без чтения их содержимого.
     *
     * @param dir каталог для файлов операции
     * @return true, если обнаружены файлы записей обучающихся
     */
    private static boolean hasRecords(Path dir) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path f : files) {
                if (f.getFileName().toString().matches(FILE_PATTERN)) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
        return false;
    }

    /**
     * Возвращает каталог файлов обучающихся.
     *
     * @return каталог файлов обучающихся
     */
    public Path getFolder() {
        return folder;
    }

    // ------------------------------------------------------------ ключ

    /**
     * Ключ обучающегося: фамилия с инициалами и группа без учёта регистра,
     * без пробелов по краям, с одним пробелом внутри вместо нескольких,
     * «ё» считается «е». Номер по списку в ключ не входит.
     *
     * @param name фамилия и инициалы
     * @param group учебная группа
     * @return нормализованный ключ обучающегося по фамилии и группе
     */
    public static String key(String name, String group) {
        return normalize(name) + "|" + normalize(group);
    }

    /**
     * Приводит компоненты ключа обучающегося к общей форме перед поиском файла.
     *
     * @param s исходная строка
     * @return ключ сравнения без различий регистра и букв е и ё, для null пустая строка
     */
    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFC)
                .toLowerCase(new Locale("ru"))
                .replace('ё', 'е')
                .replace(' ', ' ')
                .trim();
        return n.replaceAll("\\s+", " ");
    }

    /**
     * Файл записи обучающегося с заданным ключом.
     *
     * @param key ключ свойства
     * @return Файл записи обучающегося с заданным ключом
     */
    public Path fileFor(String key) {
        return folder.resolve(hex(sha256(key.getBytes(StandardCharsets.UTF_8))) + ".properties");
    }

    // ------------------------------------------------------------ чтение

    /**
     * Запись обучающегося или null, если её нет. Недействительная запись
     * удаляется и считается отсутствующей.
     *
     * @param name фамилия и инициалы
     * @param group учебная группа
     * @return доступная запись либо null, если получить её не удалось
     */
    public JournalRecord load(String name, String group) {
        try {
            return loadForLogin(name, group);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * При входе нельзя принять временную недоступность за отсутствие записи.
     *
     * @param name фамилия и инициалы
     * @param group учебная группа
     * @return запись для восстановления сеанса или null, если действующей записи нет
     * @throws IOException при недоступности данных журнала или нарушении ограничений чтения
     */
    public JournalRecord loadForLogin(String name, String group) throws IOException {
        String key = key(name, group);
        return read(fileFor(key));
    }

    /**
     * Читает запись, разрешая удалить файл при подтверждённом повреждении.
     *
     * @param file путь к файлу
     * @return запись после проверки либо null при отсутствии или отбраковке файла
     * @throws IOException при недоступности данных журнала или нарушении ограничений чтения
     */
    private JournalRecord read(Path file) throws IOException {
        return read(file, true);
    }

    /**
     * Проверяет формат и подлинность записи до передачи данных форме входа.
     *
     * @param file путь к файлу
     * @param removeInvalid true разрешает удалять подтверждённо повреждённые записи
     * @return запись после проверки либо null при отсутствии или отбраковке файла
     * @throws IOException при недоступности данных журнала или нарушении ограничений чтения
     */
    private JournalRecord read(Path file, boolean removeInvalid) throws IOException {
        if (Files.notExists(file)) {
            return null;
        }
        if (!Files.isRegularFile(file)) {
            throw new IOException("Запись журнала недоступна");
        }
        byte[] bytes;
        try (InputStream in = Files.newInputStream(file)) {
            bytes = readAll(in, MAX_BYTES);
        }
        JournalRecord r = null;
        try {
            Properties p = new Properties();
            try (Reader reader = new StringReader(decode(bytes))) {
                p.load(reader);
            }
            r = JournalRecord.read(p);
            String key = r.key();
            if (!fileFor(key).getFileName().equals(file.getFileName())) {
                r = null;   // файл скопирован под именем другого обучающегося
            } else if (!unseal(p, r, key)) {
                r = null;   // оценка подделана или ключ шифрования иной
            } else if (!valid(r)) {
                r = null;
            }
        } catch (IllegalArgumentException | java.nio.charset.CharacterCodingException e) {
            r = null;
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
        if (r == null) {
            if (!removeInvalid) {
                throw new IOException("Существующая запись не проверена");
            }
            Files.deleteIfExists(file);
        }
        return r;
    }

    /**
     * Проверяет согласованность дат, параметров измерений и сведений из файла.
     *
     * @param r запись журнала для текущего обучающегося
     * @return true, если поля восстановленной записи допустимы
     */
    private static boolean valid(JournalRecord r) {
        InputData d = r.getData();
        return r.getCreated() > 0 && r.getModified() >= r.getCreated() - DAY
                && r.getListNumber() >= 0 && r.getVariantNumber() >= 0
                // пределы – те же, что у полей режима обработки на экране ввода
                && d.getSampleSize() >= 2 && d.getSampleSize() <= 999
                && d.getDegree() >= 0 && d.getDegree() <= 12
                && d.getAnchor() >= 1 && d.getAnchor() <= 999;
    }

    /**
     * Строгое декодирование UTF-8: испорченный текст – недействительная запись.
     *
     * @param bytes содержимое файла записи
     * @return текст записи после проверки кодировки
     * @throws java.nio.charset.CharacterCodingException если байты нельзя декодировать в используемой
     *     кодировке
     */
    private static String decode(byte[] bytes) throws java.nio.charset.CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    /**
     * Ограничивает объём данных, принимаемых от файла журнала.
     *
     * @param in открытый поток данных
     * @param limit максимально допустимое число байтов
     * @return байты потока до конца с контролем предельного объёма
     * @throws IOException при недоступности данных журнала или нарушении ограничений чтения
     */
    private static byte[] readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > limit) {
                throw new IOException("слишком большой файл");
            }
        }
        return out.toByteArray();
    }

    /**
     * Все действительные записи журнала. Недействительные при этом
     * удаляются. Если папки нет или она недоступна – пустой список.
     *
     * @return список прочитанных записей без посторонних файлов
     */
    public List<JournalRecord> list() {
        List<JournalRecord> out = new ArrayList<JournalRecord>();
        for (Path f : files()) {
            try {
                JournalRecord r = read(f);
                if (r != null) {
                    out.add(r);
                }
            } catch (IOException | RuntimeException e) {
                // Ошибка доступа не доказывает повреждение записи.
            }
        }
        return out;
    }

    /**
     * Файлы записей журнала в папке (только они, посторонние не берутся).
     *
     * @return Файлы записей журнала в папке (только они, посторонние не берутся)
     */
    private List<Path> files() {
        List<Path> out = new ArrayList<Path>();
        if (!Files.isDirectory(folder)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(folder)) {
            for (Path f : ds) {
                if (f.getFileName().toString().matches(FILE_PATTERN) && Files.isRegularFile(f)) {
                    out.add(f);
                }
            }
        } catch (IOException | RuntimeException e) {
            // папка недоступна: записей как бы нет
        }
        return out;
    }

    /**
     * Удаляет недействительные записи и записи, не менявшиеся дольше
     * {@link #MAX_AGE_DAYS} дней. Вызывается при запуске программы.
     *
     * @return число удалённых файлов
     */
    public int purge() {
        return purge(System.currentTimeMillis());
    }

    /**
     * То же для заданного текущего времени (для проверочных программ).
     *
     * @param now текущее время в миллисекундах от начала эпохи Unix
     * @return число удалённых просроченных и отбракованных записей
     */
    public int purge(long now) {
        int removed = 0;
        for (Path f : files()) {
            JournalRecord r;
            try {
                r = read(f);
            } catch (IOException | RuntimeException e) {
                continue;
            }
            if (r == null) {
                removed++;
            } else if (now - r.getModified() > MAX_AGE_DAYS * DAY) {
                if (deleteQuietly(f)) {
                    removed++;
                }
            }
        }
        return removed;
    }

    // ------------------------------------------------------------ запись

    /**
     * До выдачи результата читаем записанный файл с обычной проверкой подлинности.
     *
     * @param r запись журнала для текущего обучающегося
     * @return true после успешной записи результата
     */
    public boolean saveScore(JournalRecord r) {
        if (r.getScore() == null || !save(r)) {
            return false;
        }
        try {
            JournalRecord confirmed = read(fileFor(r.key()), false);
            return confirmed != null && confirmed.getCreated() == r.getCreated()
                    && r.getScore().equals(confirmed.getScore());
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Записывает запись в журнал (создаёт папку, если её нет).
     *
     * @return true, если запись удалась
     * @param r запись журнала для текущего обучающегося
     */
    public boolean save(JournalRecord r) {
        Path tmp = null;
        try {
            Files.createDirectories(folder);
            String key = r.key();
            Path target = fileFor(key);
            JournalRecord previous = read(target, false);
            if (previous != null && previous.getCreated() != r.getCreated()) {
                return false;
            }
            Properties p = new Properties();
            r.write(p);
            seal(p, r, key);
            byte[] bytes = format(p, r).getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) {
                return false;
            }
            tmp = Files.createTempFile(folder, ".journal-", ".tmp");
            try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ByteBuffer data = ByteBuffer.wrap(bytes);
                while (data.hasRemaining()) {
                    out.write(data);
                }
                out.force(true);
            }
            if (previous == null) {
                // Пока готовился временный файл, запись могла появиться снова.
                Files.move(tmp, target);
            } else {
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException | UnsupportedOperationException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            tmp = null;
            return true;
        } catch (IOException | RuntimeException | GeneralSecurityException e) {
            return false;
        } finally {
            if (tmp != null) {
                deleteQuietly(tmp);
            }
        }
    }

    /**
     * Текст записи: строки по алфавиту ключей, в UTF-8 без экранирования
     * русских букв – файл можно прочитать глазами.
     *
     * @param p свойства записи журнала
     * @param r запись журнала для текущего обучающегося
     * @return текстовое представление записи для файла журнала
     */
    private static String format(Properties p, JournalRecord r) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Журнал обучающихся, лабораторная работа «Предварительная обработка»\n");
        sb.append("# ").append(r.getName()).append(", группа ").append(r.getGroup())
          .append("; изменено ").append(new SimpleDateFormat("dd.MM.yyyy HH:mm:ss")
                  .format(new Date(r.getModified()))).append('\n');
        sb.append("# Файл создан программой, вручную не править: оценка защищена\n");
        Map<String, String> sorted = new TreeMap<String, String>();
        for (String k : p.stringPropertyNames()) {
            sorted.put(k, p.getProperty(k));
        }
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            sb.append(escape(e.getKey(), true)).append(" = ")
              .append(escape(e.getValue(), false)).append('\n');
        }
        return sb.toString();
    }

    /**
     * Экранирование по правилам формата properties, кроме букв не латиницы.
     *
     * @param s исходная строка
     * @param key true при экранировании ключа свойства, false для значения
     * @return текст для безопасной вставки в разметку сообщения
     */
    private static String escape(String s, boolean key) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\f': sb.append("\\f"); break;
                case '=': case ':': case '#': case '!':
                    sb.append('\\').append(c);
                    break;
                case ' ':
                    sb.append(key || i == 0 ? "\\ " : " ");
                    break;
                default:
                    if (c < 0x20 || c == 0x7F) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    /**
     * Удаляет запись обучающегося.
     *
     * @param r запись журнала для текущего обучающегося
     * @return true, если операция удаления завершилась успешно
     */
    public synchronized boolean delete(JournalRecord r) {
        Path file = fileFor(r.key());
        return Files.isRegularFile(file) && deleteQuietly(file);
    }

    /**
     * Удаляет все записи журнала (только файлы записей).
     *
     * @return число удалённых файлов
     */
    public synchronized int deleteAll() {
        int n = 0;
        for (Path f : files()) {
            if (deleteQuietly(f)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Пытается удалить один файл без показа сообщения об ошибке.
     *
     * @param f путь к удаляемому файлу
     * @return true, если файл существовал и был удалён, false также при ошибке
     */
    private static boolean deleteQuietly(Path f) {
        try {
            return Files.deleteIfExists(f);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    // ---------------------------------------------------- защита оценки

    /**
     * Шифрует блок «оценка, ключ, время создания» и добавляет проверочный код.
     *
     * @param p свойства записи журнала
     * @param r запись журнала для текущего обучающегося
     * @param key ключ свойства
     * @throws GeneralSecurityException если недоступен требуемый алгоритм или не принят ключ записи
     */
    private void seal(Properties p, JournalRecord r, String key) throws GeneralSecurityException {
        String block = (r.getScore() == null ? "-" : String.valueOf(r.getScore()))
                + "\n" + key + "\n" + r.getCreated();
        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cipherKey, "AES"), new IvParameterSpec(iv));
        byte[] enc = c.doFinal(block.getBytes(StandardCharsets.UTF_8));
        byte[] data = concat(iv, enc);
        p.setProperty("score.data", Base64.getEncoder().encodeToString(data));
        p.setProperty("score.check", Base64.getEncoder().encodeToString(mac(data, key)));
    }

    /**
     * Проверяет проверочный код, расшифровывает блок оценки и сверяет ключ
     * и время создания с открытыми полями записи; при успехе заносит оценку.
     *
     * @param p свойства записи журнала
     * @param r запись журнала для текущего обучающегося
     * @param key ключ свойства
     * @return true при успешной проверке подлинности
     * @throws GeneralSecurityException если недоступен требуемый алгоритм или не принят ключ записи
     */
    private boolean unseal(Properties p, JournalRecord r, String key)
            throws GeneralSecurityException {
        String dataText = p.getProperty("score.data");
        String checkText = p.getProperty("score.check");
        if (dataText == null || checkText == null) {
            return false;
        }
        byte[] data = Base64.getDecoder().decode(dataText.trim());
        byte[] check = Base64.getDecoder().decode(checkText.trim());
        if (data.length < 32 || !MessageDigest.isEqual(check, mac(data, key))) {
            return false;
        }
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cipherKey, "AES"),
                new IvParameterSpec(Arrays.copyOf(data, 16)));
        String block = new String(c.doFinal(data, 16, data.length - 16), StandardCharsets.UTF_8);
        String[] parts = block.split("\n", -1);
        if (parts.length != 3 || !parts[1].equals(key)
                || !parts[2].equals(String.valueOf(r.getCreated()))) {
            return false;
        }
        if ("-".equals(parts[0])) {
            r.setScore(null);
        } else {
            int score = Integer.parseInt(parts[0]);
            if (score < 0 || score > QuestionBank.QUESTIONS_PER_SESSION) {
                return false;
            }
            r.setScore(score);
        }
        return true;
    }

    /**
     * Вычисляет контрольный код записи с ключом журнала.
     *
     * @param data содержимое для вычисления контрольного значения
     * @param key ключ свойства
     * @return код аутентификации содержимого записи
     * @throws GeneralSecurityException если недоступен требуемый алгоритм или не принят ключ записи
     */
    private byte[] mac(byte[] data, String key) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(macKey, "HmacSHA256"));
        m.update(data);
        m.update(key.getBytes(StandardCharsets.UTF_8));
        return m.doFinal();
    }

    // ------------------------------------------------------------ прочее

    /**
     * Вычисляет хеш переданных байтов алгоритмом SHA-256.
     *
     * @param data содержимое для вычисления контрольного значения
     * @return массив байтов хеша SHA-256
     * @throws IllegalStateException если среда Java не поддерживает требуемую операцию защиты данных
     */
    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Объединяет части материала ключа, сохраняя порядок аргументов.
     *
     * @param a первая часть данных
     * @param b присоединяемая часть данных
     * @return массив байтов обеих частей в порядке аргументов
     */
    private static byte[] concat(byte[] a, String b) {
        return concat(a, b.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Объединяет части материала ключа, сохраняя порядок аргументов.
     *
     * @param a первая часть данных
     * @param b присоединяемая часть данных
     * @return массив байтов обеих частей в порядке аргументов
     */
    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /**
     * Кодирует данные для представления в текстовой строке.
     *
     * @param b байты для преобразования
     * @return шестнадцатеричная запись байтов
     */
    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format("%02x", x & 0xFF));
        }
        return sb.toString();
    }
}
