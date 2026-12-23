package ru.vka.upo.core;

import java.util.List;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Validation;

/**
 * Границы расстановки и независимая проверка всех фактических строк.
 * Режим probe выводит данные для внешнего сопоставления, обычный запуск проверяет границы
 * автоматически.
 *
 * @author ssv
 */
public final class IntervalCheck {
    private static int checks;

    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private IntervalCheck() {
    }

    /**
     * Прерывает сценарий при нарушении проверяемого условия.
     *
     * @param ok true при успешном выполнении проверки
     * @param description пояснение при нарушении условия
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void check(boolean ok, String description) {
        checks++;
        if (!ok) {
            throw new AssertionError(description);
        }
    }

    /**
     * Сверяет числовой результат с ожидаемым с учётом допуска.
     *
     * @param actual полученный результат
     * @param expected ожидаемый результат
     */
    private static void near(double actual, double expected) {
        check(Math.abs(actual - expected) <= 1e-10, actual + " вместо " + expected);
    }

    /**
     * True при совпадении с сохранённым хешем, false при повреждённом формате.
     *
     * @param interval длительность измерений Tизм, с
     * @param n число отсчётов N в выборке
     * @param step шаг измерений Δt, с
     * @param anchor номер отсчёта привязки M0 от 1 до N
     * @param k ожидаемое число выборок, ноль означает недопустимый режим
     * @throws AssertionError при нарушении проверяемого условия сценария
     */
    private static void verify(double interval, int n, double step, int anchor, int k) {
        InputData d = new InputData();
        d.setInterval(interval);
        d.setSampleSize(n);
        d.setAnchor(anchor);
        d.setStep(step);
        d.setDegree(1);
        check(Validation.isComputable(Validation.check(d)) == (k > 0), "Ввод " + step);
        for (Processor.Mode mode : new Processor.Mode[] {Processor.Mode.ANCHOR, Processor.Mode.AVERAGED}) {
            for (InputData.Measured measured : InputData.Measured.values()) {
                d.setMeasured(measured);
                Processor p = new Processor(d).setMode(mode);
                if (k == 0) {
                    try {
                        p.table();
                        throw new AssertionError("Принят шаг " + step);
                    } catch (IllegalArgumentException e) {
                        check(e.getMessage().contains(Validation.limitText(d)), "Нет предела шага");
                    }
                    continue;
                }
                List<ErrorRow> rows = p.table();
                check(rows.size() == k, "Число выборок: " + rows.size() + " вместо " + k);
                double end = -step;
                for (int i = 0; i < k; i++) {
                    ErrorRow row = rows.get(i);
                    double span = (n - 1) * step;
                    double start = (interval - span) * (k == 1 ? 0.5 : (double) i / (k - 1));
                    near(row.getWindowStart(), start);
                    near(row.getWindowEnd(), start + span);
                    near(row.getTime(), start + (anchor - 1) * step);
                    check(row.getWindowStart() - end >= step - 1e-10, "Общий отсчёт");
                    check(row.isInsideInterval(), "Выход за интервал измерений");
                    end = row.getWindowEnd();
                }
            }
        }
    }

    /**
     * Проверяет пороги размещения выборок и предельные шаги или печатает данные для сверки режимов.
     *
     * @param args первый аргумент probe включает вывод данных для сверки, без него выполняются проверки
     */
    public static void main(String[] args) {
        if (args.length > 0 && "probe".equals(args[0])) {
            probe();
            return;
        }
        for (int k = 1; k <= 5; k++) {
            double threshold = 180.0 / (49 * k - 1);
            verify(180, 49, threshold, 7, k);
            verify(180, 49, Math.nextDown(threshold), 7, k);
            verify(180, 49, Math.nextUp(threshold), 7, k - 1);
        }
        verify(180, 49, 0.1, 25, 5);
        verify(180, 49, 1, 25, 3);
        verify(180, 49, 3.75, 25, 1);
        verify(180, 49, 3.75, 49, 1);
        verify(180, 49, 3.76, 1, 0);
        verify(180, 37, 1, 19, 4);
        verify(127.5, 49, 2, 5, 1);
        verify(0.3, 4, 0.1, 3, 1);
        verify(0.7, 4, 0.1, 1, 2);
        verify(60, 49, 1.25, 1, 1);
        verify(60, 49, 1.26, 1, 0);
        InputData base = new InputData();
        for (double value : Notebook.Item.C.getDefaults()) {
            check(Notebook.Item.C.apply(base, value, 2, true).getAnchor() == (value + 1) / 2,
                    "Середина в пункте в");
            check(Notebook.Item.C.apply(base, value, 2, false).getAnchor() == 1, "Начало в пункте в");
        }
        for (double step : new double[] {0.1, 1, 3.75}) {
            base.setStep(step);
            for (ErrorRow row : new Processor(base).setMode(Processor.Mode.ANCHOR).table()) {
                System.out.println(step + ": " + row.getWindowStart() + " – " + row.getWindowEnd()
                        + ", привязка " + row.getTime());
            }
        }
        System.out.println("Проверок пройдено: " + checks);
    }

    /** Запускается также со старыми классами для сравнения в одинаковых точках. */
    private static void probe() {
        for (Processor.Mode mode : Processor.Mode.values()) {
            for (InputData.Measured measured : InputData.Measured.values()) {
                InputData d = new InputData();
                d.setMeasured(measured);
                d.setDegree(2);
                for (double step : new double[] {0.1, 1, 3.75}) {
                    d.setStep(step);
                    Processor p = new Processor(d).setMode(mode);
                    for (ErrorRow row : p.table()) {
                        print("table", mode, measured, step, row);
                    }
                    for (double start : step == 1 ? new double[] {0, 66, 132} : new double[] {0}) {
                        print("fixed", mode, measured, step, p.row(start));
                    }
                }
            }
        }
    }

    /**
     * Печатает строку результатов для сопоставления запусков разных режимов.
     *
     * @param kind обозначение проверяемого случая
     * @param mode режим расчёта ошибок
     * @param measured состав измеряемых величин
     * @param step шаг измерений Δt, с
     * @param r строка рассчитанных ошибок
     */
    private static void print(String kind, Processor.Mode mode, InputData.Measured measured,
            double step, ErrorRow r) {
        System.out.println(kind + "|" + mode.name() + "|" + measured.name() + "|" + step
                + "|" + r.getWindowStart() + "|" + r.getTime() + "|" + r.getRangeDynamic()
                + "|" + r.getRangeRandom() + "|" + r.getRangeTotal() + "|" + r.getSpeedDynamic()
                + "|" + r.getSpeedRandom() + "|" + r.getSpeedTotal());
    }
}
