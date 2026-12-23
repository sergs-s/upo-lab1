package ru.vka.upo.ui;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Random;
import javax.swing.*;
import ru.vka.upo.core.Trajectory;
import ru.vka.upo.model.InputData;
import static java.lang.Math.*;

/**
 * Локальная система координат: X вдоль трассы, Y к зениту, Z поперёк трассы.
 * Радиус Земли принят за единицу. Положение станции на карте условное.
 * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
 *
 * @author ssv
 */
final class Flight3D extends JPanel {
    private static final Color CYAN = new Color(0x75edff);
    private static final Color GOLD = new Color(0xffd36a);
    private static final Color SKY = new Color(0x081830);
    private static final double R = Trajectory.Orbital.EARTH_RADIUS;
    private double yaw, elevation, zoom;
    private Point drag;
    private SmoothingModel model;
    private Trajectory.Orbital orbit;
    private InputData data;
    private double start, end;
    private boolean airborne;
    private double time;
    private int shown;
    private boolean flash;
    private BufferedImage background;
    private Camera camera;

    /**
     * Устанавливает исходный ракурс и подключает управление камерой мышью.
     */
    Flight3D() {
        resetView();
        setBackground(SKY);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Перетаскивание — вращение, колесо — масштаб, двойной щелчок — сброс вида");
        MouseAdapter mouse = new MouseAdapter() {
            /**
             * Запоминает начальную точку перетаскивания при нажатии кнопки мыши.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) drag = e.getPoint();
            }
            /**
             * Изменяет ракурс по смещению указателя и обновляет проекцию.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseDragged(MouseEvent e) {
                if (drag == null) return;
                yaw += (drag.x - e.getX()) * .009;
                elevation = max(.07, min(PI / 2, elevation + (e.getY() - drag.y) * .009));
                drag = e.getPoint();
                invalidateView();
            }
            /**
             * Завершает перетаскивание и освобождает захват указателя.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseReleased(MouseEvent e) { drag = null; }
            /**
             * Двойным щелчком возвращает исходный ракурс и масштаб пролёта.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) resetView();
            }
            /**
             * Меняет увеличение трёхмерной сцены вращением колеса.
             *
             * @param e событие, вызвавшее обработчик Swing
             */
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                e.consume();
                zoom = max(.24, min(3, zoom * pow(1.13, -e.getPreciseWheelRotation())));
                invalidateView();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    /**
     * Восстанавливает начальные углы наблюдения и масштаб сцены.
     */
    void resetView() {
        yaw = -.38;
        elevation = .41;
        zoom = 1;
        invalidateView();
    }

    /**
     * Переключает камеру на вид из зенита с полным обзором.
     */
    void overhead() {
        yaw = 0;
        elevation = PI / 2;
        zoom = 1;
        invalidateView();
    }

    /**
     * Сбрасывает кэш проекции и запрашивает перерисовку.
     */
    private void invalidateView() {
        background = null;
        repaint();
    }

    /**
     * Передаёт сцене момент пролёта и число завершённых измерений для очередного кадра.
     *
     * @param m модель текущего сеанса сглаживания
     * @param t момент времени от начала измерений, с
     * @param count количество отсчётов
     * @param measuring true для подсветки луча в момент измерения
     */
    void updateScene(SmoothingModel m, double t, int count, boolean measuring) {
        if (model != m) background = null;
        model = m;
        orbit = m.getOrbit();
        data = m.getData();
        start = m.getEntry();
        end = m.getExit();
        time = t;
        shown = count;
        flash = measuring;
        repaint();
    }

    /**
     * Результаты показывают момент привязки, без таймера и новой реализации шума.
     *
     * @param input параметры текущего расчёта
     * @param trajectory модель движения объекта
     * @param anchorTime время привязки выбранной строки, с
     */
    void showResult(InputData input, Trajectory.Orbital trajectory, double anchorTime) {
        if (orbit != trajectory || airborne != (input.getMeasurer() == InputData.Measurer.AIRBORNE)) background = null;
        orbit = trajectory;
        data = input;
        airborne = data.getMeasurer() == InputData.Measurer.AIRBORNE;
        start = 0;
        end = data.getInterval();
        time = anchorTime;
        repaint();
    }

    /**
     * Вектор в локальной системе координат Земли. Оси направлены на восток, в зенит и на юг. Операции
     * создают новые векторы.
     *
     * @author ssv
     */
    static final class Vec {
        final double x, y, z;
        /**
         * Задаёт три компоненты вектора в локальных осях сцены.
         *
         * @param x составляющая вдоль оси востока
         * @param y составляющая вдоль оси зенита
         * @param z координата вдоль направления на юг
         */
        Vec(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
        /**
         * Меняет длину вектора, при отрицательном коэффициенте меняет также направление.
         *
         * @param a множитель всех компонент вектора
         * @return новый вектор, умноженный на скаляр
         */
        Vec mul(double a) { return new Vec(x * a, y * a, z * a); }
        /**
         * Складывает компоненты в общей системе координат сцены.
         *
         * @param b второй вектор
         * @return покоординатная сумма двух векторов
         */
        Vec plus(Vec b) { return new Vec(x + b.x, y + b.y, z + b.z); }
        /**
         * Проецирует один вектор на другой с учётом их длин.
         *
         * @param b второй вектор
         * @return скалярное произведение векторов
         */
        double dot(Vec b) { return x * b.x + y * b.y + z * b.z; }
        /**
         * Нормирует ненулевой вектор делением на его длину.
         *
         * @return единичный вектор того же направления, для нулевого вектора направление не определено
         */
        Vec unit() { return mul(1 / sqrt(dot(this))); }
    }

    // Красное Село, Санкт-Петербург. Локальные оси: восток, зенит, юг.
    static final double LATITUDE = 59.73, LONGITUDE = 30.09;
    static final Vec STATION = new Vec(0, 1, 0);

    /**
     * Отсчитывает угол вдоль орбиты от момента наибольшего сближения.
     *
     * @param orbit орбита аппарата
     * @param t момент времени от начала измерений, с
     * @return положение КА в локальных осях в единицах радиуса Земли
     */
    static Vec position(Trajectory.Orbital orbit, double t) {
        double a = orbit.angularRate() * (t - orbit.closestApproachTime());
        double b = orbit.minCentralAngle();
        return new Vec(sin(a), cos(a) * cos(b), -cos(a) * sin(b)).mul(orbit.getOrbitRadius() / R);
    }

    /**
     * Ортографическая проекция пролёта для текущих размеров панели и положения наблюдателя. После
     * поворота сцены пересоздаётся вместе с фоном.
     *
     * @author ssv
     */
    final class Camera {
        final Vec right = new Vec(cos(yaw), 0, -sin(yaw));
        final Vec up = new Vec(-sin(yaw) * sin(elevation), cos(elevation), -cos(yaw) * sin(elevation));
        final Vec eye = new Vec(sin(yaw) * cos(elevation), sin(elevation), cos(yaw) * cos(elevation));
        final double radius = orbit.getOrbitRadius()/R;
        final double limit = toRadians(SmoothingModel.MIN_ELEVATION_DEG);
        final double gamma = acos(cos(limit)/radius) - limit;
        // На низких орбитах зона меньше. Вписываем её в панель без искажения высоты.
        final double fit = model == null ? min(1.95, .47 / (radius*sin(gamma))) : 1;
        final double center = model == null ? 1 + .30*(radius-1) : 1.045;
        final double overview = min(getWidth() * .84, (getHeight() - (model == null ? 24 : 55)) * 2.05) * fit;
        // В виде сверху обе окружности должны помещаться по высоте до приближения.
        final double verticalSpan = radius*sin(gamma)*eye.y + abs(radius*cos(gamma)-center)*up.y;
        final double scale = zoom * min(overview, .46*getHeight()/verticalSpan);
        final double cx = getWidth() * .5;
        // При отдалении плавно переводим фокус со станции на центр Земли.
        final double focus = min(1, max(0, (zoom - .28) / .43));
        final double cy = getHeight() * .51 + scale * up.y * center * focus;
        // У модели DSN начало координат на оси подвеса, на 33,9 м выше фундамента.
        final double dishSize = max(20, min(131, scale * min(.098, .78*(radius-1))));
        final Vec pivot = airborne ? STATION : STATION.mul(1 + dishSize / scale * 33.9 / 70);
        /**
         * Проецирует точку на горизонтальную ось камеры.
         *
         * @param v точка в локальных координатах сцены
         * @return абсцисса проекции в пикселях
         */
        double x(Vec v) { return cx + scale * right.dot(v); }
        /**
         * Проецирует точку на вертикальную ось с отсчётом от верхнего края панели.
         *
         * @param v точка в локальных координатах сцены
         * @return ордината проекции в пикселях
         */
        double y(Vec v) { return cy - scale * up.dot(v); }
        /**
         * Исключает точки за ближней поверхностью Земли с учётом направления взгляда.
         *
         * @param v точка в локальных координатах сцены
         * @return true для точки, не заслонённой земной сферой
         */
        boolean visible(Vec v) {
            double z = eye.dot(v);
            return z >= 0 || v.dot(v) - z * z >= 1;
        }
        /**
         * Соединяет экранные проекции концов отрезка текущим пером.
         *
         * @param g контекст рисования текущего кадра
         * @param a начальная точка отрезка
         * @param b второй вектор
         */
        void line(Graphics2D g, Vec a, Vec b) {
            g.draw(new Line2D.Double(x(a), y(a), x(b), y(b)));
        }
    }

    /**
     * Рисует Землю, орбиту, измеритель и КА для текущего положения камеры в границах компонента.
     *
     * @param graphics контекст отрисовки Swing
     */
    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        int w = getWidth(), h = getHeight();
        if (orbit == null || w < 100 || h < 90) return;
        if (background == null || background.getWidth() != w || background.getHeight() != h) {
            camera = new Camera();
            background = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D layer = background.createGraphics();
            prepare(layer);
            earth(layer, w, h);
            orbit(layer);
            layer.dispose();
        }
        Graphics2D g = (Graphics2D) graphics.create();
        prepare(g);
        g.drawImage(background, 0, 0, null);
        Vec sat = position(orbit, time);
        Vec foot = sat.unit();
        if (camera.visible(foot)) {
            g.setColor(new Color(180, 229, 255, 175));
            g.setStroke(new BasicStroke(1, 0, 0, 1, new float[]{2, 4}, 0));
            camera.line(g, sat, foot);
            g.fill(new Ellipse2D.Double(camera.x(foot)-3, camera.y(foot)-3, 6, 6));
        }
        // Как в 2D, луч остаётся на последнем измерении каждого участка.
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                10f, new float[]{6f, 4f}, 0f));
        g.setColor(new Color(255, 248, 218, 225));
        for (int n = SmoothingModel.SEGMENT; n <= shown; n += SmoothingModel.SEGMENT) {
            camera.line(g, camera.pivot, position(orbit, model.time(n - 1)));
        }
        Link link = new Link(camera, sat, time);
        g.setColor(GOLD);
        for (int i = 0; i < shown; i++) {
            Vec p = position(orbit, model.time(i));
            g.fill(new Ellipse2D.Double(camera.x(p) - 2, camera.y(p) - 2, 4, 4));
        }
        if (airborne) {
            double x = camera.x(STATION), y = camera.y(STATION);
            g.setColor(GOLD);
            g.fill(new Ellipse2D.Double(x-4, y-4, 8, 8));
            g.draw(new Ellipse2D.Double(x-9, y-9, 18, 18));
            caption(g, "Объект", (int)x-25, (int)y+24, Color.WHITE);
        } else {
            antenna(g, sat, link.direction);
        }
        if (camera.visible(sat)) {
            if (spacecraftMesh == null) spacecraftMesh = new FlightMesh("jason");
            spacecraftMesh.draw(g, camera.x(sat), camera.y(sat), link.size,
                    camera.right, camera.up, camera.eye, link.axes);
            // После последней вспышки оставляем только границы участков.
            if (flash || shown < SmoothingModel.COUNT) {
                g.setStroke(new BasicStroke(flash ? 3f : 1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(flash ? new Color(0xff705e) : GOLD);
                camera.line(g, link.ground, link.onboard);
            }
        }
        overlay(g, w, h);
        g.dispose();
    }

    /**
     * Настраивает сглаживание и шрифт для отрисовки сцены.
     *
     * @param g контекст рисования текущего кадра
     */
    private void prepare(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(getFont().deriveFont(Font.PLAIN, getWidth() < 520 ? 13f : 15f));
    }

    /**
     * Маска суши в прямоугольной проекции. Координаты Natural Earth в сотых долях градуса.
     *
     * @author ssv
     */
    private static final class Land {
        static final BufferedImage MAP = read();
        /**
         * Переводит контуры суши в маску для обратной проекции карты.
         *
         * @return растровая маска суши по контурам береговой линии
         */
        static BufferedImage read() {
            BufferedImage map = new BufferedImage(2160, 1080, BufferedImage.TYPE_BYTE_BINARY);
            Path2D path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
            InputStream data = Flight3D.class.getResourceAsStream("/ru/vka/upo/land110.txt");
            if (data == null) return map;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(data, "US-ASCII"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("#")) continue;
                    String[] pairs = line.split(" ");
                    for (int i = 0; i < pairs.length; i += 2) {
                        double x = 1080 + Integer.parseInt(pairs[i]) * .06;
                        double y = 540 - Integer.parseInt(pairs[i + 1]) * .06;
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    path.closePath();
                }
            } catch (IOException ex) {
                return map;
            }
            Graphics2D g = map.createGraphics();
            g.setColor(Color.WHITE);
            g.fill(path);
            g.dispose();
            return map;
        }
    }

    /**
     * Заполняет видимую полусферу по обратной проекции пикселей на карту.
     *
     * @param g контекст рисования текущего кадра
     * @param w ширина области в пикселях
     * @param h высота области в пикселях
     */
    private void earth(Graphics2D g, int w, int h) {
        Camera c = camera;
        g.setPaint(new GradientPaint(0, 0, new Color(0x061022), 0, h, new Color(0x153b63)));
        g.fillRect(0, 0, w, h);
        Random stars = new Random(17);
        for (int i = 0; i < w * h / 680; i++) {
            g.setColor(new Color(205, 232, 255, 40 + stars.nextInt(155)));
            int d = i % 23 == 0 ? 2 : 1;
            g.fillOval(stars.nextInt(w), stars.nextInt(h), d, d);
        }
        double r = c.scale;
        for (int i = 18; i > 0; i--) {
            g.setColor(new Color(68, 177, 255, 2 + (18 - i) / 2));
            g.fill(new Ellipse2D.Double(c.cx - r - i, c.cy - r - i, 2 * (r + i), 2 * (r + i)));
        }
        // Обратная проекция видимой полусферы. География служит только ориентиром.
        double lat = toRadians(LATITUDE), sl = sin(lat), cl = cos(lat);
        int[] pixels = ((java.awt.image.DataBufferInt) background.getRaster().getDataBuffer()).getData();
        for (int j = max(0, (int) (c.cy - r)); j < h; j++) {
            double v = (c.cy - j) / r;
            for (int i = 0; i < w; i++) {
                double u = (i - c.cx) / r;
                double q = 1 - u*u - v*v;
                if (q < 0) continue;
                double z = sqrt(q);
                double east = c.right.x*u + c.up.x*v + c.eye.x*z;
                double zenith = c.up.y*v + c.eye.y*z;
                double south = c.right.z*u + c.up.z*v + c.eye.z*z;
                double lon = LONGITUDE + toDegrees(atan2(east, cl*zenith + sl*south));
                double phi = toDegrees(asin(max(-1, min(1, sl*zenith - cl*south))));
                int x = (int) ((lon + 180)*6) % 2160, y = min(1079, (int) ((90-phi)*6));
                boolean land = Land.MAP.getRaster().getSample(x,y,0) != 0;
                double light = max(0, -.46*u + .56*v + .58*z);
                double rim = pow(1-z, 6);
                double grid = abs(IEEEremainder(lon,10)) < .085 || abs(IEEEremainder(phi,10)) < .085 ? 16 : 0;
                int red = (int) (7 + (land ? 53 : 11)*light + 98*rim + grid);
                int green = (int) (24 + (land ? 101 : 53)*light + 145*rim + grid);
                int blue = (int) (49 + (land ? 84 : 96)*light + 166*rim + grid);
                pixels[j*w+i] = min(255,red)<<16 | min(255,green)<<8 | min(255,blue);
            }
        }
    }
    /**
     * Видимая измерителю часть сферы орбиты ограничена плоскостью y = entry.y.
     * Для каждого луча учитываем оба пересечения, включая дальнюю сторону у горизонта.
     *
     * @param g контекст рисования текущего кадра
     * @param radius радиус орбиты в единицах радиуса Земли
     * @param entry радиус-вектор точки входа в зону видимости
     */
    private void visibilityCap(Graphics2D g, double radius, Vec entry) {
        Camera c = camera;
        double rim = hypot(entry.x, entry.z);
        int w = background.getWidth(), h = background.getHeight();
        int[] rgb = ((java.awt.image.DataBufferInt) background.getRaster().getDataBuffer()).getData();
        int left = max(0, (int) (c.cx - rim*c.scale));
        int right = min(w, (int) ceil(c.cx + rim*c.scale));
        int top = max(0, (int) (c.cy - radius*c.scale));
        int bottom = min(h, (int) ceil(c.cy - c.scale*(entry.y*c.up.y - rim*c.eye.y)));
        for (int j = top; j < bottom; j++) {
            double v = (c.cy - j) / c.scale;
            for (int i = left; i < right; i++) {
                double u = (i - c.cx) / c.scale;
                double d = radius*radius - u*u - v*v;
                if (d < 0) continue;
                double z = sqrt(d);
                if (v*c.up.y + z*c.eye.y < entry.y) continue;
                double edge = 1 - z/radius;
                double alpha = .08 + .43*edge*edge*edge;
                if (v*c.up.y - z*c.eye.y >= entry.y) alpha += .12;
                int base = rgb[j*w+i];
                int red = (int)((base >> 16 & 255)*(1-alpha) + 72*alpha);
                int green = (int)((base >> 8 & 255)*(1-alpha) + 213*alpha);
                int blue = (int)((base & 255)*(1-alpha) + 255*alpha);
                rgb[j*w+i] = red<<16 | green<<8 | blue;
            }
        }
        // Два семейства дуг на самой сфере. Заднюю сторону показываем слабее.
        Path2D near = new Path2D.Double(), far = new Path2D.Double();
        for (int line = -3; line <= 3; line++) {
            double offset = rim*line/4;
            double span = sqrt(rim*rim - offset*offset);
            for (int axis = 0; axis < 2; axis++) {
                Vec previous = null;
                for (int k = 0; k <= 64; k++) {
                    double t = span*(k/32.0 - 1);
                    double y = sqrt(radius*radius - offset*offset - t*t);
                    Vec p = axis == 0 ? new Vec(offset,y,t) : new Vec(t,y,offset);
                    if (previous != null) {
                        Path2D path = c.eye.dot(p) >= 0 ? near : far;
                        path.moveTo(c.x(previous), c.y(previous));
                        path.lineTo(c.x(p), c.y(p));
                    }
                    previous = p;
                }
            }
        }
        g.setStroke(new BasicStroke(.9f));
        g.setColor(new Color(150, 223, 255, 42));
        g.draw(far);
        g.setColor(new Color(151, 232, 255, 98));
        g.draw(near);
        double rx = rim*c.scale, ry = rx*c.eye.y;
        double y = c.cy - entry.y*c.up.y*c.scale;
        g.setColor(new Color(145, 236, 255, 102));
        g.draw(new Arc2D.Double(c.cx-rx, y-ry, 2*rx, 2*ry, 0, 180, Arc2D.OPEN));
        g.setColor(new Color(145, 236, 255, 200));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new Arc2D.Double(c.cx-rx, y-ry, 2*rx, 2*ry, 180, 180, Arc2D.OPEN));

        // Контур на Земле задан в тех же координатах, что и трасса.
        // Начало каждого штриха закреплено на поверхности при вращении камеры.
        Path2D boundary = new Path2D.Double();
        final int dashes = 144;
        for (int i = 0; i < dashes; i++) {
            boolean drawing = false;
            for (int k = 0; k <= 6; k++) {
                Vec point = groundBoundary(entry, 2*PI*(i + k/12.0)/dashes);
                if (!c.visible(point)) {
                    drawing = false;
                    continue;
                }
                if (drawing) boundary.lineTo(c.x(point), c.y(point));
                else boundary.moveTo(c.x(point), c.y(point));
                drawing = true;
            }
        }
        g.setColor(new Color(0x98ffae));
        g.setStroke(new BasicStroke(1.1f));
        g.draw(boundary);
    }

