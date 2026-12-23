package ru.vka.upo.ui;

import java.awt.*;
import javax.swing.*;
import javax.swing.plaf.FontUIResource;

/**
 * Общая строка переходов остаётся на экране при прокрутке содержимого.
 * Используется при сборке страниц Swing для согласованного размещения переходов, пояснений и
 * иллюстраций.
 *
 * @author ssv
 */
final class ScreenLayout {
    /**
     * Исключает создание экземпляров класса со статическими операциями.
     */
    private ScreenLayout() {}

    /**
     * Задаёт выравнивание основного текста и отступ первой строки, исключая заголовки.
     *
     * @param screen true для экрана, false для печатного представления
     * @return стили абзацев и заголовков учебного текста для выбранного способа просмотра
     */
    static String readingStyle(boolean screen) {
        // В HTML Swing одно значение pt равно одной логической единице экрана.
        String indent = screen ? Math.round(96 / 2.54) + "pt" : "1cm";
        return "<style type='text/css'>p { text-align: justify; text-indent: " + indent
                + "; } p.figure { text-align: center; text-indent: 0; }</style>";
    }

    /**
     * Настраивает шрифты Swing перед созданием компонентов.
     */
    static void fonts() {
        for (Object key : UIManager.getLookAndFeelDefaults().keySet().toArray()) {
            if (!key.toString().endsWith(".font")) continue;
            Font font = UIManager.getFont(key);
            if (font != null && font.getSize() < 16) {
                UIManager.put(key, new FontUIResource(font.deriveFont(16f)));
            }
        }
    }

