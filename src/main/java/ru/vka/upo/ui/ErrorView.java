package ru.vka.upo.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.Locale;

import ru.vka.upo.core.ErrorProfile;

/**
 * Ход ошибок оценивания по интервалу усреднения.
 *
 * Сплошная линия – динамическая ошибка Δ(t) = r(t) – r̂(t) при отсутствии
 * шумов измерений, светлая полоса – коридор ±σ(t) случайной составляющей.
 * В момент привязки эти величины равны ERD и ERS из выбранной строки
 * таблицы: рисунок показывает, откуда берутся оба числа и как они менялись
 * бы при переносе момента привязки внутри выборки.
 * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
 *
 * @author ssv
 */
public class ErrorView extends ZoomPanel {

    private static final Color BG = new Color(0xFF, 0xFF, 0xFF);
    private static final Color BAND = new Color(0xDF, 0xEC, 0xF6);
    private static final Color BAND_EDGE = new Color(0x9E, 0xC3, 0xE0);
    private static final Color CURVE = new Color(0x2F, 0x6F, 0xA8);
    private static final Color ANCHOR = new Color(0x2E, 0x86, 0x4B);
    private static final Color ZERO = new Color(0x66, 0x66, 0x66);

    private ErrorProfile profile;
    /** Показывается ход ошибок оценивания скорости, а не дальности. */
    private boolean speed;
    /** Пояснение вместо рисунка, если ход ошибок дальности не определён. */
    private String unavailable;

    /**
     * Настраивает область графика динамической и случайной ошибок.
     */
    public ErrorView() {
        setBackground(BG);
        setPreferredSize(new Dimension(460, 300));
    }

    /**
     * Показывает профиль ошибок дальности.
     *
     * @param p профиль ошибок либо null при отсутствии профиля
     */
    public void show(ErrorProfile p) {
        show(p, false);
    }

    /**
     * Показывает ход ошибок дальности или, при {@code speed}, скорости.
     *
     * @param p профиль ошибок либо null при отсутствии профиля
     * @param speed true для радиальной скорости, false для дальности
     */
    public void show(ErrorProfile p, boolean speed) {
        this.profile = p;
        boolean reset = this.speed != speed || p == null;
        this.speed = speed;
        this.unavailable = null;
        if (reset) resetZoom();
        else repaint();
    }

    /**
     * Выбирает динамическую составляющую для дальности либо радиальной скорости.
     *
     * @param p профиль ошибок либо null при отсутствии профиля
     * @param t момент времени от начала измерений, с
     * @return динамическая ошибка выбранной величины в заданный момент
     */
    private double dyn(ErrorProfile p, double t) {
        return speed ? p.speedDynamic(t) : p.dynamic(t);
    }

    /**
     * Определяет ширину коридора случайной ошибки для отображаемой величины.
     *
     * @param p профиль ошибок либо null при отсутствии профиля
     * @param t момент времени от начала измерений, с
     * @return СКО выбранной величины в заданный момент
     */
    private double sig(ErrorProfile p, double t) {
        return speed ? p.speedRandom(t) : p.random(t);
    }

    /**
     * Вместо рисунка выводит пояснение: например, при измерении одной
     * радиальной скорости дальность не оценивается и её ошибки не определены.
     * Строки пояснения разделяются символом перевода строки.
     *
     * @param message текст сообщения пользователю
     */
    public void showUnavailable(String message) {
        this.profile = null;
        this.unavailable = message;
        resetZoom();
    }

    /**
     * Рисует ход динамической ошибки и коридор случайной составляющей в границах компонента.
     *
     * @param g0 исходный графический контекст компонента
     */
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(getFont().deriveFont(Font.PLAIN, 16f));

        ErrorProfile p = profile;
        if (p == null) {
            inactive();
            g.setColor(Color.GRAY);
            if (unavailable != null) {
                int y = getHeight() / 2 - 8;
                for (String line : unavailable.split("\n")) {
                    g.drawString(line, 12, y);
                    y += 16;
                }
            } else {
                g.drawString("График появится после расчёта", 12, getHeight() / 2);
            }
            g.dispose();
            return;
        }

        int left = 71;
        int right = getWidth() - 12;
        int top = 62;
        int bottom = getHeight() - 74;

        double t0 = p.getWindowStart();
        double t1 = Math.max(p.getWindowEnd(), t0 + 1e-9);

