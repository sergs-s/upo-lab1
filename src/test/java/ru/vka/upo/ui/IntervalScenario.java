package ru.vka.upo.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.table.TableModel;
import ru.vka.upo.core.ErrorRow;
import ru.vka.upo.core.Processor;
import ru.vka.upo.core.Realization;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Settings;

/**
 * Проверка реальных панелей и диалогов с отключённым журналом во временной папке.
 * Запускается только с ключом --isolated в рабочем каталоге без действующего журнала.
 *
 * @author ssv
 */
public final class IntervalScenario {
    private static int checks;
    private static Throwable failure;

    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private IntervalScenario() {
    }

    /**
     * Воспроизводит смену числа выборок и проверяет связанные экраны Swing на изолированных данных.
     *
     * @param args требуется один ключ --isolated для запуска во временном каталоге
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     * @throws IllegalStateException если каталог не изолирован или журнал включён
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !"--isolated".equals(args[0])) {
            Path dir = Files.createTempDirectory("interval-scenario");
            Path settings = dir.resolve("settings.properties");
            Files.write(settings, ("test.journal=false\nwindow.fullscreen=false\n"
                    + "notebook.transfer=true\nerror.mode=anchor\n").getBytes(StandardCharsets.UTF_8));
            String shots = System.getProperty("zoom.shots", "");
            String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
            int code = new ProcessBuilder(java, "-Dzoom.shots=" + shots, "-cp", System.getProperty("java.class.path"),
                    IntervalScenario.class.getName(), "--isolated").directory(dir.toFile())
                    .inheritIO().start().waitFor();
            Files.deleteIfExists(settings);
            Files.deleteIfExists(dir.resolve("test.csv"));
            Files.deleteIfExists(dir);
            System.exit(code);
        }
        if (!new File(".").getCanonicalFile().getName().startsWith("interval-scenario")
                || Settings.journal()) {
            throw new IllegalStateException("Нужна временная папка без журнала");
        }
        SwingUtilities.invokeAndWait(() -> {
            try {
                run();
                System.out.println("Проверок интерфейса пройдено: " + checks);
            } catch (Throwable t) {
                failure = t;
                t.printStackTrace();
            } finally {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
            }
        });
        System.exit(failure == null ? 0 : 1);
    }

    /**
     * Фиксирует расположение панелей тетради в единой системе координат.
     *
     * @param notebook рабочая тетрадь обучающегося
     * @return прямоугольники элементов тетради в общей системе координат для сравнения до и после
     *     построения
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static List<java.awt.Rectangle> notebookBounds(NotebookPanel notebook) throws Exception {
        SwingUtilities.getWindowAncestor(notebook).validate();
        List<java.awt.Rectangle> bounds = new java.util.ArrayList<>();
        for (String id : new String[]{"scrTable", "pnlChart", "btnPlot", "btnScale", "scrConclusion"}) {
            Component c = (Component) field(notebook, id);
            bounds.add(SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), notebook));
        }
        return bounds;
    }

    /**
     * Прерывает сценарий при нарушении проверяемого условия.
     *
     * @param ok true при успешном выполнении проверки
     * @param what наименование проверяемого условия
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    /**
     * Читает внутреннее состояние формы для проверки без расширения её рабочего интерфейса.
     *
     * @param o объект проверяемой формы
     * @param name имя поля в классе формы
     * @return значение поля тестируемого объекта, полученное через отражение
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     */
    static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    /**
     * Находит кнопку формы по имени и вызывает её действие.
     *
     * @param o объект проверяемой формы
     * @param name имя элемента
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     */
    private static void click(Object o, String name) throws Exception {
        ((JButton) field(o, name)).doClick(0);
    }

    /**
     * Получает надпись из компонента по имени поля.
     *
     * @param o объект проверяемой формы
     * @param name имя элемента
     * @return текст метки формы для проверки подписи
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     */
    private static String label(Object o, String name) throws Exception {
        return ((JLabel) field(o, name)).getText();
    }

