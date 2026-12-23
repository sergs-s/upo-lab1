package ru.vka.upo.ui;

import java.awt.CardLayout;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Student;
import ru.vka.upo.model.VariantTable;
import java.awt.Font;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import ru.vka.upo.model.Settings;

/**
 * Главное окно программы. Содержит область с последовательно сменяющими
 * друг друга экранами: приветствие, входной контроль знаний, ввод исходных
 * данных, результаты расчёта, графики и иллюстрации.
 *
 * Смена экранов выполняется методом {@link #showCard(String)}.
 *
 * @author ssv
 */
public class MainFrame extends javax.swing.JFrame {

    public static final String CARD_LOGIN = "login";
    public static final String CARD_WELCOME = "welcome";
    public static final String CARD_TEST = "test";
    public static final String CARD_INPUT = "input";
    public static final String CARD_RESULT = "result";
    public static final String CARD_NOTEBOOK = "notebook";
    public static final String CARD_TEACHER = "teacher";

    // экраны создаются в customize(), уже после initComponents(): при создании
    // они обращаются к строке состояния главного окна
    private LoginPanel loginPanel;
    private WelcomePanel welcomePanel;
    private TestPanel testPanel;
    private InputPanel inputPanel;
    private ResultsPanel resultsPanel;
    private NotebookPanel notebookPanel;
    private TeacherPanel teacherPanel;

    // вид окна берётся из настроечного файла один раз при создании: сменить
    // его на лету всё равно нельзя (undecorated задаётся до отображения окна)
    private final boolean fullScreen = ru.vka.upo.model.Settings.fullScreen();

    private Dimension normalSize;

    // Оба размера заданы в физических пикселях. Масштаб применяем ровно один раз.
    /**
     * Переводит сохранённое число физических пикселей в размер Swing. При неверном или неположительном
     * значении использует запасной размер.
     *
     * @param key ключ свойства
     * @param scale коэффициент масштабирования
     * @param fallback значение при отсутствии настройки
     * @return размер окна в координатах Swing с учётом системного масштаба
     */
    private static int windowDimension(String key, double scale, int fallback) {
        int pixels;
        try {
            pixels = Integer.parseInt(Settings.get(key, ""));
        } catch (NumberFormatException e) {
            pixels = fallback;
        }
        return (int) Math.round((pixels > 0 ? pixels : fallback) / scale);
    }

    /**
     * Запоминает габариты окна для следующего запуска.
     */
    private void rememberSize() {
        if (getExtendedState() != NORMAL) return;
        java.awt.geom.AffineTransform scale = getGraphicsConfiguration().getDefaultTransform();
        normalSize = new Dimension((int) Math.round(getWidth() * scale.getScaleX()),
                (int) Math.round(getHeight() * scale.getScaleY()));
    }

    /**
     * Восстанавливает сохранённый размер в пределах рабочей области экрана.
     */
    private void restoreSize() {
        java.awt.GraphicsConfiguration config = getGraphicsConfiguration();
        Rectangle area = config.getBounds();
        java.awt.Insets insets = getToolkit().getScreenInsets(config);
        int w = area.width - insets.left - insets.right;
        int h = area.height - insets.top - insets.bottom;
        java.awt.geom.AffineTransform scale = config.getDefaultTransform();
        int width = windowDimension("window.width", scale.getScaleX(), 1232);
        int height = windowDimension("window.height", scale.getScaleY(), 816);
        setMinimumSize(new Dimension(Math.min(w, 980), Math.min(h, 640)));
        setSize(Math.min(w, Math.max(980, width)), Math.min(h, Math.max(640, height)));
        setLocation(area.x + insets.left + (w - getWidth()) / 2,
                area.y + insets.top + (h - getHeight()) / 2);
        rememberSize();
        addComponentListener(new ComponentAdapter() {
            /**
             * Обновляет размеры для последующего восстановления окна.
             *
             * @param event уведомление об изменении размера окна
             */
            @Override public void componentResized(ComponentEvent event) {
                rememberSize();
            }
        });
    }

