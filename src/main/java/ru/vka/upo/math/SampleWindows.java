package ru.vka.upo.math;

/**
 * До пяти непересекающихся выборок. Между крайними измерениями
 * соседних выборок оставляем не менее одного шага. Единственную
 * выборку располагаем симметрично относительно середины интервала.
 *
 * <h2>Как размечала прежняя программа</h2>
 *
 * Прежняя программа отсчитывала начало k-й выборки не по времени,
 * а по номеру измерения, и делала это так:
 *
 * <ol>
 *   <li>шаг между началами выборок в измерениях есть целая часть
 *       T<sub>К</sub>/5/Δt, причём шаг измерений Δt хранился числом
 *       одинарной точности, а деление выполнялось в двойной. Из-за этого,
 *       например, при T<sub>К</sub> = 180 с и Δt = 0,1 с получается
 *       180/5/0,1 = 359,999994, целая часть которого 359, а не 360:
 *       выборки идут через 35,9 с вместо 36 с;</li>
 *   <li>сам момент набирается повторным прибавлением шага Δt в одинарной
 *       точности, отчего накапливается снос: при Δt = 0,01 с и 18000
 *       прибавлениях последняя выборка начинается в 179,98 с;</li>
 *   <li>выборку, не укладывающуюся в запас 1,2·T<sub>К</sub>, программа
 *       не считала вовсе – поэтому при больших N в её таблице пять строк
 *       превращаются в четыре.</li>
 * </ol>
 *
 * Всё это восстановлено по прогонам самой прежней программы и проверено
 * на 20 сочетаниях T<sub>К</sub>, Δt, N и M0 без расхождений. Здесь оно
 * воспроизведено намеренно: иначе таблицы новой программы нельзя было бы
 * сопоставить с прежними расчётами построчно.
 *
 * Проверить разметку можно прямым счётом: при T<sub>К</sub> = 180 с,
 * Δt = 0,1 с способ прежней программы обязан дать 35,9; 71,8; 107,7; 143,6
 * и 179,5 с, а равномерный при N = 49 – 0; 43,8; 87,6; 131,4 и 175,2 с.
 *
 * @author ssv
 */
public final class SampleWindows {

    public static final int MAX_ROWS = 5;

    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private SampleWindows() {
    }

    /**
     * Деление вместо умножения позволяет принять шаг, равный самому пределу.
     * Десятичная запись исходных данных учитывает, например, 0,3 / 3 = 0,1.
     *
     * @param interval длительность измерений Tизм, с
     * @param gaps число промежутков между отсчётами
     * @return предельный шаг в секундах с учётом округления на границе
     */
    private static double limit(double interval, long gaps) {
        double decimal = java.math.BigDecimal.valueOf(interval)
                .divide(java.math.BigDecimal.valueOf(gaps), java.math.MathContext.DECIMAL128)
                .doubleValue();
        return Math.max(decimal, interval / gaps);
    }

    /**
     * Делит доступное время на N − 1 промежутков между отсчётами.
     *
     * @param interval длительность измерений Tизм, с
     * @param n число отсчётов N в выборке
     * @return наибольший допустимый шаг в секундах или NaN при неположительном интервале либо N меньше
     *     двух
     */
    public static double maxStep(double interval, int n) {
        return n >= 2 && Double.isFinite(interval) && interval > 0
                ? limit(interval, n - 1L) : Double.NaN;
    }

    /**
     * Наибольшее k, для которого (kN − 1)Δt ≤ Tизм. Ноль означает запрет расчёта.
     *
     * @param interval длительность измерений Tизм, с
     * @param n число отсчётов N в выборке
     * @param step шаг измерений Δt, с
     * @param maxRows верхняя граница числа выборок
     * @return число выборок от нуля до maxRows, ноль при недопустимом шаге
     */
    public static int count(double interval, int n, double step, int maxRows) {
        if (maxRows < 1 || !(step > 0 && step <= maxStep(interval, n))) {
            return 0;
        }
        for (int k = Math.min(maxRows, MAX_ROWS); k > 1; k--) {
            if (step <= limit(interval, (long) k * n - 1)) {
                return k;
            }
        }
        return 1;
    }