        // масштаб по вертикали: обе составляющие должны быть видны целиком.
        // Границы берутся по факту, а не симметрично: при знакопостоянной
        // динамической ошибке симметричная шкала оставила бы полрисунка пустым
        int steps = 240;
        double lo = 0;
        double hi = 0;
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * i / steps;
            double dyn = dyn(p, t);
            double sig = sig(p, t);
            lo = Math.min(lo, Math.min(dyn, -sig));
            hi = Math.max(hi, Math.max(dyn, sig));
        }
        if (Double.isNaN(lo) || Double.isNaN(hi)
                || Double.isInfinite(lo) || Double.isInfinite(hi)) {
            // ошибки не определены (например, не наблюдаема сама величина):
            // строить нечего, а шкала из «NaN» ничего не объясняет
            inactive();
            g.setColor(Color.GRAY);
            g.drawString("Ход ошибок при этих данных не определён", 12, getHeight() / 2);
            g.dispose();
            return;
        }
        if (hi - lo < 1e-12) {
            hi = lo + 1e-12;
        }
        double pad = (hi - lo) * 0.08;
        lo -= pad;
        hi += pad;

        geometry(left, right, top, bottom);
        double a = horizontal.value(t0, t1, false, 0);
        t1 = horizontal.value(t0, t1, false, 1);
        t0 = a;
        double b = vertical.value(lo, hi, false, 0);
        hi = vertical.value(lo, hi, false, 1);
        lo = b;
        double unit = 1;
        timeAxes(g, speed ? "ошибка, м/с" : "ошибка, м", t0, t1, lo / unit, hi / unit);
        String note = String.format(Locale.ROOT,
                speed ? "в привязке: |Δ| = %s м/с, σ = %s м/с" : "в привязке: |Δ| = %s м, σ = %s м",
                fmt(Math.abs(dyn(p, p.getAnchorTime()))), fmt(sig(p, p.getAnchorTime())));
        text(g, note, 4, 43, getWidth() - 8);
        java.awt.Shape clip = g.getClip();
        g.clipRect(left, top, right - left + 1, bottom - top + 1);
        Path2D.Double band = new Path2D.Double();
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * i / steps;
            double x = xOf(t, t0, t1, left, right);
            double y = yOf(sig(p, t), lo, hi, top, bottom);
            if (i == 0) {
                band.moveTo(x, y);
            } else {
                band.lineTo(x, y);
            }
        }
        for (int i = steps; i >= 0; i--) {
            double t = t0 + (t1 - t0) * i / steps;
            band.lineTo(xOf(t, t0, t1, left, right), yOf(-sig(p, t), lo, hi, top, bottom));
        }
        band.closePath();
        g.setColor(BAND);
        g.fill(band);
        g.setColor(BAND_EDGE);
        g.setStroke(new BasicStroke(1f));
        g.draw(band);

        // нулевая линия
        g.setColor(ZERO);
        double yz = yOf(0, lo, hi, top, bottom);
        g.draw(new Line2D.Double(left, yz, right, yz));

        // динамическая ошибка
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * i / steps;
            double x = xOf(t, t0, t1, left, right);
            double y = yOf(dyn(p, t), lo, hi, top, bottom);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        g.setColor(CURVE);
        g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setStroke(new BasicStroke(1f));

        // момент привязки: именно эти значения выведены в таблице
        double ta = p.getAnchorTime();
        if (ta >= t0 && ta <= t1) {
            double xa = xOf(ta, t0, t1, left, right);
            double ya = yOf(dyn(p, ta), lo, hi, top, bottom);
            g.setColor(ANCHOR);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[] {3f, 3f}, 0f));
            g.draw(new Line2D.Double(xa, top, xa, bottom));
            g.setStroke(new BasicStroke(1f));
            g.fill(new Ellipse2D.Double(xa - 3.5, ya - 3.5, 7, 7));
            g.drawString("привязка", (float) Math.min(xa + 4, right - 87), (float) (top + 16));
        }
        g.setClip(clip);

        // условные обозначения
        int[] pen = {5, bottom + 53};
        legend(g, pen, right, CURVE, "Δ(t) – динамическая");
        legend(g, pen, right, BAND_EDGE, "±σ(t) – случайная");
        g.dispose();
    }

    /**
     * Единый формат подписей оси, выбранный по наибольшему делению.
     *
     * @param v числовое значение для преобразования
     * @return компактная запись числа в протоколе математической проверки
     */
    private static String fmt(double v) {
        double a = Math.abs(v);
        if (a >= 1e4 || (a > 0 && a < 1e-2)) {
            return String.format(Locale.ROOT, "%.0e", v);
        }
        if (a >= 100) {
            return String.format(Locale.ROOT, "%.0f", v);
        }
        if (a >= 10) {
            return String.format(Locale.ROOT, "%.1f", v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /**
     * Проецирует момент наблюдения на горизонтальную шкалу.
     *
     * @param t момент времени от начала измерений, с
     * @param t0 левый предел времени, с
     * @param t1 правый предел времени, с
     * @param left левая граница в пикселях
     * @param right правая граница в пикселях
     * @return горизонтальная координата на графике в пикселях
     */
    private static double xOf(double t, double t0, double t1, int left, int right) {
        return left + (right - left) * (t - t0) / (t1 - t0);
    }

    /**
     * Переводит значение по вертикальной шкале с инверсией экранного направления.
     *
     * @param v числовое значение для преобразования
     * @param lo нижняя граница диапазона
     * @param hi верхняя граница диапазона
     * @param top верхняя граница в пикселях
     * @param bottom нижняя граница в пикселях
     * @return вертикальная координата в пикселях с отсчётом вниз
     */
    private static double yOf(double v, double lo, double hi, int top, int bottom) {
        return bottom - (bottom - top) * (v - lo) / (hi - lo);
    }

    /**
     * Рисует одно условное обозначение. Положение пера pen = {x, y}
     * подвигается вправо, а при нехватке места – на следующую строку:
     * иначе при узком окне подписи уходят за край рисунка.
     *
     * @param g контекст рисования текущего кадра
     * @param pen образец линии для легенды
     * @param right правая граница в пикселях
     * @param color цвет отрисовки
     * @param text текст для отображения
     */
    static void legend(Graphics2D g, int[] pen, int right, Color color, String text) {
        int w = 10 + g.getFontMetrics().stringWidth(text);
        if (pen[0] > right - w) {
            pen[0] = 5;
            pen[1] += 20;
        }
        g.setColor(color);
        g.fill(new Ellipse2D.Double(pen[0], pen[1] - 4, 6, 6));
        g.setColor(Color.DARK_GRAY);
        g.drawString(text, pen[0] + 10, pen[1] + 2);
        pen[0] += w + 16;
    }
}
