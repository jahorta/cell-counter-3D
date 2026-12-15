package cc3d;

import cc3d.model.Category;
import cc3d.model.Combinations;
import cc3d.model.Combinations.*;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** A live, modeless view of the current image. The review filter never changes these counts. */
final class CountsDialog extends JDialog {
    private final JComboBox<String> rules = new JComboBox<>();
    private final JButton create = new JButton("New...");
    private final JButton edit = new JButton("Edit...");
    private final JButton delete = new JButton("Delete");
    private final JPanel values = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JScrollPane valueScroll = new JScrollPane(values);
    private final JLabel summary = new JLabel();
    private List<Category> categories = List.of();
    private final GroupRows rows = new GroupRows();
    private final JTable table = new JTable(rows);
    private final Runnable refresh;
    private Session session;
    private long version;
    private Settings settings;
    private boolean updating;

    CountsDialog(JFrame owner, Runnable refresh) {
        super(owner, "Combination counts", false);
        this.refresh = refresh;
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.add(create);
        actions.add(edit);
        actions.add(delete);
        var selector = new JPanel(new BorderLayout(6, 0));
        selector.add(new JLabel("Show"), BorderLayout.WEST);
        selector.add(rules);
        selector.add(actions, BorderLayout.EAST);
        var top = new JPanel(new BorderLayout(0, 8));
        top.add(selector, BorderLayout.NORTH);
        top.add(valueScroll);
        top.add(summary, BorderLayout.SOUTH);
        table.setAutoCreateRowSorter(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(table.getRowHeight(), table.getFontMetrics(table.getFont()).getHeight() + 6));
        var panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(table));
        panel.add(new JLabel("Blank = unassigned. Save rules and value grouping via Categories > Templates."),
                BorderLayout.SOUTH);
        setContentPane(panel);
        setMinimumSize(new Dimension(530, 280));
        setSize(650, 420);
        setLocationRelativeTo(owner);
        rules.addActionListener(e -> { if (!updating) recount(); });
        create.addActionListener(e -> changeRule(null));
        edit.addActionListener(e -> changeRule(selected()));
        delete.addActionListener(e -> {
            Rule selected = selected();
            if (selected == null) return;
            var remaining = new ArrayList<>(settings.rules());
            remaining.remove(selected);
            session.setCombinations(new Settings(settings.split(), remaining));
            refresh.run();
        });
    }

    private Rule selected() {
        int index = rules.getSelectedIndex();
        return index <= 0 ? null : settings.rules().get(index - 1);
    }

    private void changeRule(Rule original) {
        Session target = session;
        Settings before = settings;
        var next = RuleEditor.open(this, categories, before, original);
        if (next == null || target != session || before != settings) return;
        int index = original == null ? next.rules().size() : rules.getSelectedIndex();
        target.setCombinations(next);
        refresh.run();
        rules.setSelectedIndex(index);
    }

    void updateSession(Session next) {
        if (next == null) {
            session = null;
            setVisible(false);
            return;
        }
        if (session == next && version == next.version()) return;
        version = next.version();
        var definitions = next.store.categories();
        if (session != next || !categories.equals(definitions) || !next.combinations().equals(settings)) {
            Rule previous = session == next ? selected() : null;
            session = next;
            categories = List.copyOf(definitions);
            settings = next.combinations();
            setTitle("Combination counts - " + session.title + " [" + session.image.getID() + "]");
            updating = true;
            try {
                rules.removeAllItems();
                rules.addItem("All markers");
                for (Rule rule : settings.rules()) {
                    rules.addItem("Rule - " + rule.name());
                    if (rule.equals(previous)) rules.setSelectedIndex(rules.getItemCount() - 1);
                }
                create.setEnabled(!categories.isEmpty());
                values.removeAll();
                values.add(new JLabel("Separate by value"));
                for (Category c : categories) {
                    if (c.type() == Category.Type.PLAIN) continue;
                    var check = new JCheckBox(c.name(), settings.split().contains(c.id()));
                    check.addActionListener(e -> {
                        var split = new HashSet<>(settings.split());
                        if (check.isSelected()) split.add(c.id());
                        else split.remove(c.id());
                        session.setCombinations(new Settings(split, settings.rules()));
                        refresh.run();
                    });
                    values.add(check);
                }
                valueScroll.setVisible(values.getComponentCount() > 1);
                valueScroll.setPreferredSize(new Dimension(0, values.getPreferredSize().height
                        + valueScroll.getHorizontalScrollBar().getPreferredSize().height + 5));
                values.revalidate();
                values.repaint();
                configureColumns();
            } finally {
                updating = false;
            }
        }
        recount();
    }

    private void configureColumns() {
        rows.groups = List.of();
        rows.fireTableStructureChanged();
        table.setAutoResizeMode(categories.size() > 4 ? JTable.AUTO_RESIZE_OFF : JTable.AUTO_RESIZE_ALL_COLUMNS);
        for (int i = 0; i < rows.getColumnCount(); i++) {
            var column = table.getColumnModel().getColumn(i);
            int width = table.getFontMetrics(table.getFont()).stringWidth(rows.getColumnName(i)) + 32;
            column.setPreferredWidth(Math.max(width, i == 0 ? 75 : 125));
        }
    }

    private void recount() {
        var rule = selected();
        edit.setEnabled(rule != null);
        delete.setEnabled(rule != null);
        Result result = Combinations.count(session.store, settings.split(), rule);
        summary.setText(result.matched() + " of " + result.total() + " markers in " + result.groups().size()
                + " exact groups across all slices");
        rows.groups = result.groups();
        rows.fireTableDataChanged();
    }

    private final class GroupRows extends AbstractTableModel {
        private List<Group> groups = List.of();

        @Override public int getRowCount() { return groups.size(); }
        @Override public int getColumnCount() { return categories.size() + 1; }
        @Override public String getColumnName(int column) {
            return column == 0 ? "Count" : categories.get(column - 1).name();
        }
        @Override public Class<?> getColumnClass(int column) {
            if (column == 0) return Integer.class;
            Category c = categories.get(column - 1);
            return c.type() == Category.Type.INTEGER && settings.split().contains(c.id())
                    ? Integer.class : String.class;
        }
        @Override public Object getValueAt(int row, int column) {
            Group group = groups.get(row);
            if (column == 0) return group.count();
            Category category = categories.get(column - 1);
            for (Part part : group.parts()) {
                if (!part.id().equals(category.id())) continue;
                if (part.value() == null) return "Assigned";
                if (category.type() == Category.Type.INTEGER) return part.value();
                return CategoryList.describe(category, part.value());
            }
            return null;
        }
    }
}
