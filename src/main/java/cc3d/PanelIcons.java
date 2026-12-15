package cc3d;

import cc3d.model.Category;

import javax.swing.Icon;
import java.awt.*;

/** Vector icons in Swing logical pixels, using the current selection or menu foreground. */
final class PanelIcons {
    private PanelIcons() {}

    static final Icon GEAR = new Icon() {
        public int getIconWidth() { return 18; }
        public int getIconHeight() { return 18; }

        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = begin(component, graphics, x + 9, y + 9);
            try {
                g.setStroke(new BasicStroke(3));
                g.drawOval(-5, -5, 10, 10);
                for (int i = 0; i < 8; i++) {
                    g.fillRoundRect(-2, -8, 4, 3, 2, 2);
                    g.rotate(Math.PI / 4);
                }
            } finally {
                g.dispose();
            }
        }
    };

    static Icon swatch(Color color) {
        return new Icon() {
            public int getIconWidth() { return 16; }
            public int getIconHeight() { return 16; }

            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = begin(component, graphics, x, y);
                try {
                    g.setColor(color);
                    g.fillRoundRect(2, 2, 12, 12, 4, 4);
                    g.setColor(component.getForeground());
                    g.drawRoundRect(2, 2, 12, 12, 4, 4);
                } finally {
                    g.dispose();
                }
            }
        };
    }

    static void paintGradient(Graphics g, Category.Gradient gradient, int steps, int width, int height) {
        int sections = steps == 0 ? width : steps;
        for (int i = 0; i < sections; i++) {
            int x = i * width / sections;
            g.setColor(gradient.at((double) i / Math.max(1, sections - 1)));
            g.fillRect(x, 0, (i + 1) * width / sections - x, height);
        }
    }

    private static void palette(Component component, Graphics2D g, Category c) {
        if (c.gradient() == null && c.type() != Category.Type.CATEGORICAL) {
            swatch(c.color()).paintIcon(component, g, 22, 1);
            return;
        }
        Graphics2D palette = (Graphics2D) g.create(22, 2, 17, 14);
        try {
            if (c.gradient() != null) {
                paintGradient(palette, c.gradient(), c.levels().size(), 16, 13);
            } else {
                int count = c.levels().size();
                for (int i = 0; i < count; i++) {
                    int x = i * 16 / count;
                    palette.setColor(c.levels().get(i).color());
                    palette.fillRect(x, 0, (i + 1) * 16 / count - x, 13);
                }
            }
            palette.setStroke(new BasicStroke(1));
            palette.setColor(component.getForeground());
            palette.drawRect(0, 0, 16, 13);
        } finally {
            palette.dispose();
        }
    }

    static Icon category(Category category) {
        return new Icon() {
            public int getIconWidth() { return 60; }
            public int getIconHeight() { return 18; }

            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = begin(component, graphics, x, y);
                try {
                    g.drawOval(1, 4, 16, 10);
                    g.fillOval(6, 6, 6, 6);
                    if (!category.visible()) g.drawLine(1, 16, 17, 2);

                    palette(component, g, category);

                    g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    switch (category.type()) {
                        case PLAIN -> g.fillOval(47, 5, 8, 8);
                        case CATEGORICAL -> {
                            g.drawPolygon(new int[]{51, 58, 51, 44}, new int[]{2, 9, 16, 9}, 4);
                            g.fillOval(49, 7, 4, 4);
                        }
                        case INTEGER -> {
                            g.drawLine(50, 3, 47, 15);
                            g.drawLine(55, 3, 52, 15);
                            g.drawLine(46, 7, 57, 7);
                            g.drawLine(45, 11, 56, 11);
                        }
                        case ORDINAL -> {
                            for (int i = 0; i < 3; i++) {
                                g.fillRoundRect(44 + 5 * i, 11 - 4 * i, 4, 4 + 4 * i, 2, 2);
                            }
                        }
                    }
                } finally {
                    g.dispose();
                }
            }
        };
    }

    private static Graphics2D begin(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(component.getForeground());
        return g;
    }
}
