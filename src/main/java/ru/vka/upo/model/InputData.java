package ru.vka.upo.model;

/**
 * Исходные данные для расчёта: параметры траектории и условий измерений
 * и параметры режима обработки.
 *
 * Обозначения соответствуют практикуму 3718-23 и прежней программе:
 * P0 – признак траектории, KV – признак измеряемых параметров,
 * TK – интервал измерений, m – степень аппроксимирующего полинома,
 * N – объём выборки, T – шаг измерений, M0 – момент привязки,
 * NIP – расстояние до трассы, HV – высота орбиты, SR и SV – СКО
 * измерений дальности и скорости. Траверзного расстояния TR и
 * относительной скорости V0 прежней программы нет: при бортовом
 * измерителе он и объект лишь меняются местами (см. core.Trajectory),
 * и траектория задаётся теми же высотой орбиты и расстоянием до трассы.
 * Условия изменяются через свойства. Перед расчётом набор проверяют в Validation, а для отдельных
 * опытов используют копии.
 *
 * @author ssv
 */
public class InputData implements Cloneable {

    /**
     * Признак траектории: измеритель наземный или бортовой.
     * Выбор определяет геометрию пролёта и то, на каком конце линии связи находится измеритель.
     *
     * @author ssv
     */
    public enum Measurer {
        GROUND("наземный измеритель"),
        AIRBORNE("бортовой измеритель");

        private final String title;

        /**
         * Закрепляет подпись элемента перечисления для списков выбора.
         *
         * @param title подпись для отображения
         */
        Measurer(String title) {
            this.title = title;
        }

        /**
         * Формирует подпись для отображения без изменения данных объекта.
         *
         * @return подпись текущего значения для списка выбора
         */
        @Override
        public String toString() {
            return title;
        }
    }

    /**
     * Признак скорости: какие параметры измеряются.
     * Признаки hasRange и hasVelocity определяют, какие ошибки измерений требуется задать.
     *
     * @author ssv
     */
    public enum Measured {
        RANGE("только дальность"),
        VELOCITY("только радиальная скорость"),
        BOTH("дальность и радиальная скорость");

        private final String title;

        /**
         * Закрепляет подпись элемента перечисления для списков выбора.
         *
         * @param title подпись для отображения
         */
        Measured(String title) {
            this.title = title;
        }

        /**
         * Учитывает как отдельное измерение дальности, так и совместный режим.
         *
         * @return true, если измеряется дальность
         */
        public boolean hasRange() {
            return this != VELOCITY;
        }

        /**
         * Учитывает как отдельное измерение скорости, так и совместный режим.
         *
         * @return true, если измеряется радиальная скорость
         */
        public boolean hasVelocity() {
            return this != RANGE;
        }

        /**
         * Формирует подпись для отображения без изменения данных объекта.
         *
         * @return подпись текущего значения для списка выбора
         */
        @Override
        public String toString() {
            return title;
        }
    }

    private Measurer measurer = Measurer.GROUND;
    private Measured measured = Measured.RANGE;

    /** Интервал измерений TK, с. */
    private double interval = 180.0;
    /** Высота орбиты HV, км. */
    private double orbitHeight = 1000.0;
    /** Расстояние до трассы NIP, км: от точки на поверхности Земли (измерителя
     *  или, при бортовом измерителе, объекта) до проекции орбиты. */
    private double trackDistance = 50.0;

    /** СКО измерения дальности, м. */
    private double sigmaRange = 10.0;
    /**
     * СКО измерения радиальной скорости, м/с. Значение по умолчанию 0,01 м/с –
     * типовое для наземных измерительных пунктов, измеряющих КА (практикум
     * кафедры «РНСиК», 2018, лабораторная работа по вторичной обработке).
     */
    private double sigmaVelocity = 0.01;

    /** Степень аппроксимирующего полинома m. */
    private int degree = 0;
    /** Объём выборки N. */
    private int sampleSize = 49;
    /** Шаг измерений Δt, с. */
    private double step = 0.1;
    /** Момент привязки M0: номер измерения в выборке, нумерация с единицы. */
    private int anchor = 25;

    /**
     * Длительность интервала усреднения Tу = (N − 1)Δt, с.
     *
     * @return Длительность интервала усреднения Tу = (N − 1)Δt, с
     */
    public double averagingInterval() {
        return (sampleSize - 1) * step;
    }

    /**
     * Наибольшая допустимая степень полинома при текущем объёме выборки.
     *
     * @return Наибольшая допустимая степень полинома при текущем объёме выборки
     */
    public int maxDegree() {
        return Math.max(0, sampleSize - 1);
    }

    /** Устанавливает привязку в середину выборки. */
    public void setAnchorToMiddle() {
        anchor = (sampleSize + 1) / 2;
    }

