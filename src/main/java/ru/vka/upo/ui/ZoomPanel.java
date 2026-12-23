package ru.vka.upo.ui;

import java.awt.*;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Locale;
import javax.swing.*;

/**
 * Независимые видимые доли осей в координатах выбранной шкалы.
 * Состояние видимой области принадлежит отдельному графику. Координаты наведения вычисляются по
 * текущим границам его поля.
 * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
 *
 * @author ssv
 */
abstract class ZoomPanel extends JPanel {
    /**
     * Видимая часть одной координатной оси. Хранит масштаб и смещение независимо от второй оси.
     *
     * @author ssv
     */
    static final class Axis {
        double start;
        double span = 1;

        /**
         * Сдвигает видимый диапазон в пределах полного обзора.
         *
         * @param delta относительное смещение видимой области
         */
        void pan(double delta) {
            start = Math.max(0, Math.min(1 - span, start + delta * span));
        }

        /**
         * Меняет масштаб от полного обзора до увеличения в 128 раз, удерживая под указателем опорное значение.
         *
         * @param turns поворот колеса в делениях, отрицательный для увеличения
         * @param at положение опорной точки в долях видимой области
         */
        void zoom(double turns, double at) {
            double next = Math.max(1.0 / 128, Math.min(1, span * Math.pow(1.25, turns)));
            if (next > 1 - 1e-12) next = 1;
            start = Math.max(0, Math.min(1 - next, start + (span - next) * at));
            span = next;
        }

        /**
         * Восстанавливает значение по положению на видимой части шкалы.
         *
         * @param lo нижняя граница, для логарифмической шкалы положительная
         * @param hi верхняя граница полного диапазона, больше нижней
         * @param log true для логарифмической шкалы
         * @param fraction относительная позиция на интервале от 0 до 1
         * @return координата данных на заданной доле видимого интервала с учётом типа шкалы
         */
        double value(double lo, double hi, boolean log, double fraction) {
            double f = start + span * fraction;
            if (f == 0) return lo;
            if (f == 1) return hi;
            return log ? Math.pow(10, Math.log10(lo) + f * (Math.log10(hi) - Math.log10(lo)))
                    : lo + f * (hi - lo);
        }
    }

    final Axis horizontal = new Axis();
    final Axis vertical = new Axis();
    final Rectangle plot = new Rectangle();
    private Rectangle unitBounds = new Rectangle();
    private Rectangle timeBounds = new Rectangle();
    private final JButton xp = button("+", horizontal, -1);
    private final JButton xm = button("−", horizontal, 1);
    private final JButton yp = button("+", vertical, -1);
    private final JButton ym = button("−", vertical, 1);
    private final JButton reset = button("Сброс", null, 0);

    private Point grip;

    /**
     * Завершает захват графика и восстанавливает курсор.
     */
    private void releaseGrip() {
        grip = null;
        setCursor(null);
    }

    /**
     * Подключает управление масштабом и перетаскиванием, оставляя размещение кнопок геометрии графика.
     */
    ZoomPanel() {
        setLayout(null);
        addMouseWheelListener(this::wheel);
        setToolTipText("<html>Колесо над осью меняет её масштаб, внутри графика — оба масштаба."
                + "<br>Чтобы сдвинуть увеличенный график, удерживайте левую кнопку мыши.</html>");
        MouseAdapter drag = new MouseAdapter() {
            /**
             * Запоминает начальную точку перетаскивания при нажатии кнопки мыши.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && plot.contains(e.getPoint())
                        && (horizontal.span < 1 || vertical.span < 1)) {
                    grip = e.getPoint();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
            }

            /**
             * Сдвигает видимые диапазоны по перемещению мыши внутри графика.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseDragged(MouseEvent e) {
                if (grip == null || plot.isEmpty()) return;
                horizontal.pan((grip.x - e.getX()) / (double) plot.width);
                vertical.pan((e.getY() - grip.y) / (double) plot.height);
                grip = e.getPoint();
                repaint();
            }

            /**
             * Завершает перетаскивание и освобождает захват указателя.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) releaseGrip();
            }
        };
        addMouseListener(drag);
        addMouseMotionListener(drag);
    }

    /**
     * Создаёт кнопку оси либо общего сброса и подключает обработчик.
     *
     * @param label подпись элемента управления
     * @param axis ось масштабирования, null для сброса обоих диапазонов
     * @param direction направление изменения, знак определяет сторону
     * @return кнопка изменения масштаба или сброса обеих осей при отсутствии оси
     */
    private JButton button(String label, Axis axis, int direction) {
        JButton b = new JButton(label);
        b.setFont(b.getFont().deriveFont(Font.PLAIN, 14f));
        b.setMargin(new Insets(0, 0, 0, 0));
        String hint = axis == null ? "Вернуть исходный масштаб обеих осей"
                : (direction < 0 ? "Увеличить" : "Уменьшить") + " масштаб по оси "
                + (axis == horizontal ? "X" : "Y");
        b.setToolTipText(hint);
        b.getAccessibleContext().setAccessibleName(hint);
        b.addActionListener(e -> {
            if (axis == null) resetZoom();
            else {
                axis.zoom(direction, .5);
                repaint();
            }
        });
        b.setVisible(false);
        add(b);
        return b;
    }

    /**
     * Возвращает обе оси к полному диапазону данных.
     */
    final void resetZoom() {
        releaseGrip();
        horizontal.zoom(100, 0);
        vertical.zoom(100, 0);
        repaint();
    }

    /**
     * Скрывает управление при отсутствии доступного графика.
     */
    final void inactive() {
        if (grip != null) releaseGrip();
        plot.setBounds(0, 0, 0, 0);
        for (Component b : getComponents()) b.setVisible(false);
    }

    /**
     * Задаёт границы поля рисунка и размещает кнопки у соответствующих осей.
     *
     * @param left левая граница в пикселях
     * @param right правая граница в пикселях
     * @param top верхняя граница в пикселях
     * @param bottom нижняя граница в пикселях
     */
    final void geometry(int left, int right, int top, int bottom) {
        plot.setBounds(left, top, right - left, bottom - top);
        yp.setBounds(2, 1, 23, 22);
        ym.setBounds(26, 1, 23, 22);
        reset.setBounds(2, bottom + 7, 61, 22);
        xp.setBounds(right - 47, bottom + 19, 23, 22);
        xm.setBounds(right - 23, bottom + 19, 23, 22);
        for (Component b : getComponents()) b.setVisible(true);
    }

    /**
     * Размещает подписи осей с учётом ширины области и кнопок.
     *
     * @param g контекст рисования текущего кадра
     * @param yTitle подпись вертикальной оси
     * @param xTitle подпись горизонтальной оси
     * @param x абсцисса в пикселях
     * @param baseline ордината базовой линии текста в пикселях
     */
    final void axisTitles(Graphics2D g, String yTitle, String xTitle, int x, int baseline) {
        int w = Math.min(getWidth() - 115, g.getFontMetrics().stringWidth(yTitle));
        unitBounds.setBounds(55, 3, w, 15);
        timeBounds.setBounds(x, baseline - 12, g.getFontMetrics().stringWidth(xTitle), 15);
    }

    /**
     * Определяет оси под указателем и меняет масштаб относительно текущей позиции мыши.
     *
     * @param e событие, вызвавшее обработчик Swing
     */
    private void wheel(MouseWheelEvent e) {
        int x = e.getX() - plot.x;
        int y = e.getY() - plot.y;
        boolean inX = x >= 0 && x <= plot.width;
        boolean inY = y >= 0 && y <= plot.height;
        boolean titleY = unitBounds.contains(e.getPoint());
        boolean onY = titleY || inY && x <= 0 && e.getX() >= 0;
        boolean onX = timeBounds.contains(e.getPoint())
                || inX && y >= plot.height && y <= plot.height + 19;
        if (plot.isEmpty() || !(onX || onY || inX && inY)
                || getComponentAt(e.getPoint()) instanceof JButton) {
            Container scroll = SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
            if (scroll != null) scroll.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, scroll));
            return;
        }
        double turns = e.getPreciseWheelRotation();
        if (onX || !onY) horizontal.zoom(turns, (double) x / plot.width);
        if (!onX) vertical.zoom(turns, titleY ? 1 : 1 - (double) y / plot.height);
        e.consume();
        repaint();
    }