    /**
     * Выполняет в Swing переходы между вводом, результатами, тетрадью и сводкой.
     *
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static void run() throws Exception {
        MainFrame f = new MainFrame();
        f.setVisible(true);
        navigation(f, field(f, "loginPanel"), null, "btnEnter");
        f.showCard(MainFrame.CARD_INPUT);
        Object input = field(f, "inputPanel");
        navigation(f, input, "btnBack", "btnCompute");
        JTextField step = (JTextField) field(input, "txtStep");
        JButton compute = (JButton) field(input, "btnCompute");
        JTextField interval = (JTextField) field(input, "txtInterval");
        interval.setText("60");
        step.setText("1,26");
        check(!compute.isEnabled() && !((JButton) field(input, "btnTeacherBack")).isEnabled()
                && ((JTextArea) field(input, "txtMessages")).getText().contains("1,25"),
                "Предел при интервале 60 с");
        step.setText("1,25");
        check(compute.isEnabled(), "Равенство при интервале 60 с");
        interval.setText("180");
        step.setText("3,75001");
        check(!compute.isEnabled() && ((JTextArea) field(input, "txtMessages")).getText().contains("3,75"),
                "Предел шага на основном экране");
        step.setText("3,75");
        check(compute.isEnabled(), "Равенство основному пределу");
        step.setText("0,1");
        compute.doClick(0);
        Object results = field(f, "resultsPanel");
        JTable table = (JTable) field(results, "table");
        check(table.isShowing() && table.getRowCount() == 5, "Пять строк");
        navigation(f, results, "btnBack", "btnNotebook");
        ZoomCheck.results(f, results, table);
        ModeParamsPanel other = new ModeParamsPanel();
        InputData shortInterval = new InputData();
        shortInterval.setInterval(60);
        other.setBase(shortInterval);
        JTextField otherStep = (JTextField) field(other, "txtStep");
        otherStep.setText("1,26");
        check(!other.getOkButton().isEnabled() && label(other, "lblAveragingValue").contains("1,25"),
                "Другой интервал в диалоге");
        otherStep.setText("1,25");
        check(other.getOkButton().isEnabled(), "Допустимый предельный шаг в диалоге");
        table.setRowSelectionInterval(4, 4);
        change(results, "1");
        check(table.getRowCount() == 3 && table.getSelectedRow() == 0
                && label(f, "lblStatus").contains("Строки 5 больше нет"), "5 → 3");
        table.setRowSelectionInterval(2, 2);
        check(((Realization) field(results, "lastRealization")).getWindowStart() == 132, "График строки 3");
        Notebook.Page page = f.getNotebook().page(Notebook.Item.B);
        transfer(results, 3);
        check(!page.hasEntries(), "Перенос третьей строки запрещён");
        transfer(results, 1);
        check(page.hasEntries(), "Перенос первой строки");
        change(results, "3,75");
        check(table.getRowCount() == 1 && label(f, "lblStatus").contains("Строки 3 больше нет")
                && ((ErrorRow) field(results, "lastRow")).getTime() == 90, "3 → 1");
        transfer(results, 1);
        check(page.getSourceRow() == 1, "Единственная выборка");
        change(results, "0,1");
        check(table.getRowCount() == 5 && table.getSelectedRow() == 0, "1 → 5");
        table.setRowSelectionInterval(2, 2);
        transfer(results, 1);
        f.showCard(MainFrame.CARD_NOTEBOOK);
        NotebookPanel notebook = f.getNotebookPanel();
        navigation(f, notebook, "btnBack", null);
        ((JComboBox<?>) field(notebook, "cmbItem")).setSelectedItem(Notebook.Item.B);
        List<java.awt.Rectangle> beforePlot = notebookBounds(notebook);
        click(notebook, "btnPlot");
        check(beforePlot.equals(notebookBounds(notebook)), "Построение графика не сдвигает элементы тетради");
        check(label(notebook, "lblCheck").trim().isEmpty(), "Сверка тетради");
        JTable cells = (JTable) field(notebook, "table");
        for (int i = 0; i < cells.getRowCount(); i++) {
            for (int j = 1; j < cells.getColumnCount(); j++) {
                String raw = cells.getValueAt(i, j).toString();
                if (raw.isEmpty() || raw.equals("–")) continue;
                JLabel shown = (JLabel) cells.prepareRenderer(cells.getCellRenderer(i, j), i, j);
                check(shown.getText().equals(String.format(java.util.Locale.ROOT, "%.4g",
                        Double.parseDouble(raw))), "Четыре значащие цифры");
                check(raw.equals(cells.getValueAt(i, j)), "Точность числа в модели");
            }
        }
        ZoomCheck.chart(notebook.getChart(), "notebook");
        page.setSourceRow(5);
        notebook.onShown();
        click(notebook, "btnPlot");
        check(label(notebook, "lblCheck").trim().isEmpty(),
                "Прежний номер источника не влияет на сверку");
        checkReport(f);
        int edited = page.getLines().indexOf(page.lineFor(0.1));
        String original = cells.getValueAt(edited, 1).toString();
        check(!original.isEmpty(), "Перенесено значение для шага 0,1");
        cells.setValueAt("999999", edited, 1);
        click(notebook, "btnPlot");
        check(label(notebook, "lblCheck").contains("Проверьте"), "Сверка ручного ввода");
        cells.setValueAt(original, edited, 1);
        click(notebook, "btnPlot");
        check(label(notebook, "lblCheck").trim().isEmpty(), "После исправления предупреждение снято");
        notebook.store();
        f.showCard(MainFrame.CARD_RESULT);
        check(label(results, "lblMode").contains("M0 = 25"), "Показ фактического M0");
        teacher(f);
        exitPosition(f);
    }

    /**
     * Проверяет неизменность положения кнопки выхода относительно правого нижнего угла.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static void exitPosition(MainFrame f) throws Exception {
        JButton exit = (JButton) field(f, "btnExit");
        java.awt.Point margin = null;
        for (int width : new int[]{1000, 1280, 1920}) {
            f.setSize(width, width == 1000 ? 640 : width == 1280 ? 760 : 1080);
            for (String card : new String[]{MainFrame.CARD_LOGIN, MainFrame.CARD_WELCOME,
                    MainFrame.CARD_TEST, MainFrame.CARD_INPUT, MainFrame.CARD_RESULT,
                    MainFrame.CARD_NOTEBOOK, MainFrame.CARD_TEACHER}) {
                f.showCard(card);
                for (String status : new String[]{"", String.join("", java.util.Collections.nCopies(80, "Статус "))}) {
                    f.setStatus(status);
                    f.validate();
                    java.awt.Point gap = new java.awt.Point(f.getContentPane().getWidth() - exit.getX()
                            - exit.getWidth(), f.getContentPane().getHeight() - exit.getY() - exit.getHeight());
                    if (margin == null) margin = gap;
                    check(exit.isShowing() && margin.equals(gap) && gap.x >= 0 && gap.x < 50
                            && gap.y >= 0 && gap.y < 50, "Положение выхода " + card + " " + width);
                }
            }
        }
        System.out.println("Выход, отступы справа и снизу: " + margin);
    }

    /**
     * Проверяет расположение и доступность переходов текущей страницы.
     *
     * @param f главное окно проверяемого сеанса
     * @param panel панель, с которой выполняется действие
     * @param back имя кнопки возврата либо null
     * @param forward имя кнопки перехода вперёд либо null
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static void navigation(MainFrame f, Object panel, String back, String forward)
            throws Exception {
        f.validate();
        for (String name : new String[] {back, forward}) {
            if (name == null) continue;
            JButton b = (JButton) field(panel, name);
            java.awt.Point at = SwingUtilities.convertPoint(b, 0, 0, f);
            int top = SwingUtilities.convertPoint((Component) panel, 0, 0, f).y;
            check(b.isShowing() && b.getIcon() != null && b.getText().equals(b.getToolTipText())
                    && at.y + b.getHeight() <= top, "Переход под заголовком " + name);
            check(name.equals(back) ? at.x < f.getWidth() / 2 : at.x > f.getWidth() / 2,
                    "Направление перехода " + name);
        }
    }

    /**
     * Проверяет сформированный отчёт и отсутствие устаревшего номера строки.
     *
     * @param frame проверяемое главное окно
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static void checkReport(MainFrame frame) throws Exception {
        Path file = Files.createTempFile(java.nio.file.Paths.get("."), "report-", ".docx");
        try {
            ru.vka.upo.report.Report.write(file, frame.getStudent(), frame.getInputData(),
                    frame.getNotebook(), null, null);
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile());
                    java.io.InputStream in = zip.getInputStream(zip.getEntry("word/document.xml"))) {
                String text = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder().parse(in).getDocumentElement().getTextContent();
                check(text.contains("Условия:") && !text.contains("из строки"),
                        "В отчёте есть условия опыта без номера строки");
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /**
     * Воспроизводит попытку переноса из указанной строки результатов в тетрадь.
     *
     * @param panel панель, с которой выполняется действие
     * @param number номер исходной строки результатов
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     */
    private static void transfer(Object panel, int number) throws Exception {
        JTable table = (JTable) field(panel, "table");
        Object model = table.getModel();
        Method row = model.getClass().getDeclaredMethod("row", int.class);
        row.setAccessible(true);
        Method transfer = panel.getClass().getDeclaredMethod("transfer", Notebook.Item.class, ErrorRow.class);
        transfer.setAccessible(true);
        transfer.invoke(panel, Notebook.Item.B, row.invoke(model, number - 1));
    }