    /**
     * Оформляет кнопку выхода со значком двери.
     *
     * @param button настраиваемая кнопка
     */
    static void exitButton(JButton button) {
        button.setToolTipText("Завершить работу с программой");
        button.setForeground(new Color(0x37474f));
        button.setIconTextGap(9);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x9caaad), 1, true),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)));
        button.setIcon(new Icon() {
            /**
             * Сообщает Swing размер, который нужно зарезервировать при компоновке кнопки.
             *
             * @return ширину значка в пикселях
             */
            public int getIconWidth() { return 22; }
            /**
             * Сообщает Swing размер, который нужно зарезервировать при компоновке кнопки.
             *
             * @return высоту значка в пикселях
             */
            public int getIconHeight() { return 22; }
            /**
             * Рисует значок кнопки в отведённом прямоугольнике.
             *
             * @param c компонент интерфейса
             * @param graphics контекст отрисовки Swing
             * @param x абсцисса в пикселях
             * @param y ордината в пикселях
             */
            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(c.getForeground());
                g.drawPolyline(new int[]{10, 2, 2, 10}, new int[]{2, 2, 20, 20}, 4);
                g.drawLine(8, 11, 20, 11);
                g.drawPolyline(new int[]{15, 20, 15}, new int[]{6, 11, 16}, 3);
                g.dispose();
            }
        });
    }

    /**
     * Создаёт полосу параметров над рабочей областью.
     *
     * @return панель параметров с фоном и вертикальной компоновкой
     */
    static JPanel parameters() {
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.setBackground(new Color(0xf5f8fa));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xb9c8d1)),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        return panel;
    }

    /**
     * Уплотняет кнопки инструментов без изменения назначенных действий.
     *
     * @param panel панель, с которой выполняется действие
     */
    static void toolbar(JPanel panel) {
        panel.setBackground(new Color(0xf5f8fa));
        panel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xb9c8d1)));
        for (Component c : panel.getComponents()) {
            if (c instanceof AbstractButton) {
                ((AbstractButton) c).setMargin(new Insets(2, 5, 2, 5));
            }
        }
    }

    /**
     * Оформляет рисунок без дополнительных кнопок в заголовке.
     *
     * @param view компонент рисунка
     * @param heading заголовок панели рисунка
     * @return панель с общей рамкой рисунка, заголовком и местом для действий
     */
    static JPanel figure(JComponent view, JLabel heading) {
        return figure(view, heading, null);
    }

    /**
     * Оформляет рисунок в общем стиле с соседними панелями.
     *
     * @param view компонент рисунка
     * @param heading заголовок панели рисунка
     * @param actions панель команд либо null без команд
     * @return панель с общей рамкой рисунка, заголовком и местом для действий
     */
    static JPanel figure(JComponent view, JLabel heading, JPanel actions) {
        JPanel panel = new JPanel(new BorderLayout());
        java.awt.Color rule = new java.awt.Color(0xb9c8d1);
        panel.setBorder(BorderFactory.createLineBorder(rule));
        JPanel title = new JPanel(new BorderLayout());
        title.setBackground(new Color(0xeaf0f4));
        heading.setForeground(new java.awt.Color(0x203b4d));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 16f));
        title.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, rule),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        title.add(heading, BorderLayout.CENTER);
        if (actions != null) {
            actions.setOpaque(false);
            title.add(actions, BorderLayout.EAST);
        }
        panel.add(title, BorderLayout.NORTH);
        panel.add(view, BorderLayout.CENTER);
        return panel;
    }

    // Запас на округление ширины букв при дробном масштабе Windows.
    /**
     * Подбирает ширину кнопки и подписывает её на изменения текста.
     *
     * @param button настраиваемая кнопка
     */
    static void fitCaption(AbstractButton button) {
        sizeCaption(button);
        button.addPropertyChangeListener("text", e -> sizeCaption(button));
    }

    /**
     * Пересчитывает размер кнопки по текущей подписи и значку.
     *
     * @param button настраиваемая кнопка
     */
    private static void sizeCaption(AbstractButton button) {
        button.setPreferredSize(null);
        Dimension size = button.getPreferredSize();
        size.width += 18;
        button.setPreferredSize(size);
    }

    /**
     * Отделяет навигацию от содержимого и размещает переходы по краям строки.
     *
     * @param body основное содержимое страницы
     * @param back кнопка возврата или null при отсутствии перехода
     * @param forward кнопка перехода вперёд или null при отсутствии перехода
     * @return контейнер страницы с отдельной строкой навигации над содержимым
     */
    static JPanel page(JPanel body, JButton back, JButton forward) {
        JPanel page = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        if (back != null) arrow(bar, back, false);
        if (forward != null) arrow(bar, forward, true);
        page.add(bar, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(body instanceof Scrollable ? body : new Content(body));
        scroll.setBorder(null);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    /**
     * Размещает кнопку перехода у соответствующего края навигационной панели.
     *
     * @param bar строка навигации
     * @param button настраиваемая кнопка
     * @param right true для направления вправо, false для направления влево
     */
    private static void arrow(JPanel bar, JButton button, boolean right) {
        // Иначе GroupLayout при первой раскладке вернёт кнопку на прежнее место.
        GroupLayout layout = (GroupLayout) button.getParent().getLayout();
        JLabel placeholder = new JLabel();
        placeholder.setVisible(false);
        layout.replace(button, placeholder);

        button.setIconTextGap(10);
        button.setFont(UIManager.getFont("Label.font").deriveFont(Font.BOLD, 17f));
        button.setForeground(new Color(0x155637));
        button.setBackground(new Color(0xe1f4e7));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x72ad89), 1, true),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)));
        button.setOpaque(true);
        button.setToolTipText(button.getText());
        button.addPropertyChangeListener("text", e -> button.setToolTipText(button.getText()));
        position(bar, button, right);
        fitCaption(button);
    }

    /**
     * Задаёт направление стрелки и положение текста относительно значка.
     *
     * @param bar строка навигации
     * @param button настраиваемая кнопка
     * @param right true для направления вправо, false для направления влево
     */
    static void position(JPanel bar, JButton button, boolean right) {
        button.setIcon(new Arrow(right));
        button.setHorizontalTextPosition(right ? SwingConstants.LEFT : SwingConstants.RIGHT);
        bar.add(button, right ? BorderLayout.EAST : BorderLayout.WEST);
        bar.revalidate();
        bar.repaint();
    }

    /**
     * Значок перехода между страницами. Направление выбирается при создании и не зависит от текста
     * кнопки.
     *
     * @author ssv
     */
    private static final class Arrow implements Icon {
        private final boolean right;
        /**
         * Задаёт направление значка для кнопки перехода.
         *
         * @param right true для направления вправо, false для направления влево
         */
        Arrow(boolean right) { this.right = right; }
        /**
         * Сообщает Swing размер, который нужно зарезервировать при компоновке кнопки.
         *
         * @return ширину значка в пикселях
         */
        public int getIconWidth() { return 34; }
        /**
         * Сообщает Swing размер, который нужно зарезервировать при компоновке кнопки.
         *
         * @return высоту значка в пикселях
         */
        public int getIconHeight() { return 22; }
        /**
         * Рисует значок кнопки в отведённом прямоугольнике.
         *
         * @param c компонент интерфейса
         * @param graphics контекст отрисовки Swing
         * @param x абсцисса в пикселях
         * @param y ордината в пикселях
         */
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(x, y);
            if (!right) {
                g.translate(34, 0);
                g.scale(-1, 1);
            }
            g.setColor(c.isEnabled() ? new Color(0x168348) : Color.GRAY);
            g.fillPolygon(new int[]{0, 20, 20, 34, 20, 20, 0},
                    new int[]{8, 8, 0, 11, 22, 14, 14}, 7);
            g.dispose();
        }
    }

    /**
     * Контейнер содержимого страницы с прокруткой. Согласует размер вложенной панели с областью
     * просмотра.
     * Создавать компонент и изменять его состояние следует в потоке обработки событий Swing.
     *
     * @author ssv
     */
    private static final class Content extends JPanel implements Scrollable {
        /**
         * Включает содержимое страницы в контейнер с поддержкой прокрутки.
         *
         * @param body основное содержимое страницы
         */
        Content(JPanel body) {
            super(new BorderLayout());
            add(body);
        }
        /**
         * Вычисляет размер, требуемый для размещения содержимого.
         *
         * @return рекомендуемый размер компонента в пикселях
         */
        @Override public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            size.width = getMinimumSize().width;
            size.height = Math.max(size.height, 550);
            return size;
        }
        /**
         * Предлагает начальный размер панели просмотра до размещения в окне.
         *
         * @return размер видимой области для начальной компоновки
         */
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        /**
         * Определяет, должна ли страница занимать всю доступную ширину.
         *
         * @return true при согласовании ширины с видимой областью
         */
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getParent().getWidth() >= getMinimumSize().width;
        }
        /**
         * Определяет, требуется ли вертикальная прокрутка при текущем размере контейнера.
         *
         * @return true при согласовании высоты с видимой областью
         */
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getMinimumSize().height;
        }
        /**
         * Определяет смещение при прокрутке на одно деление.
         *
         * @param r видимая область компонента
         * @param axis ориентация прокрутки Swing
         * @param direction направление изменения, знак определяет сторону
         * @return шаг прокрутки в пикселях
         */
        public int getScrollableUnitIncrement(Rectangle r, int axis, int direction) { return 28; }
        /**
         * Определяет смещение при переходе на соседнюю страницу просмотра.
         *
         * @param r видимая область компонента
         * @param axis ориентация прокрутки Swing
         * @param direction направление изменения, знак определяет сторону
         * @return смещение при постраничной прокрутке в пикселях
         */
        public int getScrollableBlockIncrement(Rectangle r, int axis, int direction) {
            return Math.max(28, (axis == SwingConstants.VERTICAL ? r.height : r.width) - 28);
        }
    }
}
