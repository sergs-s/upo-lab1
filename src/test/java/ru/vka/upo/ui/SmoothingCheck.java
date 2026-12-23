package ru.vka.upo.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import ru.vka.upo.math.LeastSquares;
import ru.vka.upo.model.InputData;

/**
 * Проверка расчёта окна «Сглаживание измерений дальности полиномом»
 * ({@link SmoothingModel}) и отрисовки самого окна.
 *
 * Проверяется: угол места на входе и выходе из зоны равен 7° (с точностью
 * не хуже 1e-6 рад), зона симметрична относительно траверза; коэффициенты
 * полинома участка совпадают с {@link LeastSquares} и с прямой формулой;
 * при нулевом шуме «измеренная − истинная» равна нулю, а «истинная −
 * полином» – разности истинной дальности и полинома по истинным значениям;
 * полином на графике совпадает с полиномом, построенным по «завышенным»
 * точкам графика. При степени 0 (усреднение) α0 участка равен среднему
 * его измерений, полином на участке постоянен, а реализация шума та же,
 * что у модели степени 1 с тем же зерном.
 *
 * Если есть экран (например, под Xvfb), окно отрисовывается без показа
 * в начальном состоянии и после 10, 35 и 60 тактов, а также при степени
 * 0 и 1 на середине показа (смена степени на ходу); картинки кладутся
 * в папку, заданную первым аргументом (по умолчанию – текущая).
 *
 * Запуск (не входит в поставку, только для отработки):
 * <pre>
 * java -cp target/classes:target/check ru.vka.upo.ui.SmoothingCheck [папка]
 * </pre>
 *
 * @author ssv
 */
public final class SmoothingCheck {

    private static int failures;

    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private SmoothingCheck() {
    }

    /**
     * Проверяет моделирование пролёта, сглаживание и отрисовку панелей, сохраняет контрольные снимки.
     *
     * @param args необязательный каталог для снимков, по умолчанию текущий
     * @throws Exception при ошибке подготовки или выполнения сценария SmoothingCheck в тестовой среде
     */
    public static void main(String[] args) throws Exception {
        InputData d = SmoothingModel.variantOne();
        SmoothingModel m = new SmoothingModel(d, 12345L);
        double limit = Math.toRadians(SmoothingModel.MIN_ELEVATION_DEG);
        double traverse = m.getOrbit().closestApproachTime();
        double deviation = 0;
        for (int i = 0; i < SmoothingModel.COUNT; i++) {
            Flight3D.Vec delta = Flight3D.position(m.getOrbit(), m.time(i))
                    .plus(Flight3D.STATION.mul(-1));
            double range = Math.sqrt(delta.dot(delta)) * ru.vka.upo.core.Trajectory.Orbital.EARTH_RADIUS;
            deviation = Math.max(deviation, Math.abs(range - m.trueRange(i)));
        }
        System.out.printf(Locale.ROOT, "3D: максимальное расхождение дальности %.9g м%n", deviation);
        check("3D: дальность совпадает для 60 измерений", deviation < 1e-6);

        System.out.printf(Locale.ROOT, "Вариант 1: H = %.0f км, до трассы %.0f км, СКО %.0f м%n",
                d.getOrbitHeight(), d.getTrackDistance(), d.getSigmaRange());
        System.out.printf(Locale.ROOT, "Зона видимости: %.1f с (%.2f мин), шаг измерений %.2f с%n",
                m.duration(), m.duration() / 60, m.duration() / (SmoothingModel.COUNT - 1));

        check("угол места на входе 7°", Math.abs(m.elevation(m.getEntry()) - limit) < 1e-6);
        check("угол места на выходе 7°", Math.abs(m.elevation(m.getExit()) - limit) < 1e-6);
        check("до входа объект ниже 7°", m.elevation(m.getEntry() - 1) < limit);
        check("зона симметрична относительно траверза",
                Math.abs((m.getEntry() + m.getExit()) / 2 - traverse) < 1e-6);
        check("первое измерение на входе, последнее на выходе",
                m.time(0) == m.getEntry()
                && Math.abs(m.time(SmoothingModel.COUNT - 1) - m.getExit()) < 1e-9);

        // коэффициенты участков: LeastSquares и прямая формула
        double worstLsq = 0;
        double worstDirect = 0;
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            int n = SmoothingModel.SEGMENT;
            double[] t = new double[n];
            double[] v = new double[n];
            boolean[] vel = new boolean[n];
            double[] w = new double[n];
            for (int k = 0; k < n; k++) {
                int i = s * n + k;
                t[k] = m.time(i) - m.segmentStart(s);
                v[k] = m.measured(i);
                w[k] = 1.0;
            }
            double scale = t[n - 1];
            LeastSquares lsq = LeastSquares.forPolynomial(t, vel, w, 1, scale);
            double[] c = lsq.solve(v, w);
            double[] ours = m.coefficients(s);
            worstLsq = Math.max(worstLsq, Math.max(Math.abs(c[0] - ours[0]),
                    Math.abs(c[1] / scale - ours[1]) * scale));
            // прямая формула через суммы
            double st = 0, sv = 0, stt = 0, stv = 0;
            for (int k = 0; k < n; k++) {
                st += t[k];
                sv += v[k];
                stt += t[k] * t[k];
                stv += t[k] * v[k];
            }
            double a1 = (n * stv - st * sv) / (n * stt - st * st);
            double a0 = (sv - a1 * st) / n;
            worstDirect = Math.max(worstDirect, Math.max(Math.abs(a0 - ours[0]),
                    Math.abs(a1 - ours[1]) * scale));
        }
        System.out.printf(Locale.ROOT, "Расхождение с LeastSquares %.3g м, с прямой формулой %.3g м%n",
                worstLsq, worstDirect);
        check("коэффициенты совпадают с LeastSquares", worstLsq < 1e-4);
        check("коэффициенты совпадают с прямой формулой", worstDirect < 1e-4);

