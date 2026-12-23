package ru.vka.upo.model;

import java.util.List;
import java.util.Random;

/**
 * Сеанс входного контроля знаний: последовательность вопросов,
 * ответы обучающегося, подсчёт баллов и выставление оценки.
 *
 * @author ssv
 */
public class TestSession {

    private final List<Question> questions;
    private final int[] answers;
    private int current;

    /**
     * Начинает сеанс с новым генератором случайных чисел.
     */
    public TestSession() {
        this(new Random());
    }

    /**
     * Выбирает вопросы для одного прохождения и обнуляет ответы.
     *
     * @param random генератор случайного выбора вопросов
     */
    public TestSession(Random random) {
        this.questions = QuestionBank.selectForSession(random);
        this.answers = new int[questions.size()];
        this.current = 0;
    }

    /**
     * Возвращает число вопросов в сеансе.
     *
     * @return число вопросов в сеансе
     */
    public int getCount() {
        return questions.size();
    }

    /**
     * Возвращает индекс текущего вопроса с нуля.
     *
     * @return индекс от нуля до числа вопросов минус один
     */
    public int getCurrentIndex() {
        return current;
    }

    /**
     * Возвращает текущий вопрос входного контроля.
     *
     * @return вопрос, ожидающий ответа
     */
    public Question getCurrentQuestion() {
        return questions.get(current);
    }

    /**
     * Возвращает последовательность вопросов сеанса.
     *
     * @return последовательность вопросов сеанса
     */
    public List<Question> getQuestions() {
        return questions;
    }

    /**
     * Читает ранее выбранный вариант без перемещения по вопросам.
     *
     * @param index индекс вопроса с нуля, строго меньше числа вопросов
     * @return номер варианта с единицы или ноль до выбора
     * @throws ArrayIndexOutOfBoundsException если индекс не принадлежит массиву ответов
     */
    public int getAnswer(int index) {
        return answers[index];
    }

    /**
     * Записывает ответ на текущий вопрос (нумерация вариантов с единицы).
     *
     * @param option номер ответа с единицы
     */
    public void answer(int option) {
        answers[current] = option;
    }

    /**
     * Определяет, следует ли завершить контроль после текущего ответа.
     *
     * @return true на последнем вопросе сеанса
     */
    public boolean isLast() {
        return current == questions.size() - 1;
    }

    /**
     * Переводит указатель на следующий вопрос, если он есть.
     *
     * @return true после перехода к следующему вопросу, false на последнем без изменения позиции
     */
    public boolean next() {
        if (isLast()) {
            return false;
        }
        current++;
        return true;
    }

    /**
     * Число правильных ответов; оно же выставляемая оценка.
     *
     * @return число правильных ответов
     */
    public int getScore() {
        int score = 0;
        for (int i = 0; i < questions.size(); i++) {
            if (questions.get(i).isCorrect(answers[i])) {
                score++;
            }
        }
        return score;
    }

    /**
     * Сравнивает число верных ответов с проходным баллом банка вопросов.
     *
     * @return true, если число верных ответов не ниже порога допуска
     */
    public boolean isPassed() {
        return getScore() >= QuestionBank.PASS_MARK;
    }

    /**
     * Заключение по результатам контроля. Формулировки сохранены
     * от прежней программы, но приведены к более сдержанному виду.
     *
     * @return текст результата контроля для обучающегося
     */
    public String getVerdict() {
        switch (getScore()) {
            case 5:
                return "Отлично. Можете приступать к работе.";
            case 4:
                return "Хорошо. Можете приступать к работе.";
            case 3:
                return "Удовлетворительно. Можете приступать к работе.";
            case 2:
                return "Ваши знания оставляют желать лучшего. К работе не допущены, "
                        + "обратитесь к преподавателю.";
            default:
                return "Вы не готовы к работе. Обратитесь к преподавателю.";
        }
    }
}
