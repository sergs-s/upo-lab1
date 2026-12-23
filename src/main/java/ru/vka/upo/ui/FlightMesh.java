package ru.vka.upo.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import ru.vka.upo.ui.Flight3D.Vec;
import static java.lang.Math.*;

/**
 * Ортографическая отрисовка моделей NASA с буфером глубины и сглаживанием.
 * Координаты нормированы по размаху панелей КА либо диаметру зеркала.
 * Источники и описание преобразования — в models.txt.
 *
 * @author ssv
 */
final class FlightMesh {
    private static final int AA = 3;
    private final Part[] parts;
    private BufferedImage image;
    private float[] depth;
    private int[] pixels;
    private int width;

    /**
     * Группа треугольников одного узла модели. Хранит исходные вершины отдельно от буфера проекции для
     * повторной отрисовки.
     *
     * @author ssv
     */
    private static final class Part {
        final int joint, color;
        final float[] local, view;
        final int[] indices;

        /**
         * Читает вершины, цвет и треугольники одной части сетки из потока.
         *
         * @param in открытый поток данных
         * @throws IOException при ошибке чтения или записи файла для FlightMesh
         */
        Part(DataInputStream in) throws IOException {
            joint = in.readUnsignedByte();
            color = in.readInt();
            local = new float[in.readUnsignedShort() * 3];
            view = new float[local.length];
            indices = new int[in.readUnsignedShort() * 3];
            for (int i = 0; i < local.length; i++) local[i] = in.readShort() / 30000f;
            for (int i = 0; i < indices.length; i++) indices[i] = in.readUnsignedShort() * 3;
        }
    }

    /**
     * Загружает сжатую модель из ресурсов приложения и разделяет её на подвижные узлы.
     *
     * @param name имя модели в ресурсах без расширения
     * @throws IllegalStateException если ресурс модели отсутствует или повреждён
     */
    FlightMesh(String name) {
        String path = "/ru/vka/upo/" + name + ".mesh.gz";
        try (InputStream source = FlightMesh.class.getResourceAsStream(path)) {
            if (source == null) throw new FileNotFoundException(path);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(source)))) {
                parts = new Part[in.readUnsignedShort()];
                for (int i = 0; i < parts.length; i++) parts[i] = new Part(in);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Не удалось загрузить модель " + name, ex);
        }
    }

    /**
     * Проецирует части сетки по осям их шарниров и выводит изображение с учётом глубины.
     *
     * @param g контекст рисования текущего кадра
     * @param x абсцисса в пикселях
     * @param y ордината в пикселях
     * @param size размер при отрисовке в пикселях
     * @param right горизонтальная ось камеры
     * @param up вертикальная ось камеры
     * @param eye направление на наблюдателя
     * @param axes локальные базисы частей модели по номерам шарниров
     */
    void draw(Graphics2D g, double x, double y, double size, Vec right, Vec up, Vec eye,
              Vec[]... axes) {
        int side = (int) ceil(size * .70) * 2;
        if (width != side * AA) {
            width = side * AA;
            image = new BufferedImage(width, width, BufferedImage.TYPE_INT_ARGB_PRE);
            pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            depth = new float[pixels.length];
        }
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        Arrays.fill(pixels, 0);
        for (Part part : parts) {
            Vec[] basis = axes[part.joint];
            Vec a = basis[0], b = basis[1], c = basis[2];
            float ax = (float) right.dot(a), bx = (float) right.dot(b), cx = (float) right.dot(c);
            float ay = (float) up.dot(a), by = (float) up.dot(b), cy = (float) up.dot(c);
            float az = (float) eye.dot(a), bz = (float) eye.dot(b), cz = (float) eye.dot(c);
            float scale = (float) size * AA;
            float[] p = part.view;
            for (int i = 0; i < p.length; i += 3) {
                float u = part.local[i], v = part.local[i+1], w = part.local[i+2];
                p[i] = width / 2 + scale * (ax*u + bx*v + cx*w);
                p[i+1] = width / 2 - scale * (ay*u + by*v + cy*w);
                p[i+2] = scale * (az*u + bz*v + cz*w);
            }
            int[] f = part.indices;
            for (int i = 0; i < f.length; i += 3) triangle(p, f[i], f[i+1], f[i+2], part.color);
        }
        // Усредняем покрытие каждого пикселя, в том числе тонких ферм и стоек.
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                int count = 0, r = 0, b = 0, green = 0;
                for (int v = 0; v < AA; v++) {
                    int start = (j*AA + v)*width + i*AA;
                    for (int u = 0; u < AA; u++) {
                        int color = pixels[start + u];
                        if (color == 0) continue;
                        count++;
                        r += color >> 16 & 255;
                        green += color >> 8 & 255;
                        b += color & 255;
                    }
                }
                int n = AA*AA;
                pixels[j*width+i] = (255*count/n << 24) | (r/n << 16) | (green/n << 8) | b/n;
            }
        }
        int left = (int) round(x) - side/2, top = (int) round(y) - side/2;
        g.drawImage(image, left, top, left+side, top+side, 0, 0, side, side, null);
    }

    /**
     * Растеризует грань сетки с проверкой глубины пикселей.
     *
     * @param p буфер проекций вершин
     * @param a смещение первой вершины в буфере
     * @param b смещение второй вершины в буфере
     * @param c смещение третьей вершины в буфере
     * @param color цвет отрисовки
     */
    private void triangle(float[] p, int a, int b, int c, int color) {
        float x = p[a], y = p[a+1], z = p[a+2];
        float ux = p[b]-x, uy = p[b+1]-y, uz = p[b+2]-z;
        float vx = p[c]-x, vy = p[c+1]-y, vz = p[c+2]-z;
        float nz = ux*vy - uy*vx;
        if (abs(nz) < .01f) return;
        int x0 = max(0, (int) ceil(min(x, min(p[b],p[c]))));
        int x1 = min(width-1, (int) max(x, max(p[b],p[c])));
        int y0 = max(0, (int) ceil(min(y, min(p[b+1],p[c+1]))));
        int y1 = min(width-1, (int) max(y, max(p[b+1],p[c+1])));
        if (x0 > x1 || y0 > y1) return;
        float nx = uy*vz - uz*vy, ny = uz*vx - ux*vz;
        double light = .52 + .65 * max(0, copySign(1, nz) * (-.45*nx - .68*ny + .58*nz)
                / sqrt(nx*nx + ny*ny + nz*nz));
        int rgb = 0xff000000 | min(255, (int) ((color >> 16 & 255)*light)) << 16
                | min(255, (int) ((color >> 8 & 255)*light)) << 8 | min(255, (int) ((color & 255)*light));
        float inv = 1 / nz;
        for (int j = y0; j <= y1; j++) {
            for (int i = x0; i <= x1; i++) {
                float s = ((i-x)*vy - (j-y)*vx)*inv;
                float t = ((j-y)*ux - (i-x)*uy)*inv;
                if (s < 0 || t < 0 || s+t > 1) continue;
                float d = z + s*uz + t*vz;
                int index = j*width + i;
                if (d > depth[index]) {
                    depth[index] = d;
                    pixels[index] = rgb;
                }
            }
        }
    }
}