        // нулевой шум
        InputData quiet = d.clone();
        quiet.setSigmaRange(0.0);
        SmoothingModel z = new SmoothingModel(quiet, 1L);
        double worstNoise = 0;
        double worstErr = 0;
        for (int i = 0; i < SmoothingModel.COUNT; i++) {
            int s = SmoothingModel.segmentOf(i);
            worstNoise = Math.max(worstNoise, Math.abs(z.measured(i) - z.trueRange(i)));
            worstErr = Math.max(worstErr, Math.abs(z.error(i)
                    - (z.trueRange(i) - z.truePolynomial(s, z.time(i)))));
        }
        check("при нулевом шуме столбец 4 равен нулю", worstNoise == 0);
        check("при нулевом шуме столбец 7 – истинная − полином по истинным", worstErr < 1e-6);

        // согласованность графика и таблицы: полином по «завышенным» точкам
        double worstDisplay = 0;
        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            int n = SmoothingModel.SEGMENT;
            double st = 0, sv = 0, stt = 0, stv = 0;
            for (int k = 0; k < n; k++) {
                int i = s * n + k;
                double t = m.time(i) - m.segmentStart(s);
                double v = m.displayMeasured(i);
                st += t;
                sv += v;
                stt += t * t;
                stv += t * v;
            }
            double a1 = (n * stv - st * sv) / (n * stt - st * st);
            double a0 = (sv - a1 * st) / n;
            for (int k = 0; k < n; k++) {
                int i = s * n + k;
                double direct = a0 + a1 * (m.time(i) - m.segmentStart(s));
                worstDisplay = Math.max(worstDisplay,
                        Math.abs(direct - m.displayPolynomial(s, m.time(i))));
            }
        }
        System.out.printf(Locale.ROOT, "Полином на графике: расхождение %.3g м%n", worstDisplay);
        check("полином на графике построен по точкам графика", worstDisplay < 1e-3);

        for (int s = 0; s < SmoothingModel.SEGMENTS; s++) {
            System.out.printf(Locale.ROOT, "  участок %d: СКО(полином − измеренная) %.1f м, "
                    + "СКО(истинная − полином) %.1f м%n", s + 1, m.residualRms(s), m.errorRms(s));
        }

        // степень 0: усреднение
        SmoothingModel m0 = new SmoothingModel(d, 12345L, 0);
        check("степень 0 задана в модели", m0.getDegree() == 0 && m.getDegree() == 1);
        double worstMean = 0;
        double worstFlat = 0;
        for (int sg = 0; sg < SmoothingModel.SEGMENTS; sg++) {
            double sum = 0;
            for (int k = 0; k < SmoothingModel.SEGMENT; k++) {
                sum += m0.measured(sg * SmoothingModel.SEGMENT + k);
            }
            double[] c0 = m0.coefficients(sg);
            worstMean = Math.max(worstMean, c0.length == 1
                    ? Math.abs(c0[0] - sum / SmoothingModel.SEGMENT) : Double.MAX_VALUE);
            for (int k = 0; k < SmoothingModel.SEGMENT; k++) {
                double t = m0.time(sg * SmoothingModel.SEGMENT + k);
                worstFlat = Math.max(worstFlat, Math.abs(m0.polynomial(sg, t) - c0[0]));
                worstFlat = Math.max(worstFlat,
                        Math.abs(m0.displayPolynomial(sg, t) - m0.displayPolynomial(sg, m0.segmentStart(sg))));
            }
        }
        System.out.printf(Locale.ROOT, "Степень 0: расхождение α0 со средним %.3g м, "
                + "непостоянство полинома на участке %.3g м%n", worstMean, worstFlat);
        check("степень 0: α0 участка равен среднему его измерений (1e-9 м)", worstMean < 1e-9);
        check("степень 0: полином на участке постоянен (и на графике)", worstFlat < 1e-6);
        boolean sameNoise = true;
        for (int i = 0; i < SmoothingModel.COUNT; i++) {
            sameNoise &= m0.measured(i) == m.measured(i) && m0.trueRange(i) == m.trueRange(i);
        }
        check("при той же реализации шума Rизм и Rист у степеней 0 и 1 совпадают", sameNoise);
        boolean oldConstructor = true;
        SmoothingModel m1 = new SmoothingModel(d, 12345L, 1);
        for (int sg = 0; sg < SmoothingModel.SEGMENTS; sg++) {
            oldConstructor &= java.util.Arrays.equals(m1.coefficients(sg), m.coefficients(sg));
        }
        check("конструктор без степени – степень 1, те же коэффициенты", oldConstructor);
        for (int sg = 0; sg < SmoothingModel.SEGMENTS; sg++) {
            System.out.printf(Locale.ROOT, "  степень 0, участок %d: СКО(полином − измеренная) %.1f м, "
                    + "СКО(истинная − полином) %.1f м%n", sg + 1, m0.residualRms(sg), m0.errorRms(sg));
        }

        if (!GraphicsEnvironment.isHeadless()) {
            final String dir = args.length > 0 ? args[0] : ".";
            SwingUtilities.invokeAndWait(() -> {
                try {
                    render(dir);
                } catch (Exception e) {
                    failures++;
                    System.out.println("ОШИБКА отрисовки: " + e);
                    e.printStackTrace(System.out);
                }
            });
        } else {
            System.out.println("Экрана нет: отрисовка окна пропущена");
        }

        System.out.println();
        System.out.println(failures == 0 ? "Все проверки пройдены." : "Ошибок: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    /**
     * Отрисовка окна без показа после заданного числа тактов.
     *
     * @param dir каталог для контрольных снимков
     * @throws Exception при ошибке подготовки или выполнения сценария SmoothingCheck в тестовой среде
     */
    private static void render(String dir) throws Exception {
        int[] ticks = {0, 10, 35, 60};
        int[][] sizes = {{1200, 850}, {1000, 700}};
        for (int[] size : sizes) {
            SmoothingFrame f = SmoothingFrame.createHidden(7L);
            f.setSize(size[0], size[1]);
            int done = 0;
            for (int t : ticks) {
                // после 35 тактов объект на полпути к следующему измерению
                f.advance(t - done, t == 35 ? 0.5 : 0);
                done = t;
                // окно получает ресурсы экрана, но не показывается
                f.addNotify();
                f.validate();
                layout(f);
                Container c = f.getContentPane();
                BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(),
                        BufferedImage.TYPE_INT_RGB);
                ((javax.swing.JComponent) c).print(img.getGraphics());
                File out = new File(dir, "smoothing_" + size[0] + "_" + t + ".png");
                ImageIO.write(img, "png", out);
                System.out.println("Отрисовано: " + out.getPath());
            }
            f.dispose();
            checkScene(dir, size[0], size[1]);
        }
        // обе степени на середине показа (после 3 сглаженных участков); степень
        // меняется на ходу – та же реализация шума пересглаживается
        SmoothingFrame f = SmoothingFrame.createHidden(7L);
        f.setSize(1200, 850);
        f.advance(35, 0.5);
        for (int deg : new int[] {0, 1, 0}) {
            f.setDegree(deg);
            f.addNotify();
            f.validate();
            layout(f);
            Container c = f.getContentPane();
            BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(),
                    BufferedImage.TYPE_INT_RGB);
            ((javax.swing.JComponent) c).print(img.getGraphics());
            File out = new File(dir, "smoothing_degree" + deg + ".png");
            ImageIO.write(img, "png", out);
            System.out.println("Отрисовано: " + out.getPath());
        }
        f.dispose();
    }

    /**
     * Читает внутреннее состояние формы для проверки без расширения её рабочего интерфейса.
     *
     * @param object объект, у которого читается поле
     * @param name имя поля в классе формы
     * @return значение поля тестируемого объекта, полученное через отражение
     * @throws Exception если не удалось найти элемент формы или обратиться к нему через отражение
     */
    private static Object field(Object object, String name) throws Exception {
        java.lang.reflect.Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }

    /**
     * Рисует компонент во внеэкранный буфер для визуальной проверки.
     *
     * @param panel панель, с которой выполняется действие
     * @return растровый снимок панели для проверки отрисовки
     */
    private static BufferedImage snapshot(Component panel) {
        BufferedImage img = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        panel.printAll(g);
        g.dispose();
        return img;
    }

    /**
     * Сверяет положение основания антенны, концов линии связи и наземных проекций при текущем ракурсе.
     * Проверка проводится на всех 60 отсчётах при фиксированном ракурсе камеры.
     *
     * @param scene проверяемая сцена пролёта
     * @param m модель текущего сеанса сглаживания
     * @throws Exception при ошибке подготовки или выполнения сценария SmoothingCheck в тестовой среде
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void checkGround(Flight3D scene, SmoothingModel m) throws Exception {
        Flight3D.Camera c = (Flight3D.Camera) field(scene, "camera");
        double base = c.y(c.pivot) + c.dishSize * 33.9 / 70 * c.up.y;
        check("Фундамент в Красном Селе", Flight3D.LATITUDE == 59.73 && Flight3D.LONGITUDE == 30.09
                && Math.abs(base - c.y(Flight3D.STATION)) < 1e-8);
        Flight3D.Vec entry = Flight3D.position(m.getOrbit(), m.getEntry());
        double worst = 0;
        for (int i = 0; i < SmoothingModel.COUNT; i++) {
            Flight3D.Vec sat = Flight3D.position(m.getOrbit(), m.time(i));
            Flight3D.Link link = scene.new Link(c, sat, m.time(i));
            Flight3D.Vec offset = link.onboard.plus(sat.mul(-1)).mul(c.scale / link.size);
            Flight3D.Vec feed = link.ground.plus(c.pivot.mul(-1)).mul(c.scale / c.dishSize);
            if (Math.abs(offset.dot(link.axes[0])) > 1e-8
                    || Math.abs(offset.dot(link.axes[1]) - .05953) > 1e-8
                    || Math.abs(offset.dot(link.axes[2]) + .11863) > 1e-8
                    || Math.abs(feed.dot(link.direction) - .3299) > 1e-8
                    || !(link.onboard.plus(link.ground.mul(-1)).unit().dot(link.direction) > .99999999)) {
                throw new AssertionError("Привязка линии связи к антеннам, измерение " + i);
            }
            Flight3D.Vec foot = sat.unit();
            Flight3D.Vec rim = Flight3D.groundBoundary(entry, 2*Math.PI*i/SmoothingModel.COUNT);
            for (Flight3D.Vec p : new Flight3D.Vec[]{Flight3D.STATION, foot, rim}) {
                if (!c.visible(p)) continue;
                // Обратная проекция пикселя на видимую полусферу карты.
                double u = (c.x(p)-c.cx)/c.scale, v = (c.cy-c.y(p))/c.scale;
                double z = Math.sqrt(Math.max(0, 1-u*u-v*v));
                Flight3D.Vec diff = c.right.mul(u).plus(c.up.mul(v)).plus(c.eye.mul(z)).plus(p.mul(-1));
                worst = Math.max(worst, Math.sqrt(diff.dot(diff)));
            }
        }
        check("Привязка трассы и зоны к Земле", worst < 1e-7);
    }

    /**
     * Моделирует переключение вида и вращение сцены, сохраняет контрольные снимки.
     *
     * @param dir каталог для контрольных снимков
     * @param width ширина в пикселях
     * @param height высота в пикселях
     * @throws Exception при ошибке подготовки или выполнения сценария SmoothingCheck в тестовой среде
     */
    private static void checkScene(String dir, int width, int height) throws Exception {
        SmoothingFrame f = SmoothingFrame.createHidden(7L);
        try {
            f.setSize(width, height);
            f.addNotify();
            f.validate();
            layout(f);
            javax.swing.AbstractButton flat = (javax.swing.AbstractButton) field(f, "flat");
            javax.swing.AbstractButton spatial = (javax.swing.AbstractButton) field(f, "spatial");
            javax.swing.AbstractButton expand = (javax.swing.AbstractButton) field(f, "expand");
            Flight3D scene = (Flight3D) field(f, "space");
            Component flight = (Component) field(f, "flight");
            check("2D при открытии", flat.isSelected() && !scene.isVisible());
            java.awt.Dimension size = flight.getSize();
            Object model = field(f, "model");
            f.advance(15, .5);
            spatial.doClick(0);
            f.validate();
            layout(f);
            check("3D в границах прежней панели", scene.isVisible() && scene.getSize().equals(size));
            String prefix = "scene_" + width;
            ImageIO.write(snapshot(f.getContentPane()), "png", new File(dir, prefix + ".png"));
            checkGround(scene, (SmoothingModel) model);
            double zoom = (Double) field(scene, "zoom");
            scene.dispatchEvent(new MouseWheelEvent(scene, MouseEvent.MOUSE_WHEEL, 1, 0, 40, 40,
                    40, 40, 0, false, 0, 1, -1, -.5));
            check("Дробное вращение колеса", (Double) field(scene, "zoom") > zoom);
            double yaw = (Double) field(scene, "yaw");
            for (int event : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED}) {
                scene.dispatchEvent(new MouseEvent(scene, event, 1, 0,
                        event == MouseEvent.MOUSE_PRESSED ? 30 : 100, event == MouseEvent.MOUSE_PRESSED ? 80 : 40,
                        0, 0, 1, false, MouseEvent.BUTTON1));
            }
            check("Поворот сцены", (Double) field(scene, "yaw") != yaw);
            check("Ракурс у горизонта", (Double) field(scene, "elevation") < .08);
            snapshot(scene);
            checkGround(scene, (SmoothingModel) model);
            scene.resetView();
            check("Сброс ракурса и масштаба", (Double) field(scene, "yaw") == yaw
                    && (Double) field(scene, "zoom") == zoom);
            expand.doClick(0);
            f.validate();
            layout(f);
            check("Развёрнутая сцена", scene.getWidth() > size.width && scene.getHeight() > size.height);
            ImageIO.write(snapshot(scene), "png", new File(dir, prefix + "_large.png"));
            scene.overhead();
            ImageIO.write(snapshot(scene), "png", new File(dir, prefix + "_top.png"));
            checkGround(scene, (SmoothingModel) model);
            flat.doClick(0);
            f.validate();
            layout(f);
            check("Возврат в 2D без смены измерений", !expand.isSelected() && flight.isVisible()
                    && flight.getSize().equals(size) && field(f, "model") == model
                    && (Integer) field(f, "shown") == 15 && (Double) field(f, "phase") == .5);
            spatial.doClick(0);
            f.advance(45, 0);
            check("3D дошёл до конца пролёта", (Integer) field(scene, "shown") == 60
                    && (Double) field(scene, "time") == ((SmoothingModel) model).time(59));
        } finally {
            f.dispose();
        }
    }

    /**
     * Выполняет компоновку дерева компонентов перед получением снимка.
     *
     * @param c компонент интерфейса
     */
    private static void layout(Component c) {
        if (c instanceof Container) {
            ((Container) c).doLayout();
            for (Component k : ((Container) c).getComponents()) {
                layout(k);
            }
        }
    }

    /**
     * Выводит результат проверки и учитывает неудачу в итоговом счётчике.
     *
     * @param what наименование проверяемого условия
     * @param ok true при успешном выполнении проверки
     */
    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  так  " : "  НЕТ  ") + what);
        if (!ok) {
            failures++;
        }
    }
}
