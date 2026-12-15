package cc3d;

import cc3d.model.Category;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;

/** The same rows select placement categories and show the current marker's assignments. */
final class CategoryList extends JList<Category> {
    private static final int EYE_END = 24;
    private static final int NAME_START = 68;
    private static final int GEAR_WIDTH = 30;
    private Session session;
    private final Runnable changed;
    private boolean editing;
    private int drag = -1;
    private JTextField editor;
    private Category renaming;

    CategoryList(Runnable changed) {
        this.changed = changed;
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFixedCellHeight(30);
        setVisibleRowCount(6);
        setCellRenderer((list, c, i, selected, focus) -> row(c, selected));
        ToolTipManager.sharedInstance().registerComponent(this);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                drag = -1;
                int i = rowAt(e);
                if (i < 0 || session == null) return;
                if (!finishRename(true)) return;
                Category c = getModel().getElementAt(i);
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    session.category = c.id();
                    changed.run();
                    var menu = new JPopupMenu();
                    menu.add("Rename").addActionListener(a -> rename());
                    menu.add("Properties\u2026").addActionListener(a -> properties());
                    menu.add("Duplicate\u2026").addActionListener(a -> duplicate());
                    menu.add("Delete\u2026").addActionListener(a -> delete());
                    menu.show(CategoryList.this, e.getX(), e.getY());
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                if (e.getX() < EYE_END) {
                    session.updateCategory(new Category(c.id(), c.name(), c.type(), c.color(),
                            !c.visible(), c.levels(), c.gradient()));
                } else {
                    session.category = c.id();
                    if (!onGear(e)) drag = i;
                }
                changed.run();
                if (onGear(e)) {
                    properties();
                } else if (e.getClickCount() == 2 && e.getX() >= NAME_START) {
                    drag = -1;
                    rename();
                }
            }

