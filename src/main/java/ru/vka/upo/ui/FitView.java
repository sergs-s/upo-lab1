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

import ru.vka.upo.core.Realization;

/**
 * Ход дальности на интервале усреднения: истинная кривая, отсчёты с шумом,
 * проведённый по ним аппроксимирующий полином и невязки.
 *
 * Именно этот рисунок объясняет обе составляющие ошибки. Расхождение
 * полинома с истинной кривой в момент привязки – составляющая динамическая,
 * она есть и без всякого шума. Разброс полинома от опыта к опыту при том же
 * шуме – составляющая случайная; её видно, если несколько раз сменить
 * реализацию шума.
 * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
 *
 * @author ssv
 */
public class FitView extends ZoomPanel {

    private static final Color BG = new Color(0xFF, 0xFF, 0xFF);
    private static final Color TRUE_CURVE = new Color(0x9E, 0xC3, 0xE0);
    private static final Color POINTS = new Color(0x33, 0x33, 0x33);
    private static final Color FIT_CURVE = new Color(0xC0, 0x39, 0x2B);
    private static final Color RESIDUAL = new Color(0xBB, 0xBB, 0xBB);
    private static final Color ANCHOR = new Color(0x2E, 0x86, 0x4B);

    private Realization realization;
    /** Показывается ход радиальной скорости, а не дальности. */
    private boolean speed;

    /**
     * Подготавливает график измерений и полинома до выбора строки.
     */
    public FitView() {
        setBackground(BG);
        setPreferredSize(new Dimension(460, 300));
    }

    /**
     * Показывает измерения и аппроксимацию дальности.
     *
     * @param r реализация наблюдений, null при отсутствии данных
     */
    public void show(Realization r) {
        show(r, false);
    }

    /**
     * Показывает реализацию: ход дальности или, при {@code speed}, ход
     * радиальной скорости с её измерениями и оценкой.
     *
     * @param r реализация наблюдений, null при отсутствии данных
     * @param speed true для радиальной скорости, false для дальности
     */
    public void show(Realization r, boolean speed) {
        this.realization = r;
        boolean reset = this.speed != speed || r == null;
        this.speed = speed;
        if (reset) resetZoom();
        else repaint();
    }

