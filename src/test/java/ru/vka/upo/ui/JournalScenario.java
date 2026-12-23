package ru.vka.upo.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import ru.vka.upo.core.ErrorRow;
import ru.vka.upo.core.Processor;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Journal;
import ru.vka.upo.model.JournalRecord;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Question;
import ru.vka.upo.model.Settings;
import ru.vka.upo.model.TestSession;

/**
 * Сценарий работы с журналом обучающихся через интерфейс программы.
 *
 * Экраны создаются настоящие (главное окно, панели), действия выполняются
 * вызовом обработчиков кнопок, окна сообщений закрываются автоматически,
 * их текст проверяется. Нужен экран (например, Xvfb).
 *
 * Шаги: вход обучающегося, контроль с оценкой 4, заполнение двух пунктов,
 * закрытие программы; повторный вход – контроля нет, тетрадь восстановлена;
 * вход другого обучающегося, контроль с оценкой 2, повторный вход – не
 * допускается; удаление записи преподавателем – контроль снова доступен;
 * полное завершение работы с сохранением отчёта – запись удалена.
 *
 * Программа сама перезапускает себя во временной папке с настроечным
 * файлом (контроль и журнал включены), чтобы не трогать папку проекта.
 *
 * <pre>
 * xvfb-run java -cp target/classes:target/check ru.vka.upo.ui.JournalScenario
 * </pre>
 *
 * @author ssv
 */
public final class JournalScenario {

    private static int failures;
    /** Тексты закрытых автоматически окон сообщений. */
    private static final List<String> messages = Collections.synchronizedList(new ArrayList<String>());
    /** Куда сохранить отчёт, когда откроется окно выбора файла. */
    private static volatile File reportFile;

    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private JournalScenario() {
    }

