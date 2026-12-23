package ru.vka.upo.ui;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;
import javax.swing.*;
import ru.vka.upo.core.Realization;
import static ru.vka.upo.ui.IntervalScenario.field;

/**
 * Запускается из IntervalScenario. Для снимков указать -Dzoom.shots=папка.
 * Получает компоненты уже созданного тестового окна и моделирует события мыши в потоке Swing.
 *
 * @author ssv
 */
final class ZoomCheck {
    private static int checks;
    private static int charts;

    /**
     * Прерывает сценарий при нарушении проверяемого условия.
     *
     * @param ok true при успешном выполнении проверки
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Масштаб, проверка " + (checks + 1));
        checks++;
    }

    /**
     * Сохраняет контрольный снимок компонента при включённой записи снимков.
     *
     * @param c компонент интерфейса
     * @param name имя серии снимков
     * @throws Exception при ошибке подготовки или выполнения сценария ZoomCheck в тестовой среде
     */
    private static void shot(Component c, String name) throws Exception {
        BufferedImage image = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        c.printAll(g);
        g.dispose();
        String dir = System.getProperty("zoom.shots", "");
        if (!dir.isEmpty() && name != null) ImageIO.write(image, "png", new File(dir, name + ".png"));
    }

    /**
     * Передаёт графику событие колеса и сверяет признак его обработки.
     *
     * @param p компонент интерфейса
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param n число делений колеса с учётом направления
     * @param used ожидаемый признак обработки события
     */
    private static void wheel(Component p, int x, int y, double n, boolean used) {
        MouseWheelEvent e = new MouseWheelEvent(p, MouseWheelEvent.MOUSE_WHEEL,
                System.currentTimeMillis(), 0, x, y, x, y, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, (int) n, n);
        p.dispatchEvent(e);
        check(e.isConsumed() == used);
    }