    /**
     * Рисует наблюдения и аппроксимирующий полином в границах компонента.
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

        Realization r = realization;
        if (r == null) {
            inactive();
            g.setColor(Color.GRAY);
            g.drawString("График появится после расчёта", 12, getHeight() / 2);
            g.dispose();
            return;
        }
        if (speed && Double.isNaN(r.speedValue(r.getAnchorTime()))) {
            inactive();
            g.setColor(Color.GRAY);
            int y = getHeight() / 2 - 8;
            g.drawString("При m = 0 полином дальности", 12, y);
            g.drawString("не даёт оценки скорости", 12, y + 16);
            g.dispose();
            return;
        }

        int left = 71;
        int right = getWidth() - 12;
        int top = 38;
        int bottom = getHeight() - 74;

        double[] t = r.getTime();
        double[] truth = speed ? r.getSpeedTruth() : r.getTruth();
        // измерения наносятся, только если эта величина измеряется
        boolean hasMeas = speed ? r.hasSpeedMeasurements() : r.hasRangeMeasurements();
        double[] meas = hasMeas ? (speed ? r.getSpeedMeasured() : r.getMeasured()) : truth;
        double[] fit = speed ? r.getSpeedFitted() : r.getFitted();

        double t0 = r.getWindowStart();
        double t1 = Math.max(r.getWindowEnd(), t0 + 1e-9);
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        for (int i = 0; i < t.length; i++) {
            lo = Math.min(lo, Math.min(truth[i], Math.min(meas[i], fit[i])));
            hi = Math.max(hi, Math.max(truth[i], Math.max(meas[i], fit[i])));
        }
        if (hi - lo < 1e-6) {
            hi = lo + 1;
        }
        double pad = (hi - lo) * 0.12;
        lo -= pad;
        hi += pad;

        geometry(left, right, top, bottom);
        double a = horizontal.value(t0, t1, false, 0);
        t1 = horizontal.value(t0, t1, false, 1);
        t0 = a;
        double b = vertical.value(lo, hi, false, 0);
        hi = vertical.value(lo, hi, false, 1);
        lo = b;
        double unit = speed ? 1 : 1000;
        timeAxes(g, speed ? "V, м/с" : "R, км", t0, t1, lo / unit, hi / unit);
        java.awt.Shape clip = g.getClip();
        g.clipRect(left, top, right - left + 1, bottom - top + 1);
        Path2D.Double truePath = new Path2D.Double();
        int steps = Math.max(120, t.length * 3);
        for (int i = 0; i <= steps; i++) {
            double tt = t0 + (t1 - t0) * i / steps;
            double x = xOf(tt, t0, t1, left, right);
            double y = yOf(speed ? r.getTrajectory().rangeRate(tt)
                    : r.getTrajectory().range(tt), lo, hi, top, bottom);
            if (i == 0) {
                truePath.moveTo(x, y);
            } else {
                truePath.lineTo(x, y);
            }
        }
        // истинную дальность чертим широкой светлой лентой, а полином –
        // тонкой линией поверх неё: иначе при хорошем приближении одна кривая
        // полностью закрывает другую и рисунок ничего не объясняет
        g.setColor(TRUE_CURVE);
        g.setStroke(new BasicStroke(5.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(truePath);

        // аппроксимирующий полином
        Path2D.Double fitPath = new Path2D.Double();
        for (int i = 0; i <= steps; i++) {
            double tt = t0 + (t1 - t0) * i / steps;
            double x = xOf(tt, t0, t1, left, right);
            double y = yOf(speed ? r.speedValue(tt) : r.value(tt), lo, hi, top, bottom);
            if (i == 0) {
                fitPath.moveTo(x, y);
            } else {
                fitPath.lineTo(x, y);
            }
        }
        g.setColor(FIT_CURVE);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(fitPath);
        g.setStroke(new BasicStroke(1f));

        // невязки и отсчёты
        for (int i = 0; hasMeas && i < t.length; i++) {
            double x = xOf(t[i], t0, t1, left, right);
            double ym = yOf(meas[i], lo, hi, top, bottom);
            double yf = yOf(fit[i], lo, hi, top, bottom);
            g.setColor(RESIDUAL);
            g.draw(new Line2D.Double(x, ym, x, yf));
            g.setColor(POINTS);
            g.fill(new Ellipse2D.Double(x - 2, ym - 2, 4, 4));
        }

        // момент привязки
        if (r.getAnchorTime() >= t0 && r.getAnchorTime() <= t1) {
            double xa = xOf(r.getAnchorTime(), t0, t1, left, right);
            g.setColor(ANCHOR);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10f, new float[] {3f, 3f}, 0f));
            g.draw(new Line2D.Double(xa, top, xa, bottom));
            g.setStroke(new BasicStroke(1f));
            g.drawString("привязка", (float) Math.min(xa + 4, right - 87), (float) (top + 16));
        }
        g.setClip(clip);

        // условные обозначения: сдвигаем по действительной ширине надписей,
        // иначе они наезжают друг на друга
        int[] pen = {5, bottom + 53};
        ErrorView.legend(g, pen, right, TRUE_CURVE,
                speed ? "истинная скорость" : "истинная дальность");
        // при измерении дальности скорость оценивается производной
        // полинома дальности, при одной скорости – её собственным полиномом
        boolean derivative = speed && r.hasRangeMeasurements();
        ErrorView.legend(g, pen, right, FIT_CURVE, (derivative
                ? "производная полинома, m = " : "полином степени ")
                + r.getDegree());
        if (hasMeas) {
            ErrorView.legend(g, pen, right, POINTS, "измерения");
        }
        g.dispose();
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

}
