package ru.vka.upo.ui;

import java.util.Locale;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JTable;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.JToggleButton;
import javax.swing.ButtonGroup;
import javax.swing.ListSelectionModel;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.AbstractTableModel;
import ru.vka.upo.core.ErrorProfile;
import ru.vka.upo.core.ErrorRow;
import ru.vka.upo.core.Processor;
import ru.vka.upo.core.Realization;
import ru.vka.upo.core.Trajectory;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Settings;
import ru.vka.upo.model.Validation;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Экран результатов расчёта.
 *
 * Под таблицей слева – чертёж пролёта, справа – ход измеряемой величины на выбранной
 * выборке с отсчётами и аппроксимирующей кривой. Показан только тот режим
 * обработки, который обучающийся задал сам; никаких готовых зависимостей
 * ошибки от параметров режима здесь нет – их обучающийся добывает сам,
 * прогоняя режимы один за другим и занося числа в рабочую тетрадь.
 *
 * @author ssv
 */
public class ResultsPanel extends javax.swing.JPanel implements javax.swing.Scrollable {
    /**
     * Определяет, должна ли страница занимать всю доступную ширину.
     *
     * @return true при согласовании ширины с видимой областью
     */
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    /**
     * Определяет, требуется ли вертикальная прокрутка при текущем размере контейнера.
     *
     * @return true при согласовании высоты с видимой областью
     */
    @Override public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() >= getMinimumSize().height;
    }
    /**
     * Предлагает начальный размер панели просмотра до размещения в окне.
     *
     * @return размер видимой области для начальной компоновки
     */
    @Override public java.awt.Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    /**
     * Определяет смещение при прокрутке на одно деление.
     *
     * @param r видимая область компонента
     * @param axis ориентация прокрутки Swing
     * @param direction направление изменения, знак определяет сторону
     * @return шаг прокрутки в пикселях
     */
    @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int axis, int direction) { return 24; }
    /**
     * Определяет смещение при переходе на соседнюю страницу просмотра.
     *
     * @param r видимая область компонента
     * @param axis ориентация прокрутки Swing
     * @param direction направление изменения, знак определяет сторону
     * @return смещение при постраничной прокрутке в пикселях
     */
    @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int axis, int direction) {
        return Math.max(24, r.height - 24);
    }


    private final MainFrame owner;
    private final GeometryView geometry = new GeometryView();
    private final Flight3D space = new Flight3D();
    private final JToggleButton flat = new JToggleButton("2D", true);
    private final JToggleButton spatial = new JToggleButton("3D");
    private final JToggleButton expand = new JToggleButton("Развернуть");
    private final JPanel pictures = new JPanel(new GridLayout(1, 2, 6, 0));
    private final JPanel top = new JPanel(new BorderLayout(0, 4));
    private final FitView fit = new FitView();
    private final ErrorView errors = new ErrorView();
    private final Model model = new Model();
    private JTable table;
    /** Рамка чертежа: её заголовок зависит от вида измерителя. */
    private final javax.swing.JLabel geometryHeading = new javax.swing.JLabel(ResultsPanel.GROUND_TITLE);

    private InputData data;
    private Trajectory trajectory;
    private static final long SEED = 20250101L;
    private javax.swing.JDialog errorDialog;
    private final javax.swing.JLabel errorDetails = new javax.swing.JLabel();

    /**
     * Переключатель иллюстраций между дальностью и скоростью: виден при
     * измерении обоих параметров (при одной скорости иллюстрации строятся
     * для скорости, при одной дальности – для дальности).
     */
    private final javax.swing.JToggleButton btnPictureSpeed =
            new javax.swing.JToggleButton("показать скорость");
    private final javax.swing.JPanel pictureBar =
            new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 0));
    /** Последняя показанная реализация и строка таблицы. */
    private Realization lastRealization;
    private ErrorRow lastRow;

    /**
     * Связывает таблицу ошибок с иллюстрациями и командами перехода к тетради.
     *
     * @param owner окно, управляющее показом формы
     */
    public ResultsPanel(MainFrame owner) {
        this.owner = owner;
        initComponents();
        customize();
    }

    private final javax.swing.JLabel tableHeading = new javax.swing.JLabel();

    /**
     * Собирает содержимое формы и доступные команды перехода в одну страницу.
     *
     * @return контейнер страницы «Результаты» с отдельной навигационной панелью
     */
    javax.swing.JPanel screen() {
        javax.swing.JPanel screen = ScreenLayout.page(this, btnBack, btnNotebook);
        removeAll();
        setLayout(new BorderLayout(0, 4));
        setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        javax.swing.JPanel mode = ScreenLayout.parameters();
        mode.add(lblMode, BorderLayout.CENTER);
        top.add(mode, BorderLayout.NORTH);
        scrTable.setBorder(BorderFactory.createEmptyBorder());
        scrTable.getViewport().setBackground(java.awt.Color.WHITE);
        top.add(ScreenLayout.figure(scrTable, tableHeading, pnlModeButtons), BorderLayout.CENTER);
        javax.swing.JPanel hint = new javax.swing.JPanel(new BorderLayout());
        hint.add(lblWrite, BorderLayout.CENTER);
        hint.add(pictureBar, BorderLayout.EAST);
        top.add(hint, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(pnlPictures, BorderLayout.CENTER);
        javax.swing.JPanel tools = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 3, 0));
        tools.add(btnTask);
        tools.add(btnHelp);
        add(tools, BorderLayout.SOUTH);
        for (javax.swing.AbstractButton button : new javax.swing.AbstractButton[]{
                btnPictureSpeed, btnModeParams, btnErrors, btnTask, btnHelp}) {
            ScreenLayout.fitCaption(button);
        }
        return screen;
    }

    /**
     * Настраивает компоненты и поведение формы после инициализации редактором NetBeans.
     */
    private void customize() {
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(new ListSelectionListener() {
            /**
             * Обновляет связанные иллюстрации при смене выделенной строки.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override
            public void valueChanged(ListSelectionEvent e) {
                if (!e.getValueIsAdjusting()) {
                    updatePictures();
                }
            }
        });
        scrTable.setViewportView(table);
        // перенос чисел в тетрадь мышью включается настройкой
        // notebook.transfer; по умолчанию его нет, и числа переписываются
        // от руки, как того требует смысл работы
        if (Settings.notebookTransfer()) {
            table.addMouseListener(new MouseAdapter() {
                /**
                 * Проверяет вызов меню переноса при нажатии кнопки мыши.
                 *
                 * @param e событие, вызвавшее обработчик Swing
                 */
                @Override
                public void mousePressed(MouseEvent e) {
                    maybeShowMenu(e);
                }

                /**
                 * Проверяет вызов меню переноса при отпускании кнопки мыши.
                 *
                 * @param e событие, вызвавшее обработчик Swing
                 */
                @Override
                public void mouseReleased(MouseEvent e) {
                    maybeShowMenu(e);
                }

                // вызов меню проверяется и при нажатии, и при отпускании:
                // в разных системах признак вызова приходит с разными
                // событиями (в Windows – при отпускании, в Linux – при нажатии)
                /**
                 * Открывает меню переноса при системном жесте контекстного меню.
                 *
                 * @param e событие, вызвавшее обработчик Swing
                 */
                private void maybeShowMenu(MouseEvent e) {
                    if (e.isPopupTrigger()) {
                        showTransferMenu(e);
                    }
                }
            });
        }
        lblWrite.setText(writeHint(InputData.Measured.RANGE));

        btnPictureSpeed.setFocusable(false);
        btnPictureSpeed.setToolTipText("Показать на рисунках дальность или радиальную скорость");
        btnPictureSpeed.addActionListener(new java.awt.event.ActionListener() {
            /**
             * Переключает отображаемую величину и обновляет рисунки результатов.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                btnPictureSpeed.setText(btnPictureSpeed.isSelected()
                        ? "показать дальность" : "показать скорость");
                render();
            }
        });
        pictureBar.setOpaque(false);
        pictureBar.add(btnPictureSpeed);
        pictureBar.setVisible(false);
        pnlPictures.setLayout(new BorderLayout());
        pnlModeButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 0));

        addHierarchyListener(e -> {
            if (!isShowing() && errorDialog != null) errorDialog.setVisible(false);
        });
        pnlPictures.add(pictures, BorderLayout.CENTER);
        javax.swing.JLabel fitHeading = new javax.swing.JLabel("Измерения и аппроксимирующий полином");
        fitHeading.setToolTipText("Аппроксимирующая кривая проведена методом наименьших квадратов.");
        JPanel graph = ScreenLayout.figure(fit, fitHeading);
        pictures.add(flightPanel(graph, fitHeading));
        pictures.add(graph);

        lblMode.setFont(lblMode.getFont().deriveFont(Font.BOLD));
        lblWrite.setFont(lblWrite.getFont().deriveFont(Font.PLAIN, 15f));
    }

    /**
     * Обновляет заголовок панели пролёта с учётом выбранного режима.
     */
    private void updateFlightTitle() {
        boolean onboard = data != null && data.getMeasurer() == InputData.Measurer.AIRBORNE;
        String title = onboard ? AIRBORNE_TITLE : GROUND_TITLE;
        geometryHeading.setText(spatial.isSelected() && !expand.isSelected() ? "Пролёт" : title);
        geometryHeading.setToolTipText(title);
    }

    /**
     * Объединяет рисунок, заголовок и кнопки выбора ракурса.
     *
     * @param graph панель иллюстрации
     * @param fitHeading заголовок графика аппроксимации
     * @return панель иллюстрации с заголовком и управлением пролётом
     */
    private JPanel flightPanel(JPanel graph, javax.swing.JLabel fitHeading) {
        ButtonGroup views = new ButtonGroup();
        views.add(flat);
        views.add(spatial);
        JButton overhead = new JButton("Сверху");
        JButton reset = new JButton("Сброс вида");
        flat.setToolTipText("Плоская схема пролёта");
        spatial.setToolTipText("<html>Пролёт в момент привязки выбранной строки."
                + "<br>Яркая дуга — интервал измерений, сетка — зона при угле места от 7°."
                + "<br>Модели Jason-1 и антенны DSN — NASA. Карта — Natural Earth.</html>");
        overhead.setToolTipText("Посмотреть на трассу сверху");
        reset.setToolTipText("Вернуть исходный ракурс и масштаб");
        expand.setToolTipText("Развернуть или свернуть сцену. Esc возвращает общий вид");
        overhead.addActionListener(e -> space.overhead());
        reset.addActionListener(e -> space.resetView());
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 3, 0));
        for (javax.swing.AbstractButton b : new javax.swing.AbstractButton[]{
                flat, spatial, overhead, reset, expand}) {
            b.setFont(b.getFont().deriveFont(Font.PLAIN, 14f));
            b.setMargin(new java.awt.Insets(0, 3, 0, 3));
            if (b != flat && b != spatial) {
                ScreenLayout.fitCaption(b);
                b.setVisible(false);
            }
            actions.add(b);
        }
        JPanel panel = ScreenLayout.figure(geometry, geometryHeading, actions);
        fitHeading.setPreferredSize(new java.awt.Dimension(fitHeading.getPreferredSize().width,
                Math.max(fitHeading.getPreferredSize().height, actions.getPreferredSize().height)));
        spatial.addItemListener(e -> {
            boolean active = spatial.isSelected();
            if (!active) expand.setSelected(false);
            overhead.setVisible(active);
            reset.setVisible(active);
            expand.setVisible(active);
            updateFlightTitle();
            panel.remove(active ? geometry : space);
            panel.add(active ? space : geometry, BorderLayout.CENTER);
            panel.revalidate();
            panel.repaint();
        });
        expand.addItemListener(e -> {
            boolean large = expand.isSelected();
            expand.setText(large ? "Свернуть" : "Развернуть");
            top.setVisible(!large);
            updateFlightTitle();
            if (large) pictures.remove(graph);
            else pictures.add(graph);
            revalidate();
            repaint();
        });
        panel.registerKeyboardAction(e -> expand.setSelected(false),
                javax.swing.KeyStroke.getKeyStroke("ESCAPE"), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        return panel;
    }

    /**
     * Подсказка, какие числа выписывать в рабочую тетрадь: зависит от
     * измеряемых параметров. При измерении одной дальности текст прежний.
     *
     * @param measured состав измеряемых величин
     * @return подсказка о переносе ошибок для выбранного состава измерений
     */
    private static String writeHint(InputData.Measured measured) {
        String what;
        if (measured == InputData.Measured.VELOCITY) {
            what = "значения EVD, EVS и EV";
        } else if (measured == InputData.Measured.BOTH) {
            what = "значения ERD, ERS, ER и EVD, EVS, EV";
        } else {
            what = "значения ERD, ERS и ER";
        }
        return "<html>В тетрадь выпишите " + what
                + " из <b>первой строки</b> таблицы.</html>";
    }

    /** Заголовки чертежа для наземного и бортового измерителя. */
    private static final String GROUND_TITLE = "Пролёт объекта над пунктом";
    private static final String AIRBORNE_TITLE = "Пролёт измерителя над объектом";

    private static final String CAPTION =
            "Динамическая ошибка Δ(t) — разность истинного значения параметра "
            + "(дальности или радиальной скорости) и его оценки при отсутствии шума. "
            + "Коридор ±σ(t) показывает случайную составляющую. "
            + "В момент привязки модуль динамической ошибки и среднеквадратическое отклонение "
            + "соответствуют ERD и ERS для дальности или EVD и EVS для скорости в выбранной строке. "
            + "При переносе привязки внутри выборки эти значения меняются. "
            + "Сравните их в начале, в середине и в конце интервала.";

    /**
     * Открывает график ошибок выбранной выборки в отдельном окне.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnErrorsActionPerformed(java.awt.event.ActionEvent evt) {
        if (lastRow == null) return;
        if (errorDialog == null) {
            errorDialog = new javax.swing.JDialog(owner, "Ход ошибок по интервалу усреднения", false);
            javax.swing.JPanel body = new javax.swing.JPanel(new BorderLayout(0, 12));
            body.setBackground(new java.awt.Color(0xf5f7f9));
            body.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
            errorDetails.setFont(getFont().deriveFont(Font.PLAIN, 16f));
            errorDetails.setForeground(new java.awt.Color(0x243d50));
            body.add(errorDetails, BorderLayout.NORTH);

            javax.swing.JPanel plot = new javax.swing.JPanel(new BorderLayout());
            plot.setBackground(java.awt.Color.WHITE);
            plot.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 12));
            plot.add(errors);
            body.add(ScreenLayout.figure(plot, new javax.swing.JLabel("Ход ошибок по интервалу усреднения")),
                    BorderLayout.CENTER);

            javax.swing.JTextArea explanation = new javax.swing.JTextArea(CAPTION, 5, 0);
            explanation.setFont(getFont().deriveFont(Font.PLAIN, 16f));
            explanation.setForeground(new java.awt.Color(0x304353));
            explanation.setEditable(false);
            explanation.setLineWrap(true);
            explanation.setWrapStyleWord(true);
            explanation.setBackground(body.getBackground());
            javax.swing.JPanel footer = new javax.swing.JPanel(new BorderLayout(0, 10));
            footer.setOpaque(false);
            javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(explanation);
            scroll.setBorder(null);
            footer.add(scroll, BorderLayout.CENTER);
            javax.swing.JButton close = new javax.swing.JButton("Закрыть");
            close.setMargin(new java.awt.Insets(5, 22, 5, 22));
            close.addActionListener(e -> errorDialog.setVisible(false));
            javax.swing.JPanel buttons = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 0));
            buttons.setOpaque(false);
            buttons.add(close);
            footer.add(buttons, BorderLayout.SOUTH);
            body.add(footer, BorderLayout.SOUTH);
            errorDialog.getRootPane().registerKeyboardAction(e -> errorDialog.setVisible(false),
                    javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                    javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
            errorDialog.setContentPane(body);
            errorDialog.setMinimumSize(new java.awt.Dimension(640, 520));
            errorDialog.setSize(Math.min(owner.getWidth(), 940), Math.min(owner.getHeight(), 660));
            errorDialog.setLocationRelativeTo(owner);
        }
        errorDialog.setVisible(true);
        errorDialog.toFront();
    }

    /**
     * При переходе к результатам обновляет таблицу и связанные рисунки.
     */
    public void onShown() {
        flat.setSelected(true);
        reload(owner.getInputData(), "Выберите строку таблицы, чтобы увидеть эту выборку на графике");
    }

    /**
     * Пересчитывает таблицу и восстанавливает допустимое выделение после изменения режима.
     *
     * @param next новые условия для пересчёта
     * @param status пояснение для строки состояния
     */
    private void reload(InputData next, String status) {
        expand.setSelected(false);
        space.resetView();
        fit.resetZoom();
        errors.resetZoom();
        int selected = table.getSelectedRow();
        table.clearSelection();
        data = next;
        trajectory = Trajectory.of(data);
        model.setMeasured(data.getMeasured());
        Processor processor = new Processor(data, trajectory);
        boolean valid = Validation.isComputable(Validation.check(data));
        model.setRows(valid ? processor.table() : java.util.Collections.<ErrorRow>emptyList());
        int count = model.getRowCount();
        int rowsHeight = Math.max(1, count) * table.getRowHeight();
        scrTable.setPreferredSize(new java.awt.Dimension(0,
                table.getTableHeader().getPreferredSize().height + rowsHeight));
        tableHeading.setText(
                "Ошибки оценивания. Выборок: " + count
                + (processor.getMode() == Processor.Mode.LEGACY ? " (прежняя программа)" : ""));
        lblMode.setText(describe(data));
        lblWrite.setText(count == 0 ? "" : writeHint(data.getMeasured()));
        pnlPictures.setVisible(count > 0);
        btnErrors.setEnabled(count > 0);
        if (count == 0) {
            lastRealization = null;
            lastRow = null;
            if (errorDialog != null) errorDialog.setVisible(false);
            String message = valid ? "В прежнем режиме нет допустимых выборок. Измените параметры."
                    : data.getStep() > Validation.stepLimit(data) ? Validation.stepLimitMessage(data)
                    : "Проверьте параметры режима обработки.";
            lblWrite.setText(message);
            owner.setStatus(message);
            return;
        }
        if (selected >= count) {
            status = "Строки " + (selected + 1) + " больше нет. Выбрана первая строка.";
            selected = 0;
        }
        int row = Math.max(0, selected);
        // Слушатель выбора перестраивает рисунки для выбранной строки.
        table.setRowSelectionInterval(row, row);
        owner.setStatus(status);
    }

    /**
     * Формирует сводку условий текущего опыта над таблицей.
     *
     * @param d условия измерений и параметры обработки
     * @return строка параметров обработки с длительностью усреднения
     */
    private static String describe(InputData d) {
        return String.format(Locale.ROOT, "<html>Режим обработки: m = %d, "
                + "N = %d, Δt = %s с, M0 = %d "
                + "(интервал усреднения %s с)</html>",
                d.getDegree(), d.getSampleSize(), num(d.getStep()), d.getAnchor(),
                num(d.averagingInterval()));
    }

    /** Перестраивает оба рисунка под выбранную строку таблицы. */
    private void updatePictures() {
        int row = table == null ? -1 : table.getSelectedRow();
        if (data == null || row < 0 || row >= model.getRowCount()) {
            return;
        }
        ErrorRow r = model.row(row);
        lastRow = r;
        lastRealization = new Realization(data, trajectory, r.getWindowStart(), SEED);
        render();
    }

    /**
     * Показывается ли на иллюстрациях радиальная скорость.
     *
     * @return true при показе радиальной скорости
     */
    private boolean showsSpeed() {
        InputData.Measured m = data.getMeasured();
        if (m == InputData.Measured.VELOCITY) {
            return true;
        }
        return m == InputData.Measured.BOTH && btnPictureSpeed.isSelected();
    }

    /** Обновляет рисунки по выбранной строке. */
    private void render() {
        if (lastRealization == null || lastRow == null) {
            return;
        }
        boolean both = data.getMeasured() == InputData.Measured.BOTH;
        if (pictureBar.isVisible() != both) {
            pictureBar.setVisible(both);
            revalidate();
        }
        boolean speed = showsSpeed();
        updateFlightTitle();
        pnlPictures.repaint();
        geometry.show(data, trajectory, lastRow.getTime());
        space.showResult(data, (Trajectory.Orbital) trajectory, lastRow.getTime());
        fit.show(lastRealization, speed);
        ErrorProfile profile = new ErrorProfile(data, trajectory, lastRow.getWindowStart());
        if (speed && Double.isNaN(profile.speedRandom(profile.getAnchorTime()))) {
            errors.showUnavailable("При m = 0 полином дальности\n"
                    + "не даёт оценки скорости");
        } else {
            errors.show(profile, speed);
        }
        lblWrite.setText(writeHint(data.getMeasured()).replace("</html>", lastRow.isInsideInterval()
                ? "</html>" : " Выборка выходит за интервал измерений.</html>"));
        errorDetails.setText(String.format(Locale.ROOT,
                "<html><b>Строка %d · %s</b> &nbsp; | &nbsp; t = %s с &nbsp; m = %d &nbsp; N = %d &nbsp; Δt = %s с &nbsp; M0 = %d</html>",
                table.getSelectedRow() + 1, speed ? "радиальная скорость" : "дальность",
                num(lastRow.getTime()), data.getDegree(), data.getSampleSize(), num(data.getStep()), data.getAnchor()));
    }

    /**
     * Меню переноса чисел первой строки в рабочую тетрадь.
     *
     * Программа не знает, какой из четырёх опытов проводится: один и тот же
     * режим обработки может относиться к разным пунктам задания (например,
     * m = 3, N = 49, Δt = 1 с, M0 = 25 подходит и под пункт б, и под пункт г).
     * Поэтому пункт выбирает обучающийся, а программа лишь помечает тот,
     * которому заданный режим отвечает по закреплённым параметрам.
     *
     * @param e событие, вызвавшее обработчик Swing
     */
    private void showTransferMenu(MouseEvent e) {
        int row = table.rowAtPoint(e.getPoint());
        if (row < 0 || data == null) {
            return;
        }
        if (row != 0) {
            owner.setStatus("В тетрадь можно перенести только первую строку таблицы.");
            return;
        }
        table.setRowSelectionInterval(0, 0);
        final ErrorRow r = model.row(0);

        JPopupMenu menu = new JPopupMenu();
        JMenuItem header = new JMenuItem(String.format(Locale.ROOT,
                "Первая строка (t = %s с): %s – занести в пункт:",
                num(r.getTime()), numbers(r)));
        header.setEnabled(false);
        menu.add(header);
        menu.addSeparator();

        int chosen = owner.getNotebook().getChosenDegree();
        for (final Notebook.Item item : Notebook.Item.values()) {
            boolean fits = item.matches(data, chosen);
            String text = "пункт " + item.getLetter() + ": "
                    + item.getParameter() + " = " + num(item.parameterValue(data))
                    + (fits ? "   – заданный режим отвечает этому пункту" : "");
            JMenuItem mi = new JMenuItem(text);
            if (fits) {
                mi.setFont(mi.getFont().deriveFont(Font.BOLD));
            }
            mi.addActionListener(new java.awt.event.ActionListener() {
                /**
                 * Переносит данные первой выборки в выбранный пункт тетради.
                 *
                 * @param ev событие выбора команды меню
                 */
                @Override
                public void actionPerformed(java.awt.event.ActionEvent ev) {
                    transfer(item, r);
                }
            });
            menu.add(mi);
        }
        menu.show(table, e.getX(), e.getY());
    }

    /**
     * Записываем только первую выборку того расчёта, для которого открыто меню.
     *
     * @param item пункт исследования тетради
     * @param r строка рассчитанных ошибок
     */
    private void transfer(Notebook.Item item, ErrorRow r) {
        if (model.getRowCount() == 0 || model.row(0) != r) {
            owner.setStatus("Выберите первую строку текущей таблицы результатов.");
            return;
        }
        double value = item.parameterValue(data);
        Notebook.Page page = owner.getNotebook().page(item);
        Notebook.Line target = page.lineFor(value);
        for (Notebook.Quantity q : Notebook.Quantity.of(data.getMeasured())) {
            if (q == Notebook.Quantity.SPEED) {
                // при m = 0 ошибки скорости не определены: не заносятся
                if (q.isDefined(data.getDegree(), data.getMeasured()) && !Double.isNaN(r.getSpeedTotal())) {
                    target.set(q, r.getSpeedDynamic(), r.getSpeedRandom(), r.getSpeedTotal());
                }
            } else {
                target.set(q, r.getRangeDynamic(), r.getRangeRandom(), r.getRangeTotal());
            }
        }
        target.setSuspicious(false);
        // вместе с числами запоминается режим, при котором они получены:
        // именно он пойдёт в отчёт, а не предписанный пунктом задания
        target.setMode(data);
        page.setSourceRow(1);
        owner.setStatus(String.format(Locale.ROOT,
                "В тетрадь, пункт %s: при %s = %s занесены %s",
                item.getLetter(), item.getParameter(), num(value),
                numbers(r)));
    }

    /**
     * Числа строки, которые выписываются в тетрадь при текущих измеряемых
     * параметрах: «ERD = …, ERS = …, ER = …» и/или то же для скорости.
     *
     * @param r строка рассчитанных ошибок
     * @return текст чисел выбранной строки для переноса
     */
    private String numbers(ErrorRow r) {
        StringBuilder sb = new StringBuilder();
        for (Notebook.Quantity q : Notebook.Quantity.of(data.getMeasured())) {
            boolean speed = q == Notebook.Quantity.SPEED;
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(q.getDynamicName()).append(" = ")
              .append(num(speed ? r.getSpeedDynamic() : r.getRangeDynamic()))
              .append(", ").append(q.getRandomName()).append(" = ")
              .append(num(speed ? r.getSpeedRandom() : r.getRangeRandom()))
              .append(", ").append(q.getTotalName()).append(" = ")
              .append(num(speed ? r.getSpeedTotal() : r.getRangeTotal()));
        }
        return sb.toString();
    }

    /**
     * Открывает форму исходных данных для следующего расчёта.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnBackActionPerformed(java.awt.event.ActionEvent evt) {
        owner.showCard(MainFrame.CARD_INPUT);
    }

    /**
     * Меняет параметры режима обработки (степень, объём выборки, шаг,
     * привязка), не уходя с экрана результатов: диалог удобнее, чем
     * возврат на экран ввода данных ради одной цифры.
     *
     * Новые значения сразу передаются в поля экрана ввода данных
     * ({@link MainFrame#syncModeParams(InputData)}), поэтому при переходе
     * туда кнопкой «К вводу данных» там уже видны изменённые параметры.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnModeParamsActionPerformed(java.awt.event.ActionEvent evt) {
        if (data == null) {
            return;
        }
        InputData updated = ModeParamsDialog.show(this, data);
        if (updated == null) {
            return;
        }
        applyMode(updated);
    }

    /**
     * Применяет параметры обработки и обновляет результаты расчёта.
     *
     * @param updated изменённые параметры режима
     */
    private void applyMode(InputData updated) {
        if (!Validation.isComputable(Validation.check(updated))) {
            owner.setStatus("Проверьте параметры режима обработки.");
            return;
        }
        owner.setInputData(updated);
        owner.syncModeParams(updated);
        reload(updated, "Параметры режима обработки изменены: таблица и графики пересчитаны.");
    }

    /**
     * Открывает сведения из теории.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnHelpActionPerformed(java.awt.event.ActionEvent evt) {
        HelpFrame.show(this);
    }

    /**
     * Открывает задание на лабораторную работу.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnTaskActionPerformed(java.awt.event.ActionEvent evt) {
        TaskFrame.show(this);
    }

    /**
     * Переходит от результатов расчёта к заполнению рабочей тетради.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnNotebookActionPerformed(java.awt.event.ActionEvent evt) {
        owner.showCard(MainFrame.CARD_NOTEBOOK);
    }

    /**
     * Число в удобном для чтения виде: без лишних нулей.
     *
     * @param v числовое значение для преобразования
     * @return текстовое представление числа для вывода
     */
    private static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "–";
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e7) {
            return String.format(Locale.ROOT, "%.0f", v);
        }
        double a = Math.abs(v);
        if (a >= 1e5 || (a < 1e-3 && a > 0)) {
            return String.format(Locale.ROOT, "%.3e", v);
        }
        return String.format(Locale.ROOT, "%.4g", v);
    }

    /**
     * Модель таблицы ошибок.
     *
     * При измерении одной радиальной скорости дальность не наблюдаема:
     * постоянная составляющая полинома (α0) измерениями скорости не
     * определяется, и ошибки дальности получаются бесконечными. Поэтому
     * в этом случае столбцы дальности не показываются.
     *
     * @author ssv
     */
    private static class Model extends AbstractTableModel {

        private static final String[] COLUMNS = {
            "№", "t, с", "ERD, м", "ERS, м", "ER, м", "EVD, м/с", "EVS, м/с", "EV, м/с"
        };

        /** Номера показанных столбцов в полном наборе COLUMNS. */
        private int[] shown = {0, 1, 2, 3, 4, 5, 6, 7};

        private List<ErrorRow> rows;

        /**
         * Заменяет набор строк и уведомляет таблицу об изменении данных.
         *
         * @param rows строки таблицы в порядке вывода
         */
        void setRows(List<ErrorRow> rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        /**
         * Задаёт состав столбцов по измеряемым параметрам.
         *
         * @param measured измеряемые величины текущего опыта
         */
        void setMeasured(InputData.Measured measured) {
            int[] next = measured == InputData.Measured.VELOCITY
                    ? new int[] {0, 1, 5, 6, 7}
                    : new int[] {0, 1, 2, 3, 4, 5, 6, 7};
            if (!java.util.Arrays.equals(next, shown)) {
                shown = next;
                fireTableStructureChanged();
            }
        }

        /**
         * Находит запись по индексу модели без преобразования номера видимой строки.
         *
         * @param i индекс с нуля
         * @return запись модели по индексу строки таблицы
         */
        ErrorRow row(int i) {
            return rows.get(i);
        }

        /**
         * Определяет число строк, доступных компоненту JTable.
         *
         * @return число строк модели таблицы
         */
        @Override
        public int getRowCount() {
            return rows == null ? 0 : rows.size();
        }

        /**
         * Определяет число столбцов для текущего представления данных.
         *
         * @return число столбцов модели таблицы
         */
        @Override
        public int getColumnCount() {
            return shown.length;
        }

        /**
         * Выбирает заголовок для указанной позиции в текущей модели.
         *
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return подпись столбца таблицы
         */
        @Override
        public String getColumnName(int c) {
            return COLUMNS[shown[c]];
        }

        /**
         * Сопоставляет индексы Swing с полями строки и готовит значение для вывода.
         *
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return номер, время либо ошибка с учётом видимых столбцов
         */
        @Override
        public Object getValueAt(int r, int c) {
            ErrorRow e = rows.get(r);
            switch (shown[c]) {
                case 0: return String.valueOf(r + 1);
                case 1: return num(e.getTime());
                case 2: return num(e.getRangeDynamic());
                case 3: return num(e.getRangeRandom());
                case 4: return num(e.getRangeTotal());
                case 5: return num(e.getSpeedDynamic());
                case 6: return num(e.getSpeedRandom());
                default: return num(e.getSpeedTotal());
            }
        }
    }

    /**
     * Создаёт компоненты формы «Результаты», задаёт компоновку и подключает события.
     * Анонимные слушатели передают событие соответствующим обработчикам формы.
     * {@link #btnModeParamsActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnErrorsActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnBackActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnHelpActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnTaskActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnNotebookActionPerformed(java.awt.event.ActionEvent)}.
     * Код внутри защищённого блока заново формируется редактором NetBeans.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        lblMode = new javax.swing.JLabel();
        pnlModeButtons = new javax.swing.JPanel();
        btnModeParams = new javax.swing.JButton();
        btnErrors = new javax.swing.JButton();
        scrTable = new javax.swing.JScrollPane();
        lblWrite = new javax.swing.JLabel();
        pnlPictures = new javax.swing.JPanel();
        btnBack = new javax.swing.JButton();
        btnHelp = new javax.swing.JButton();
        btnTask = new javax.swing.JButton();
        btnNotebook = new javax.swing.JButton();

        lblMode.setText("Режим обработки");

        btnModeParams.setText("Параметры режима обработки");
        btnModeParams.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnModeParamsActionPerformed(evt);
            }
        });

        btnErrors.setText("График ошибок");
        btnErrors.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnErrorsActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout pnlModeButtonsLayout = new javax.swing.GroupLayout(pnlModeButtons);
        pnlModeButtons.setLayout(pnlModeButtonsLayout);
        pnlModeButtonsLayout.setHorizontalGroup(
            pnlModeButtonsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlModeButtonsLayout.createSequentialGroup()
                .addGap(0, 0, Short.MAX_VALUE)
                .addComponent(btnModeParams, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(btnErrors, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
        );
        pnlModeButtonsLayout.setVerticalGroup(
            pnlModeButtonsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(btnModeParams, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
            .addComponent(btnErrors, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
        );

        javax.swing.GroupLayout pnlPicturesLayout = new javax.swing.GroupLayout(pnlPictures);
        pnlPictures.setLayout(pnlPicturesLayout);
        pnlPicturesLayout.setHorizontalGroup(
            pnlPicturesLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 860, Short.MAX_VALUE)
        );
        pnlPicturesLayout.setVerticalGroup(
            pnlPicturesLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 320, Short.MAX_VALUE)
        );

        lblWrite.setText(" ");

        btnBack.setText("К вводу данных");
        btnBack.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnBackActionPerformed(evt);
            }
        });

        btnHelp.setText("Сведения из теории");
        btnHelp.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnHelpActionPerformed(evt);
            }
        });

        btnTask.setText("Задание на работу");
        btnTask.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnTaskActionPerformed(evt);
            }
        });

        btnNotebook.setText("В рабочую тетрадь");
        btnNotebook.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnNotebookActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(lblMode, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(pnlModeButtons, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(scrTable, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(lblWrite, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(pnlPictures, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addGap(0, 0, Short.MAX_VALUE)
                        .addComponent(btnBack, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnTask, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnHelp, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnNotebook, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addComponent(lblMode)
                .addComponent(pnlModeButtons, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addComponent(scrTable, 88, 187, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addComponent(lblWrite)
                .addComponent(pnlPictures, 201, 270, Short.MAX_VALUE)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnBack)
                    .addComponent(btnTask)
                    .addComponent(btnHelp)
                    .addComponent(btnNotebook)))
        );
    }// </editor-fold>//GEN-END:initComponents

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnBack;
    private javax.swing.JButton btnErrors;
    private javax.swing.JButton btnHelp;
    private javax.swing.JButton btnModeParams;
    private javax.swing.JButton btnNotebook;
    private javax.swing.JButton btnTask;
    private javax.swing.JLabel lblMode;
    private javax.swing.JLabel lblWrite;
    private javax.swing.JPanel pnlModeButtons;
    private javax.swing.JPanel pnlPictures;
    private javax.swing.JScrollPane scrTable;
    // End of variables declaration//GEN-END:variables
}
