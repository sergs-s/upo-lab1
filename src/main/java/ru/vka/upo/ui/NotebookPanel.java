package ru.vka.upo.ui;

import java.util.Locale;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JTable;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import ru.vka.upo.core.ErrorRow;
import ru.vka.upo.core.Processor;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.report.Report;

/**
 * Рабочая тетрадь: таблицы и графики по пунктам задания.
 *
 * Числа обучающийся переносит из таблицы результатов вручную, программа их
 * не подставляет. По занесённым числам строится график и пишется вывод.
 * После построения программа сверяет занесённое со своим расчётом и
 * подсвечивает выпадающие точки, но правильных значений не показывает:
 * обучающийся должен сам вернуться к расчёту и проверить, что переписал.
 *
 * @author ssv
 */
public class NotebookPanel extends javax.swing.JPanel {

    /** Относительное расхождение, при котором точка считается выпадающей. */
    private static final double TOLERANCE = 0.02;

    private static final Color DYNAMIC = new Color(0x1F, 0x4E, 0x79);
    private static final Color RANDOM = new Color(0x2E, 0x86, 0x4B);
    private static final Color TOTAL = new Color(0xC0, 0x39, 0x2B);

    private final MainFrame owner;
    private final ChartView chart = new ChartView();
    /**
     * Масштаб оси ошибок: по умолчанию логарифмический, так как ошибки
     * различаются на несколько порядков. Переключается кнопкой под графиком.
     */
    private boolean logY = true;
    /**
     * При измерении и дальности, и скорости: на графике показаны ошибки
     * скорости (true) или дальности (false). Переключается кнопкой под
     * графиком; величины с разными единицами на одном поле не совмещаются.
     */
    private boolean showSpeed;
    private final Model model = new Model();
    private JTable table;

    /**
     * Связывает редактор тетради, модель строк и график текущего пункта.
     *
     * @param owner окно, управляющее показом формы
     */
    public NotebookPanel(MainFrame owner) {
        this.owner = owner;
        // модель таблицы статическая, до полей панели ей не дотянуться:
        // ссылка на главное окно нужна ей, чтобы вместе с занесённым числом
        // запомнить режим обработки, при котором оно получено
        model.setOwner(owner);
        initComponents();
        customize();
    }

    /**
     * Собирает содержимое формы и доступные команды перехода в одну страницу.
     *
     * @return контейнер страницы «Рабочая тетрадь» с отдельной навигационной панелью
     */
    javax.swing.JPanel screen() {
        JPanel screen = ScreenLayout.page(this, btnBack, null);
        // После переноса стрелки собираем рабочие области из компонентов формы.
        removeAll();
        setLayout(new BorderLayout(0, 4));
        setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        ScreenLayout.toolbar(pnlTableButtons);
        ScreenLayout.toolbar(pnlChartButtons);
        for (AbstractButton button : new AbstractButton[]{btnClear, btnQuantity, btnScale,
                btnPlot, btnTask, btnHelp, btnReport}) {
            ScreenLayout.fitCaption(button);
        }

        JPanel settings = ScreenLayout.parameters();
        JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        item.setOpaque(false);
        item.add(lblItem);
        item.add(cmbItem);
        JPanel degree = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        degree.setOpaque(false);
        degree.add(lblDegree);
        degree.add(spnDegree);
        settings.add(item, BorderLayout.WEST);
        settings.add(degree, BorderLayout.EAST);
        lblFixed.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        settings.add(lblFixed, BorderLayout.SOUTH);
        add(settings, BorderLayout.NORTH);

        JPanel views = new JPanel(new GridLayout(1, 2, 6, 0));
        views.setMinimumSize(new Dimension(0, 180));
        JPanel numbers = ScreenLayout.figure(scrTable, new JLabel("Данные из таблицы результатов"));
        JPanel graph = ScreenLayout.figure(pnlChart, new JLabel("График по вашим числам"));
        numbers.add(pnlTableButtons, BorderLayout.SOUTH);
        graph.add(pnlChartButtons, BorderLayout.SOUTH);
        views.add(numbers);
        views.add(graph);
        add(views, BorderLayout.CENTER);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        tools.add(btnTask);
        tools.add(btnHelp);
        tools.add(btnReport);
        // Пробел вместо сообщения сохраняет высоту строки и положение графика.
        lblCheck.setMinimumSize(new Dimension(0, 0));
        lblCheck.addPropertyChangeListener("text", e -> {
            String message = lblCheck.getText().trim();
            lblCheck.setToolTipText(message.isEmpty() ? null : message);
        });
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(lblCheck, BorderLayout.NORTH);
        footer.add(tools, BorderLayout.SOUTH);
        JPanel notes = new JPanel(new BorderLayout(0, 4));
        notes.add(ScreenLayout.figure(scrConclusion, new JLabel("Вывод по пункту")), BorderLayout.CENTER);
        notes.add(footer, BorderLayout.SOUTH);
        add(notes, BorderLayout.SOUTH);
        return screen;
    }