    /**
     * True при сохранении нового пароля.
     *
     * @param results панель результатов расчёта
     * @param value новый шаг измерений в виде текста
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void change(Object results, String value) throws Exception {
        SwingUtilities.invokeLater(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof ModeParamsDialog && w.isShowing()) {
                    try {
                        ModeParamsPanel p = (ModeParamsPanel) field(w, "panel");
                        JTextField step = (JTextField) field(p, "txtStep");
                        step.setText("3,76");
                        check(!p.getOkButton().isEnabled() && label(p, "lblAveragingValue").contains("3,75"),
                                "Предел в диалоге");
                        step.setText(value);
                        check(p.getOkButton().isEnabled(), "Допустимый шаг " + value);
                        p.getOkButton().doClick(0);
                    } catch (Throwable e) {
                        failure = e;
                    } finally {
                        w.dispose();
                    }
                }
            }
        });
        click(results, "btnModeParams");
        if (failure != null) {
            throw new AssertionError(failure);
        }
    }

    /**
     * Ищет диалог выбора файла при обходе дерева компонентов.
     *
     * @param c контейнер для обхода дочерних компонентов
     * @return диалог выбора файла среди компонентов либо null
     */
    private static JFileChooser chooser(Container c) {
        if (c instanceof JFileChooser) {
            return (JFileChooser) c;
        }
        for (Component child : c.getComponents()) {
            if (child instanceof Container) {
                JFileChooser found = chooser((Container) child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Проверяет расчёт преподавателя и открытие сводки.
     *
     * @param f главное окно проверяемого сеанса
     * @throws Exception при ошибке подготовки или выполнения сценария IntervalScenario в тестовой среде
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void teacher(MainFrame f) throws Exception {
        f.showCard(MainFrame.CARD_TEACHER);
        TeacherPanel teacher = (TeacherPanel) field(f, "teacherPanel");
        InputData d = new InputData();
        teacher.setManualData(d);
        TableModel model = (TableModel) field(teacher, "model");
        d.setInterval(3);
        d.setStep(0.05);
        teacher.setManualData(d);
        click(teacher, "btnCompute");
        check(model.getRowCount() > 0 && label(f, "lblStatus").contains("Пропущены"),
                "Непоместившиеся сочетания пропущены");
        click(teacher, "btnCharts");
        check(label(f, "lblStatus").contains("Нельзя выбрать степень"),
                "Без пункта а не подставляется произвольная степень");
        d.setInterval(180);
        d.setStep(0.1);
        teacher.setManualData(d);
        for (Processor.Mode mode : Processor.Mode.values()) {
            ((JComboBox<?>) field(teacher, "cmbMode")).setSelectedItem(mode);
            click(teacher, "btnCompute");
            int total = 0;
            for (Notebook.Item item : Notebook.Item.values()) {
                for (double v : item.getDefaults()) {
                    InputData data = item.apply(d, v, 2, true);
                    total += Processor.rowCount(data, mode);
                }
            }
            check(total == model.getRowCount() && (mode == Processor.Mode.LEGACY || total == 85),
                    "Расчёт преподавателя " + mode + " " + total);
            System.out.println(mode.name() + ": строк преподавателя " + total);
        }
        ((JComboBox<?>) field(teacher, "cmbMode")).setSelectedItem(Processor.Mode.ANCHOR);
        check(model.getRowCount() == 0, "После смены режима старые числа не экспортируются");
        click(teacher, "btnCompute");
        File csv = new File("test.csv").getAbsoluteFile();
        Timer timer = new Timer(100, event -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w instanceof JDialog) {
                    JFileChooser fc = chooser(w);
                    if (fc != null) {
                        fc.setSelectedFile(csv);
                        fc.approveSelection();
                    }
                }
            }
        });
        timer.start();
        click(teacher, "btnSave");
        timer.stop();
        List<String> lines = Files.readAllLines(csv.toPath(), StandardCharsets.UTF_8);
        check(lines.size() == 86, "CSV: 85 строк и шапка");
        for (int i = 0; i < model.getRowCount(); i++) {
            String[] cells = lines.get(i + 1).split(";", -1);
            check(cells.length == model.getColumnCount(), "Столбцы CSV");
            for (int c = 0; c < cells.length; c++) {
                check(cells[c].equals(model.getValueAt(i, c).toString().replace('.', ',')),
                        "CSV, строка " + i + ", столбец " + c);
            }
        }
        click(teacher, "btnCharts");
        for (Window w : Window.getWindows()) {
            if (w instanceof SummaryFrame && w.isShowing()) {
                Map<?, ?> data = (Map<?, ?>) field(w, "computed");
                for (Notebook.Item item : Notebook.Item.values()) {
                    check(((List<?>) data.get(item)).size() == 5, "Сводка " + item);
                }
                ZoomCheck.summary(w);
                w.dispose();
                return;
            }
        }
        throw new AssertionError("Сводка не открылась");
    }
}
