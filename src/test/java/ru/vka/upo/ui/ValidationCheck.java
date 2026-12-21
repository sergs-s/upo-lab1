package ru.vka.upo.ui;

import java.lang.reflect.Field;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import ru.vka.upo.model.InputData;
import ru.vka.upo.model.Validation;

/** Проверка числовых параметров и дополнительного окна без открытия экрана. */
public final class ValidationCheck {
    private ValidationCheck() {
    }

    private static boolean valid(InputData d) {
        return Validation.isComputable(Validation.check(d));
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) throws Exception {
        for (String property : new String[] {"Interval", "Step", "OrbitHeight",
                "TrackDistance", "SigmaRange", "SigmaVelocity"}) {
            for (double value : new double[] {Double.NaN, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY, Double.parseDouble("1e999")}) {
                InputData d = new InputData();
                d.setMeasured(InputData.Measured.BOTH);
                check(valid(d), "Допустимые данные");
                InputData.class.getMethod("set" + property, double.class).invoke(d, value);
                check(!valid(d), property + " = " + value);
            }
        }
        InputData range = new InputData();
        range.setSigmaVelocity(Double.NaN);
        check(valid(range), "Неиспользуемая СКО скорости");
        InputData speed = new InputData();
        speed.setMeasured(InputData.Measured.VELOCITY);
        speed.setSigmaRange(Double.NaN);
        check(valid(speed), "Неиспользуемая СКО дальности");
        java.lang.reflect.Method notebook = Class.forName(NotebookPanel.class.getName() + "$Model")
                .getDeclaredMethod("parse", Object.class);
        notebook.setAccessible(true);
        for (String s : new String[] {"NaN", "Infinity", "-Infinity", "1e999"}) {
            check(notebook.invoke(null, s) == null, "Тетрадь " + s);
        }
        check(Double.valueOf(0.2).equals(notebook.invoke(null, "0,2")), "Тетрадь 0,2");
        Field step = ModeParamsPanel.class.getDeclaredField("txtStep");
        step.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> {
            ModeParamsPanel panel = new ModeParamsPanel();
            panel.setBase(new InputData());
            JTextField input;
            try {
                input = (JTextField) step.get(panel);
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
            for (String s : new String[] {"NaN", "Infinity", "-Infinity", "1e999", "1e308", ""}) {
                input.setText(s);
                check(!panel.getOkButton().isEnabled(), "Шаг " + s);
            }
            input.setText("0,2");
            panel.getOkButton().doClick();
            check(panel.getResult().getStep() == 0.2, "Шаг 0,2");
        });
        System.out.println("Все проверки пройдены.");
    }
}
