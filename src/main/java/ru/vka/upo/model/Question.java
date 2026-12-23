package ru.vka.upo.model;

import java.util.Collections;
import java.util.List;

/**
 * Вопрос входного контроля знаний: формулировка, варианты ответа
 * и номер правильного варианта (нумерация с единицы).
 *
 * Автор исходного материала — кафедра космической радиолокации и радионавигации
 *
 * @author ssv
 */
public class Question {

    private final String id;
    private final String text;
    private final List<String> options;
    private final int correct;

    /**
     * Связывает текст вопроса с упорядоченными вариантами и номером правильного ответа.
     *
     * @param id идентификатор вопроса
     * @param text формулировка без списка ответов
     * @param options варианты ответа в порядке их нумерации
     * @param correct номер верного ответа с единицы
     * @throws IllegalArgumentException если номер ответа вне диапазона вариантов
     */
    public Question(String id, String text, List<String> options, int correct) {
        if (correct < 1 || correct > options.size()) {
            throw new IllegalArgumentException("Номер правильного ответа вне диапазона: " + id);
        }
        this.id = id;
        this.text = text;
        this.options = Collections.unmodifiableList(options);
        this.correct = correct;
    }

    /**
     * Возвращает идентификатор вопроса в банке.
     *
     * @return идентификатор вопроса в банке
     */
    public String getId() {
        return id;
    }

    /**
     * Возвращает формулировку вопроса.
     *
     * @return формулировка вопроса без номера и списка ответов
     */
    public String getText() {
        return text;
    }

    /**
     * Возвращает варианты ответа в порядке нумерации.
     *
     * @return варианты в том порядке, в котором нумеруются ответы
     */
    public List<String> getOptions() {
        return options;
    }

    /**
     * Номер правильного варианта ответа, нумерация с единицы.
     *
     * @return номер правильного ответа с единицы
     */
    public int getCorrect() {
        return correct;
    }

    /**
     * Сверяет ответ с номером, указанным в банке вопросов.
     *
     * @param answer номер варианта ответа с единицы
     * @return true при совпадении номера ответа с ключом
     */
    public boolean isCorrect(int answer) {
        return answer == correct;
    }

    /**
     * Формирует подпись для отображения без изменения данных объекта.
     *
     * @return идентификатор и формулировка вопроса
     */
    @Override
    public String toString() {
        return id + ": " + text;
    }
}
