package ru.vka.upo.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.ButtonGroup;
import java.awt.CardLayout;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import ru.vka.upo.core.Trajectory;

/**
 * Наглядное окно «Сглаживание измерений дальности полиномом».
 *
 * Объект пролетает через зону видимости пункта (угол места не менее 7°),
 * за пролёт делается 60 измерений дальности с шумом. По каждым 10
 * измерениям методом наименьших квадратов строится полином выбранной
 * степени: 0 – усреднение, R*(t) = α0 (среднее измерений участка), или
 * 1 – прямая R*(t) = α0 + α1·t. Показ идёт по тактам: один такт – одно
 * измерение. Слева – пролёт объекта над пунктом, справа – ход дальности,
 * измерения и отрезки полиномов, внизу – таблица чисел.
 *
 * Исходные данные постоянны – вариант 1 таблицы вариантов; текущие
 * исходные данные программы окно не читает и не меняет. Расчёт – в
 * {@link SmoothingModel}.
 *
 * Поведение окна то же, что у {@link SummaryFrame}: один экземпляр,
 * вызвавшее окно на время показа недоступно.
 * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
 *
 * @author ssv
 */
public class SmoothingFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final Color SKY = new Color(0xF7, 0xF9, 0xFC);
    private static final Color EARTH = new Color(0xC8, 0xDD, 0xF0);
    private static final Color EARTH_EDGE = new Color(0x7F, 0x9C, 0xB8);
    private static final Color ORBIT = new Color(0x77, 0x88, 0x99);
    private static final Color ORBIT_FAINT = new Color(0xC4, 0xCC, 0xD4);
    private static final Color RANGE_LINE = new Color(0xC0, 0x39, 0x2B);
    /** Линия визирования и истинная дальность R – синим; в момент измерения линия вспыхивает красным. */
    private static final Color SIGHT = new Color(0x1F, 0x5F, 0xBF);
    private static final Color ZONE = new Color(0x2E, 0x86, 0x4B);
    private static final Color OBJECT = new Color(0x1F, 0x4E, 0x79);
    private static final Color TRUE_CURVE = new Color(0x1F, 0x4E, 0x79);
    private static final Color POINTS = new Color(0x55, 0x55, 0x55);
    private static final Color POLY = new Color(0xE6, 0x7E, 0x22);
    /** Величины, неизвестные измерителю: в таблице – красным. */
    private static final Color HIDDEN = new Color(0xC0, 0x39, 0x2B);
    private static final Color SEGMENT_BAND = new Color(0xEE, 0xF3, 0xF8);

    /** Скорость показа, тактов в секунду. */
    private static final double[] SPEEDS = {0.5, 1, 2, 4};
    private static final String[] SPEED_TITLES = {
        "0,5 такта/с", "1 такт/с", "2 такта/с", "4 такта/с"};

    /** Единственный открытый экземпляр окна – второй не заводится. */
    private static SmoothingFrame instance;

    private boolean fullScreenOwner;

    private SmoothingModel model;
    /** Сколько измерений уже сделано (0…60). */
    private int shown;
    private long seed = System.nanoTime();

    private final FlightView flight = new FlightView();
    private final Flight3D space = new Flight3D();
    private final JToggleButton flat = new JToggleButton("2D", true);
    private final JToggleButton spatial = new JToggleButton("3D");
    private final JToggleButton expand = new JToggleButton("Развернуть");
    private final RangeChart chart = new RangeChart();
    private final FormulaPanel formulas = new FormulaPanel();
    private final TableModel tableModel = new TableModel();
    private final JTable table = new MergedTable(tableModel);
    /** Строка СКО по участкам – отдельный компонент, легко убрать. */
    private final JLabel stats = new JLabel();
    private final JLabel counter = new JLabel();

    private final JButton btnStep = new JButton("Шаг");
    private final JButton btnStart = new JButton("Пуск");
    private final JButton btnPause = new JButton("Пауза");
    private final JButton btnReset = new JButton("Заново");
    private final JComboBox<String> cmbSpeed = new JComboBox<String>(SPEED_TITLES);
    /** Степень сглаживающего полинома: строка списка с номером, равным степени. */
    private final JComboBox<String> cmbDegree = new JComboBox<String>(
            new String[] {"0 – усреднение", "1 – линейное"});

    /** Кадр анимации, мс: 25 кадров в секунду – движение выглядит плавным. */
    private static final int FRAME_MS = 40;
    private final Timer timer = new Timer(FRAME_MS, e -> frame());
    /**
     * Доля пути объекта от последнего измерения до следующего (0…1): между
     * измерениями объект движется плавно, измерение делается, когда он
     * приходит в очередную точку.
     */
    private double phase;
    /** Показ идёт только до следующего измерения (кнопка «Шаг»). */
    private boolean stepping;
    /** Время предыдущего кадра, нс. */
    private long lastFrame;
    /** Длительность вспышки линии визирования в момент измерения, мс. */
    private static final int FLASH_MS = 300;
    /** Линия визирования горит красным: только что сделано измерение. */
    private boolean flash;
    private final Timer flashTimer = new Timer(FLASH_MS, e -> {
        flash = false;
        refreshFlight();
    });

    /**
     * Создаёт окно пошаговой демонстрации с графиками, таблицей и управлением воспроизведением.
     *
     * @param owner окно, управляющее показом формы
     */
    private SmoothingFrame(Window owner) {
        super("Сглаживание измерений дальности полиномом");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        fullScreenOwner = isFullScreen(owner);

        JPanel chartBlock = new JPanel(new BorderLayout());
        chartBlock.add(chart, BorderLayout.CENTER);
        chartBlock.add(formulas, BorderLayout.SOUTH);
        chartBlock.setBorder(BorderFactory.createTitledBorder("Дальность: истинная, измерения, полином"));
        JPanel flightBlock = new JPanel(new BorderLayout());
        CardLayout views = new CardLayout();
        JPanel scene = new JPanel(views);
        scene.add(flight, "2D");
        scene.add(space, "3D");
        ButtonGroup dimensions = new ButtonGroup();
        dimensions.add(flat);
        dimensions.add(spatial);
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabs.add(flat);
        tabs.add(spatial);
        JButton overhead = new JButton("Сверху");
        overhead.setToolTipText("Посмотреть на трассу со стороны зенита измерителя");
        overhead.addActionListener(e -> space.overhead());
        JButton resetView = new JButton("Сброс вида");
        resetView.setToolTipText("Вернуть исходный ракурс и масштаб");
        resetView.addActionListener(e -> space.resetView());
        JPanel camera = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        for (javax.swing.AbstractButton button : new javax.swing.AbstractButton[]{
                flat, spatial, overhead, resetView, expand}) {
            button.setMargin(new Insets(2, 5, 2, 5));
            if (button != flat && button != spatial) ScreenLayout.fitCaption(button);
        }
        camera.add(overhead);
        camera.add(resetView);
        camera.add(expand);
        camera.setVisible(false);
        JPanel bar = new JPanel(new BorderLayout());
        bar.add(tabs, BorderLayout.WEST);
        flat.setToolTipText("Плоская схема пролёта");
        spatial.setToolTipText("<html>Пространственная схема пролёта. Модели увеличены."
                + "<br>Модели Jason-1 и антенны DSN — NASA. Карта — Natural Earth.</html>");
        expand.setToolTipText("Развернуть или свернуть сцену. Клавиша Esc возвращает общий вид");
        bar.add(camera, BorderLayout.EAST);
        flightBlock.add(bar, BorderLayout.NORTH);
        flightBlock.add(scene, BorderLayout.CENTER);
        flightBlock.setBorder(BorderFactory.createTitledBorder("Пролёт объекта над пунктом"));
        spatial.addItemListener(e -> {
            boolean active = spatial.isSelected();
            if (!active) expand.setSelected(false);
            camera.setVisible(active);
            views.show(scene, active ? "3D" : "2D");
            refreshFlight();
        });
        JPanel top = new JPanel(new GridLayout(1, 2, 8, 0));
        top.add(flightBlock);
        top.add(chartBlock);

        table.setFont(table.getFont().deriveFont(14f));
        table.getTableHeader().setFont(table.getTableHeader().getFont().deriveFont(14f));
        table.setRowHeight(23);
        table.setAutoCreateRowSorter(false);
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(Object.class, new Renderer());
        table.setFocusable(false);
        table.setRowSelectionAllowed(false);
        JScrollPane scroll = new JScrollPane(table);
        stats.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4));
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(scroll, BorderLayout.CENTER);
        bottom.add(stats, BorderLayout.SOUTH);
        bottom.setBorder(BorderFactory.createTitledBorder(
                "Измерения и сглаживание (красным – то, чего измеритель не знает)"));

        JPanel center = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        c.insets = new Insets(0, 0, 6, 0);
        c.gridy = 0;
        c.weighty = 0.6;
        center.add(top, c);
        c.gridy = 1;
        c.weighty = 0.4;
        c.insets = new Insets(0, 0, 0, 0);
        center.add(bottom, c);
        center.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));

        btnStep.addActionListener(e -> play(true));
        btnStart.addActionListener(e -> play(false));
        btnPause.addActionListener(e -> {
            timer.stop();
            stepping = false;
            updateButtons();
        });
        btnReset.addActionListener(e -> reset());
        cmbSpeed.setSelectedIndex(1);
        cmbSpeed.addActionListener(e -> applySpeed());
        cmbDegree.setSelectedIndex(1);
        cmbDegree.addActionListener(e -> changeDegree());
        JButton close = new JButton("Закрыть");
        close.addActionListener(e -> dispose());
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        controls.add(btnStep);
        controls.add(btnStart);
        controls.add(btnPause);
        controls.add(btnReset);
        controls.add(new JLabel("   Скорость:"));
        controls.add(cmbSpeed);
        controls.add(new JLabel("   Степень полинома:"));
        controls.add(cmbDegree);
        controls.add(new JLabel("   "));
        controls.add(counter);
        JPanel closeBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        closeBar.add(close);
        JPanel south = new JPanel(new BorderLayout());
        south.add(controls, BorderLayout.CENTER);
        south.add(closeBar, BorderLayout.EAST);

        setLayout(new BorderLayout());
        add(center, BorderLayout.CENTER);
        expand.addItemListener(e -> {
            boolean large = expand.isSelected();
            expand.setText(large ? "Свернуть" : "Развернуть");
            if (large) {
                getContentPane().remove(center);
                add(flightBlock, BorderLayout.CENTER);
            } else {
                top.add(flightBlock, 0);
                add(center, BorderLayout.CENTER);
            }
            getContentPane().revalidate();
            getContentPane().repaint();
        });
        getRootPane().registerKeyboardAction(e -> expand.setSelected(false),
                javax.swing.KeyStroke.getKeyStroke("ESCAPE"),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        add(south, BorderLayout.SOUTH);

        Dimension screen = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(1200, screen.width - 40), Math.min(850, screen.height - 60));
        setLocationRelativeTo(owner);
        Emblem.applyTo(this);

        // окно модальное: сворачивать его незачем (см. SummaryFrame)
        addWindowStateListener(e -> {
            if ((e.getNewState() & Frame.ICONIFIED) != 0) {
                setExtendedState(e.getOldState());
                JOptionPane.showMessageDialog(this,
                        "Это окно нельзя свернуть, можно только закрыть.",
                        "Предварительная обработка", JOptionPane.INFORMATION_MESSAGE);
            }
        });
        if (fullScreenOwner) {
            setUndecorated(true);
            setExtendedState(JFrame.MAXIMIZED_BOTH);
        }
        applySpeed();
        reset();
        fitColumns();
    }

    /**
     * Открыто ли вызвавшее окно в полноэкранном режиме программы.
     *
     * @param owner окно, управляющее показом формы
     * @return true в полноэкранном режиме
     */
    private static boolean isFullScreen(Window owner) {
        if (owner instanceof MainFrame) {
            return ((MainFrame) owner).isFullScreenMode();
        }
        return owner instanceof HelpFrame && ((HelpFrame) owner).isFullScreenOwner();
    }

    /**
     * Показывает окно. Если оно уже открыто, второй раз не создаётся –
     * открытое просто выводится на передний план.
     *
     * @param parent компонент, относительно которого открывается окно
     */
    public static void show(Component parent) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        if (parent instanceof Window) {
            owner = (Window) parent;
        }
        if (instance != null && instance.isDisplayable()) {
            instance.bringToFront();
            return;
        }
        final Window ownerFinal = owner;
        instance = new SmoothingFrame(owner);
        instance.addWindowListener(new WindowAdapter() {
            /**
             * Освобождает ссылку на закрытое окно для последующего открытия.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override
            public void windowClosed(WindowEvent e) {
                if (instance != null) {
                    instance.timer.stop();
                    instance.flashTimer.stop();
                }
                instance = null;
                if (ownerFinal != null) {
                    ownerFinal.setEnabled(true);
                    ownerFinal.toFront();
                }
            }
        });
        if (ownerFinal != null) {
            ownerFinal.setEnabled(false);
        }
        instance.setVisible(true);
        instance.bringToFront();
    }

    /** Вывод поверх владельца – как в {@link SummaryFrame}. */
    private void bringToFront() {
        setAlwaysOnTop(true);
        toFront();
        requestFocus();
        if (!fullScreenOwner) {
            setAlwaysOnTop(false);
        }
    }

    /**
     * Окно без показа – для проверочных программ (снимки в BufferedImage).
     *
     * @param seed начальное состояние генератора для воспроизводимой реализации
     * @return Окно без показа – для проверочных программ (снимки в BufferedImage)
     */
    static SmoothingFrame createHidden(long seed) {
        SmoothingFrame f = new SmoothingFrame(null);
        f.seed = seed;
        f.reset();
        return f;
    }

    /**
     * Делает заданное число тактов без таймера – для проверочных программ.
     *
     * @param fraction доля пути к следующему измерению после последнего такта
     * @param ticks число шагов демонстрации
     */
    void advance(int ticks, double fraction) {
        for (int i = 0; i < ticks; i++) {
            measure();
        }
        phase = shown > 0 && shown < SmoothingModel.COUNT ? fraction : 0;
        // объект уже отошёл от точки измерения – вспышка погасла
        flash = flash && phase == 0;
        refreshFlight();
        chart.repaint();
    }

    /** К началу: новая реализация шума, показ не запускается. */
    private void reset() {
        timer.stop();
        stepping = false;
        flashTimer.stop();
        flash = false;
        model = new SmoothingModel(SmoothingModel.variantOne(), seed++, degree());
        shown = 0;
        phase = 0;
        refresh();
    }

    /**
     * Выбранная степень сглаживающего полинома: 0 или 1.
     *
     * @return степень полинома по числу коэффициентов
     */
    private int degree() {
        return Math.max(0, cmbDegree.getSelectedIndex());
    }

    /**
     * Задаёт степень полинома, как выбор в списке, – для проверочных программ.
     *
     * @param degree 0 для постоянной аппроксимации, 1 для линейной
     */
    void setDegree(int degree) {
        cmbDegree.setSelectedIndex(degree);
    }

    /**
     * Смена степени полинома: та же реализация шума пересглаживается
     * полиномом новой степени. Число показанных измерений, положение
     * объекта и ход показа (идёт или стоит) сохраняются; сглаженные
     * участки, таблица, СКО по участкам, формулы и подписи перерисовываются.
     */
    private void changeDegree() {
        if (model == null || model.getDegree() == degree()) {
            return;
        }
        model = new SmoothingModel(SmoothingModel.variantOne(), model.getSeed(), degree());
        table.getColumnModel().getColumn(COL_POLY).setHeaderValue(
                tableModel.getColumnName(COL_POLY));
        table.getTableHeader().repaint();
        fitColumns();
        refresh();
    }

    /**
     * Запуск показа. Первое измерение делается сразу – объект уже на входе
     * в зону; дальше объект плавно движется к следующей точке измерения.
     *
     * @param step только до следующего измерения («Шаг»)
     */
    private void play(boolean step) {
        if (shown == 0) {
            measure();
            if (step) {
                return;
            }
        }
        if (shown >= SmoothingModel.COUNT) {
            return;
        }
        stepping = step;
        lastFrame = System.nanoTime();
        timer.start();
        updateButtons();
    }

    /** Кадр анимации: объект продвигается; в очередной точке – измерение. */
    private void frame() {
        long now = System.nanoTime();
        double dt = Math.min(0.5, (now - lastFrame) / 1e9);
        lastFrame = now;
        phase += dt * SPEEDS[Math.max(0, cmbSpeed.getSelectedIndex())];
        if (phase >= 1) {
            phase = 0;
            measure();
            if (stepping) {
                timer.stop();
                stepping = false;
                updateButtons();
            }
        } else {
            refreshFlight();
            chart.repaint();
        }
    }

    /** Такт: очередное измерение. */
    private void measure() {
        if (shown >= SmoothingModel.COUNT) {
            timer.stop();
            updateButtons();
            return;
        }
        shown++;
        phase = 0;
        // в момент измерения линия визирования вспыхивает красным
        flash = true;
        flashTimer.setRepeats(false);
        flashTimer.restart();
        if (shown >= SmoothingModel.COUNT) {
            timer.stop();
            stepping = false;
        }
        refresh();
        int row = shown - 1;
        table.scrollRectToVisible(table.getCellRect(row, 0, true));
    }

    /**
     * Текущий момент (время модели движения): объект между измерениями.
     *
     * @return Текущий момент (время модели движения): объект между измерениями
     */
    private double now() {
        if (shown == 0) {
            return model.getEntry();
        }
        if (shown >= SmoothingModel.COUNT) {
            return model.time(SmoothingModel.COUNT - 1);
        }
        double a = model.time(shown - 1);
        return a + phase * (model.time(shown) - a);
    }

    /** Скорость меняется сразу: она учитывается в каждом кадре. */
    private void applySpeed() {
        lastFrame = System.nanoTime();
    }

    /**
     * Число участков, по которым уже построен полином.
     *
     * @return Число участков, по которым уже построен полином
     */
    private int smoothed() {
        return shown / SmoothingModel.SEGMENT;
    }

    /**
     * Обновляет выбранный вид пролёта по текущему времени демонстрации.
     */
    private void refreshFlight() {
        if (spatial.isSelected()) {
            space.updateScene(model, now(), shown, flash);
        } else {
            flight.repaint();
        }
    }

    /**
     * Согласует рисунки и таблицу с текущим шагом измерений.
     */
    private void refresh() {
        tableModel.fireTableDataChanged();
        stats.setText(statsText());
        counter.setText("Измерений: " + shown + " из " + SmoothingModel.COUNT);
        formulas.update();
        refreshFlight();
        chart.repaint();
        updateButtons();
    }

    /**
     * Меняет доступность команд с учётом хода и паузы демонстрации.
     */
    private void updateButtons() {
        boolean running = timer.isRunning();
        boolean done = shown >= SmoothingModel.COUNT;
        btnStep.setEnabled(!running && !done);
        btnStart.setEnabled(!running && !done);
        btnPause.setEnabled(running);
    }

    /**
     * Строка СКО по участкам: небольшая таблица на шесть участков.
     *
     * @return Строка СКО по участкам: небольшая таблица на шесть участков
     */
    private String statsText() {
        StringBuilder sb = new StringBuilder("<html><table cellspacing=0 cellpadding=1><tr><td>"
                + "СКО по участку, м</td>");
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            sb.append("<td align=right>&nbsp;&nbsp;участок ").append(s + 1).append("</td>");
        }
        sb.append("</tr><tr><td>R* − R<sub>изм</sub></td>");
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            sb.append("<td align=right>").append(s < smoothed() ? num(model.residualRms(s)) : "–")
              .append("</td>");
        }
        sb.append("</tr><tr><td><font color='#C0392B'>R<sub>ист</sub> − R* (аналог ER)</font></td>");
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            sb.append("<td align=right><font color='#C0392B'>")
              .append(s < smoothed() ? num(model.errorRms(s)) : "–").append("</font></td>");
        }
        sb.append("</tr></table></html>");
        return sb.toString();
    }

    // ------------------------------------------------------------ числа

    private static final DecimalFormat ONE = format("#,##0.0");

    /**
     * Настраивает разделители чисел для таблицы и подписей демонстрации.
     *
     * @param pattern шаблон десятичного формата
     * @return формат чисел с русскими разделителями по заданному образцу
     */
    private static DecimalFormat format(String pattern) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(new Locale("ru"));
        s.setDecimalSeparator(',');
        s.setGroupingSeparator(' ');
        s.setMinusSign('−');
        return new DecimalFormat(pattern, s);
    }

    /**
     * Число с одним знаком после запятой, разряды через пробел.
     *
     * @param v числовое значение для преобразования
     * @return текстовое представление числа для вывода
     */
    static String num(double v) {
        synchronized (ONE) {
            return ONE.format(v);
        }
    }

    /**
     * Время от входа в зону: «3 мин 12 с».
     *
     * @param seconds длительность в секундах
     * @return Время от входа в зону: «3 мин 12 с»
     */
    static String minutes(double seconds) {
        long s = Math.round(seconds);
        return (s / 60) + " мин " + (s % 60) + " с";
    }

    // ------------------------------------------------------- пролёт

    /**
     * Пролёт объекта через зону видимости: тот же чертёж, что на экране
     * результатов ({@link GeometryView}), с границами зоны видимости и
     * пройденными положениями объекта.
     * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
     *
     * @author ssv
     */
    private class FlightView extends JPanel {

        private static final long serialVersionUID = 1L;

        /**
         * Подготавливает поле плоской анимации пролёта.
         */
        FlightView() {
            setBackground(SKY);
            setPreferredSize(new Dimension(360, 300));
        }

        /**
         * Рисует схему пролёта с отметками выполненных измерений в границах компонента.
         *
         * @param g0 исходный графический контекст компонента
         */
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(getFont().deriveFont(Font.PLAIN, 15f));
            Trajectory.Orbital orb = model.getOrbit();

            int w = getWidth();
            int h = getHeight();
            int left = 12;
            int right = w - 12;
            int top = 34;
            int bottom = h - 44;

            // построение то же, что в GeometryView: дуга Земли с небольшим
            // прогибом, орбита в условном масштабе высоты
            double halfWidth = (right - left) / 2.0;
            double sag = Math.max(16, Math.min(30, halfWidth * 0.12));
            double surfaceRadius = (halfWidth * halfWidth + sag * sag) / (2 * sag);
            double px = (left + right) / 2.0;
            double py = bottom - 14;
            double cy = py + surfaceRadius;
            double edgeAngle = Math.asin(Math.min(1.0, halfWidth / surfaceRadius));
            double orbitHeight = Math.max(60, (py - top) * 0.62);
            double orbitRadius = surfaceRadius + orbitHeight;
            double gammaMax = Math.max(orb.centralAngle(model.getEntry()), orb.minCentralAngle());
            double scale = edgeAngle / (Math.max(gammaMax, 1e-9) * 1.25);

            Area earth = new Area(new Ellipse2D.Double(px - surfaceRadius, cy - surfaceRadius,
                    2 * surfaceRadius, 2 * surfaceRadius));
            earth.intersect(new Area(new Rectangle2D.Double(0, 0, w, h)));
            g.setColor(EARTH);
            g.fill(earth);
            g.setColor(EARTH_EDGE);
            g.setStroke(new BasicStroke(1.4f));
            g.draw(earth);

            // орбита: вне зоны видимости бледно, в зоне – обычным цветом
            double full = Math.toDegrees(edgeAngle);
            g.setColor(ORBIT_FAINT);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new Arc2D.Double(px - orbitRadius, cy - orbitRadius, 2 * orbitRadius,
                    2 * orbitRadius, 90 - full, 2 * full, Arc2D.OPEN));
            double aIn = signed(orb, model.getEntry()) * scale;
            double aOut = signed(orb, model.getExit()) * scale;
            g.setColor(ORBIT);
            g.setStroke(new BasicStroke(2.2f));
            g.draw(new Arc2D.Double(px - orbitRadius, cy - orbitRadius, 2 * orbitRadius,
                    2 * orbitRadius, 90 - Math.toDegrees(aOut),
                    Math.toDegrees(aOut - aIn), Arc2D.OPEN));

            // границы зоны видимости: штриховые линии из пункта
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[] {6f, 4f}, 0f));
            String[] titles = {"вход в зону", "выход из зоны"};
            double[] angles = {aIn, aOut};
            for (int k = 0; k < 2; k++) {
                double ox = px + orbitRadius * Math.sin(angles[k]);
                double oy = cy - orbitRadius * Math.cos(angles[k]);
                g.setColor(ZONE);
                // из антенны, как и линия визирования: на краях зоны они совпадают
                g.draw(new Line2D.Double(px, py - 12, ox, oy));
                int tw = g.getFontMetrics().stringWidth(titles[k]);
                double tx = Math.max(left, Math.min(ox - tw / 2.0, right - tw));
                g.drawString(titles[k], (float) tx, (float) (oy - 10));
            }
            g.setStroke(new BasicStroke(1f));

            // границы пройденных участков: как только участок сглажен,
            // остаётся чёрная штриховая линия из антенны в точку последнего
            // измерения участка – там, где была линия визирования
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[] {6f, 4f}, 0f));
            for (int sg = 0; sg < smoothed(); sg++) {
                double ab = signed(orb, model.time((sg + 1) * SmoothingModel.SEGMENT - 1)) * scale;
                g.draw(new Line2D.Double(px, py - 12, px + orbitRadius * Math.sin(ab),
                        cy - orbitRadius * Math.cos(ab)));
            }
            g.setStroke(new BasicStroke(1f));

            // прежние положения объекта – точками
            g.setColor(ORBIT);
            for (int i = 0; i < shown; i++) {
                double am = signed(orb, model.time(i)) * scale;
                double mx = px + orbitRadius * Math.sin(am);
                double my = cy - orbitRadius * Math.cos(am);
                g.fill(new Ellipse2D.Double(mx - 2, my - 2, 4, 4));
            }

            // текущее положение объекта: между измерениями – плавно
            double t = now();
            double a = signed(orb, t) * scale;
            double ox = px + orbitRadius * Math.sin(a);
            double oy = cy - orbitRadius * Math.cos(a);
            // измеритель – антенна-тарелка, повёрнутая к объекту
            drawDish(g, px, py, Math.atan2(oy - (py - 12), ox - px));
            g.setColor(Color.DARK_GRAY);
            g.drawString("измеритель", (float) (px + 16), (float) (py + 4));
            // КА – корпус с панелями солнечных батарей вдоль орбиты
            drawSpacecraft(g, ox, oy, a);

            if (shown > 0) {
                g.setColor(flash ? RANGE_LINE : SIGHT);
                g.setStroke(new BasicStroke(flash ? 3.0f : 2.0f));
                g.draw(new Line2D.Double(px, py - 12, ox, oy));
                g.setStroke(new BasicStroke(1f));
                g.setColor(OBJECT);
                String label = "объект";
                int lw = g.getFontMetrics().stringWidth(label);
                float lx = (float) (ox + 18 + lw > right ? ox - 18 - lw : ox + 18);
                g.drawString(label, lx, (float) (oy + 20));
                // у середины линии визирования – две дальности одна над
                // другой: истинная Rист (синим, меняется непрерывно) и
                // измеренная Rизм (красным, меняется только при измерении)
                String rtTail = " = " + num(model.trueRangeAt(t) / 1000.0) + " км";
                String rmTail = " = " + num(model.measured(shown - 1) / 1000.0) + " км";
                java.awt.FontMetrics fm = g.getFontMetrics();
                Font subFont = g.getFont().deriveFont(g.getFont().getSize2D() * 0.8f);
                java.awt.FontMetrics sfm = g.getFontMetrics(subFont);
                int rtw = fm.stringWidth("R") + sfm.stringWidth("ист") + fm.stringWidth(rtTail);
                int rmw = fm.stringWidth("R") + sfm.stringWidth("изм") + fm.stringWidth(rmTail);
                int bw = Math.max(rtw, rmw);
                double mx = (px + ox) / 2;
                float rx = (float) (mx > px ? mx - bw - 8 : mx + 8);
                rx = Math.max(left, Math.min(rx, right - bw));
                float ry = (float) ((py + oy) / 2);
                // светлая подложка: подписи не сливаются со штриховыми линиями
                g.setColor(new Color(0xF7, 0xF9, 0xFC, 225));
                g.fill(new Rectangle2D.Double(rx - 3, ry - fm.getAscent() - 1, bw + 6,
                        2 * fm.getHeight() + 2));
                drawIndexed(g, SIGHT, "R", "ист", rtTail, subFont, rx, ry);
                drawIndexed(g, RANGE_LINE, "R", "изм", rmTail, subFont, rx, ry + fm.getHeight());
                g.setColor(Color.BLACK);
                g.setFont(g.getFont().deriveFont(Font.BOLD, 16f));
                g.drawString("t = " + minutes(model.fromEntry(t)), left, 18);
                g.setFont(g.getFont().deriveFont(Font.PLAIN, 15f));
            } else {
                g.setColor(Color.GRAY);
                g.drawString("Нажмите «Шаг» или «Пуск»", left, 18);
            }

            g.setColor(Color.GRAY);
            drawFitted(g, String.format(Locale.ROOT, "H = %.0f км, до трассы %.0f км; "
                    + "зона видимости – угол места не менее %.0f°, %s",
                    model.getData().getOrbitHeight(), model.getData().getTrackDistance(),
                    SmoothingModel.MIN_ELEVATION_DEG, minutes(model.duration())),
                    8, h - 20, w - 16);
            drawFitted(g, "высота орбиты и углы показаны в условном масштабе",
                    8, h - 6, w - 16);
            g.dispose();
        }
    }

    /**
     * Центральный угол со знаком: до траверза объект слева, после – справа.
     *
     * @param orb орбитальная модель движения
     * @param t момент времени от начала измерений, с
     * @return Центральный угол со знаком: до траверза объект слева, после – справа
     */
    private static double signed(Trajectory.Orbital orb, double t) {
        double gamma = orb.centralAngle(t);
        return t < orb.closestApproachTime() ? -gamma : gamma;
    }

    /**
     * Надпись вида «Rизм = … км» с нижним индексом заданным цветом.
     *
     * @param g контекст рисования текущего кадра
     * @param color цвет отрисовки
     * @param head текст перед индексом
     * @param sub текст нижнего индекса
     * @param tail текст после индекса
     * @param subFont шрифт индекса
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     */
    private static void drawIndexed(Graphics2D g, Color color, String head, String sub,
            String tail, Font subFont, float x, float y) {
        Font f = g.getFont();
        g.setColor(color);
        g.drawString(head, x, y);
        x += g.getFontMetrics().stringWidth(head);
        g.setFont(subFont);
        g.drawString(sub, x, y + f.getSize2D() * 0.25f);
        x += g.getFontMetrics().stringWidth(sub);
        g.setFont(f);
        g.drawString(tail, x, y);
    }

    /**
     * Схематичный КА: корпус и две панели солнечных батарей, вытянутые
     * вдоль орбиты (angle – угол положения на дуге, от вертикали).
     *
     * @param g0 исходный графический контекст компонента
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param angle угол поворота в радианах
     */
    private static void drawSpacecraft(Graphics2D g0, double x, double y, double angle) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.rotate(angle);
        // панели солнечных батарей
        for (int side = -1; side <= 1; side += 2) {
            Rectangle2D panel = new Rectangle2D.Double(side < 0 ? -21 : 7, -4, 14, 8);
            g.setColor(new Color(0x2C, 0x5A, 0x9E));
            g.fill(panel);
            g.setColor(new Color(0xB8, 0xCC, 0xE8));
            g.setStroke(new BasicStroke(0.6f));
            for (int k = 1; k < 3; k++) {
                double lx = panel.getX() + k * panel.getWidth() / 3;
                g.draw(new Line2D.Double(lx, -4, lx, 4));
            }
            g.draw(new Line2D.Double(panel.getX(), 0, panel.getMaxX(), 0));
            g.setColor(Color.DARK_GRAY);
            g.setStroke(new BasicStroke(1f));
            g.draw(panel);
            // штанга панели
            g.draw(new Line2D.Double(side < 0 ? -7 : 5, 0, side < 0 ? -5 : 7, 0));
        }
        // корпус
        g.setColor(new Color(0xD9, 0xA4, 0x41));
        g.fill(new Rectangle2D.Double(-5, -6, 10, 12));
        g.setColor(Color.DARK_GRAY);
        g.draw(new Rectangle2D.Double(-5, -6, 10, 12));
        // антенна корпуса, обращённая к Земле
        g.draw(new Line2D.Double(0, 6, 0, 10));
        g.fill(new Ellipse2D.Double(-1.5, 9, 3, 3));
        g.dispose();
    }

    /**
     * Схематичная антенна-тарелка на опоре: зеркало и облучатель
     * повёрнуты по направлению dir (радианы, как у atan2) на объект.
     *
     * @param g0 исходный графический контекст компонента
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param dir направление на космический аппарат, рад
     */
    private static void drawDish(Graphics2D g0, double x, double y, double dir) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(Color.DARK_GRAY);
        g.setStroke(new BasicStroke(1.4f));
        // опора
        g.draw(new Line2D.Double(x, y, x, y - 12));
        g.draw(new Line2D.Double(x - 5, y, x + 5, y));
        g.translate(x, y - 12);
        g.rotate(dir);
        // зеркало – дуга, выпуклостью от объекта
        Path2D.Double dish = new Path2D.Double();
        dish.moveTo(2, -9);
        dish.quadTo(-6, 0, 2, 9);
        g.setColor(new Color(0xE8, 0xEC, 0xF0));
        g.fill(dish);
        g.setColor(Color.DARK_GRAY);
        g.draw(dish);
        // облучатель
        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Double(-2, 0, 8, 0));
        g.fill(new Ellipse2D.Double(7, -1.5, 3, 3));
        g.dispose();
    }

    /**
     * Строка с уменьшением шрифта при нехватке места – как в GeometryView.
     *
     * @param g контекст рисования текущего кадра
     * @param text текст для отображения
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param maxWidth предельная ширина текста в пикселях
     */
    private static void drawFitted(Graphics2D g, String text, int x, int y, int maxWidth) {
        Font f = g.getFont();
        Font use = f;
        float size = f.getSize2D();
        while (size > 7f && g.getFontMetrics(use).stringWidth(text) > maxWidth) {
            size -= 0.5f;
            use = f.deriveFont(size);
        }
        g.setFont(use);
        g.drawString(text, x, y);
        g.setFont(f);
    }

    // --------------------------------------------------------- график

    /**
     * Ход дальности: истинная кривая, измерения и отрезки полиномов.
     * Отображает точки по мере поступления измерений и полиномы только для завершённых участков.
     * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
     *
     * @author ssv
     */
    private class RangeChart extends JPanel {

        private static final long serialVersionUID = 1L;

        /**
         * Задаёт исходный размер и фон графика дальности.
         */
        RangeChart() {
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(360, 260));
        }

        /**
         * Рисует дальности, измерения и полиномы завершённых участков в границах компонента.
         *
         * @param g0 исходный графический контекст компонента
         */
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(getFont().deriveFont(Font.PLAIN, 14f));
            int w = getWidth();
            int h = getHeight();
            int l = 58;
            int r = w - 14;
            int t = 34;
            int b = h - 34;
            if (r - l < 40 || b - t < 40) {
                g.dispose();
                return;
            }

            // пределы осей постоянны на весь пролёт: по истинной кривой
            // с запасом на разброс точек
            double duration = model.duration();
            double yMin = Double.MAX_VALUE;
            double yMax = -Double.MAX_VALUE;
            for (int k = 0; k <= 200; k++) {
                double v = model.trueRangeAt(model.getEntry() + duration * k / 200);
                yMin = Math.min(yMin, v);
                yMax = Math.max(yMax, v);
            }
            double margin = 3.5 * SmoothingModel.DISPLAY_SIGMA;
            yMin = (yMin - margin) / 1000.0;
            yMax = (yMax + margin) / 1000.0;
            double step = niceStep((yMax - yMin) / 6);
            yMin = Math.floor(yMin / step) * step;
            yMax = Math.ceil(yMax / step) * step;
            double xMax = duration / 60.0;

            // сетка и оси
            g.setColor(new Color(0xE4, 0xE8, 0xEC));
            for (double y = yMin; y <= yMax + 1e-9; y += step) {
                int yy = (int) Math.round(sy(y, yMin, yMax, t, b));
                g.drawLine(l, yy, r, yy);
            }
            for (int m = 0; m <= (int) Math.floor(xMax); m++) {
                int xx = (int) Math.round(sx(m, xMax, l, r));
                g.drawLine(xx, t, xx, b);
            }
            g.setColor(Color.DARK_GRAY);
            g.drawRect(l, t, r - l, b - t);
            for (double y = yMin; y <= yMax + 1e-9; y += step) {
                int yy = (int) Math.round(sy(y, yMin, yMax, t, b));
                String s = String.format(Locale.ROOT, "%.0f", y);
                g.drawString(s, l - 6 - g.getFontMetrics().stringWidth(s), yy + 4);
            }
            for (int m = 0; m <= (int) Math.floor(xMax); m += xMax > 10 ? 2 : 1) {
                int xx = (int) Math.round(sx(m, xMax, l, r));
                String s = String.valueOf(m);
                g.drawString(s, xx - g.getFontMetrics().stringWidth(s) / 2, b + 14);
            }
            String xTitle = "t от входа в зону, мин";
            g.drawString(xTitle, r - g.getFontMetrics().stringWidth(xTitle), b + 28);
            g.drawString("R, км", 6, t - 8);

            Plot clip = new Plot(l, t, r, b);
            g.clip(new Rectangle2D.Double(l, t, r - l, b - t));

            // истинная дальность – непрерывно до текущего момента
            if (shown > 0) {
                double end = now();
                Path2D.Double path = new Path2D.Double();
                int n = Math.max(2, (int) Math.ceil((end - model.getEntry()) / duration * 600));
                for (int k = 0; k <= n; k++) {
                    double tt = model.getEntry() + (end - model.getEntry()) * k / n;
                    double xx = clip.x(model.fromEntry(tt) / 60.0, xMax);
                    double yy = clip.y(model.trueRangeAt(tt) / 1000.0, yMin, yMax);
                    if (k == 0) {
                        path.moveTo(xx, yy);
                    } else {
                        path.lineTo(xx, yy);
                    }
                }
                g.setColor(TRUE_CURVE);
                g.setStroke(new BasicStroke(1.8f));
                g.draw(path);
            }

            // отрезки полиномов сглаженных участков
            g.setColor(POLY);
            g.setStroke(new BasicStroke(2.6f));
            for (int s = 0; s < smoothed(); s++) {
                double t0 = model.segmentStart(s);
                double t1 = model.time((s + 1) * SmoothingModel.SEGMENT - 1);
                g.draw(new Line2D.Double(
                        clip.x(model.fromEntry(t0) / 60.0, xMax),
                        clip.y(model.displayPolynomial(s, t0) / 1000.0, yMin, yMax),
                        clip.x(model.fromEntry(t1) / 60.0, xMax),
                        clip.y(model.displayPolynomial(s, t1) / 1000.0, yMin, yMax)));
            }

            // измерения
            g.setStroke(new BasicStroke(1f));
            for (int i = 0; i < shown; i++) {
                double xx = clip.x(model.fromEntry(model.time(i)) / 60.0, xMax);
                double yy = clip.y(model.displayMeasured(i) / 1000.0, yMin, yMax);
                g.setColor(i == shown - 1 ? RANGE_LINE : POINTS);
                double d = i == shown - 1 ? 7 : 5;
                g.fill(new Ellipse2D.Double(xx - d / 2, yy - d / 2, d, d));
            }
            g.setClip(null);

            // легенда – вверху по центру, где кривая ниже всего
            String[] names = {"истинная дальность", "измерения",
                model.getDegree() == 0 ? "полином 0-й степени (среднее) по 10 измерениям"
                        : "полином 1-й степени по 10 измерениям"};
            int lx = l + 10;
            int ly = 14;
            for (int k = 0; k < names.length; k++) {
                int tw = g.getFontMetrics().stringWidth(names[k]);
                if (lx + 24 + tw > w - 4 && k > 0) {
                    lx = l + 10;
                    ly += 14;
                }
                if (k == 0) {
                    g.setColor(TRUE_CURVE);
                    g.setStroke(new BasicStroke(1.8f));
                    g.drawLine(lx, ly - 4, lx + 18, ly - 4);
                } else if (k == 1) {
                    g.setColor(POINTS);
                    g.fill(new Ellipse2D.Double(lx + 6.5, ly - 6.5, 5, 5));
                } else {
                    g.setColor(POLY);
                    g.setStroke(new BasicStroke(2.6f));
                    g.drawLine(lx, ly - 4, lx + 18, ly - 4);
                }
                g.setStroke(new BasicStroke(1f));
                g.setColor(Color.DARK_GRAY);
                g.drawString(names[k], lx + 22, ly);
                lx += 22 + tw + 16;
            }
            g.dispose();
        }
    }

    /**
     * Пересчёт координат графика в точки поля.
     * Переводит значения осей в пиксели с обратным направлением вертикальной экранной оси.
     *
     * @author ssv
     */
    private static final class Plot {

        private final double l;
        private final double t;
        private final double r;
        private final double b;

        /**
         * Запоминает прямоугольник для перевода времени и дальности в экранные координаты.
         *
         * @param l левая граница в пикселях
         * @param t верхняя граница области в пикселях
         * @param r правая граница области в пикселях
         * @param b нижняя граница области в пикселях
         */
        Plot(double l, double t, double r, double b) {
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
        }

        /**
         * Абсцисса проекции в пикселях.
         *
         * @param v числовое значение для преобразования
         * @param max верхняя граница шкалы
         * @return абсцисса проекции в пикселях
         */
        double x(double v, double max) {
            return sx(v, max, l, r);
        }

        /**
         * Ордината проекции в пикселях.
         *
         * @param v числовое значение для преобразования
         * @param min нижняя граница шкалы
         * @param max верхняя граница шкалы
         * @return ордината проекции в пикселях
         */
        double y(double v, double min, double max) {
            return sy(v, min, max, t, b);
        }
    }

    /**
     * Абсцисса точки на линейной шкале графика в пикселях.
     *
     * @param v числовое значение для преобразования
     * @param max верхняя граница шкалы
     * @param l левая граница в пикселях
     * @param r правая граница в пикселях
     * @return абсцисса точки на линейной шкале графика в пикселях
     */
    private static double sx(double v, double max, double l, double r) {
        return l + (r - l) * v / max;
    }

    /**
     * Ордината точки на линейной шкале графика в пикселях.
     *
     * @param v числовое значение для преобразования
     * @param min нижняя граница шкалы
     * @param max верхняя граница шкалы
     * @param t верхняя граница в пикселях
     * @param b нижняя граница в пикселях
     * @return ордината точки на линейной шкале графика в пикселях
     */
    private static double sy(double v, double min, double max, double t, double b) {
        return b - (b - t) * (v - min) / (max - min);
    }

    /**
     * Круглый шаг сетки: 1, 2 или 5, умноженное на степень десяти.
     *
     * @param raw предварительный шаг шкалы
     * @return Круглый шаг сетки: 1, 2 или 5, умноженное на степень десяти
     */
    private static double niceStep(double raw) {
        double p = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / p;
        return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
    }

    // ------------------------------------------------------- формулы

    /**
     * Под графиком: общий вид полинома и полином последнего сглаженного
     * участка с числами. Строки рисуются прямо на панели и измеряются тем
     * же контекстом рисования, поэтому ничего не налезает и не обрезается;
     * нижние индексы набраны уменьшенным шрифтом со сдвигом вниз. Если
     * строка не помещается по ширине, шрифт уменьшается.
     * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
     *
     * @author ssv
     */
    private class FormulaPanel extends JPanel {

        private static final long serialVersionUID = 1L;
        private static final float SIZE = 15f;

        /** Строки: чётные элементы – обычный текст, нечётные – нижние индексы. */
        private final String[] general1 = {
            "Полином 1-й степени:  R*(t) = α", "0", " + α", "1", "·t,  t – от начала участка"};
        private final String[] general0 = {
            "Полином 0-й степени:  R*(t) = α", "0", " (среднее измерений участка)"};
        private String[] current;

        /**
         * Резервирует область для записи полинома текущего участка.
         */
        FormulaPanel() {
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(100, 54));
        }

        /**
         * Составляет запись полинома завершённого участка с учётом степени и обновляет рисунок.
         */
        void update() {
            int s = smoothed();
            if (s == 0) {
                current = null;
            } else {
                double[] c = model.coefficients(s - 1);
                int from = (s - 1) * SmoothingModel.SEGMENT + 1;
                String head = "Участок " + s + " (измерения " + from + "–"
                        + (from + SmoothingModel.SEGMENT - 1) + "):  R*(t) = " + num(c[0]);
                if (c.length < 2) {
                    current = new String[] {head + ", м"};
                } else {
                    String sign = c[1] < 0 ? " − " : " + ";
                    current = new String[] {head + sign + num(Math.abs(c[1]))
                            + "·t, м  (t в секундах)"};
                }
            }
            repaint();
        }

        /**
         * Рисует текущий полином с индексами коэффициентов в границах компонента.
         *
         * @param g0 исходный графический контекст компонента
         */
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            drawLine(g, model.getDegree() == 0 ? general0 : general1, 20);
            if (current != null) {
                drawLine(g, current, 44);
            } else {
                g.setColor(Color.GRAY);
                g.setFont(getFont().deriveFont(Font.PLAIN, 15f));
                g.drawString("Полином участка появится после 10-го измерения", 8, 44);
            }
            g.dispose();
        }

        /**
         * Строка с нижними индексами; при нехватке места шрифт уменьшается.
         *
         * @param g контекст рисования текущего кадра
         * @param runs фрагменты текста с чередованием основного шрифта и индексов
         * @param baseline ордината базовой линии текста в пикселях
         */
        private void drawLine(Graphics2D g, String[] runs, int baseline) {
            int room = getWidth() - 16;
            float size = SIZE;
            Font main = new Font(Font.SERIF, Font.PLAIN, Math.round(size));
            while (size > 8f && width(g, runs, main) > room) {
                size -= 0.5f;
                main = new Font(Font.SERIF, Font.PLAIN, 1).deriveFont(size);
            }
            Font sub = main.deriveFont(size * 0.7f);
            float x = 8;
            for (int i = 0; i < runs.length; i++) {
                boolean isSub = i % 2 == 1;
                g.setFont(isSub ? sub : main);
                g.drawString(runs[i], x, baseline + (isSub ? size * 0.25f : 0));
                x += (float) g.getFontMetrics().getStringBounds(runs[i], g).getWidth();
            }
        }

        /**
         * Суммирует ширины фрагментов, учитывая уменьшенный шрифт индексов.
         *
         * @param g контекст рисования текущего кадра
         * @param runs фрагменты текста с чередованием основного шрифта и индексов
         * @param main основной шрифт подписи
         * @return ширина формулы с учётом шрифтов основного текста и индексов в пикселях
         */
        private double width(Graphics2D g, String[] runs, Font main) {
            Font sub = main.deriveFont(main.getSize2D() * 0.7f);
            double w = 0;
            for (int i = 0; i < runs.length; i++) {
                w += g.getFontMetrics(i % 2 == 1 ? sub : main).getStringBounds(runs[i], g).getWidth();
            }
            return w;
        }
    }

    // ------------------------------------------------------- таблица

    /** Столбцы таблицы. */
    private static final int COL_NUMBER = 0;
    private static final int COL_TIME = 1;
    private static final int COL_TRUE = 2;
    private static final int COL_MEASURED = 3;
    private static final int COL_NOISE = 4;
    /** Сам полином участка: одна ячейка на 10 строк. */
    private static final int COL_POLY = 5;
    private static final int COL_POLY_VALUE = 6;
    private static final int COL_RESIDUAL = 7;
    private static final int COL_ERROR = 8;

    /**
     * Запись полинома участка s одной строкой: «R*(t) = α0, м» или «R*(t) = α0 ± α1·t, м».
     *
     * @param s индекс участка с нуля
     * @return запись полинома соответствующего участка
     */
    private String polynomialText(int s) {
        double[] c = model.coefficients(s);
        if (c.length < 2) {
            return "R*(t) = " + num(c[0]) + ", м";
        }
        return "R*(t) = " + num(c[0]) + (c[1] < 0 ? " − " : " + ")
                + num(Math.abs(c[1])) + "·t, м";
    }

    /** Ширина столбцов № и t – по числам в них, с небольшими зазорами. */
    private void fitColumns() {
        java.awt.FontMetrics fm = table.getFontMetrics(table.getFont());
        int[][] fixed = {
            {COL_NUMBER, Math.max(fm.stringWidth("60"), fm.stringWidth("№")) + 14},
            {COL_TIME, Math.max(fm.stringWidth(num(model.duration())), fm.stringWidth("t, с")) + 14}
        };
        for (int[] f : fixed) {
            javax.swing.table.TableColumn col = table.getColumnModel().getColumn(f[0]);
            col.setMinWidth(f[1]);
            col.setMaxWidth(f[1]);
            col.setPreferredWidth(f[1]);
        }
        javax.swing.table.TableColumn poly = table.getColumnModel().getColumn(COL_POLY);
        // полином записывается без переноса: ширина – по самой длинной записи
        int w = 0;
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            w = Math.max(w, fm.stringWidth(polynomialText(s)));
        }
        w = Math.max(w, fm.stringWidth(model.getDegree() == 0 ? "R*(t) = 9 999 999,9, м"
                : "R*(t) = 9 999 999,9 − 99 999,9·t, м")) + 16;
        poly.setMinWidth(w);
        poly.setPreferredWidth(w);
    }

    /**
     * Таблица, в которой столбец «Полином» объединяет 10 строк участка:
     * поверх обычных ячеек рисуется одна общая ячейка с записью полинома.
     *
     * @author ssv
     */
    private class MergedTable extends JTable {

        private static final long serialVersionUID = 1L;

        /**
         * Подключает модель измерений к таблице с объединёнными ячейками полиномов.
         *
         * @param m модель измерений и сглаживания
         */
        MergedTable(AbstractTableModel m) {
            super(m);
        }

        /**
         * Высота шапки – по самому высокому заголовку. Стандартная шапка
         * меряет только первый столбец с обычным отрисовщиком (здесь «№»
         * в одну строку) и срезала бы двухстрочные заголовки.
         *
         * @return заголовок таблицы с оформлением обозначений
         */
        @Override
        protected javax.swing.table.JTableHeader createDefaultTableHeader() {
            return new javax.swing.table.JTableHeader(columnModel) {
                private static final long serialVersionUID = 1L;

                /**
                 * Вычисляет размер, требуемый для размещения содержимого.
                 *
                 * @return рекомендуемый размер компонента в пикселях
                 */
                @Override
                public Dimension getPreferredSize() {
                    Dimension d = super.getPreferredSize();
                    javax.swing.table.TableCellRenderer r = getDefaultRenderer();
                    for (int c = 0; c < getColumnModel().getColumnCount(); c++) {
                        Object v = getColumnModel().getColumn(c).getHeaderValue();
                        Component k = r.getTableCellRendererComponent(getTable(), v,
                                false, false, -1, c);
                        d.height = Math.max(d.height, k.getPreferredSize().height);
                    }
                    return d;
                }
            };
        }

        /**
         * Рисует таблицу с общей областью полинома для каждого участка в границах компонента.
         *
         * @param g0 исходный графический контекст компонента
         */
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            java.awt.Rectangle clip = g.getClipBounds();
            int n = SmoothingModel.SEGMENT;
            for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
                java.awt.Rectangle r = getCellRect(s * n, COL_POLY, true)
                        .union(getCellRect(s * n + n - 1, COL_POLY, true));
                if (clip != null && !r.intersects(clip)) {
                    continue;
                }
                g.setColor(s % 2 == 0 ? Color.WHITE : SEGMENT_BAND);
                g.fillRect(r.x, r.y, r.width - 1, r.height - 1);
                g.setColor(Color.GRAY);
                g.fillRect(r.x, r.y + r.height - 3, r.width - 1, 2);
                if (s >= smoothed()) {
                    continue;
                }
                String[] lines = {polynomialText(s)};
                java.awt.FontMetrics fm = g.getFontMetrics(getFont());
                java.awt.FontMetrics small = g.getFontMetrics(getFont().deriveFont(
                        getFont().getSize2D() - 1f));
                String note = "t – от начала участка, с";
                int lh = fm.getHeight();
                int y = r.y + (r.height - 2 * lh) / 2 + fm.getAscent();
                g.setFont(getFont());
                g.setColor(Color.BLACK);
                for (String line : lines) {
                    g.drawString(line, r.x + (r.width - fm.stringWidth(line)) / 2, y);
                    y += lh;
                }
                g.setFont(small.getFont());
                g.setColor(Color.GRAY);
                g.drawString(note, r.x + Math.max(2, (r.width - small.stringWidth(note)) / 2), y);
            }
            g.dispose();
        }
    }

    /**
     * Таблица чисел: 60 строк, заполняются по мере измерений и сглаживания.
     * Учитывает число выполненных измерений, чтобы не раскрывать данные следующих тактов.
     *
     * @author ssv
     */
    private class TableModel extends AbstractTableModel {

        private static final long serialVersionUID = 1L;

        private final String[] names = {
            "№",
            "t, с",
            red("Истинная<br>дальность<br>(R<sub>ист</sub>), м"),
            "<html><center>Измеренная<br>дальность<br>(R<sub>изм</sub>), м</center></html>",
            red("R<sub>изм</sub> − R<sub>ист</sub>, м"),
            null,   // полином: заголовок зависит от степени, см. getColumnName
            "<html><center>Значение<br>полинома<br>(R*), м</center></html>",
            "<html><center>R* − R<sub>изм</sub>, м</center></html>",
            red("R<sub>ист</sub> − R*, м")
        };

        /**
         * Выделяет в заголовке величины, неизвестные измерителю.
         *
         * @param s индекс участка с нуля
         * @return заголовок с красным выделением недоступной измерителю величины
         */
        private String red(String s) {
            return "<html><center><font color='#C0392B'>" + s + "</font></center></html>";
        }

        /**
         * Определяет число строк, доступных компоненту JTable.
         *
         * @return число строк модели таблицы
         */
        @Override
        public int getRowCount() {
            return SmoothingModel.COUNT;
        }

        /**
         * Определяет число столбцов для текущего представления данных.
         *
         * @return число столбцов модели таблицы
         */
        @Override
        public int getColumnCount() {
            return names.length;
        }

        /**
         * Выбирает заголовок для указанной позиции в текущей модели.
         *
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return подпись столбца таблицы
         */
        @Override
        public String getColumnName(int c) {
            if (c == COL_POLY) {
                return model != null && model.getDegree() == 0
                        ? "<html><center>Полином<br>R*(t) = α<sub>0</sub></center></html>"
                        : "<html><center>Полином<br>R*(t) = α<sub>0</sub> + α<sub>1</sub>·t</center></html>";
            }
            return names[c];
        }

        /**
         * Проверяет возможность изменения ячейки пользователем.
         *
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return false для всех ячеек таблицы, доступной только для чтения
         */
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }

        /**
         * Сопоставляет индексы Swing с полями строки и готовит значение для вывода.
         *
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return номер или значение наблюдения, пустая строка для ещё не показанных измерений
         */
        @Override
        public Object getValueAt(int r, int c) {
            if (c == COL_NUMBER) {
                return String.valueOf(r + 1);
            }
            if (r >= shown || c == COL_POLY) {
                return "";
            }
            switch (c) {
                case COL_TIME: return num(model.fromEntry(model.time(r)));
                case COL_TRUE: return num(model.trueRange(r));
                case COL_MEASURED: return num(model.measured(r));
                case COL_NOISE: return num(model.noise(r));
                default: break;
            }
            if (SmoothingModel.segmentOf(r) >= smoothed()) {
                return "";
            }
            switch (c) {
                case COL_POLY_VALUE:
                    return num(model.polynomial(SmoothingModel.segmentOf(r), model.time(r)));
                case COL_RESIDUAL: return num(model.residual(r));
                default: return num(model.error(r));
            }
        }
    }

    /**
     * Красный шрифт у неизвестных измерителю величин, полосы участков.
     * Swing повторно использует один компонент для разных ячеек. Оформление выбирается при каждом
     * запросе.
     *
     * @author ssv
     */
    private static class Renderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        /**
         * Настраивает компонент визуализации для очередной ячейки.
         *
         * @param t таблица, запросившая оформление
         * @param value отображаемое содержимое ячейки
         * @param selected true для выделенной ячейки
         * @param focus true при наличии фокуса в ячейке
         * @param row индекс строки таблицы с нуля
         * @param column индекс столбца таблицы с нуля
         * @return компонент, подготовленный для вывода значения с учётом выделения и фокуса
         */
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value,
                boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(t, value, false, false, row, column);
            setHorizontalAlignment(column == COL_NUMBER ? SwingConstants.CENTER : SwingConstants.RIGHT);
            setForeground(column == COL_TRUE || column == COL_NOISE || column == COL_ERROR
                    ? HIDDEN : Color.BLACK);
            setBackground(SmoothingModel.segmentOf(row) % 2 == 0 ? Color.WHITE : SEGMENT_BAND);
            // утолщённая черта после каждого участка; у узких столбцов
            // № и t зазоры меньше
            int pad = column == COL_NUMBER || column == COL_TIME ? 2 : 4;
            setBorder((row + 1) % SmoothingModel.SEGMENT == 0
                    ? BorderFactory.createCompoundBorder(
                            BorderFactory.createMatteBorder(0, 0, 2, 0, Color.GRAY),
                            BorderFactory.createEmptyBorder(0, pad, 0, pad))
                    : BorderFactory.createEmptyBorder(0, pad, 0, pad));
            return this;
        }
    }
}
