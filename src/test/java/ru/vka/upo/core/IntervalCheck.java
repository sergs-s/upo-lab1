package ru.vka.upo.core;

import java.util.List;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Notebook;
import ru.vka.upo.model.Validation;

/** Границы расстановки и независимая проверка всех фактических строк. */
public final class IntervalCheck {
    private static int checks;

    private IntervalCheck() {
    }

    private static void check(boolean ok, String description) {
        checks++;
        if (!ok) {
            throw new AssertionError(description);
        }
    }

    private static void near(double actual, double expected) {
        check(Math.abs(actual - expected) <= 1e-10, actual + " вместо " + expected);
    }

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

    private static void print(String kind, Processor.Mode mode, InputData.Measured measured,
            double step, ErrorRow r) {
        System.out.println(kind + "|" + mode.name() + "|" + measured.name() + "|" + step
                + "|" + r.getWindowStart() + "|" + r.getTime() + "|" + r.getRangeDynamic()
                + "|" + r.getRangeRandom() + "|" + r.getRangeTotal() + "|" + r.getSpeedDynamic()
                + "|" + r.getSpeedRandom() + "|" + r.getSpeedTotal());
    }
}
