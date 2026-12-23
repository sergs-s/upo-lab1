package ru.vka.upo.model;

/**
 * Сведения о том, кто работает с программой.
 *
 * Обучающийся называет фамилию с инициалами, номер группы и номер по списку
 * в журнале; по номеру по списку ему назначается вариант задания. Эти
 * сведения попадают в шапку отчёта. Преподаватель входит по паролю, и
 * ни варианта, ни отчёта у него нет.
 *
 * @author ssv
 */
public class Student {

    /**
     * Кто работает с программой.
     * Определяет, применяется ли назначение варианта по списку или доступны команды преподавателя.
     *
     * @author ssv
     */
    public enum Role {
        /** Обучающийся: входной контроль, расчёты, рабочая тетрадь, отчёт. */
        STUDENT,
        /** Преподаватель: расчёт всех пунктов задания сразу. */
        TEACHER
    }

    private Role role = Role.STUDENT;
    private String name = "";
    private String group = "";
    private int listNumber;
    private VariantTable.Variant variant;
    /** Оценка за входной контроль знаний; null, если контроль не проводился. */
    private Integer testScore;

    /**
     * Возвращает роль пользователя в текущем сеансе.
     *
     * @return роль пользователя в текущем сеансе
     */
    public Role getRole() {
        return role;
    }

    /**
     * Задаёт роль пользователя в текущем сеансе.
     *
     * @param role роль пользователя при входе
     */
    public void setRole(Role role) {
        this.role = role;
    }

    /**
     * Проверяет выбранную при входе роль.
     *
     * @return true при входе в роли преподавателя
     */
    public boolean isTeacher() {
        return role == Role.TEACHER;
    }

    /**
     * Фамилия и инициалы.
     *
     * @return фамилию и инициалы обучающегося
     */
    public String getName() {
        return name;
    }

    /**
     * Задаёт фамилию и инициалы обучающегося.
     *
     * @param name фамилию и инициалы обучающегося или null для пустой строки
     */
    public void setName(String name) {
        this.name = name == null ? "" : name.trim();
    }

    /**
     * Номер учебной группы.
     *
     * @return обозначение учебной группы
     */
    public String getGroup() {
        return group;
    }

    /**
     * Задаёт обозначение учебной группы.
     *
     * @param group обозначение учебной группы или null для пустой строки
     */
    public void setGroup(String group) {
        this.group = group == null ? "" : group.trim();
    }

    /**
     * Номер по списку в журнале группы.
     *
     * @return номер в списке группы с единицы
     */
    public int getListNumber() {
        return listNumber;
    }

    /**
     * Задаёт номер по списку и назначает по нему вариант задания.
     *
     * @param listNumber номер обучающегося по списку с единицы
     */
    public void setListNumber(int listNumber) {
        this.listNumber = listNumber;
        this.variant = VariantTable.byListNumber(listNumber);
    }

    /**
     * Назначенный вариант задания или null, если номер не задан.
     *
     * @return Назначенный вариант задания или null, если номер не задан
     */
    public VariantTable.Variant getVariant() {
        return variant;
    }

    /**
     * Назначает вариант задания помимо номера по списку: при восстановлении
     * работы из журнала обучающихся вариант берётся из записи.
     *
     * @param variant назначенный вариант задания
     */
    public void setVariant(VariantTable.Variant variant) {
        this.variant = variant;
    }

    /**
     * Номер назначенного варианта или ноль, если он не назначен.
     *
     * @return номер назначенного варианта, ноль при отсутствии назначения
     */
    public int getVariantNumber() {
        return variant == null ? 0 : variant.getNumber();
    }

    /**
     * Оценка за входной контроль знаний или null, если он не проводился.
     *
     * @return Оценка за входной контроль знаний или null, если он не проводился
     */
    public Integer getTestScore() {
        return testScore;
    }

    /**
     * Записывает оценку, полученную при успешном прохождении контроля.
     *
     * @param testScore оценка или null без входного контроля
     */
    public void setTestScore(Integer testScore) {
        this.testScore = testScore;
    }

    /**
     * Строка для шапки отчёта и строки состояния.
     *
     * @return подпись для отображения в интерфейсе
     */
    @Override
    public String toString() {
        if (isTeacher()) {
            return "преподаватель";
        }
        StringBuilder sb = new StringBuilder(name);
        if (!group.isEmpty()) {
            sb.append(", группа ").append(group);
        }
        if (variant != null) {
            sb.append(", вариант ").append(variant.getNumber());
        }
        return sb.toString();
    }
}