    /**
     * Выбирает разрядность подписи по расстоянию между делениями.
     *
     * @param v числовое значение для преобразования
     * @param step шаг между соседними делениями шкалы
     * @return подпись деления с точностью, выбранной по шагу шкалы
     */
    static String label(double v, double step) {
        int places = (int) Math.max(0, Math.ceil(-Math.log10(step)) + 1);
        if ((v != 0 && Math.abs(v) < .01) || places > 7 || Math.abs(v) >= 1e6) {
            int digits = (int) Math.ceil(Math.log10(Math.abs(v) / step));
            return v == 0 ? "0" : String.format(Locale.ROOT, "%." + Math.min(12, Math.max(1, digits)) + "e", v);
        }
        return String.format(Locale.ROOT, "%." + places + "f", v);
    }

    /**
     * Выводит подпись с горизонтальным сжатием при нехватке ширины.
     *
     * @param g контекст рисования текущего кадра
     * @param s исходная строка
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param width ширина в пикселях
     */
    static void text(Graphics2D g, String s, int x, int y, int width) {
        Graphics2D copy = (Graphics2D) g.create();
        copy.translate(x, y);
        copy.scale(Math.min(1, width / (double) Math.max(1, g.getFontMetrics().stringWidth(s))), 1);
        copy.drawString(s, 0, 0);
        copy.dispose();
    }

    /**
     * Рисует сетку и деления для текущих видимых интервалов времени и значений.
     *
     * @param g контекст рисования текущего кадра
     * @param unit обозначение единицы измерения
     * @param a начало интервала времени, с
     * @param b конец интервала времени, с
     * @param lo нижняя граница диапазона
     * @param hi верхняя граница диапазона
     */
    final void timeAxes(Graphics2D g, String unit, double a, double b, double lo, double hi) {
        int left = plot.x, right = left + plot.width, bottom = plot.y + plot.height;
        int count = Math.max(1, Math.min(4, plot.height / 20));
        for (int k = 0; k <= count; k++) {
            int y = plot.y + plot.height * k / count;
            g.setColor(k == count ? Color.GRAY : new Color(0xeeeeee));
            g.drawLine(left, y, right, y);
            g.setColor(Color.DARK_GRAY);
            text(g, label(hi - (hi - lo) * k / count, (hi - lo) / count), 3, y + 4, left - 7);
        }
        g.drawLine(left, plot.y, left, bottom);
        axisTitles(g, unit, "t, с", (left + right) / 2 - 9, bottom + 15);
        g.drawString(unit, 55, 15);
        double step = (b - a) / 100;
        int width = plot.width / 2 - 18;
        text(g, label(a, step), left, bottom + 15, width);
        String end = label(b, step);
        text(g, end, right - Math.min(width, g.getFontMetrics().stringWidth(end)), bottom + 15, width);
        g.drawString("t, с", (left + right) / 2 - 9, bottom + 15);
    }
}