    /**
     * Возвращает тип измерителя, определяющий модель движения.
     *
     * @return тип измерителя, определяющий модель движения
     */
    public Measurer getMeasurer() {
        return measurer;
    }

    /**
     * Задаёт тип измерителя, определяющий модель движения.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param measurer тип измерителя
     */
    public void setMeasurer(Measurer measurer) {
        this.measurer = measurer;
    }

    /**
     * Возвращает состав измерений дальности и скорости.
     *
     * @return состав измеряемых параметров
     */
    public Measured getMeasured() {
        return measured;
    }

    /**
     * Задаёт состав измерений, от которого зависят доступные поля СКО и смысл степени полинома.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param measured измеряемые величины текущего опыта
     */
    public void setMeasured(Measured measured) {
        this.measured = measured;
    }

    /**
     * Возвращает продолжительность измерений в секундах.
     *
     * @return общая длительность наблюдения в секундах
     */
    public double getInterval() {
        return interval;
    }

    /**
     * Задаёт продолжительность измерений в секундах.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param interval длительность измерений Tизм, с
     */
    public void setInterval(double interval) {
        this.interval = interval;
    }

    /**
     * Возвращает высоту орбиты в километрах.
     *
     * @return высота орбиты над поверхностью в километрах
     */
    public double getOrbitHeight() {
        return orbitHeight;
    }

    /**
     * Задаёт высоту орбиты в километрах.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param orbitHeight высота орбиты, км
     */
    public void setOrbitHeight(double orbitHeight) {
        this.orbitHeight = orbitHeight;
    }

    /**
     * Возвращает расстояние до трассы в километрах.
     *
     * @return расстояние до трассы в километрах
     */
    public double getTrackDistance() {
        return trackDistance;
    }

    /**
     * Задаёт расстояние до трассы в километрах.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param trackDistance расстояние до трассы в километрах
     */
    public void setTrackDistance(double trackDistance) {
        this.trackDistance = trackDistance;
    }

    /**
     * Возвращает СКО измерения дальности в метрах.
     *
     * @return стандартное отклонение ошибки дальности в метрах
     */
    public double getSigmaRange() {
        return sigmaRange;
    }

    /**
     * Задаёт СКО измерения дальности в метрах.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param sigmaRange СКО измерения дальности, м
     */
    public void setSigmaRange(double sigmaRange) {
        this.sigmaRange = sigmaRange;
    }

    /**
     * Возвращает СКО измерения скорости в м/с.
     *
     * @return стандартное отклонение ошибки скорости в м/с
     */
    public double getSigmaVelocity() {
        return sigmaVelocity;
    }

    /**
     * Задаёт СКО измерения скорости в м/с.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param sigmaVelocity СКО измерения скорости, м/с
     */
    public void setSigmaVelocity(double sigmaVelocity) {
        this.sigmaVelocity = sigmaVelocity;
    }

    /**
     * Возвращает степень полинома, при измерении одной скорости это степень полинома скорости.
     *
     * @return степень аппроксимирующего полинома в текущем режиме
     */
    public int getDegree() {
        return degree;
    }

    /**
     * Задаёт степень полинома, при измерении одной скорости это степень полинома скорости.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param degree степень от нуля до N − 1 для допустимого набора
     */
    public void setDegree(int degree) {
        this.degree = degree;
    }

    /**
     * Возвращает число отсчётов N в одной выборке.
     *
     * @return объём одной выборки в отсчётах
     */
    public int getSampleSize() {
        return sampleSize;
    }

    /**
     * Задаёт число отсчётов N в одной выборке.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param sampleSize объём выборки, для расчёта требуется минимум два отсчёта
     */
    public void setSampleSize(int sampleSize) {
        this.sampleSize = sampleSize;
    }

    /**
     * Возвращает шаг между измерениями в секундах.
     *
     * @return интервал между соседними отсчётами в секундах
     */
    public double getStep() {
        return step;
    }

    /**
     * Задаёт шаг между измерениями в секундах.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param step положительный шаг в секундах, не более Tизм / (N − 1)
     */
    public void setStep(double step) {
        this.step = step;
    }

    /**
     * Возвращает номер отсчёта привязки M0 от 1 до N.
     *
     * @return порядковый номер привязки от 1 до N
     */
    public int getAnchor() {
        return anchor;
    }

    /**
     * Задаёт номер отсчёта привязки M0 от 1 до N.
     * Проверку совместимости с остальными параметрами выполняют после заполнения набора.
     *
     * @param anchor номер отсчёта привязки M0 от 1 до N
     */
    public void setAnchor(int anchor) {
        this.anchor = anchor;
    }

    /**
     * Копирует параметры для независимого изменения условий следующего опыта.
     *
     * @return отдельный набор параметров с теми же значениями полей
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    @Override
    public InputData clone() {
        try {
            return (InputData) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
}