    /**
     * Размещает крайние выборки у границ наблюдения, а промежуточные с одинаковым сдвигом. Между соседними
     * выборками остаётся хотя бы один шаг.
     *
     * @param interval длительность измерений Tизм, с
     * @param sampleSize число измерений N в выборке
     * @param step шаг измерений Δt, с
     * @param maxRows верхняя граница числа выборок
     * @return начала непересекающихся выборок в секундах, единственная выборка центрируется
     * @throws IllegalArgumentException если выборка не помещается в интервал измерений
     */
    public static double[] uniform(double interval, int sampleSize, double step,
            int maxRows) {
        int rows = count(interval, sampleSize, step, maxRows);
        if (rows == 0) {
            throw new IllegalArgumentException("Выборка не помещается в интервал измерений.");
        }
        double last = Math.max(interval - (sampleSize - 1) * step, 0.0);
        if (rows == 1) {
            return new double[] {last / 2};
        }
        double[] starts = new double[rows];
        starts[rows - 1] = last;
        for (int i = 1; i < rows - 1; i++) {
            starts[i] = last * i / (rows - 1);
        }
        return starts;
    }

    /**
     * Разметка прежней программы: по номерам измерений, с накоплением
     * шага в одинарной точности.
     *
     * @param interval интервал измерений T<sub>К</sub>, с
     * @param step шаг измерений Δt, с
     * @param rows число выборок (строк таблицы)
     * @return времена начала выборок в секундах по исторической схеме
     */
    public static double[] legacy(double interval, double step, int rows) {
        double[] starts = new double[rows];
        float singleStep = (float) step;
        // деление ведётся в двойной точности, а шаг взят одинарной:
        // именно это сочетание и даёт 359 вместо 360 при Δt = 0,1 с
        int perWindow = (int) (interval / rows / (double) singleStep);
        float time = 0f;
        int made = 0;
        for (int k = 1; k <= rows; k++) {
            while (made < k * perWindow) {
                time += singleStep;
                made++;
            }
            starts[k - 1] = time;
        }
        return starts;
    }

    /**
     * Укладывается ли выборка в запас, за которым прежняя программа её
     * уже не считала. Запас составляет 1,2 интервала измерений и
     * отсчитывается по полной длине выборки N·Δt (не (N−1)Δt) – так это
     * определено в самой прежней программе.
     *
     * @param windowStart время первого отсчёта выборки, с
     * @param interval длительность измерений Tизм, с
     * @param sampleSize число измерений N в выборке
     * @param step шаг измерений Δt, с
     * @return true, если выполнено историческое ограничение на конец выборки
     */
    public static boolean fitsLegacyLimit(double windowStart, double interval,
            int sampleSize, double step) {
        double limit = 1.2 * interval;
        double span = sampleSize * step;
        return windowStart + span <= limit + 1e-9;
    }

    /**
     * Момент привязки внутри выборки в отсчёте прежней программы:
     * начало выборки плюс (M0 − 1) шагов, набранных повторным сложением
     * в одинарной точности.
     *
     * При мелком шаге это заметно отличается от произведения: например,
     * при Δt = 0,01 с и M0 = 25 накопление даёт не ровно 0,24 с. Разница
     * невелика, но в таблицу моментов времени она входит, и без неё
     * построчное сравнение с прежней программой не сходится.
     *
     * @param windowStart время первого отсчёта выборки, с
     * @param step шаг измерений Δt, с
     * @param anchor номер отсчёта привязки M0 от 1 до N
     * @return момент привязки по правилам исходной программы, с
     */
    public static double legacyAnchorTime(double windowStart, double step, int anchor) {
        float acc = (float) windowStart;
        float singleStep = (float) step;
        for (int i = 1; i < anchor; i++) {
            acc += singleStep;
        }
        return acc;
    }

    /**
     * Момент привязки внутри выборки в обычном отсчёте: начало выборки
     * плюс (M0 − 1) шагов, посчитанных умножением в двойной точности.
     *
     * @param windowStart время первого отсчёта выборки, с
     * @param step шаг измерений Δt, с
     * @param anchor номер отсчёта привязки M0 от 1 до N
     * @return момент привязки с отсчётом M0 от единицы, с
     */
    public static double anchorTime(double windowStart, double step, int anchor) {
        return windowStart + (anchor - 1) * step;
    }
}