    /**
     * Переносит границу зоны с высоты орбиты на Землю с сохранением центрального угла.
     *
     * @param entry радиус-вектор точки входа в зону видимости
     * @param angle угол поворота в радианах
     * @return точка границы радиовидимости на единичной земной сфере
     */
    static Vec groundBoundary(Vec entry, double angle) {
        double r = hypot(entry.x, entry.z);
        return new Vec(r*cos(angle), entry.y, r*sin(angle)).unit();
    }

    /**
     * Рисует орбитальную дугу, её наземную трассу и границу видимости.
     *
     * @param g контекст рисования текущего кадра
     */
    private void orbit(Graphics2D g) {
        Camera c = camera;
        Trajectory.Orbital o = orbit;
        Path2D arc = new Path2D.Double(), trace = new Path2D.Double();
        boolean drawing = false;
        // Штрихи трассы закреплены за моментами пролёта.
        int period = model == null ? 10 : 4;
        for (int i = 0; i <= 160; i++) {
            Vec p = position(o, start + (end - start) * i / 160);
            if (i == 0) arc.moveTo(c.x(p),c.y(p)); else arc.lineTo(c.x(p),c.y(p));
            Vec ground = p.unit();
            if (c.visible(ground) && i % period <= period/2) {
                if (drawing) trace.lineTo(c.x(ground),c.y(ground));
                else trace.moveTo(c.x(ground),c.y(ground));
                drawing = true;
            } else drawing = false;
        }
        double radius = o.getOrbitRadius()/R;
        if (model != null) {
            visibilityCap(g, radius, position(o, start));
        } else {
            // Справочная граница видимости не определяет интервал расчёта.
            double gamma = c.gamma;
            visibilityCap(g, radius, new Vec(radius*sin(gamma), radius*cos(gamma), 0));
            double beta = o.minCentralAngle();
            if (beta < gamma) {
                double dt = acos(cos(gamma)/cos(beta)) / o.angularRate();
                Path2D pass = new Path2D.Double();
                for (int k = 0; k <= 100; k++) {
                    Vec p = position(o, o.closestApproachTime() + dt*(k/50.0 - 1));
                    if (k == 0) pass.moveTo(c.x(p), c.y(p)); else pass.lineTo(c.x(p), c.y(p));
                }
                g.setColor(new Color(117,237,255,130));
                g.setStroke(new BasicStroke(1.4f));
                g.draw(pass);
            }
        }
        g.setStroke(new BasicStroke(1.4f));
        g.setColor(new Color(173, 227, 236, 173));
        g.draw(trace);
        g.setColor(CYAN);
        for (int side = 0; side < 2; side++) {
            Vec p = position(o, side == 0 ? start : end);
            if (model != null) c.line(g, c.pivot, p);
            double x = c.x(p), y = c.y(p);
            g.fill(new Ellipse2D.Double(x-4,y-4,8,8));
            if (model != null && x >= 0 && x <= getWidth() && y > 83 && y < getHeight()-28) {
                String label = side == 0 ? "Вход" : "Выход";
                int width = g.getFontMetrics().stringWidth(label);
                int lx = (int) max(6, min(getWidth()-width-6, x - width*.5));
                caption(g, label, lx, (int)y - 25, CYAN);
            }
        }
        g.setStroke(new BasicStroke(5f));
        g.setColor(new Color(0, 183, 255, 65));
        g.draw(arc);
        g.setStroke(new BasicStroke(1.8f));
        g.setColor(CYAN);
        g.draw(arc);
    }