    /**
     * Запускает отдельные процессы проверки журнала, входного контроля и повторного входа.
     *
     * @param args без аргументов запускается весь сценарий, ключ --child или --restart и путь задают
     *     дочерний процесс
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     * @throws IllegalStateException при запуске вне временного каталога или истечении срока ожидания
     *     записи
     */
    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Нужен экран (например, xvfb-run): сценарий не выполнен");
            System.exit(1);
        }
        if (args.length != 2 || !("--child".equals(args[0]) || "--restart".equals(args[0]))) {
            System.exit(relaunch());
        }
        Path working = new File(".").getCanonicalFile().toPath();
        if (!working.equals(new File(args[1]).getCanonicalFile().toPath())
                || !working.getFileName().toString().startsWith("journal-scenario")
                || !Files.isSameFile(working.resolve("settings.properties"), Settings.path())) {
            throw new IllegalStateException("Сценарий допускается только во временной папке");
        }
        startCloser();
        SwingUtilities.invokeAndWait(() -> {
            try {
                if ("--restart".equals(args[0])) {
                    restart();
                } else {
                    scenario();
                }
            } catch (Exception e) {
                failures++;
                System.out.println("ОШИБКА: " + e);
                e.printStackTrace(System.out);
            }
        });
        System.out.println();
        System.out.println(failures == 0 ? "Все проверки пройдены." : "Ошибок: " + failures);
        // Преждевременный System.exit(0) из проверяемого окна не считается успехом.
        System.exit(failures == 0 ? 42 : 1);
    }

    /**
     * Проверяет сохранение между процессами и удаляет временный каталог.
     *
     * @return ноль при ожидаемом результате повторного запуска, единица при неудаче
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static int relaunch() throws Exception {
        Path dir = Files.createTempDirectory("journal-scenario");
        Files.write(dir.resolve("settings.properties"), ("test.enabled = true\n"
                + "test.journal = true\nwindow.fullscreen = false\nteacher.password = kaf33\n").getBytes(StandardCharsets.UTF_8));
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        ProcessBuilder pb = new ProcessBuilder(java, "-Dfile.encoding=UTF-8", "-cp",
                System.getProperty("java.class.path"), JournalScenario.class.getName(), "--child",
                dir.toAbsolutePath().toString());
        pb.directory(dir.toFile());
        pb.inheritIO();
        int code = pb.start().waitFor();
        if (code == 42) {
            pb.command().set(pb.command().size() - 2, "--restart");
            code = pb.start().waitFor();
        }
        deleteTree(dir.toFile());
        return code == 42 ? 0 : 1;
    }

    /**
     * Выполняет последовательность входа, контроля и восстановления работы.
     *
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void scenario() throws Exception {
        // 1. вход, контроль с оценкой 4, два пункта тетради, закрытие
        MainFrame f = frame();
        login(f, "Иванов И.И.", "101", 3);
        check("после входа – экран приветствия", card(f).equals(MainFrame.CARD_WELCOME));
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        check("контроль предложен", card(f).equals(MainFrame.CARD_TEST));
        passTest(f, 4);
        check("после контроля – ввод данных", card(f).equals(MainFrame.CARD_INPUT));
        numericInput(f);
        call(field(f, "inputPanel"), "btnComputeActionPerformed");
        // числа и выводы заносятся до показа тетради: при показе они
        // попадают в поля экрана, как если бы их набрал обучающийся
        fill(f, Notebook.Item.A, "Выбрана степень 3.");
        fill(f, Notebook.Item.B, "");
        f.showCard(MainFrame.CARD_NOTEBOOK);
        f.getNotebookPanel().store();
        String before = snapshot(f.getNotebook());
        close(f);
        Journal j = Journal.standard();
        check("папка журнала «БД» создана", Files.isDirectory(Journal.defaultFolder())
                && Journal.defaultFolder().getFileName().toString().equals("БД"));
        JournalRecord rec = j.load("Иванов И.И.", "101");
        check("запись есть, оценка 4", rec != null && Integer.valueOf(4).equals(rec.getScore()));

        // 2. повторный вход: контроля нет, тетрадь восстановлена
        f = frame();
        messages.clear();
        login(f, "  иванов   и.и. ", "101", 5);
        check("сообщение о восстановлении", has("Работа восстановлена: входной контроль "
                + "пройден ранее, оценка 4. Продолжайте с того места, где остановились."));
        check("сказано, что номер по списку взят из журнала", has("Номер по списку взят из журнала: 3"));
        check("возврат в тетрадь, где остановился", card(f).equals(MainFrame.CARD_NOTEBOOK));
        check("оценка восстановлена", Integer.valueOf(4).equals(f.getStudent().getTestScore()));
        check("номер по списку из журнала", f.getStudent().getListNumber() == 3);
        check("тетрадь восстановлена", snapshot(f.getNotebook()).equals(before));
        f.showCard(MainFrame.CARD_WELCOME);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        check("«Начать» не ведёт к повторному контролю", card(f).equals(MainFrame.CARD_INPUT));
        close(f);

        // 3. неудовлетворительная оценка: повторно не допускается
        f = frame();
        login(f, "Петров П.П.", "101", 4);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        passTest(f, 2);
        Object test = field(f, "testPanel");
        check("вместо пересдачи предлагается вход", "Вернуться ко входу".equals(
                ((javax.swing.JButton) field(test, "btnAnswer")).getText()));
        call(test, "btnAnswerActionPerformed");
        check("возврат ко входу без пересдачи", card(f).equals(MainFrame.CARD_LOGIN)
                && field(test, "session") == null);
        login(f, "Петров П.П.", "101", 4);
        check("в текущем сеансе пересдача запрещена", card(f).equals(MainFrame.CARD_LOGIN));
        close(f);
        f = frame();
        messages.clear();
        login(f, "Петров П.П.", "101", 4);
        check("сообщение о непройденном контроле", has("Входной контроль ранее не пройден "
                + "(оценка 2). Повторить его можно только с разрешения преподавателя."));
        check("дальше экрана входа не пускает", card(f).equals(MainFrame.CARD_LOGIN));

        // 4. преподаватель удаляет запись – контроль снова доступен
        teacher(f);
        check("вход преподавателя", card(f).equals(MainFrame.CARD_TEACHER));
        JournalFrame jf = JournalFrame.createHidden(f.getJournalKeeper().getJournal());
        check("в журнале две записи", jf.rowCount() == 2);
        JournalRecord petrov = j.load("Петров П.П.", "101");
        jf.deleteRecords(Collections.singletonList(petrov));
        check("после удаления – одна запись", jf.rowCount() == 1);
        jf.dispose();
        check("журнал не заводит записи преподавателю", j.list().size() == 1);
        call(field(f, "teacherPanel"), "btnBackActionPerformed");
        login(f, "Петров П.П.", "101", 4);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        check("после удаления записи контроль доступен", card(f).equals(MainFrame.CARD_TEST));
        close(f);
        check("прерывание до оценки не создаёт записи", j.load("Петров П.П.", "101") == null);

        // 5. полное завершение работы с отчётом – запись удалена
        f = frame();
        messages.clear();
        login(f, "Иванов И.И.", "101", 3);
        for (Notebook.Item item : Notebook.Item.values()) {
            fill(f, item, "Вывод по пункту " + item.getLetter() + ".");
        }
        f.showCard(MainFrame.CARD_NOTEBOOK);
        Path out = Files.createTempFile("отчёт", ".docx");
        reportFile = out.toFile();
        awaitJournal(f);
        Path target = j.fileFor(Journal.key("Иванов И.И.", "101"));
        Path backup = Files.move(target, target.resolveSibling("backup"));
        Files.createDirectory(target);
        Path blocker = Files.createFile(target.resolve("блокировка"));
        call(f.getNotebookPanel(), "btnReportActionPerformed");
        awaitJournal(f);
        check("ошибка удаления оставляет возможность повтора",
                status(f).contains("Не удалось удалить запись") && f.getJournalKeeper().isActive());
        Files.delete(blocker);
        Files.delete(target);
        Files.move(backup, target);
        call(f.getNotebookPanel(), "btnReportActionPerformed");
        awaitJournal(f);
        check("отчёт сохранён", Files.size(out) > 1000);
        check("строка состояния: работа завершена", status(f).contains(
                "Работа завершена, запись в журнале удалена."));
        f.showCard(MainFrame.CARD_RESULT);
        // удаление идёт в потоке журнала: дожидаемся его завершения
        f.getJournalKeeper().shutdown();
        check("запись журнала удалена", !Files.exists(j.fileFor(Journal.key("Иванов И.И.", "101"))));
        check("после завершения запись не появляется снова", j.load("Иванов И.И.", "101") == null);
        f.dispose();
        Files.deleteIfExists(out);
        failedScore(4, "Сидоров С.С.");
        failedScore(2, "Смирнов С.С.");
        withoutTest();
        disabled();
        settings(true, true);
    }

    /**
     * Пропускает через очередь и операции диска, и их уведомления Swing.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void awaitJournal(MainFrame f) throws Exception {
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        java.util.concurrent.ExecutorService writer = (java.util.concurrent.ExecutorService)
                field(f.getJournalKeeper(), "writer");
        writer.submit(() -> SwingUtilities.invokeLater(loop::exit));
        loop.enter();
    }

    /**
     * Проверяет повторную запись неизменённых данных после временного отказа.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void autoSave(MainFrame f) throws Exception {
        javax.swing.Timer timer = (javax.swing.Timer) field(f.getJournalKeeper(), "timer");
        for (java.awt.event.ActionListener listener : timer.getActionListeners()) {
            listener.actionPerformed(null);
        }
        awaitJournal(f);
    }

    /**
     * Проверяет отсутствие самостоятельного допуска к повторному контролю.
     *
     * @param f главное окно проверяемого сеанса
     * @param phase этап сценария для диагностики
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void blocked(MainFrame f, String phase) throws Exception {
        JournalKeeper keeper = f.getJournalKeeper();
        f.showCard(MainFrame.CARD_LOGIN);
        f.showCard(MainFrame.CARD_INPUT);
        check(phase + ": переходы запрещены", card(f).equals(MainFrame.CARD_TEST)
                && f.getStudent().getTestScore() == null && keeper.hasPendingScore());
        ((javax.swing.JButton) field(f, "btnExit")).doClick();
        check(phase + ": выход кнопкой запрещён", f.isDisplayable()
                && status(f).contains("Выход недоступен"));
        f.setStatus("");
        f.dispatchEvent(new java.awt.event.WindowEvent(f, java.awt.event.WindowEvent.WINDOW_CLOSING));
        check(phase + ": крестик не закрывает окно", f.isDisplayable()
                && status(f).contains("Выход недоступен") && !keeper.shutdown());
    }

    /**
     * Имитирует отказ записи оценки и проверяет повторное сохранение.
     *
     * @param score число правильных ответов в контроле
     * @param name фамилия для входа либо имя проверяемого элемента
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void failedScore(int score, String name) throws Exception {
        MainFrame f = frame();
        Journal j = f.getJournalKeeper().getJournal();
        Path target = j.fileFor(Journal.key(name, "101"));
        Files.createDirectory(target);
        login(f, name, "101", 4);
        check("недоступность записи запрещает новый вход", card(f).equals(MainFrame.CARD_LOGIN)
                && status(f).contains("Не удалось проверить запись журнала"));
        Files.delete(target);
        login(f, name, "101", 4);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        check("до последнего ответа журнал пуст для " + name, Files.notExists(target));
        Files.createDirectory(target);
        Object test = field(f, "testPanel");
        javax.swing.JButton button = (javax.swing.JButton) field(test, "btnAnswer");
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService writer = (java.util.concurrent.ExecutorService)
                field(f.getJournalKeeper(), "writer");
        writer.submit(() -> gate.await(10, java.util.concurrent.TimeUnit.SECONDS));
        messages.clear();
        try {
            answer(f, score);
            call(test, "btnAnswerActionPerformed");
            check("повторный ответ недоступен", !button.isEnabled() && messages.isEmpty());
            blocked(f, "оценка " + score + " в очереди");
        } finally {
            gate.countDown();
        }
        awaitJournal(f);
        check("сбой записи " + score + ": вместо итога повтор записи",
                status(f).contains("Оценка не записана на диск") && messages.isEmpty()
                && button.isEnabled() && "Повторить запись".equals(button.getText()));
        blocked(f, "ошибка записи оценки " + score);
        button.doClick();
        awaitJournal(f);
        check("повторная ошибка не разрешает выход", f.getJournalKeeper().hasPendingScore());
        Files.delete(target);
        if (score == 4) {
            autoSave(f);
        } else {
            button.doClick();
        }
        awaitResult(f, score);
        JournalRecord r = Journal.standard().load(name, "101");
        check("оценка " + score + " подтверждена без повторного ответа",
                r != null && r.getScore() == score && has("Оценка: " + score + "."));
        if (score == 4) {
            awaitJournal(f);
            Path backup = Files.move(target, target.resolveSibling("backup"));
            Files.createDirectory(target);
            f.getNotebook().page(Notebook.Item.A).setConclusion("После сбоя");
            autoSave(f);
            check("ошибка записи обычной работы", !f.getJournalKeeper().keepsWork());
            Files.delete(target);
            Files.move(backup, target);
            autoSave(f);
            check("автосохранение неизменённой тетради после сбоя",
                    "После сбоя".equals(j.load(name, "101").getNotebook().page(Notebook.Item.A).getConclusion()));
        }
        close(f);
    }

    /**
     * Проверяет восстановление сохранённой работы после повторного запуска.
     *
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void restart() throws Exception {
        MainFrame f = frame();
        login(f, "Смирнов С.С.", "101", 4);
        check("новый процесс: пересдача запрещена после 2", card(f).equals(MainFrame.CARD_LOGIN)
                && has("Входной контроль ранее не пройден (оценка 2)"));
        login(f, "Сидоров С.С.", "101", 4);
        check("новый процесс: восстановлены 4 и тетрадь", card(f).equals(MainFrame.CARD_INPUT)
                && f.getStudent().getTestScore() == 4
                && "После сбоя".equals(f.getNotebook().page(Notebook.Item.A).getConclusion()));
        close(f);
    }

    /**
     * Записывает настройки контроля и журнала в отдельном каталоге сценария.
     *
     * @param enabled true для включения контроля
     * @param journal true при включённой записи журнала
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void settings(boolean enabled, boolean journal) throws Exception {
        Files.write(Settings.path(), ("\ntest.enabled = " + enabled + "\ntest.journal = " + journal
                + "\n").getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.APPEND);
        Settings.reload();
    }

    /**
     * Проверяет начало работы при отключённом входном контроле.
     *
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void withoutTest() throws Exception {
        settings(false, true);
        MainFrame f = frame();
        login(f, "Орлов О.О.", "101", 4);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        check("контроль выключен: сразу ввод", card(f).equals(MainFrame.CARD_INPUT));
        f.getNotebook().page(Notebook.Item.A).setConclusion("Старая работа");
        close(f);
        JournalRecord old = Journal.standard().load("Орлов О.О.", "101");
        check("запись без оценки", old != null && old.getScore() == null);
        settings(true, true);
        f = frame();
        login(f, "Орлов О.О.", "101", 4);
        check("запись без оценки не блокирует контроль", card(f).equals(MainFrame.CARD_WELCOME));
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        passTest(f, 4);
        close(f);
        JournalRecord updated = Journal.standard().load("Орлов О.О.", "101");
        check("оценка добавлена в прежнюю работу", updated.getScore() == 4
                && updated.getCreated() == old.getCreated()
                && "Старая работа".equals(updated.getNotebook().page(Notebook.Item.A).getConclusion()));
    }

    /**
     * Проверяет переходы между экранами без ведения журнала.
     *
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void disabled() throws Exception {
        settings(true, false);
        MainFrame f = frame();
        login(f, "Крылов К.К.", "101", 5);
        call(field(f, "welcomePanel"), "btnStartActionPerformed");
        messages.clear();
        passTest(f, 2);
        Object test = field(f, "testPanel");
        call(test, "btnAnswerActionPerformed");
        check("при отключённом журнале доступна пересдача",
                field(test, "session") != null && card(f).equals(MainFrame.CARD_TEST)
                && has("Контроль не пройден. Можно пройти контроль заново."));
        close(f);
    }

    /**
     * Проверяет реакцию формы ввода на неконечные числовые значения.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void numericInput(MainFrame f) throws Exception {
        Object panel = field(f, "inputPanel");
        javax.swing.JButton compute = (javax.swing.JButton) field(panel, "btnCompute");
        JTextField interval = (JTextField) field(panel, "txtInterval");
        String value = interval.getText();
        for (String bad : new String[] {"NaN", "Infinity", "-Infinity", "1e999"}) {
            interval.setText(bad);
            check("запрет расчёта при вводе " + bad, !compute.isEnabled());
        }
        interval.setText(value);
        ((JTextField) field(panel, "txtSigmaVelocity")).setText("");
        check("расчёт с пустым неиспользуемым полем доступен", compute.isEnabled());
    }

    // ---------------------------------------------------------- действия

    /**
     * Создаёт окно для проверки переходов на изолированных данных.
     *
     * @return главное окно для изолированного сценария
     */
    private static MainFrame frame() {
        MainFrame f = new MainFrame();
        f.setVisible(true);
        return f;
    }

    /**
     * Закрытие программы: то же, что делает «Выход» до завершения процесса.
     *
     * @param f главное окно проверяемого сеанса
     */
    private static void close(MainFrame f) {
        f.getJournalKeeper().shutdown();
        f.dispose();
    }

    /**
     * Заполняет поля обучающегося и инициирует вход через кнопку формы.
     *
     * @param f главное окно проверяемого сеанса
     * @param name фамилия для входа либо имя проверяемого элемента
     * @param group учебная группа
     * @param list номер в списке с единицы
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void login(MainFrame f, String name, String group, int list) throws Exception {
        f.showCard(MainFrame.CARD_LOGIN);
        Object lp = field(f, "loginPanel");
        ((javax.swing.JRadioButton) field(lp, "rbStudent")).setSelected(true);
        ((JTextField) field(lp, "txtName")).setText(name);
        ((JTextField) field(lp, "txtGroup")).setText(group);
        ((JSpinner) field(lp, "spnListNumber")).setValue(list);
        call(lp, "btnEnterActionPerformed");
        javax.swing.JButton enter = (javax.swing.JButton) field(lp, "btnEnter");
        if (!enter.isEnabled()) {
            SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            java.beans.PropertyChangeListener listener = event -> {
                if (enter.isEnabled()) {
                    loop.exit();
                }
            };
            enter.addPropertyChangeListener("enabled", listener);
            loop.enter();
            enter.removePropertyChangeListener("enabled", listener);
        }
    }

    /**
     * Проверяет доступные преподавателю действия с журналом.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void teacher(MainFrame f) throws Exception {
        f.showCard(MainFrame.CARD_LOGIN);
        Object lp = field(f, "loginPanel");
        ((javax.swing.JRadioButton) field(lp, "rbTeacher")).setSelected(true);
        ((javax.swing.JPasswordField) field(lp, "pwdTeacher")).setText("kaf33");
        call(lp, "btnEnterActionPerformed");
    }

    /**
     * Отвечает на вопросы контроля так, чтобы набрать заданную оценку.
     *
     * @param f главное окно проверяемого сеанса
     * @param score число правильных ответов в контроле
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void passTest(MainFrame f, int score) throws Exception {
        answer(f, score);
        awaitResult(f, score);
    }

    /**
     * Ожидает подтверждения оценки, ограничивая время проверки.
     *
     * @param f главное окно проверяемого сеанса
     * @param score число правильных ответов в контроле
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     * @throws IllegalStateException при запуске вне временного каталога или истечении срока ожидания
     *     записи
     */
    private static void awaitResult(MainFrame f, int score) throws Exception {
        TestPanel test = (TestPanel) field(f, "testPanel");
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long limit = System.nanoTime() + 15000000000L;
        javax.swing.Timer timer = new javax.swing.Timer(25, e -> {
            if (System.nanoTime() >= limit || (score >= 3 ? !test.isShowing()
                    : test.isShowing() && !f.getJournalKeeper().hasPendingScore() && statusAfterFailure(f))) {
                loop.exit();
            }
        });
        timer.start();
        loop.enter();
        timer.stop();
        if (System.nanoTime() >= limit) {
            throw new IllegalStateException("Тайм-аут результата " + score + ": " + status(f));
        }
    }

    /**
     * Проверяет завершение сеанса вопросов после неудовлетворительного результата.
     *
     * @param f главное окно проверяемого сеанса
     * @return true, если после отказа завершён сеанс контроля
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static boolean statusAfterFailure(MainFrame f) {
        try {
            return field(field(f, "testPanel"), "session") == null;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Выбирает ответы для получения заданного балла.
     *
     * @param f главное окно проверяемого сеанса
     * @param score число правильных ответов в контроле
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static void answer(MainFrame f, int score) throws Exception {
        Object tp = field(f, "testPanel");
        TestSession s = (TestSession) field(tp, "session");
        for (int i = 0; i < s.getCount(); i++) {
            Question q = s.getCurrentQuestion();
            int right = 1;
            for (int o = 1; o <= q.getOptions().size(); o++) {
                if (q.isCorrect(o)) {
                    right = o;
                }
            }
            int choice = i < score ? right : (right == 1 ? 2 : 1);
            List<?> buttons = (List<?>) field(tp, "optionButtons");
            ((javax.swing.JRadioButton) buttons.get(choice - 1)).setSelected(true);
            ((javax.swing.JButton) field(tp, "btnAnswer")).doClick(0);
        }
    }

    /**
     * Заполняет пункт тетради числами первой строки расчёта, как обучающийся.
     *
     * @param f главное окно проверяемого сеанса
     * @param item пункт исследования тетради
     * @param conclusion вывод обучающегося по пункту
     */
    private static void fill(MainFrame f, Notebook.Item item, String conclusion) {
        Notebook nb = f.getNotebook();
        InputData base = f.getInputData();
        Notebook.Page page = nb.page(item);
        for (Notebook.Line l : page.getLines()) {
            InputData d = item.apply(base, l.getParameter(), nb.getChosenDegree());
            ErrorRow r = new Processor(d).table().get(0);
            l.set(Notebook.Quantity.RANGE, r.getRangeDynamic(), r.getRangeRandom(), r.getRangeTotal());
            l.setMode(d);
        }
        page.setConclusion(conclusion);
        f.saveJournal();
    }

    /**
     * Сериализует состояние для сравнения до и после повторного входа.
     *
     * @param nb тетрадь проверяемого сеанса
     * @return представление тетради для сравнения до и после восстановления
     */
    private static String snapshot(Notebook nb) {
        JournalRecord r = new JournalRecord();
        r.setNotebook(nb);
        java.util.Properties p = new java.util.Properties();
        r.write(p);
        for (String k : new String[] {"created", "modified", "screen"}) {
            p.remove(k);
        }
        return new java.util.TreeMap<Object, Object>(p).toString();
    }

    /**
     * Определяет текущую страницу по состоянию главного окна.
     *
     * @param f главное окно проверяемого сеанса
     * @return обозначение активного экрана
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static String card(MainFrame f) throws Exception {
        return (String) field(f, "currentCard");
    }

    /**
     * Считывает сообщение, видимое пользователю после действия.
     *
     * @param f главное окно проверяемого сеанса
     * @return содержимое строки состояния главного окна
     * @throws Exception если не удалось подготовить временный сеанс, обратиться к его данным или
     *     выполнить проверяемое действие
     */
    private static String status(MainFrame f) throws Exception {
        return ((javax.swing.JLabel) field(f, "lblStatus")).getText();
    }

    /**
     * Ищет подстроку в сообщениях, собранных за время сценария.
     *
     * @param text фрагмент ожидаемого сообщения
     * @return true при обнаружении искомого текста в интерфейсе
     */
    private static boolean has(String text) {
        synchronized (messages) {
            for (String m : messages) {
                if (m.replace('\n', ' ').contains(text)) {
                    return true;
                }
            }
        }
        System.out.println("    сообщения: " + messages);
        return false;
    }

    /**
     * Поток, закрывающий окна сообщений (и запоминающий их текст) и
     * отвечающий на окно выбора файла отчёта.
     */
    private static void startCloser() {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    for (Window w : Window.getWindows()) {
                        if (!(w instanceof JDialog) || !w.isShowing()) {
                            continue;
                        }
                        JFileChooser fc = find(w, JFileChooser.class);
                        if (fc != null && reportFile != null) {
                            fc.setSelectedFile(reportFile);
                            fc.approveSelection();
                            continue;
                        }
                        JOptionPane op = find(w, JOptionPane.class);
                        if (op != null) {
                            messages.add(String.valueOf(op.getMessage()));
                            Object[] options = op.getOptions();
                            op.setValue(options != null && options.length > 0
                                    ? options[0] : Integer.valueOf(JOptionPane.OK_OPTION));
                            w.dispose();
                        }
                    }
                });
            }
        }, "закрытие окон сообщений");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Рекурсивно обходит вложенные контейнеры в поиске компонента указанного класса.
     *
     * @param <T> требуемый тип компонента Swing
     * @param c компонент интерфейса
     * @param type класс искомого компонента
     * @return первый компонент требуемого типа в дереве или null, если такого компонента нет
     */
    private static <T> T find(Component c, Class<T> type) {
        if (type.isInstance(c)) {
            return type.cast(c);
        }
        if (c instanceof Container) {
            for (Component k : ((Container) c).getComponents()) {
                T found = find(k, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Читает внутреннее состояние формы для проверки без расширения её рабочего интерфейса.
     *
     * @param o объект проверяемой формы
     * @param name фамилия для входа либо имя проверяемого элемента
     * @return значение поля тестируемого объекта, полученное через отражение
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     * @throws NoSuchFieldException если поле не найдено в иерархии классов
     */
    private static Object field(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field fl = c.getDeclaredField(name);
                fl.setAccessible(true);
                return fl.get(o);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    /**
     * Вызывает без аргументов метод тестируемого объекта через отражение.
     *
     * @param o объект проверяемой формы
     * @param name имя вызываемого метода
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     */
    private static void call(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, java.awt.event.ActionEvent.class);
        m.setAccessible(true);
        m.invoke(o, (Object) null);
    }

    /**
     * Удаляет временные файлы сценария и их каталог, начиная с вложенных элементов.
     *
     * @param f временный файл или каталог сценария
     */
    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    /**
     * Выводит результат проверки и учитывает неудачу в итоговом счётчике.
     *
     * @param what наименование проверяемого условия
     * @param ok true при успешном выполнении проверки
     */
    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  так  " : "  НЕТ  ") + what);
        if (!ok) {
            failures++;
        }
    }
}
