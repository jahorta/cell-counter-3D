package cc3d;

import cc3d.model.Category;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.UUID;

/** The same rows select placement categories and show the current marker's assignments. */
final class CategoryList extends JList<Category> {
    private Session session;
    private final Runnable changed;
    private boolean editing;
    private int drag = -1;

    CategoryList(Runnable changed) {
        this.changed = changed;
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFixedCellHeight(27);
        setVisibleRowCount(6);
        setCellRenderer((list, c, i, selected, focus) -> row(c, selected));
        setToolTipText("Click the eye to hide a ring. Drag to reorder. Double-click to edit.");
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                drag = -1;
                int i = locationToIndex(e.getPoint());
                if (session == null || i < 0 || !getCellBounds(i, i).contains(e.getPoint())) return;
                Category c = getModel().getElementAt(i);
                if (e.getX() < 25) {
                    session.store.updateCategory(new Category(c.id(), c.name(), c.type(), c.color(),
                            !c.visible(), c.levels()));
                    session.dirty = true;
                } else {
                    session.category = c.id();
                    drag = i;
                }
                changed.run();
                if (e.getClickCount() == 2 && e.getX() >= 25) edit(c);
            }

            @Override public void mouseReleased(MouseEvent e) {
                int to = locationToIndex(e.getPoint());
                if (drag >= 0 && to >= 0 && drag != to && session != null) {
                    session.store.moveCategory(session.category, to);
                    session.dirty = true;
                    changed.run();
                }
                drag = -1;
            }
        });
    }

    void update(Session s, boolean edit) {
        session = s;
        editing = edit;
        if (s == null) {
            setListData(new Category[0]);
            return;
        }
        setListData(s.store.categories().toArray(Category[]::new));
        setSelectedValue(s.active(), true);
    }

    private JPanel row(Category c, boolean active) {
        JPanel panel = new JPanel(new BorderLayout(5, 0));
        panel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 6));
        panel.setBackground(active ? getSelectionBackground() : getBackground());
        Color ink = active ? getSelectionForeground() : getForeground();
        JLabel label = new JLabel(c.name(), new Icon() {
            public int getIconWidth() { return 37; }
            public int getIconHeight() { return 18; }
            public void paintIcon(Component component, Graphics g, int x, int y) {
                g.setColor(ink);
                g.drawOval(x, y + 4, 16, 9);
                g.fillOval(x + 6, y + 7, 5, 5);
                if (!c.visible()) g.drawLine(x, y + 16, x + 16, y + 1);
                g.setColor(c.color());
                g.fillOval(x + 23, y + 3, 12, 12);
            }
        }, SwingConstants.LEFT);
        label.setForeground(ink);
        panel.add(label);
        String value = "";
        if (editing && session.selected > 0) {
            Integer n = session.assignment(session.selected, c);
            value = (n == null ? "—" : describe(c, n)) + "     ";
        }
        JLabel counts = new JLabel(value + session.store.count(c.id()));
        counts.setForeground(ink);
        panel.add(counts, BorderLayout.EAST);
        return panel;
    }

    static String describe(Category c, int value) {
        return switch (c.type()) {
            case PLAIN -> "✓";
            case INTEGER -> Integer.toString(value);
            case ORDINAL -> c.levels().stream().filter(l -> l.id() == value)
                    .findFirst().map(Category.Level::label).orElse("?");
        };
    }

    void edit(Category old) {
        if (session == null) return;
        Session owner = session;
        JTextField name = new JTextField(old == null ? "" : old.name(), 18);
        JComboBox<Category.Type> type = new JComboBox<>(Category.Type.values());
        JTextField levels = new JTextField("Low, Medium, High");
        if (old != null) {
            type.setSelectedItem(old.type());
            type.setEnabled(false);
            levels.setText(old.levels().stream().map(Category.Level::label)
                    .collect(java.util.stream.Collectors.joining(", ")));
            levels.setEditable(false);
        }
        levels.setEnabled(type.getSelectedItem() == Category.Type.ORDINAL);
        type.addActionListener(e -> levels.setEnabled(type.getSelectedItem() == Category.Type.ORDINAL));
        JButton color = new JButton("Choose color");
        color.setBackground(old == null ? Color.getHSBColor((owner.store.categories().size() * .38f + .5f) % 1,
                .85f, 1f) : old.color());
        color.addActionListener(e -> {
            Color next = JColorChooser.showDialog(this, "Category color", color.getBackground());
            if (next != null) color.setBackground(next);
        });
        Object[] fields = {"Name", name, "Type", type, "Ordinal levels (comma separated)", levels, color};
        while (JOptionPane.showConfirmDialog(this, fields, old == null ? "New category" : "Edit category",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (session != owner) return;
            String title = name.getText().strip();
            if (title.isEmpty() || owner.store.categories().stream().anyMatch(c -> c != old && c.name().equals(title))) {
                JOptionPane.showMessageDialog(this, "Enter a unique category name.");
                continue;
            }
            var options = new ArrayList<Category.Level>();
            var kind = (Category.Type) type.getSelectedItem();
            if (kind == Category.Type.ORDINAL) {
                for (String text : levels.getText().split(",")) {
                    if (!text.isBlank()) options.add(new Category.Level(options.size() + 1, text.strip()));
                }
                if (options.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Enter at least one ordinal level.");
                    continue;
                }
            }
            String id = old == null ? UUID.randomUUID().toString() : old.id();
            Category category = new Category(id, title, kind, color.getBackground(),
                    old == null || old.visible(), old == null ? options : old.levels());
            if (old == null) owner.store.addCategory(category);
            else owner.store.updateCategory(category);
            owner.category = id;
            owner.dirty = true;
            changed.run();
            return;
        }
    }
}