    /**
     * Настраивает компоненты и поведение формы после инициализации редактором NetBeans.
     */
    private void customize() {
        cmbItem.setModel(new DefaultComboBoxModel<Object>(Notebook.Item.values()));

        table = new JTable(model) {
            /**
             * Определяет, должна ли страница занимать всю доступную ширину.
             *
             * @return true при согласовании ширины с видимой областью
             */
            @Override public boolean getScrollableTracksViewportWidth() {
                return getParent() != null && getParent().getWidth() >= getMinimumSize().width;
            }
        };
        table.setRowHeight(23);
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(Object.class, new Renderer());
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(
                new javax.swing.event.ListSelectionListener() {
            /**
             * Обновляет связанные иллюстрации при смене выделенной строки.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override
            public void valueChanged(javax.swing.event.ListSelectionEvent e) {
                if (!e.getValueIsAdjusting()) {
                    showPicked();
                }
            }
        });
        scrTable.setViewportView(table);
        scrTable.setBorder(BorderFactory.createEmptyBorder());
        scrTable.getViewport().setBackground(Color.WHITE);
        pnlChart.setLayout(new BorderLayout());
        pnlChart.add(chart, BorderLayout.CENTER);
        scrConclusion.setBorder(BorderFactory.createEmptyBorder());
        txtConclusion.setMargin(new java.awt.Insets(3, 6, 3, 6));
        txtConclusion.setFont(new Font(Font.SERIF, Font.PLAIN, 18));

        spnDegree.setModel(new SpinnerNumberModel(2, 0, 12, 1));
        lblDegree.setToolTipText("Степень полинома, при которой в пункте а "
                + "полная ошибка оказалась наименьшей");
        lblFixed.setFont(lblFixed.getFont().deriveFont(Font.PLAIN, 15f));
        lblCheck.setText(" ");
        showItem();
    }

    /**
     * Читает выбор пункта из раскрывающегося списка.
     *
     * @return текущий пункт или первый пункт при отсутствии выбора
     */
    private Notebook.Item item() {
        Object sel = cmbItem.getSelectedItem();
        return sel instanceof Notebook.Item ? (Notebook.Item) sel : Notebook.Item.A;
    }

    /**
     * Связывает текущий выбор формы с данными рабочей тетради.
     *
     * @return страница тетради для текущего пункта
     */
    private Notebook.Page page() {
        return owner.getNotebook().page(item());
    }

    /**
     * Измеряемые параметры по исходным данным, действующим в программе.
     *
     * @return состав измерений текущего опыта, при отсутствии выбора используется дальность
     */
    private InputData.Measured measured() {
        InputData d = owner.getInputData();
        return d == null || d.getMeasured() == null
                ? InputData.Measured.RANGE : d.getMeasured();
    }

    /**
     * Величины, ошибки которых выписываются в тетрадь.
     *
     * @return Величины, ошибки которых выписываются в тетрадь
     */
    private List<Notebook.Quantity> quantities() {
        return Notebook.Quantity.of(measured());
    }

    /**
     * Величина, ошибки которой показаны на графике.
     *
     * @return Величина, ошибки которой показаны на графике
     */
    private Notebook.Quantity shown() {
        List<Notebook.Quantity> q = quantities();
        if (q.size() == 1) {
            return q.get(0);
        }
        return showSpeed ? Notebook.Quantity.SPEED : Notebook.Quantity.RANGE;
    }

    /** Вызывается при каждом показе экрана. */
    public void onShown() {
        showItem();
        owner.setStatus("Числа в тетрадь переносятся вручную: так же, "
                + "как переносились бы в тетрадь на бумаге");
    }

    /** Показывает выбранный пункт задания. */
    private void showItem() {
        Notebook.Item it = item();
        Notebook.Page p = page();
        // состав столбцов зависит от измеряемых параметров: берётся из
        // исходных данных, действующих сейчас, и обновляется при каждом
        // показе экрана, то есть и после смены исходных данных
        model.setPage(it, p, quantities());

        for (int i = 0; i < table.getColumnCount(); i++) {
            javax.swing.table.TableColumn column = table.getColumnModel().getColumn(i);
            column.setMinWidth(i == 0 ? 55 : 100);
            column.setPreferredWidth(i == 0 ? 60 : 110);
            if (i == 0) column.setMaxWidth(85);
        }
        btnQuantity.setVisible(quantities().size() > 1);
        int chosen = owner.getNotebook().getChosenDegree();
        lblFixed.setText("<html>В пункте " + it.fixedDescription(chosen)
                + ". Берите данные из <b>первой строки</b> результатов.</html>");
        boolean needDegree = it != Notebook.Item.A;
        lblDegree.setVisible(needDegree);
        spnDegree.setVisible(needDegree);
        spnDegree.setValue(chosen);
        Notebook.Quantity choice = Notebook.Quantity.forDegreeChoice(measured());
        lblDegree.setToolTipText("Степень полинома, при которой в пункте а "
                + "полная ошибка оценивания " + choice.getGenitive() + " "
                + choice.getTotalName() + " оказалась наименьшей");
        txtConclusion.setText(p.getConclusion());
        chart.clear();
        chart.setMessage("Заполните таблицу и нажмите «Построить график»");
        String issue = p.sourceIssue(owner.getInputData(), it, chosen);
        lblCheck.setText(issue == null ? " " : issue);
    }

    /** Сохраняет то, что обучающийся ввёл на текущей странице. */
    void store() {
        // При выборе другого пункта список уже переключён, а поля ещё от прежнего.
        Notebook.Page p = model.page;
        if (p == null) {
            return;
        }
        p.setConclusion(txtConclusion.getText());
        Object d = spnDegree.getValue();
        if (d instanceof Number && model.item != Notebook.Item.A) {
            owner.getNotebook().setChosenDegree(((Number) d).intValue());
        }
        owner.saveJournal();
    }

    /**
     * Выделяет на графике точки той строки таблицы, которая выбрана:
     * так видно, какому значению параметра отвечает каждая точка.
     */
    private void showPicked() {
        Notebook.Line l = model.line(table == null ? -1 : table.getSelectedRow());
        chart.setPicked(l == null ? null : Double.valueOf(l.getParameter()));
    }

    /**
     * Строит график по занесённым числам и сверяет их с расчётом.
     * Правильные значения при этом не показываются.
     */
    private void plot() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        store();
        Notebook.Item it = item();
        Notebook.Page p = page();
        if (!p.isReady(measured(), it, owner.getNotebook().getChosenDegree())) {
            chart.clear();
            chart.setMessage("Чтобы построить график, заполните хотя бы две строки");
            lblCheck.setText("Заполнены не все строки");
            return;
        }

        String issue = p.sourceIssue(owner.getInputData(), it, owner.getNotebook().getChosenDegree());
        if (issue != null) {
            chart.clear();
            chart.setMessage("Проверьте параметры опытов");
            lblCheck.setText(issue);
            return;
        }
        int suspicious = check(it, p);

        chart.clear();
        chart.setAxes(it.getParameter(), shown().axisTitle(), it.isLogParameter(), logY);
        ChartView.Series st = fill(chart, it, p, shown(), true);
        chart.markMinimum(st);
        showPicked();
        model.fireTableDataChanged();

        lblCheck.setText(suspicious == 0
                ? " "
                : "Проверьте переписанное: " + suspicious
                + (suspicious == 1 ? " строка выделена" : " строк(и) выделено")
                + " – эти числа выпадают из расчёта.");
    }

    /**
     * Сверка занесённых чисел с расчётом. Возвращает число подозрительных
     * строк; какое значение верное, обучающемуся не сообщается.
     *
     * @param it исследуемый пункт задания
     * @param p страница тетради
     * @return число замечаний при сверке введённых данных
     */
    private int check(Notebook.Item it, Notebook.Page p) {
        InputData base = owner.getInputData();
        int chosen = owner.getNotebook().getChosenDegree();
        int bad = 0;
        for (Notebook.Line l : p.getLines()) {
            l.setSuspicious(false);
            // сверяются те величины, числа которых выписаны полностью; ошибки
            // скорости при m = 0 не определены и не сверяются
            List<Notebook.Quantity> entered = new java.util.ArrayList<Notebook.Quantity>();
            for (Notebook.Quantity q : quantities()) {
                if (q.isDefined(l.degree(it, chosen), measured()) && l.isFilled(q)) {
                    entered.add(q);
                }
            }
            if (entered.isEmpty()) {
                continue;
            }
            try {
                // сверяем с тем режимом, при котором числа получены;
                // если он неизвестен – с режимом, предписанным пунктом
                InputData d = l.hasMode()
                        ? l.toInputData(base)
                        : it.apply(base, l.getParameter(),
                                owner.getNotebook().getChosenDegree());
                List<ErrorRow> rows = new Processor(d).table();
                ErrorRow r = rows.get(0);
                boolean ok = true;
                for (Notebook.Quantity q : entered) {
                    boolean speed = q == Notebook.Quantity.SPEED;
                    ok = ok
                            && close(l.getDynamic(q),
                                    speed ? r.getSpeedDynamic() : r.getRangeDynamic())
                            && close(l.getRandom(q),
                                    speed ? r.getSpeedRandom() : r.getRangeRandom())
                            && close(l.getTotal(q),
                                    speed ? r.getSpeedTotal() : r.getRangeTotal());
                }
                if (!ok) {
                    l.setSuspicious(true);
                    bad++;
                }
            } catch (RuntimeException e) {
                l.setSuspicious(true);
                bad++;
            }
        }
        return bad;
    }

    /**
     * Сравнивает введённое число с расчётным относительно модуля эталона. Для малых величин допускает
     * большее округление.
     *
     * @param entered введённое значение
     * @param computed эталонное значение для сверки
     * @return true при попадании в допуск или при неопределённом эталоне NaN
     */
    private static boolean close(double entered, double computed) {
        if (Double.isNaN(computed)) {
            return true;
        }
        double scale = Math.max(Math.abs(computed), 1e-9);
        // допуск ослаблен для очень малых величин: их обучающийся переписывает
        // с округлением, а разница в последнем знаке значения не имеет
        double tol = Math.abs(computed) < 1e-3 ? 0.5 : TOLERANCE;
        return Math.abs(entered - computed) / scale <= tol;
    }

    /**
     * Сохраняет редактирование и переключает таблицу на выбранный пункт.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void cmbItemActionPerformed(java.awt.event.ActionEvent evt) {
        store();
        showItem();
    }

    /**
     * Проверяет заполнение таблицы и строит график по введённым числам.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnPlotActionPerformed(java.awt.event.ActionEvent evt) {
        plot();
    }

    /**
     * Переключение масштаба оси ошибок. По умолчанию масштаб
     * логарифмический: динамическая ошибка меняется на несколько порядков,
     * и в линейном масштабе её ход у малых значений неразличим.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnScaleActionPerformed(java.awt.event.ActionEvent evt) {
        logY = !btnScale.isSelected();
        btnScale.setText(btnScale.isSelected()
                ? "логарифмический масштаб" : "линейный масштаб");
        chart.setLogY(logY);
        chart.repaint();
    }

    /**
     * Переключение графика между ошибками дальности и ошибками скорости.
     * Кнопка видна только при измерении обоих параметров: величины с разными
     * единицами на одном поле не совмещаются, поэтому показывается одна
     * из них. Если график уже можно строить, он перестраивается сразу.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnQuantityActionPerformed(java.awt.event.ActionEvent evt) {
        showSpeed = btnQuantity.isSelected();
        btnQuantity.setText(showSpeed ? "ошибки дальности" : "ошибки скорости");
        if (page().isReady(measured(), item(), owner.getNotebook().getChosenDegree())) {
            plot();
        }
    }

    /**
     * Наносит на график три кривые заданной величины по заполненным строкам
     * страницы и возвращает кривую полной ошибки.
     *
     * @param marks подсвечивать ли строки, выпадающие из расчёта
     * @param c график исследуемой зависимости
     * @param it исследуемый пункт задания
     * @param p страница тетради
     * @param q исследуемая величина, дальность или скорость
     * @return ряд полной ошибки после добавления трёх кривых на график
     */
    private ChartView.Series fill(ChartView c, Notebook.Item it, Notebook.Page p,
            Notebook.Quantity q, boolean marks) {
        int chosen = owner.getNotebook().getChosenDegree();
        ChartView.Series sd = new ChartView.Series("динамическая " + q.getDynamicName(), DYNAMIC);
        ChartView.Series sr = new ChartView.Series("случайная " + q.getRandomName(), RANDOM);
        ChartView.Series st = new ChartView.Series("полная " + q.getTotalName(), TOTAL);
        for (Notebook.Line l : p.getLines()) {
            if (!q.isDefined(l.degree(it, chosen), measured()) || !l.isFilled(q)) {
                continue;
            }
            boolean bad = marks && l.isSuspicious();
            sd.add(l.getParameter(), l.getDynamic(q), bad);
            sr.add(l.getParameter(), l.getRandom(q), bad);
            st.add(l.getParameter(), l.getTotal(q), bad);
        }
        c.add(sd);
        c.add(sr);
        c.add(st);
        return st;
    }

    /**
     * Запрашивает очистку чисел текущего пункта исследования.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnClearActionPerformed(java.awt.event.ActionEvent evt) {
        for (Notebook.Line l : page().getLines()) {
            l.clearNumbers();
            l.setSuspicious(false);
            l.setMode(null);
        }
        model.fireTableDataChanged();
        chart.clear();
        chart.setMessage("Заполните таблицу и нажмите «Построить график»");
        lblCheck.setText("Числа этого пункта стёрты");
        owner.saveJournal();
    }

    /**
     * Сохраняет текущую страницу и возвращает пользователя к таблице результатов.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnBackActionPerformed(java.awt.event.ActionEvent evt) {
        store();
        owner.showCard(MainFrame.CARD_RESULT);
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
     * Запускает сохранение отчёта с таблицами, графиками и выводами.
     *
     * @param evt событие элемента управления, доставленное в потоке Swing
     */
    private void btnReportActionPerformed(java.awt.event.ActionEvent evt) {
        store();
        Notebook nb = owner.getNotebook();
        if (nb.readyCount(measured()) == 0) {
            lblCheck.setText("Отчёт пуст: сначала заполните хотя бы один пункт");
            return;
        }
        for (Notebook.Item it : Notebook.Item.values()) {
            String issue = nb.page(it).sourceIssue(owner.getInputData(), it, nb.getChosenDegree());
            if (issue != null) {
                lblCheck.setText(issue);
                return;
            }
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Куда сохранить отчёт");
        chooser.setSelectedFile(new File(Report.fileName(owner.getStudent())));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            Report.write(chooser.getSelectedFile().toPath(), owner.getStudent(),
                    owner.getInputData(), nb, charts(Notebook.Quantity.RANGE),
                    charts(Notebook.Quantity.SPEED));
            lblCheck.setText("Отчёт сохранён: "
                    + chooser.getSelectedFile().getName());
            owner.setStatus("Отчёт сохранён в файл "
                    + chooser.getSelectedFile().getAbsolutePath());
            // работа завершена полностью – запись журнала больше не нужна
            owner.getJournalKeeper().finishIfComplete();
        } catch (IOException | RuntimeException e) {
            JOptionPane.showMessageDialog(this,
                    "Записать отчёт не удалось: " + e.getMessage(),
                    "Отчёт", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Изображения графиков заданной величины по всем заполненным пунктам –
     * для отчёта. Если ошибки этой величины при текущих измеряемых
     * параметрах не выписываются, возвращается пустой набор.
     *
     * @param q исследуемая величина, дальность или скорость
     * @return изображения графиков по пунктам исследования
     */
    private Map<Notebook.Item, BufferedImage> charts(Notebook.Quantity q) {
        Map<Notebook.Item, BufferedImage> out = new EnumMap<>(Notebook.Item.class);
        if (!quantities().contains(q)) {
            return out;
        }
        int chosen = owner.getNotebook().getChosenDegree();
        for (Notebook.Item it : Notebook.Item.values()) {
            Notebook.Page p = owner.getNotebook().page(it);
            if (!p.isReady(measured(), it, chosen)) {
                continue;
            }
            check(it, p);
            ChartView c = new ChartView();
            c.setFont(getFont());
            c.setAxes(it.getParameter(), q.axisTitle(), it.isLogParameter(), logY);
            fill(c, it, p, q, false);
            out.put(it, c.image(760, 420));
        }
        return out;
    }

    /**
     * График текущего пункта – для отчёта.
     *
     * @return График текущего пункта – для отчёта
     */
    public ChartView getChart() {
        return chart;
    }

    /**
     * Подсветка выпадающих строк.
     * Swing повторно использует один компонент для разных ячеек. Оформление выбирается при каждом
     * запросе.
     *
     * @author ssv
     */
    private class Renderer extends DefaultTableCellRenderer {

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
            Component c = super.getTableCellRendererComponent(
                    t, value, selected, focus, row, column);
            Notebook.Line l = model.line(row);
            if (column > 0 && value instanceof String && !value.toString().isEmpty()
                    && !Model.UNDEFINED.equals(value)) {
                setText(String.format(Locale.ROOT, "%.4g", Double.parseDouble(value.toString())));
            }
            if (!selected) {
                c.setBackground(l != null && l.isSuspicious()
                        ? new Color(0xFD, 0xEB, 0xD0) : Color.WHITE);
            }
            return c;
        }
    }

    /**
     * Модель таблицы тетради: все ячейки заполняет обучающийся.
     *
     * Состав столбцов определяется измеряемыми параметрами: первый столбец –
     * значение изменяемого параметра, дальше по три столбца на каждую
     * выписываемую величину (ERD, ERS, ER и/или EVD, EVS, EV). Там, где
     * ошибка скорости не определена (m = 0), в ячейке стоит «–» и вписать
     * туда ничего нельзя.
     *
     * @author ssv
     */
    private static class Model extends AbstractTableModel {

        private static final long serialVersionUID = 1L;

        /** Знак неопределённого значения. */
        private static final String UNDEFINED = "–";

        private Notebook.Item item = Notebook.Item.A;
        private Notebook.Page page;
        private List<Notebook.Quantity> quantities =
                Notebook.Quantity.of(InputData.Measured.RANGE);
        /** Главное окно: у него спрашивается текущий режим обработки. */
        private MainFrame owner;

        /**
         * Связывает модель таблицы с панелью для уведомления о правках.
         *
         * @param owner окно, управляющее показом формы
         */
        void setOwner(MainFrame owner) {
            this.owner = owner;
        }

        /**
         * Переключает данные таблицы на выбранный пункт и перестраивает столбцы величин.
         *
         * @param item пункт исследования тетради
         * @param page отображаемая страница тетради
         * @param quantities величины в порядке групп столбцов
         */
        void setPage(Notebook.Item item, Notebook.Page page,
                List<Notebook.Quantity> quantities) {
            this.item = item;
            this.page = page;
            this.quantities = quantities;
            fireTableStructureChanged();
        }

        /**
         * Проверяет наличие страницы и допустимость индекса перед обращением к списку.
         *
         * @param i индекс с нуля
         * @return строка страницы или null при отсутствии страницы либо выходе за её границы
         */
        Notebook.Line line(int i) {
            return page == null || i < 0 || i >= page.getLines().size()
                    ? null : page.getLines().get(i);
        }

        /**
         * Величина, к которой относится столбец c (c ≥ 1).
         *
         * @param c индекс столбца с нуля
         * @return Величина, к которой относится столбец c (c ≥ 1)
         */
        private Notebook.Quantity quantity(int c) {
            return quantities.get((c - 1) / 3);
        }

        /**
         * Определена ли в строке ошибка величины столбца c.
         *
         * @param l проверяемая строка тетради
         * @param c индекс столбца с нуля
         * @return true для определённой в этом режиме ошибки
         */
        private boolean defined(Notebook.Line l, int c) {
            int chosen = owner == null ? 2 : owner.getNotebook().getChosenDegree();
            return quantity(c).isDefined(l.degree(item, chosen),
                    owner == null ? InputData.Measured.RANGE : owner.getInputData().getMeasured());
        }

        /**
         * Определяет число строк, доступных компоненту JTable.
         *
         * @return число строк модели таблицы
         */
        @Override
        public int getRowCount() {
            return page == null ? 0 : page.getLines().size();
        }

        /**
         * Определяет число столбцов для текущего представления данных.
         *
         * @return число столбцов модели таблицы
         */
        @Override
        public int getColumnCount() {
            return 1 + 3 * quantities.size();
        }

        /**
         * Выбирает заголовок для указанной позиции в текущей модели.
         *
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return подпись столбца таблицы
         */
        @Override
        public String getColumnName(int c) {
            if (c == 0) {
                return item.getParameter();
            }
            Notebook.Quantity q = quantity(c);
            String name;
            switch ((c - 1) % 3) {
                case 0: name = q.getDynamicName(); break;
                case 1: name = q.getRandomName(); break;
                default: name = q.getTotalName(); break;
            }
            return name + ", " + q.getUnit();
        }

        /**
         * Проверяет возможность изменения ячейки пользователем.
         *
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return true для параметра строки и доступных в данном режиме величин
         */
        @Override
        public boolean isCellEditable(int r, int c) {
            Notebook.Line l = line(r);
            return c == 0 || l == null || defined(l, c);
        }

        /**
         * Сопоставляет индексы Swing с полями строки и готовит значение для вывода.
         *
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         * @return текст числа либо пустая строка при отсутствии значения
         */
        @Override
        public Object getValueAt(int r, int c) {
            Notebook.Line l = line(r);
            if (l == null) {
                return "";
            }
            if (c == 0) {
                return text(l.getParameter());
            }
            if (!defined(l, c)) {
                return UNDEFINED;
            }
            Notebook.Quantity q = quantity(c);
            switch ((c - 1) % 3) {
                case 0: return text(l.getDynamic(q));
                case 1: return text(l.getRandom(q));
                default: return text(l.getTotal(q));
            }
        }

        /**
         * Разбирает введённое число, обновляет строку тетради и уведомляет таблицу.
         *
         * @param value введённое число или текст, пустое значение очищает ячейку
         * @param r индекс строки с нуля, меньше числа строк модели
         * @param c индекс столбца с нуля, меньше числа столбцов модели
         */
        @Override
        public void setValueAt(Object value, int r, int c) {
            Notebook.Line l = line(r);
            if (l == null) {
                return;
            }
            Double v = parse(value);
            if (c == 0) {
                if (v != null) {
                    l.setParameter(v);
                }
            } else {
                Notebook.Quantity q = quantity(c);
                Double d = l.getDynamic(q);
                Double rnd = l.getRandom(q);
                Double t = l.getTotal(q);
                switch ((c - 1) % 3) {
                    case 0: d = v; break;
                    case 1: rnd = v; break;
                    default: t = v; break;
                }
                l.set(q, d, rnd, t);
            }
            if (c > 0 && v != null && owner != null) {
                // числа переписываются сразу после расчёта: запоминаем режим,
                // при котором они получены, чтобы в отчёт пошло ровно то,
                // что задавал обучающийся
                l.setMode(owner.getInputData());
            }
            l.setSuspicious(false);
            fireTableRowsUpdated(r, r);
            if (owner != null) {
                owner.saveJournal();
            }
        }

        /**
         * Удаляет пробелы, принимает десятичную запятую и отклоняет неконечные числа.
         *
         * @param value содержимое ячейки, null для пустого значения
         * @return число из ячейки или null при пустом либо недопустимом вводе
         */
        private static Double parse(Object value) {
            if (value == null) {
                return null;
            }
            String s = value.toString().trim().replace(',', '.').replace(" ", "");
            if (s.isEmpty()) {
                return null;
            }
            try {
                double number = Double.parseDouble(s);
                return Double.isFinite(number) ? number : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        /**
         * Форматирует значение только для показа в таблице, сохраняя точность исходного числа.
         *
         * @param v число или null при отсутствии значения
         * @return отображение числа с ограниченной точностью без округления хранимого значения
         */
        private static String text(Double v) {
            if (v == null) {
                return "";
            }
            if (v == Math.rint(v) && Math.abs(v) < 1e6) {
                return String.format(Locale.ROOT, "%.0f", v);
            }
            return String.valueOf(v);
        }

        /**
         * Форматирует значение только для показа в таблице, сохраняя точность исходного числа.
         *
         * @param v числовое значение для преобразования
         * @return отображение числа с ограниченной точностью без округления хранимого значения
         */
        private static String text(double v) {
            return text(Double.valueOf(v));
        }
    }

    /**
     * Создаёт компоненты формы «Рабочая тетрадь», задаёт компоновку и подключает события.
     * Анонимные слушатели передают событие соответствующим обработчикам формы.
     * {@link #cmbItemActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnClearActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnPlotActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnScaleActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnQuantityActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnBackActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnHelpActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnTaskActionPerformed(java.awt.event.ActionEvent)},
     * {@link #btnReportActionPerformed(java.awt.event.ActionEvent)}.
     * Код внутри защищённого блока заново формируется редактором NetBeans.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        lblItem = new javax.swing.JLabel();
        cmbItem = new javax.swing.JComboBox();
        lblFixed = new javax.swing.JLabel();
        lblDegree = new javax.swing.JLabel();
        spnDegree = new javax.swing.JSpinner();
        scrTable = new javax.swing.JScrollPane();
        pnlTableButtons = new javax.swing.JPanel();
        btnClear = new javax.swing.JButton();
        btnPlot = new javax.swing.JButton();
        pnlChart = new javax.swing.JPanel();
        pnlChartButtons = new javax.swing.JPanel();
        btnScale = new javax.swing.JToggleButton();
        btnQuantity = new javax.swing.JToggleButton();
        scrConclusion = new javax.swing.JScrollPane();
        txtConclusion = new javax.swing.JTextArea();
        lblCheck = new javax.swing.JLabel();
        btnBack = new javax.swing.JButton();
        btnHelp = new javax.swing.JButton();
        btnTask = new javax.swing.JButton();
        btnReport = new javax.swing.JButton();

        lblItem.setText("Пункт");

        cmbItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                cmbItemActionPerformed(evt);
            }
        });

        lblFixed.setText(" ");


        lblDegree.setText("Степень m из п. а");

        pnlTableButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 3));

        btnClear.setText("Стереть числа пункта");
        btnClear.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnClearActionPerformed(evt);
            }
        });

        pnlTableButtons.add(btnClear);

        btnPlot.setText("Построить график");
        btnPlot.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPlotActionPerformed(evt);
            }
        });

        pnlTableButtons.add(btnPlot);

        javax.swing.GroupLayout pnlChartLayout = new javax.swing.GroupLayout(pnlChart);
        pnlChart.setLayout(pnlChartLayout);
        pnlChartLayout.setHorizontalGroup(
            pnlChartLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 520, Short.MAX_VALUE)
        );
        pnlChartLayout.setVerticalGroup(
            pnlChartLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 280, Short.MAX_VALUE)
        );

        pnlChartButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 3));

        btnScale.setText("линейный масштаб");
        btnScale.setToolTipText("Переключить масштаб оси ошибок: логарифмический / линейный");
        btnScale.setFocusable(false);
        btnScale.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnScaleActionPerformed(evt);
            }
        });

        pnlChartButtons.add(btnScale);

        btnQuantity.setText("ошибки скорости");
        btnQuantity.setToolTipText("Переключить график: ошибки дальности / ошибки скорости");
        btnQuantity.setFocusable(false);
        btnQuantity.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnQuantityActionPerformed(evt);
            }
        });

        pnlChartButtons.add(btnQuantity);

        txtConclusion.setLineWrap(true);
        txtConclusion.setWrapStyleWord(true);
        txtConclusion.setColumns(20);
        txtConclusion.setRows(3);
        scrConclusion.setViewportView(txtConclusion);

        lblCheck.setText(" ");

        btnBack.setText("К расчёту");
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

        btnReport.setText("Сохранить отчёт");
        btnReport.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnReportActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblItem, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(cmbItem, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(lblFixed, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblDegree, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(spnDegree, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(layout.createSequentialGroup()
                        .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(scrTable, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(pnlTableButtons, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(pnlChart, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(pnlChartButtons, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)))
                    .addComponent(scrConclusion, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(lblCheck, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addGap(0, 0, Short.MAX_VALUE)
                        .addComponent(btnBack, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnTask, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnHelp, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnReport, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblItem)
                    .addComponent(cmbItem))
                .addComponent(lblFixed)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblDegree)
                    .addComponent(spnDegree))
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(scrTable, 173, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(pnlTableButtons, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(pnlChart, 173, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(pnlChartButtons, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addComponent(scrConclusion, javax.swing.GroupLayout.PREFERRED_SIZE, 60, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addComponent(lblCheck)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnBack)
                    .addComponent(btnTask)
                    .addComponent(btnHelp)
                    .addComponent(btnReport)))
        );
    }// </editor-fold>//GEN-END:initComponents

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnBack;
    private javax.swing.JButton btnClear;
    private javax.swing.JButton btnHelp;
    private javax.swing.JButton btnPlot;
    private javax.swing.JToggleButton btnQuantity;
    private javax.swing.JButton btnReport;
    private javax.swing.JToggleButton btnScale;
    private javax.swing.JButton btnTask;
    private javax.swing.JComboBox cmbItem;
    private javax.swing.JLabel lblCheck;
    private javax.swing.JLabel lblDegree;
    private javax.swing.JLabel lblFixed;
    private javax.swing.JLabel lblItem;
    private javax.swing.JPanel pnlChart;
    private javax.swing.JPanel pnlChartButtons;
    private javax.swing.JPanel pnlTableButtons;
    private javax.swing.JScrollPane scrConclusion;
    private javax.swing.JScrollPane scrTable;
    private javax.swing.JSpinner spnDegree;
    private javax.swing.JTextArea txtConclusion;
    // End of variables declaration//GEN-END:variables
}
