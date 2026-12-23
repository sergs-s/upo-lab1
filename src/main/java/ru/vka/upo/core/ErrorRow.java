package ru.vka.upo.core;

/**
 * Строка таблицы ошибок оценивания: результат обработки одной выборки
 * измерений, привязанный к моменту времени t₀.
 * Для привязки используется момент выбранного отсчёта. Границы выборки задаются отдельно от него.
 *
 * @author ssv
 */
public class ErrorRow {

    private final double time;          // момент привязки, с
    private final double windowStart;   // начало интервала усреднения, с
    private final double windowEnd;     // конец интервала усреднения, с
    private final double rangeDynamic;  // ERD, м
    private final double rangeRandom;   // ERS, м
    private final double speedDynamic;  // EVD, м/с
    private final double speedRandom;   // EVS, м/с
    private final boolean insideInterval;

    /**
     * Объединяет границы выборки, время привязки и составляющие ошибок для строки результатов.
     *
     * @param time момент пролёта, с
     * @param windowStart время первого отсчёта выборки, с
     * @param windowEnd время последнего отсчёта выборки, с
     * @param rangeDynamic динамическая ошибка дальности, м
     * @param rangeRandom СКО случайной ошибки дальности, м
     * @param speedDynamic динамическая ошибка скорости, м/с
     * @param speedRandom СКО случайной ошибки скорости, м/с
     * @param insideInterval true, если выборка лежит в интервале измерений
     */
    public ErrorRow(double time, double windowStart, double windowEnd,
            double rangeDynamic, double rangeRandom,
            double speedDynamic, double speedRandom, boolean insideInterval) {
        this.time = time;
        this.windowStart = windowStart;
        this.windowEnd = windowEnd;
        this.rangeDynamic = rangeDynamic;
        this.rangeRandom = rangeRandom;
        this.speedDynamic = speedDynamic;
        this.speedRandom = speedRandom;
        this.insideInterval = insideInterval;
    }

    /**
     * Возвращает время привязки строки в секундах.
     *
     * @return момент привязки строки, с
     */
    public double getTime() {
        return time;
    }

    /**
     * Возвращает начало выборки в секундах от начала измерений.
     *
     * @return начало выборки в секундах от начала измерений
     */
    public double getWindowStart() {
        return windowStart;
    }

    /**
     * Возвращает время последнего отсчёта выборки в секундах.
     *
     * @return время последнего отсчёта выборки в секундах
     */
    public double getWindowEnd() {
        return windowEnd;
    }

    /**
     * ERD – динамическая ошибка оценивания дальности, м.
     *
     * @return модуль динамической ошибки дальности в метрах
     */
    public double getRangeDynamic() {
        return rangeDynamic;
    }

    /**
     * ERS – случайная ошибка (СКО) оценивания дальности, м.
     *
     * @return СКО дальности в метрах
     */
    public double getRangeRandom() {
        return rangeRandom;
    }

    /**
     * ER – полная средняя квадратическая ошибка оценивания дальности, м.
     *
     * @return полная среднеквадратическая ошибка дальности в метрах
     */
    public double getRangeTotal() {
        return Math.hypot(rangeDynamic, rangeRandom);
    }

    /**
     * EVD – динамическая ошибка оценивания радиальной скорости, м/с.
     *
     * @return модуль динамической ошибки скорости в м/с
     */
    public double getSpeedDynamic() {
        return speedDynamic;
    }

    /**
     * EVS – случайная ошибка (СКО) оценивания радиальной скорости, м/с.
     *
     * @return СКО скорости в м/с
     */
    public double getSpeedRandom() {
        return speedRandom;
    }

    /**
     * EV – полная средняя квадратическая ошибка оценивания скорости, м/с.
     *
     * @return полная среднеквадратическая ошибка скорости в м/с
     */
    public double getSpeedTotal() {
        return Math.hypot(speedDynamic, speedRandom);
    }

    /**
     * Интервал усреднения целиком лежит внутри интервала измерений.
     *
     * @return true для выборки, целиком лежащей внутри интервала измерений
     */
    public boolean isInsideInterval() {
        return insideInterval;
    }
}
