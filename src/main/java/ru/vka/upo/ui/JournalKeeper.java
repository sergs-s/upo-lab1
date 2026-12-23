package ru.vka.upo.ui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Journal;
import ru.vka.upo.model.JournalRecord;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Settings;
import ru.vka.upo.model.Student;
import ru.vka.upo.model.VariantTable;

/**
 * Ведение журнала обучающихся со стороны интерфейса: когда запись
 * создаётся, сохраняется, восстанавливается и удаляется (см. {@link Journal}).
 *
 * Запись на диск идёт в отдельном потоке, по одной за раз и в порядке
 * поступления, поэтому интерфейс не ждёт диска (в том числе сетевого).
 * Снимок данных для записи делается в потоке Swing. Если содержимое со
 * времени прошлой записи не изменилось, повторно ничего не пишется.
 * Неудачу обычного сохранения показывает строка состояния. Оценка требует
 * отдельного подтверждения до перехода с экрана контроля.
 *
 * @author ssv
 */
final class JournalKeeper {

    private final MainFrame owner;
    /**
     * Журнал или null, если он отключён настройкой test.journal или не задан
     * пароль преподавателя. Меняется при смене пароля: ключ журнала – из него.
     */
    private volatile Journal journal;
    private final ExecutorService writer;
    /** Запись, которая ведётся сейчас; null – журнал для текущего входа не ведётся. */
    private JournalRecord active;
    /** Только поток записи: сравнение проводится в порядке очереди, после записи на диск. */
    private JournalRecord savedSession;
    private String lastSnapshot;
    private JournalRecord deleting;
    /** До подтверждения оценки переход с экрана контроля запрещён. Только поток Swing. */
    private JournalRecord pendingScore;
    private boolean writingScore;
    /**
     * Состояние записи результата контроля. Определяет, можно ли продолжить сеанс или нужно дождаться
     * подтверждения журнала.
     *
     * @author ssv
     */
    enum ScoreState { WRITING, SAVED, FAILED }
    private java.util.function.Consumer<ScoreState> scoreCallback;
    /** Экран, показанный последним. */
    private String screen = "";
    /** Ключ обучающегося, работавшего с программой последним. */
    private String lastKey;
    private boolean failed;
    /** Сохранение раз в минуту; null, если журнал отключён. */
    private Timer timer;