    /**
     * Создаёт главное окно, подключает страницы лабораторной работы и обработку штатного выхода.
     */
    public MainFrame() {
        // без рамки и системных кнопок: setUndecorated() нужно вызвать до того,
        // как окно станет отображаемым, а initComponents() уже вызывает pack()
        if (fullScreen) {
            setUndecorated(true);
        }
        ScreenLayout.fonts();
        initComponents();
        customize();
    }

    /** Настройка, не относящаяся к визуальному редактору форм. */
    private void customize() {
        // значок программы – эмблема кафедры; диалоги получают его от своего
        // окна-владельца сами, поэтому отдельно каждому его ставить не нужно
        Emblem.applyTo(this);
        lblTitle.setFont(lblTitle.getFont().deriveFont(Font.BOLD, 18f));
        ScreenLayout.exitButton(btnExit);
        lblStatus.setFont(lblStatus.getFont().deriveFont(Font.PLAIN, 15f));

        // раскладку карт задаём здесь: в конструкторе форм панель остаётся пустым
        // контейнером, а экраны добавляются программой
        pnlCards.setLayout(new CardLayout());
        // журнал обучающихся заводится до экранов: первый же показ экрана
        // (showCard в конце этого метода) к нему обращается
        journalKeeper = new JournalKeeper(this);
        loginPanel = new LoginPanel(this);
        welcomePanel = new WelcomePanel(this);
        testPanel = new TestPanel(this);
        inputPanel = new InputPanel(this);
        resultsPanel = new ResultsPanel(this);
        notebookPanel = new NotebookPanel(this);
        teacherPanel = new TeacherPanel(this);
        pnlCards.add(loginPanel.screen(), CARD_LOGIN);
        pnlCards.add(welcomePanel.screen(), CARD_WELCOME);
        pnlCards.add(testPanel.screen(), CARD_TEST);
        pnlCards.add(inputPanel.screen(), CARD_INPUT);
        pnlCards.add(resultsPanel.screen(), CARD_RESULT);
        pnlCards.add(notebookPanel.screen(), CARD_NOTEBOOK);
        pnlCards.add(teacherPanel.screen(), CARD_TEACHER);

        java.awt.Dimension screen = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        if (fullScreen) {
            // окно разворачивается на весь экран, включая место, занятое панелью
            // задач: это учебный терминал на время работы с лабораторной, а не
            // обычное приложение, из которого можно случайно переключиться.
            // Сворачивать окно и закрывать его системными средствами (Alt+F4
            // и т.п.) нельзя: выход – только через кнопку «Выход»
            // (btnExitActionPerformed), слушатель закрытия окна не добавляется
            setBounds(0, 0, screen.width, screen.height);
            setResizable(false);
            setAlwaysOnTop(true);
        } else {
            // обычное окно: с рамкой, заголовком, сворачивается, разворачивается
            // и изменяется в размерах; закрывается системным крестом с тем же
            // подтверждением, что и кнопкой «Выход» – настройка window.fullscreen
            // = false в Настройки.properties
            restoreSize();
            addWindowListener(new java.awt.event.WindowAdapter() {
                /**
                 * Запускает штатный выход с проверкой незаписанной оценки.
                 *
                 * @param e событие, вызвавшее обработчик Swing
                 */
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    confirmExit();
                }
            });
        }

