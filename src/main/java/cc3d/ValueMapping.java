package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.awt.Dimension;
import java.util.*;

/** Explicit conversion within a single category. Null means the user cancelled. */
final class ValueMapping {
    private ValueMapping() {}

    static Map<Integer, Integer> review(Component owner, Session session, Category old, Category next) {
        var counts = new TreeMap<Integer, Integer>();
        for (var m : session.store.matching(old.id(), true)) {
            counts.merge(session.assignment(m.id(), old), 1, Integer::sum);
        }
        String title = "Convert " + old.name() + " to " + next.type().name().toLowerCase(Locale.ROOT);
        if (next.type() == Type.PLAIN) {
            String message = "Keep membership for " + session.store.count(old.id())
                    + " markers and remove their recorded values?";
            return JOptionPane.showConfirmDialog(owner, message, title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION ? Map.of() : null;
        }
        var model = new DefaultTableModel(new String[]{"Current value", "Markers", "New value"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return column == 2; }
        };
        for (var entry : counts.entrySet()) {
            String label = old.type() == Type.PLAIN ? "Assigned" : CategoryList.describe(old, entry.getKey());
            String suggested = "";
            if (next.type() == Type.INTEGER) {
                if (old.type() == Type.PLAIN) suggested = "1";
                else if (label.matches("-?[0-9]+")) suggested = label;
            } else {
                for (var level : next.levels()) {
                    if (level.label().equals(label)) suggested = level.label();
                }
                if (suggested.isEmpty() && old.type() == Type.CATEGORICAL && next.type() == old.type()
                        && next.accepts(entry.getKey())) suggested = CategoryList.describe(next, entry.getKey());
            }
            model.addRow(new Object[]{label, entry.getValue(), suggested});
        }
        var table = new JTable(model);
        table.getTableHeader().setReorderingAllowed(false);
        table.putClientProperty("terminateEditOnFocusLost", true);
        table.setRowHeight(Math.max(26, table.getRowHeight()));
        table.setPreferredScrollableViewportSize(new Dimension(500, Math.min(12, counts.size()) * table.getRowHeight()));
        if (next.type() != Type.INTEGER) {
            var labels = next.levels().stream().map(Category.Level::label).toArray(String[]::new);
            table.getColumnModel().getColumn(2).setCellEditor(new DefaultCellEditor(new JComboBox<>(labels)));
        }
        Object[] message = {"Choose a new value for every row. Unassigned markers stay unassigned.", new JScrollPane(table)};
        while (JOptionPane.showConfirmDialog(owner, message, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            var mapping = new HashMap<Integer, Integer>();
            int row = 0;
            try {
                for (int value : counts.keySet()) {
                    String text = Objects.toString(model.getValueAt(row, 2), "").strip();
                    int mapped = next.type() == Type.INTEGER ? Integer.parseInt(text)
                            : next.levels().stream().filter(l -> l.label().equals(text))
                                    .findFirst().orElseThrow(IllegalArgumentException::new).id();
                    mapping.put(value, mapped);
                    row++;
                }
                return mapping;
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(owner, "Enter a valid value for " + model.getValueAt(row, 0) + ".");
            }
        }
        return null;
    }
}