    /**
     * Выводит надпись на контрастной подложке поверх сцены.
     *
     * @param g контекст рисования текущего кадра
     * @param text текст для отображения
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param ink цвет подписи
     */
    private void caption(Graphics2D g, String text, int x, int y, Color ink) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(4, 16, 35, 190));
        g.fillRoundRect(x-4,y-fm.getAscent()-1,fm.stringWidth(text)+8,fm.getHeight()+2,6,6);
        g.setColor(ink);
        g.drawString(text,x,y);
    }

    /**
     * Дополняет сцену временем, дальностью и параметрами пролёта.
     *
     * @param g контекст рисования текущего кадра
     * @param w ширина области в пикселях
     * @param h высота области в пикселях
     */
    private void overlay(Graphics2D g, int w, int h) {
        g.setFont(g.getFont().deriveFont(Font.BOLD));
        String clock = "t = " + (model == null
                ? String.format(java.util.Locale.ROOT, "%.3f с", time)
                : SmoothingFrame.minutes(model.fromEntry(time)));
        String range = "R ист = " + SmoothingFrame.num(orbit.range(time)/1000) + " км";
        caption(g, clock, 10, 19, Color.WHITE);
        caption(g, range, w-g.getFontMetrics().stringWidth(range)-10, 19, GOLD);
        g.setFont(g.getFont().deriveFont(Font.PLAIN));
        if (shown > 0) {
            String measured = "R изм = " + SmoothingFrame.num(model.measured(shown-1)/1000) + " км";
            caption(g, measured, w-g.getFontMetrics().stringWidth(measured)-10, 42, Color.WHITE);
        }
        String info = "До трассы " + Math.round(data.getTrackDistance()) + " км";
        String zone = model == null ? "H = " + Math.round(data.getOrbitHeight()) + " км" : "Угол места ≥ " + (int) SmoothingModel.MIN_ELEVATION_DEG + "°";
        caption(g, info, 10, h-10, Color.WHITE);
        caption(g, zone, w-g.getFontMetrics().stringWidth(zone)-10, h-10, CYAN);
    }

    private FlightMesh stationMesh, spacecraftMesh;

    /**
     * Ориентирует зеркало по направлению связи и рисует антенну с неподвижным основанием.
     *
     * @param g контекст рисования текущего кадра
     * @param sat радиус-вектор КА в единицах радиуса Земли
     * @param direction направление оси зеркала на бортовую антенну
     */
    private void antenna(Graphics2D g, Vec sat, Vec direction) {
        Camera c = camera;
        double x = c.x(STATION), y = c.y(STATION);
        double size = c.dishSize;
        double horizontal = hypot(direction.x, direction.z);
        Vec forward = horizontal < 1e-10 ? new Vec(1,0,0)
                : new Vec(direction.x/horizontal, 0, direction.z/horizontal);
        Vec hinge = new Vec(-forward.z, 0, forward.x);
        Vec across = forward.mul(direction.y).plus(STATION.mul(-horizontal));
        Vec[] fixed = {new Vec(1,0,0), STATION, new Vec(0,0,1)};
        Vec[] mount = {forward, STATION, hinge};
        Vec[] mirror = {across, direction, hinge};
        g.setColor(new Color(3, 15, 29, 130));
        double shadow = size*.26;
        g.fill(new Ellipse2D.Double(x-shadow, y-shadow*c.eye.y, 2*shadow, 2*shadow*c.eye.y));
        if (stationMesh == null) stationMesh = new FlightMesh("dsn");
        stationMesh.draw(g, c.x(c.pivot), c.y(c.pivot), size, c.right, c.up, c.eye, fixed, mirror, mount, fixed);
        int labelY = (int)(y + (elevation > 1.15 ? size*.5 : 0)) + 20;
        if (labelY < getHeight() - 32 && (abs(c.x(sat) - x) > 130 || abs(c.y(sat) - labelY) > 23)) {
            caption(g, "Измеритель", (int)x - g.getFontMetrics().stringWidth("Измеритель")/2,
                    labelY, Color.WHITE);
        }
    }

    /**
     * Геометрия увеличенных моделей для рисунка. Не участвует в расчёте дальности.
     *
     * @author ssv
     */
    final class Link {
        final double size;
        final Vec[] axes;
        final Vec ground, onboard, direction;

        /**
         * Вычисляет ориентацию КА и обе точки подключения луча для текущего кадра.
         *
         * @param c камера с текущим масштабом и ориентацией
         * @param sat радиус-вектор КА в единицах радиуса Земли
         * @param time момент пролёта, с
         */
        Link(Camera c, Vec sat, double time) {
            Trajectory.Orbital o = orbit;
            double b = o.minCentralAngle();
            Vec radial = sat.unit();
            Vec normal = new Vec(0, sin(b), cos(b));
            double a = o.angularRate() * (time - o.closestApproachTime());
            Vec tangent = new Vec(cos(a), -sin(a)*cos(b), sin(a)*sin(b));
            double tilt = -1.11;
            Vec localY = radial.mul(cos(tilt)).plus(normal.mul(sin(tilt)));
            Vec localZ = normal.mul(cos(tilt)).plus(radial.mul(-sin(tilt)));
            double fullSize = max(54, min(228, c.scale * min(.215, 2.2*(c.radius-1)))) / 1.5;
            // Вблизи зенита спутник и станция проецируются почти в одну точку.
            double separation = hypot(c.x(sat)-c.x(STATION), c.y(sat)-c.y(STATION));
            size = fullSize * (.5 + .5 * min(1, separation/c.dishSize));
            axes = new Vec[]{tangent, localY, localZ};
            // Центр антенны Jason-1 в локальных координатах сетки КА.
            onboard = sat.plus(localY.mul(.05953 * size / c.scale))
                    .plus(localZ.mul(-.11863 * size / c.scale));
            direction = onboard.plus(c.pivot.mul(-1)).unit();
            // Условный фазовый центр DSN на оси у торца облучателя.
            ground = airborne ? STATION : c.pivot.plus(direction.mul(.3299 * c.dishSize / c.scale));
        }
    }
}