    /**
     * Воспроизводит нажатие, перетаскивание поля и отпускание указателя.
     *
     * @param p панель масштабируемого графика
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param dx горизонтальное перемещение в пикселях
     * @param dy вертикальное перемещение в пикселях
     */
    private static void drag(ZoomPanel p, int x, int y, int dx, int dy) {
        long now = System.currentTimeMillis();
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, now, MouseEvent.BUTTON1_DOWN_MASK,
                x, y, 1, false, MouseEvent.BUTTON1));
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_DRAGGED, now, MouseEvent.BUTTON1_DOWN_MASK,
                x + dx, y + dy, 0, false, MouseEvent.NOBUTTON));
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_RELEASED, now, 0,
                x + dx, y + dy, 1, false, MouseEvent.BUTTON1));
    }

    /**
     * Фиксирует независимые состояния обеих осей для сравнения после действия.
     *
     * @param p панель масштабируемого графика
     * @return начала и протяжённости видимых интервалов X и Y в долях полного обзора
     */
    private static double[] view(ZoomPanel p) {
        return new double[]{p.horizontal.start, p.horizontal.span, p.vertical.start, p.vertical.span};
    }

    /**
     * Проверяет независимое увеличение осей, перемещение, ограничения и сброс.
     *
     * @param p панель масштабируемого графика
     * @throws Exception при ошибке подготовки или выполнения сценария ZoomCheck в тестовой среде
     */
    private static void exercise(ZoomPanel p) throws Exception {
        shot(p, null);
        Rectangle r = p.plot;
        System.out.println(p.getClass().getSimpleName() + " " + p.getSize() + " " + r);
        check(!r.isEmpty());
        check(p.getComponent(4).getBounds().getMaxX() < r.x && p.getComponent(4).getY() > r.getMaxY());
        for (int i = 0; i < 2; i++) {
            check(p.getComponent(i).getX() > r.getCenterX() && p.getComponent(i).getY() > r.getMaxY());
            check(p.getComponent(i + 2).getX() < r.x && p.getComponent(i + 2).getY() < r.y);
        }
        ZoomPanel.Axis x = p.horizontal, y = p.vertical;
        int a = r.x + r.width / 3, b = r.y + r.height / 3;
        wheel(p, a, 1, -1, false);
        wheel(p, r.x, b, -1, true);
        check(x.span == 1 && y.span < 1);
        p.resetZoom();
        wheel(p, a, r.y + r.height, -1, true);
        check(x.span < 1 && y.span == 1);
        p.resetZoom();
        wheel(p, a, r.y + r.height + 10, -.5, true);
        check(x.span < 1 && x.span > .8 && y.span == 1);
        wheel(p, r.x - 10, b, -2, true);
        check(Math.abs(y.span - .64) < 1e-9);
        wheel(p, a, b, 100, true);
        check(x.span == 1 && y.span == 1 && x.start == 0 && y.start == 0);
        for (int i = 0; i < 5; i++) {
            JButton button = (JButton) p.getComponent(i);
            check(button.isVisible() && p.contains(button.getLocation()));
            button.doClick(0);
            if (i == 0) check(x.span == .8 && y.span == 1);
            if (i == 2) check(y.span == .8 && x.span == 1);
            if (i == 1 || i >= 3) check(x.span == 1 && y.span == 1);
        }
        wheel(p, a, b, -100, true);
        check(x.span == 1.0 / 128 && y.span == x.span);
        ((JButton) p.getComponent(4)).doClick(0);
        check(x.span == 1 && y.span == 1);
        for (int i = 0; i < 3; i++) {
            a += 3;
            b += 2;
            double fx = (a - r.x) / (double) r.width;
            double fy = 1 - (b - r.y) / (double) r.height;
            boolean log = p instanceof ChartView && ((ChartView) p).isLogY();
            double vx = x.value(1, 100, log, fx), vy = y.value(1, 100, log, fy);
            wheel(p, a, b, -1, true);
            check(Math.abs(pixel(x, vx, log) - fx) * r.width <= 1);
            check(Math.abs(pixel(y, vy, log) - fy) * r.height <= 1);
        }
        double[] before = view(p);
        drag(p, r.x - 5, b, 8, 4);
        check(Arrays.equals(before, view(p)));
        drag(p, a, b, 8, 4);
        check(Math.abs((before[0] - x.start) * r.width / x.span - 8) < 1e-6);
        check(Math.abs((y.start - before[2]) * r.height / y.span - 4) < 1e-6);
        check(x.span == before[1] && y.span == before[3]);
        drag(p, a, b, 2 * r.width, -2 * r.height);
        check(x.start == 0 && y.start == 0);
        drag(p, a, b, -2 * r.width, 2 * r.height);
        check(x.start == 1 - x.span && y.start == 1 - y.span);
        p.resetZoom();
        wheel(p, a, b, -3, true);
        drag(p, a, b, 5, 3);
    }

    /**
     * Переводит значение в координату рисунка с учётом выбранного вида шкалы.
     *
     * @param axis видимый диапазон проверяемой оси
     * @param v значение на оси, положительное при логарифмической шкале
     * @param log true для логарифмической шкалы
     * @return положение значения на шкале для проверки неподвижности точки при увеличении
     */
    private static double pixel(ZoomPanel.Axis axis, double v, boolean log) {
        return ((log ? Math.log10(v) / 2 : (v - 1) / 99) - axis.start) / axis.span;
    }

    /**
     * Считывает ячейки в порядке их отображения для последующего сравнения.
     *
     * @param t таблица, для которой оформляется ячейка
     * @return представление содержимого таблицы для обнаружения изменений при масштабировании
     */
    private static String tableText(JTable t) {
        StringBuilder s = new StringBuilder().append(t.getSelectedRow());
        for (int i = 0; i < t.getRowCount(); i++)
            for (int j = 0; j < t.getColumnCount(); j++) s.append('|').append(t.getValueAt(i, j));
        return s.toString();
    }

    /**
     * Проверяет масштабирование графиков результатов с сохранением таблицы и реализации шума.
     *
     * @param f главное окно проверяемого сеанса
     * @param results панель результатов расчёта
     * @param table таблица результатов
     * @throws Exception при ошибке подготовки или выполнения сценария ZoomCheck в тестовой среде
     */
    static void results(MainFrame f, Object results, JTable table) throws Exception {
        FitView fit = (FitView) field(results, "fit");
        ErrorView errors = (ErrorView) field(results, "errors");
        Realization data = (Realization) field(results, "lastRealization");
        check(!errors.isShowing());
        ((JButton) field(results, "btnErrors")).doClick(0);
        JDialog dialog = (JDialog) field(results, "errorDialog");
        check(dialog.isShowing() && SwingUtilities.getWindowAncestor(errors) == dialog);
        shot(dialog, "errors");
        double[] noise = data.getMeasured().clone();
        String before = tableText(table);
        for (int w : new int[] {1000, 1920}) {
            f.setSize(w, w == 1000 ? 640 : 1080);
            f.validate();
            if (w == 1920) check(fit.horizontal.span < 1 && errors.vertical.span < 1);
            fit.resetZoom();
            errors.resetZoom();
            JViewport viewport = (JViewport) ((Component) results).getParent();
            viewport.doLayout();
            ((Container) results).doLayout();
            viewport.doLayout();
            f.validate();
            viewport.setViewPosition(new Point(0, 0));
            shot(f, null);
            f.validate();
            shot(f, "results" + w);
            if (w == 1000) {
                int old = viewport.getViewPosition().y;
                wheel(fit, 140, 2, 1, false);
                check(viewport.getViewSize().height <= viewport.getHeight() || viewport.getViewPosition().y > old);
                viewport.setViewPosition(new Point(0, old));
            }
            Component left = ((Component) field(results, "geometry")).getParent();
            Component right = fit.getParent();
            check(left.getY() == right.getY() && left.getHeight() == right.getHeight());
            Component flight = (Component) field(results, "geometry");
            check(flight.getY() == fit.getY() && flight.getHeight() == fit.getHeight()
                    && Math.abs(flight.getWidth() - fit.getWidth()) <= 1);
            check(((JButton) field(results, "btnModeParams")).getX()
                    < ((JButton) field(results, "btnErrors")).getX());
            JToggleButton flat = (JToggleButton) field(results, "flat");
            JToggleButton spatial = (JToggleButton) field(results, "spatial");
            JToggleButton expand = (JToggleButton) field(results, "expand");
            Flight3D scene = (Flight3D) field(results, "space");
            check(flat.isSelected() && flight.isShowing());
            Dimension area = flight.getSize();
            spatial.doClick(0);
            f.validate();
            shot(f, "flight3D" + w);
            check(scene.isShowing() && scene.getSize().equals(area));
            expand.doClick(0);
            f.validate();
            check(scene.getWidth() > area.width && scene.getHeight() > area.height);
            shot(f, "flightLarge" + w);
            flat.doClick(0);
            f.validate();
            check(!expand.isSelected() && flight.isShowing() && flight.getSize().equals(area));
            check(data == field(results, "lastRealization") && before.equals(tableText(table)));
            exercise(fit);
            check(errors.horizontal.span == 1);
            exercise(errors);
            viewport.setViewPosition(new Point(0, 0));
            shot(f, "zoom" + w);
            check(data == field(results, "lastRealization") && Arrays.equals(noise, data.getMeasured()));
            check(before.equals(tableText(table)));
        }
        wheel(errors, errors.plot.x + 20, errors.plot.y + 20, -1, true);
        double[] fitView = view(fit), errorView = view(errors);
        ((JToggleButton) field(results, "spatial")).doClick(0);
        Flight3D flight3D = (Flight3D) field(results, "space");
        wheel(flight3D, 120, 70, -2, true);
        double zoom = (Double) field(flight3D, "zoom");
        check(zoom > 1);
        for (int row : new int[]{1, 4, 0}) {

            table.setRowSelectionInterval(row, row);
            check((Double) field(flight3D, "time") == ((ru.vka.upo.core.ErrorRow) field(results, "lastRow")).getTime());
            check((Double) field(flight3D, "zoom") == zoom);
            shot(fit, null);
            shot(errors, null);
            check(((JLabel) field(results, "errorDetails")).getText().contains("Строка " + (row + 1) + " "));
            check(Arrays.equals(fitView, view(fit)) && Arrays.equals(errorView, view(errors)));
            check(Math.abs(((Realization) field(results, "lastRealization")).getWindowStart() - row * 43.8) < 1e-6);
        }
        f.showCard(MainFrame.CARD_INPUT);
        check(!dialog.isShowing());
        Object input = field(f, "inputPanel");
        JSpinner degree = (JSpinner) field(input, "spnDegree");
        degree.setValue(2);
        ((JButton) field(input, "btnCompute")).doClick(0);
        check(fit.horizontal.span == 1 && errors.vertical.span == 1);
        fit.show((Realization) field(results, "lastRealization"), true);
        exercise(fit);
        ((JButton) field(results, "btnErrors")).doClick(0);
        errors.show((ru.vka.upo.core.ErrorProfile) field(errors, "profile"), true);
        exercise(errors);
        fit.show(null);
        errors.showUnavailable("Нет данных");
        for (ZoomPanel panel : new ZoomPanel[] {fit, errors, new ChartView()}) {
            panel.setSize(320, 200);
            shot(panel, null);
            check(!panel.getComponent(0).isVisible());
            wheel(panel, 100, 100, -1, false);
        }
        f.setSize(1200, 760);
        f.validate();
        f.showCard(MainFrame.CARD_INPUT);
        degree.setValue(0);
        ((JButton) field(input, "btnCompute")).doClick(0);
        table.setRowSelectionInterval(0, 0);
    }

    /**
     * Проверяет график исследования при переключении шкал и экспорте.
     *
     * @param c график исследуемой зависимости
     * @param name имя серии снимков
     * @throws Exception при ошибке подготовки или выполнения сценария ZoomCheck в тестовой среде
     */
    static void chart(ChartView c, String name) throws Exception {
        if (c.getWidth() == 0) c.setSize(520, 300);
        boolean original = c.isLogY();
        for (boolean log : new boolean[] {true, false}) {
            c.setLogY(log);
            check(c.vertical.span == 1 && c.horizontal.span == 1);
            shot(c, name + log);
            int[] full = pixels(c);
            exercise(c);
            shot(c, name + log + "-zoom");
            double span = c.horizontal.span;
            check(Arrays.equals(full, pixels(c)) && span < 1 && span == c.horizontal.span);
        }
        c.setLogY(original);
    }

    /**
     * Получает экспорт графика фиксированного размера независимо от экранного увеличения.
     *
     * @param c график исследуемой зависимости
     * @return пиксели экспортированного графика размером 760 на 420 для точного сравнения
     */
    private static int[] pixels(ChartView c) {
        return c.image(760, 420).getRGB(0, 0, 760, 420, null, 0, 760);
    }

    /**
     * Проверяет управление графиками в сводке преподавателя.
     *
     * @param container контейнер для поиска графиков
     * @throws Exception при ошибке подготовки или выполнения сценария ZoomCheck в тестовой среде
     */
    static void summary(Container container) throws Exception {
        for (Component child : container.getComponents()) {
            if (child instanceof ChartView) chart((ChartView) child, "summary" + ++charts);
            else if (child instanceof Container) summary((Container) child);
        }
        if (container instanceof SummaryFrame) {
            check(charts >= 4);
            System.out.println("ZoomCheck: " + checks + ", charts: " + charts);
        }
    }
}