            @Override public void mouseReleased(MouseEvent e) {
                int to = locationToIndex(e.getPoint());
                if (drag >= 0 && to >= 0 && drag != to && session != null) {
                    session.moveCategory(to);
                    changed.run();
                }
                drag = -1;
            }
        });
    }

    @Override public boolean getScrollableTracksViewportWidth() { return true; }

    private int rowAt(MouseEvent e) {
        int index = locationToIndex(e.getPoint());
        return index >= 0 && getCellBounds(index, index).contains(e.getPoint()) ? index : -1;
    }

    private boolean onGear(MouseEvent e) { return e.getX() >= getWidth() - GEAR_WIDTH; }

    @Override public String getToolTipText(MouseEvent e) {
        int i = rowAt(e);
        if (i < 0) return null;
        Category c = getModel().getElementAt(i);
        if (onGear(e)) return "Category properties";
        if (e.getX() < EYE_END) return c.visible() ? "Hide category" : "Show category";
        String type = switch (c.type()) {
            case PLAIN -> "Plain";
            case INTEGER -> "Integer";
            case ORDINAL -> "Ordinal";
            case CATEGORICAL -> "Categorical";
        };
        String details = c.name() + " (" + type + ")";
        if (editing && session.selected > 0) {
            Integer n = session.assignment(session.selected, c);
            details += " \u2022 " + (n == null ? "Unassigned" : describe(c, n));
        }
        return details + " \u2022 Double-click to rename, drag to reorder";
    }

    void update(Session s, boolean edit) {
        if (session != s || (renaming != null && renaming != s.active())) {
            finishRename(false);
            drag = -1;
        }
        session = s;
        editing = edit;
        setListData(s == null ? new Category[0] : s.store.categories().toArray(Category[]::new));
        if (s != null) setSelectedValue(s.active(), true);
    }

    private JPanel row(Category c, boolean active) {
        JPanel panel = new JPanel(new BorderLayout(4, 0));
        panel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 6));
        panel.setBackground(active ? getSelectionBackground() : getBackground());
        Color ink = active ? getSelectionForeground() : getForeground();
        JLabel label = new JLabel(c.name(), PanelIcons.category(c), SwingConstants.LEFT);
        label.setForeground(ink);
        panel.add(label);
        JPanel trailing = new JPanel(new BorderLayout(14, 0));
        trailing.setOpaque(false);
        if (editing && session.selected > 0) {
            Integer n = session.assignment(session.selected, c);
            JLabel value = new JLabel(n == null ? "\u2014" : describe(c, n), SwingConstants.RIGHT);
            value.setForeground(ink);
            Dimension size = value.getPreferredSize();
            size.width = Math.min(size.width, 75);
            value.setPreferredSize(size);
            trailing.add(value, BorderLayout.CENTER);
        }
        JLabel counts = new JLabel(Integer.toString(session.store.count(c.id())), PanelIcons.GEAR, SwingConstants.RIGHT);
        counts.setHorizontalTextPosition(SwingConstants.LEFT);
        counts.setIconTextGap(10);
        counts.setForeground(ink);
        trailing.add(counts, BorderLayout.EAST);
        panel.add(trailing, BorderLayout.EAST);
        return panel;
    }

    static String describe(Category c, int value) {
        return switch (c.type()) {
            case PLAIN -> "\u2713";
            case INTEGER -> Integer.toString(value);
            case ORDINAL, CATEGORICAL -> c.levels().stream().filter(l -> l.id() == value)
                    .findFirst().map(Category.Level::label).orElse("?");
        };
    }

    void create() {
        if (session == null || !finishRename(true)) return;
        session.addPlainCategory();
        changed.run();
        rename();
    }

    void rename() {
        if (session == null || session.active() == null || editor != null) return;
        renaming = session.active();
        var field = new JTextField(renaming.name());
        editor = field;
        field.addActionListener(e -> {
            if (finishRename(true)) requestFocusInWindow();
        });
        field.registerKeyboardAction(e -> {
            finishRename(false);
            requestFocusInWindow();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), WHEN_FOCUSED);
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                if (editor == field) finishRename(true);
            }
        });
        add(field);
        positionEditor();
        field.selectAll();
        field.requestFocusInWindow();
    }

    @Override public void doLayout() {
        super.doLayout();
        positionEditor();
    }

    private void positionEditor() {
        if (editor == null) return;
        int index = session.store.categories().indexOf(renaming);
        if (index < 0) return;
        Rectangle cell = getCellBounds(index, index);
        editor.setBounds(NAME_START - 4, cell.y, getWidth() - NAME_START - GEAR_WIDTH, cell.height);
    }

    boolean finishRename(boolean save) {
        if (editor == null) return true;
        String name = editor.getText().strip();
        Category c = renaming;
        remove(editor);
        editor = null;
        renaming = null;
        repaint();
        if (!save || name.equals(c.name())) return true;
        try {
            if (name.isEmpty()) throw new IllegalArgumentException("Enter a category name.");
            session.updateCategory(new Category(c.id(), name, c.type(), c.color(), c.visible(), c.levels(), c.gradient()));
            changed.run();
            return true;
        } catch (IllegalArgumentException invalid) {
            JOptionPane.showMessageDialog(this, invalid.getMessage() + " Keeping \u201c" + c.name() + "\u201d.");
            return false;
        }
    }

    void duplicate() {
        if (!finishRename(true) || session == null || session.active() == null) return;
        Session owner = session;
        Category old = owner.active();
        var name = new JTextField(old.name() + " copy", 22);
        var assignments = new JCheckBox("Copy assignments and values (" + owner.store.count(old.id()) + ")");
        while (JOptionPane.showConfirmDialog(this, new Object[]{"New category name", name, assignments},
                "Duplicate category", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (session != owner || owner.active() != old) return;
            try {
                owner.duplicateCategory(name.getText(), assignments.isSelected());
                changed.run();
                return;
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(this, invalid.getMessage());
            }
        }
    }

    void delete() {
        if (!finishRename(true) || session == null || session.active() == null) return;
        Session owner = session;
        Category old = owner.active();
        String message = "Delete " + old.name() + " and its " + owner.store.count(old.id())
                + " assignments?\nAll markers and other categories will be preserved.";
        if (JOptionPane.showConfirmDialog(this, message, "Delete category",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
        if (session != owner || owner.active() != old) return;
        owner.deleteCategory();
        changed.run();
    }

    void properties() {
        if (!finishRename(true) || session == null || session.active() == null) return;
        Session owner = session;
        Category old = owner.active();
        var form = new CategoryProperties(old, owner.store.count(old.id()) == 0);
        while (JOptionPane.showConfirmDialog(this, form, "Category properties",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (session != owner || owner.active() != old) return;
            try {
                Category next = form.definition();
                if (!old.sameFormat(next) && owner.store.count(old.id()) > 0) {
                    var mapping = ValueMapping.review(this, owner, old, next);
                    if (mapping == null) continue;
                    if (session != owner || owner.active() != old) return;
                    owner.updateCategory(next, mapping);
                } else owner.updateCategory(next);
                changed.run();
                return;
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(this, invalid.getMessage());
            }
        }
    }
}
