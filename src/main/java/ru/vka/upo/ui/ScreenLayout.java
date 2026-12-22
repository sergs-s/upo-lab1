package ru.vka.upo.ui;

import java.awt.*;
import javax.swing.*;
import javax.swing.plaf.FontUIResource;

/** Общая строка переходов остаётся на экране при прокрутке содержимого. */
final class ScreenLayout {
    private ScreenLayout() {}

    static String readingStyle(boolean screen) {
        // В HTML Swing одно значение pt равно одной логической единице экрана.
        String indent = screen ? Math.round(96 / 2.54) + "pt" : "1cm";
        return "<style type='text/css'>p { text-align: justify; text-indent: " + indent
                + "; } p.figure { text-align: center; text-indent: 0; }</style>";
    }

    static void fonts() {
        for (Object key : UIManager.getLookAndFeelDefaults().keySet().toArray()) {
            if (!key.toString().endsWith(".font")) continue;
            Font font = UIManager.getFont(key);
            if (font != null && font.getSize() < 16) {
                UIManager.put(key, new FontUIResource(font.deriveFont(16f)));
            }
        }
    }

    static void exitButton(JButton button) {
        button.setToolTipText("Завершить работу с программой");
        button.setForeground(new Color(0x37474f));
        button.setIconTextGap(9);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x9caaad), 1, true),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)));
        button.setIcon(new Icon() {
            public int getIconWidth() { return 22; }
            public int getIconHeight() { return 22; }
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

    static JPanel parameters() {
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.setBackground(new Color(0xf5f8fa));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xb9c8d1)),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        return panel;
    }

    static void toolbar(JPanel panel) {
        panel.setBackground(new Color(0xf5f8fa));
        panel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xb9c8d1)));
        for (Component c : panel.getComponents()) {
            if (c instanceof AbstractButton) {
                ((AbstractButton) c).setMargin(new Insets(2, 5, 2, 5));
            }
        }
    }

    static JPanel figure(JComponent view, JLabel heading) {
        return figure(view, heading, null);
    }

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
    static void fitCaption(AbstractButton button) {
        sizeCaption(button);
        button.addPropertyChangeListener("text", e -> sizeCaption(button));
    }

    private static void sizeCaption(AbstractButton button) {
        button.setPreferredSize(null);
        Dimension size = button.getPreferredSize();
        size.width += 18;
        button.setPreferredSize(size);
    }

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

    static void position(JPanel bar, JButton button, boolean right) {
        button.setIcon(new Arrow(right));
        button.setHorizontalTextPosition(right ? SwingConstants.LEFT : SwingConstants.RIGHT);
        bar.add(button, right ? BorderLayout.EAST : BorderLayout.WEST);
        bar.revalidate();
        bar.repaint();
    }

    private static final class Arrow implements Icon {
        private final boolean right;
        Arrow(boolean right) { this.right = right; }
        public int getIconWidth() { return 34; }
        public int getIconHeight() { return 22; }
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

    private static final class Content extends JPanel implements Scrollable {
        Content(JPanel body) {
            super(new BorderLayout());
            add(body);
        }
        @Override public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            size.width = getMinimumSize().width;
            size.height = Math.max(size.height, 550);
            return size;
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getParent().getWidth() >= getMinimumSize().width;
        }
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getMinimumSize().height;
        }
        public int getScrollableUnitIncrement(Rectangle r, int axis, int direction) { return 28; }
        public int getScrollableBlockIncrement(Rectangle r, int axis, int direction) {
            return Math.max(28, (axis == SwingConstants.VERTICAL ? r.height : r.width) - 28);
        }
    }
}