        showCard(CARD_LOGIN);
    }

    /**
     * Единственный способ завершить работу программы – кнопка «Выход».
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnExitActionPerformed(java.awt.event.ActionEvent evt) {
        confirmExit();
    }

    /** Запрашивает подтверждение и завершает работу программы. */
    private void confirmExit() {
        if (journalKeeper.hasPendingScore()) {
            setStatus("Выход недоступен до записи оценки. Дождитесь подтверждения или повторите запись.");
            return;
        }
        Object[] options = {"Завершить", "Продолжить работу"};
        // если работа обучающегося ведётся в журнале, она не пропадает:
        // предупреждать о потере результатов незачем
        String note = journalKeeper.keepsWork()
                ? "Работа сохраняется в журнале обучающихся: при следующем входе\n"
                  + "с теми же фамилией и группой её можно будет продолжить."
                : "Результаты расчёта и записи рабочей тетради не сохраняются.";
        int answer = javax.swing.JOptionPane.showOptionDialog(this,
                "Завершить работу с программой?\n" + note,
                "Выход", javax.swing.JOptionPane.YES_NO_OPTION,
                javax.swing.JOptionPane.QUESTION_MESSAGE, null, options, options[1]);
        if (answer == 0 && journalKeeper.shutdown()) {
            // работа сохраняется в журнал обучающихся до закрытия окна
            if (!fullScreen) {
                rememberSize();
                if (!Settings.saveWindowSize(normalSize.width, normalSize.height)) {
                    javax.swing.JOptionPane.showMessageDialog(this,
                            "Не удалось сохранить размер окна. Проверьте доступ к файлу настроек.",
                            "Размер окна", javax.swing.JOptionPane.WARNING_MESSAGE);
                }
            }
            dispose();
            System.exit(0);
        }
    }

    /**
     * Показывает экран с заданным именем.
     *
     * @param name имя элемента
     */
    public final void showCard(String name) {
        if (journalKeeper.hasPendingScore()) {
            return;
        }
        ((CardLayout) pnlCards.getLayout()).show(pnlCards, name);
        currentCard = name;
        if (CARD_LOGIN.equals(name)) {
            loginPanel.onShown();
        } else if (CARD_WELCOME.equals(name)) {
            welcomePanel.onShown();
        } else if (CARD_TEST.equals(name)) {
            testPanel.startNewSession();
        } else if (CARD_INPUT.equals(name)) {
            inputPanel.onShown();
        } else if (CARD_RESULT.equals(name)) {
            resultsPanel.onShown();
        } else if (CARD_NOTEBOOK.equals(name)) {
            notebookPanel.onShown();
        } else if (CARD_TEACHER.equals(name)) {
            teacherPanel.onShown();
        }
        journalKeeper.onCard(name);
    }

    /** Экран, показанный последним. */
    private String currentCard = "";

    /** Журнал обучающихся: сохранение и восстановление работы. */
    private JournalKeeper journalKeeper;

    /**
     * Возвращает координатор записи журнала текущего окна.
     *
     * @return объект, координирующий восстановление и сохранение работы
     */
    JournalKeeper getJournalKeeper() {
        return journalKeeper;
    }

    /** Сохраняет работу в журнал обучающихся, если она изменилась. */
    public void saveJournal() {
        if (journalKeeper != null) {
            journalKeeper.save();
        }
    }

    /**
     * Подставляет восстановленные из журнала данные в поля экрана ввода.
     *
     * @param d условия измерений и параметры обработки
     * @param v вариант задания
     */
    void restoreInputFields(InputData d, VariantTable.Variant v) {
        inputPanel.restore(d, v);
    }

    /** Переносит в тетрадь то, что введено на открытой странице тетради. */
    void storeNotebookPage() {
        if (CARD_NOTEBOOK.equals(currentCard)) {
            notebookPanel.store();
        }
    }

    /** Сведения о том, кто работает с программой. */
    private Student student = new Student();

    /**
     * Возвращает сведения о текущем пользователе.
     *
     * @return пользователь, связанный с текущим сеансом
     */
    public Student getStudent() {
        return student;
    }

    /**
     * Принимает сведения о вошедшем. Обучающемуся вместе с этим назначается
     * вариант, и его исходные данные становятся текущими.
     *
     * @param student данные обучающегося текущего сеанса
     */
    public void setStudent(Student student) {
        this.student = student == null ? new Student() : student;
        VariantTable.Variant v = this.student.getVariant();
        if (v != null) {
            inputData = v.toInputData();
        }
    }

    /**
     * Вариант, назначенный обучающемуся, или null у преподавателя.
     *
     * @return Вариант, назначенный обучающемуся, или null у преподавателя
     */
    public VariantTable.Variant getSelectedVariant() {
        return student.getVariant();
    }

    /** Исходные данные, принятые на экране ввода: их получит расчётное ядро. */
    private InputData inputData = new InputData();

    /**
     * Возвращает исходные данные главного окна.
     *
     * @return актуальные условия для перехода между формами
     */
    public InputData getInputData() {
        return inputData;
    }

    /**
     * Задаёт исходные данные главного окна.
     *
     * @param inputData исходные данные для следующих расчётов
     */
    public void setInputData(InputData inputData) {
        this.inputData = inputData;
    }

    /**
     * Передаёт параметры режима обработки (степень, объём выборки, шаг,
     * привязка) в поля экрана ввода данных, не показывая сам экран.
     *
     * Нужен, чтобы диалог {@link ModeParamsDialog}, вызванный с экрана
     * результатов, не оставлял эти поля устаревшими: без этого при переходе
     * на экран ввода («К вводу данных») там были бы видны прежние значения,
     * а не те, что уже действуют в расчёте.
     *
     * @param d условия измерений и параметры обработки
     */
    public void syncModeParams(InputData d) {
        inputPanel.applyModeParams(d);
        saveJournal();
    }

    /**
     * Передаёт экрану преподавателя исходные данные, заданные вручную на
     * экране ввода: расчёт всех пунктов пойдёт по ним, а не по варианту.
     *
     * @param d условия измерений и параметры обработки
     */
    public void setTeacherManualData(InputData d) {
        teacherPanel.setManualData(d);
    }

    /**
     * Развёрнуто ли главное окно на весь экран (настройка window.fullscreen).
     *
     * @return true в полноэкранном режиме главного окна
     */
    public boolean isFullScreenMode() {
        return fullScreen;
    }

    /** Рабочая тетрадь обучающегося: живёт всё время работы с программой. */
    private final Notebook notebook = new Notebook();

    /**
     * Возвращает рабочую тетрадь текущего сеанса.
     *
     * @return тетрадь текущего пользователя
     */
    public Notebook getNotebook() {
        return notebook;
    }

    /**
     * Экран рабочей тетради: нужен отчёту, чтобы взять готовые графики.
     *
     * @return Экран рабочей тетради: нужен отчёту, чтобы взять готовые графики
     */
    public NotebookPanel getNotebookPanel() {
        return notebookPanel;
    }

    /**
     * Выводит строку состояния в нижней части окна.
     *
     * @param text текст для отображения
     */
    public void setStatus(String text) {
        lblStatus.setToolTipText(text);
        lblStatus.setText(text == null || text.isEmpty() ? " " : text);
    }

    /**
     * Создаёт компоненты формы «Главное окно», задаёт компоновку и подключает события.
     * Анонимные слушатели передают событие соответствующим обработчикам формы.
     * {@link #btnExitActionPerformed(java.awt.event.ActionEvent)}.
     * Код внутри защищённого блока заново формируется редактором NetBeans.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        btnExit = new javax.swing.JButton();
        lblTitle = new javax.swing.JLabel();
        pnlCards = new javax.swing.JPanel();
        lblStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
        setTitle("Лабораторная работа «Предварительная обработка»");

        btnExit.setText("Выход");
        btnExit.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnExitActionPerformed(evt);
            }
        });

        lblTitle.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblTitle.setText("Исследование эффективности устройств предварительной обработки");

        javax.swing.GroupLayout pnlCardsLayout = new javax.swing.GroupLayout(pnlCards);
        pnlCards.setLayout(pnlCardsLayout);
        pnlCardsLayout.setHorizontalGroup(
            pnlCardsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 860, Short.MAX_VALUE)
        );
        pnlCardsLayout.setVerticalGroup(
            pnlCardsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 480, Short.MAX_VALUE)
        );

        lblStatus.setText(" ");

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(lblTitle, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(pnlCards, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblStatus, 0, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(btnExit, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(10, 10, 10)))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(lblTitle)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(pnlCards, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.CENTER)
                    .addComponent(lblStatus)
                    .addComponent(btnExit))
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnExit;
    private javax.swing.JLabel lblStatus;
    private javax.swing.JLabel lblTitle;
    private javax.swing.JPanel pnlCards;
    // End of variables declaration//GEN-END:variables
}