    /**
     * Подключает стандартный журнал и при включённой записи подготавливает очередь сохранения.
     *
     * @param owner окно, управляющее показом формы
     */
    JournalKeeper(MainFrame owner) {
        this.owner = owner;
        this.journal = Journal.standard();
        if (journal == null) {
            writer = null;
            return;
        }
        writer = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "журнал обучающихся");
            t.setDaemon(true);
            return t;
        });
        // устаревшие и повреждённые записи удаляются при запуске программы
        writer.submit(() -> {
            try {
                journal.purge();
            } catch (RuntimeException ignore) {
                // журнал программу не останавливает
            }
        });
        // раз в минуту – на случай, если изменения не сопровождались
        // сменой экрана или нажатием кнопки
        timer = new Timer(60000, e -> {
            owner.storeNotebookPage();
            retryScore();
            save();
        });
        timer.setRepeats(true);
        timer.start();
    }

    /**
     * Ведётся ли журнал вообще (настройка test.journal).
     *
     * @return true при включённом журнале
     */
    boolean isEnabled() {
        return journal != null;
    }

    /**
     * Проверяем вход после предыдущих записей, не задерживая поток Swing.
     *
     * @param s данные обучающегося
     * @param accept действие после успешного чтения журнала
     * @param unavailable действие при недоступности файла
     */
    void find(Student s, java.util.function.Consumer<JournalRecord> accept, Runnable unavailable) {
        if (journal == null || s == null || s.isTeacher()) {
            accept.accept(null);
            return;
        }
        final Journal j = journal;
        writer.submit(() -> {
            try {
                JournalRecord r = j.loadForLogin(s.getName(), s.getGroup());
                SwingUtilities.invokeLater(() -> accept.accept(r));
            } catch (java.io.IOException | RuntimeException e) {
                SwingUtilities.invokeLater(unavailable);
            }
        });
    }

    /**
     * Вход нового пользователя. Преподаватель журнал не ведёт; при входе
     * другого обучающегося тетрадь прежнего очищается, чтобы его числа
     * не попали в чужую запись.
     *
     * @param s данные обучающегося
     */
    void onLogin(Student s) {
        active = null;
        failed = false;
        if (journal == null || s == null || s.isTeacher()) {
            return;
        }
        String key = Journal.key(s.getName(), s.getGroup());
        if (lastKey != null && !lastKey.equals(key)) {
            JournalRecord.copy(new Notebook(), owner.getNotebook());
        }
        lastKey = key;
    }

    /**
     * Восстанавливает работу обучающегося по записи журнала: сведения
     * о нём, оценку, исходные данные и тетрадь.
     *
     * @return экран, на который следует перейти
     * @param r запись журнала для текущего обучающегося
     */
    String restore(JournalRecord r) {
        Student s = new Student();
        s.setRole(Student.Role.STUDENT);
        s.setName(r.getName());
        s.setGroup(r.getGroup());
        s.setListNumber(r.getListNumber());
        VariantTable.Variant v = variant(r.getVariantNumber());
        if (v != null) {
            s.setVariant(v);
        }
        s.setTestScore(r.getScore());
        owner.setStudent(s);
        onLogin(s);
        InputData d = r.getData().clone();
        owner.setInputData(d);
        JournalRecord.copy(r.getNotebook(), owner.getNotebook());
        owner.restoreInputFields(d, s.getVariant());
        active = r;
        if (r.getScore() == null && Settings.testEnabled()) {
            return MainFrame.CARD_WELCOME;
        }
        return MainFrame.CARD_NOTEBOOK.equals(r.getScreen())
                ? MainFrame.CARD_NOTEBOOK : MainFrame.CARD_INPUT;
    }

    /**
     * Ищет ранее назначенное задание в текущей таблице вариантов.
     *
     * @param number номер варианта задания
     * @return подходящий вариант или null при отсутствии номера в текущем наборе
     */
    private static VariantTable.Variant variant(int number) {
        for (VariantTable.Variant v : VariantTable.variants()) {
            if (v.getNumber() == number) {
                return v;
            }
        }
        return null;
    }

    /** Работа без входного контроля. */
    void beginWithoutTest() {
        Student s = owner.getStudent();
        if (journal == null || s == null || s.isTeacher()) {
            return;
        }
        active = new JournalRecord();
        active.setCreated(System.currentTimeMillis());
        save();
    }

    /**
     * Проверяет, нужно ли блокировать штатный выход до сохранения балла.
     *
     * @return true, пока оценка ожидает подтверждения записи на диск
     */
    boolean hasPendingScore() {
        return pendingScore != null;
    }

    /**
     * Снимок результата неизменен до записи, включая время создания старой работы.
     *
     * @param score число правильных ответов в контроле
     * @param callback обработчик результата записи
     */
    void submitScore(int score, java.util.function.Consumer<ScoreState> callback) {
        if (journal == null) {
            callback.accept(ScoreState.SAVED);
            return;
        }
        if (hasPendingScore()) {
            return;
        }
        long created = active == null ? System.currentTimeMillis() : active.getCreated();
        pendingScore = snapshot(owner.getStudent(), created, score, MainFrame.CARD_TEST);
        active = null;
        scoreCallback = callback;
        retryScore();
    }

    /**
     * Повторно ставит несохранённую оценку в очередь записи.
     */
    void retryScore() {
        if (!hasPendingScore() || writingScore) {
            return;
        }
        writingScore = true;
        scoreCallback.accept(ScoreState.WRITING);
        final Journal j = journal;
        final JournalRecord result = pendingScore;
        writer.submit(() -> {
            boolean ok = j.saveScore(result);
            SwingUtilities.invokeLater(() -> {
                writingScore = false;
                java.util.function.Consumer<ScoreState> callback = scoreCallback;
                if (ok) {
                    pendingScore = null;
                    scoreCallback = null;
                    active = result.isPassed() ? result : null;
                    failed = false;
                }
                callback.accept(ok ? ScoreState.SAVED : ScoreState.FAILED);
            });
        });
    }

    /**
     * Ведётся ли запись для текущего входа.
     *
     * @return true, если текущая работа связана с записью журнала
     */
    boolean isActive() {
        return active != null;
    }

    /**
     * Сохранится ли работа при выходе: запись ведётся и последняя попытка
     * записи в журнал удалась.
     *
     * @return true при сохранении текущей работы в журнале
     */
    boolean keepsWork() {
        return journal != null && active != null && !failed;
    }

    /**
     * Смена экрана: запоминается и сохраняется вместе с работой.
     *
     * @param card идентификатор экрана сеанса
     */
    void onCard(String card) {
        screen = card;
        save();
    }

    /** Сохраняет работу, если она изменилась со времени прошлой записи. */
    void save() {
        if (journal == null || active == null || deleting == active) {
            return;
        }
        Student s = owner.getStudent();
        if (s == null || s.isTeacher()) {
            return;
        }
        JournalRecord r = snapshot(s, active.getCreated(), active.getScore(),
                screen.isEmpty() ? active.getScreen() : screen);
        saveSnapshot(r);
    }

    /**
     * Отделяет данные текущей формы от объекта, передаваемого очереди записи.
     *
     * @param s данные обучающегося
     * @param created время создания записи в миллисекундах от начала эпохи Unix
     * @param score оценка или null, если контроль не завершён
     * @param card идентификатор экрана сеанса
     * @return снимок состояния обучающегося для фонового сохранения
     */
    private JournalRecord snapshot(Student s, long created, Integer score, String card) {
        JournalRecord r = new JournalRecord();
        r.setName(s.getName());
        r.setGroup(s.getGroup());
        r.setListNumber(s.getListNumber());
        r.setVariantNumber(s.getVariantNumber());
        r.setCreated(created);
        r.setScore(score);
        r.setScreen(card);
        r.setData(owner.getInputData());
        r.setNotebook(owner.getNotebook());
        r.setModified(Math.max(System.currentTimeMillis(), r.getCreated()));
        return r;
    }

    /**
     * Сравнивает снимок с последней успешной записью в очереди. После сбоя оставляет возможность записать
     * те же данные повторно.
     * Работа с диском выполняется в очереди записи, уведомление формы — в потоке Swing.
     *
     * @param r запись журнала для текущего обучающегося
     */
    private void saveSnapshot(JournalRecord r) {
        final Journal j = journal;
        java.util.Properties p = new java.util.Properties();
        r.write(p);
        p.setProperty("score", String.valueOf(r.getScore()));
        p.remove("modified");
        String snapshot = new java.util.TreeMap<Object, Object>(p).toString();
        active.setScreen(r.getScreen());
        final JournalRecord session = active;
        writer.submit(() -> {
            if (session == savedSession && snapshot.equals(lastSnapshot)) {
                return;
            }
            boolean ok = j.save(r);
            savedSession = session;
            lastSnapshot = ok ? snapshot : null;
            SwingUtilities.invokeLater(() -> {
                if (session == active) {
                    report(ok);
                }
            });
        });
    }

    /**
     * Сообщает в строке состояния о сбое записи или восстановлении доступа.
     *
     * @param ok true при успешной записи, false при ошибке
     */
    private void report(boolean ok) {
        if (ok == !failed) {
            return;
        }
        failed = !ok;
        owner.setStatus(ok
                ? "Журнал обучающихся снова записывается."
                : "Записать работу в журнал не удалось (папка «БД» недоступна): "
                        + "работа продолжается, но при закрытии программы не сохранится.");
    }

    /**
     * Удаляет запись, если работа завершена: все четыре пункта готовы по
     * текущим измеряемым параметрам, по каждому записан вывод и отчёт
     * сохранён (вызывается после успешной записи отчёта).
     *
     * @return true, если удаление поставлено в очередь
     */
    boolean finishIfComplete() {
        if (journal == null || active == null || deleting != null) {
            return false;
        }
        Notebook nb = owner.getNotebook();
        InputData.Measured measured = owner.getInputData().getMeasured();
        for (Notebook.Item item : Notebook.Item.values()) {
            Notebook.Page page = nb.page(item);
            if (!page.isReady(measured, item, nb.getChosenDegree())
                    || page.getConclusion().trim().isEmpty()) {
                return false;
            }
        }
        final JournalRecord done = active;
        final Journal j = journal;
        deleting = done;
        writer.submit(() -> {
            boolean removed = j.delete(done);
            SwingUtilities.invokeLater(() -> {
                deleting = null;
                if (active != done) {
                    return;
                }
                if (removed) {
                    active = null;
                    owner.setStatus("Работа завершена, запись в журнале удалена.");
                } else {
                    owner.setStatus("Не удалось удалить запись журнала. Для повторной попытки снова сохраните отчёт.");
                    if (!writer.isShutdown()) {
                        save();
                    }
                }
            });
        });
        return true;
    }

    /**
     * Сохраняет работу и дожидается окончания записи – при выходе из программы.
     *
     * @return true, если завершение сеанса разрешено
     */
    boolean shutdown() {
        if (hasPendingScore()) {
            return false;
        }
        if (journal == null) {
            return true;
        }
        owner.storeNotebookPage();
        save();
        timer.stop();
        writer.shutdown();
        try {
            writer.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return true;
    }

    /**
     * Число действительных записей журнала (для предупреждения о смене пароля).
     *
     * @return число доступных записей, ноль при отключённом журнале
     */
    int recordCount() {
        Journal j = journal;
        return j == null ? 0 : j.list().size();
    }

    /**
     * Пароль преподавателя сменён: записи журнала, зашифрованные прежним
     * ключом, удаляются, дальше журнал ведётся с новым ключом.
     *
     * @return число удалённых записей
     */
    int passwordChanged() {
        Journal old = journal;
        int removed = old == null ? 0 : old.deleteAll();
        journal = writer == null ? null : Journal.standard();
        active = null;
        return removed;
    }

    /**
     * Журнал программы (для окна журнала в режиме преподавателя).
     *
     * @return активное хранилище либо null при отключённом журнале
     */
    Journal getJournal() {
        return journal;
    }
}
