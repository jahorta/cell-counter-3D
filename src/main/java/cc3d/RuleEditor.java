package cc3d;

import cc3d.model.Category;
import cc3d.model.Combinations.*;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

final class RuleEditor {
    private RuleEditor() {}

    static Settings open(Component parent, List<Category> categories, Settings settings, Rule original) {
        var name = new JTextField(original == null ? "" : original.name(), 24);
        var panel = new JPanel(new GridBagLayout());
        var rows = new ArrayList<Row>();
        var constraints = new GridBagConstraints();
        constraints.insets = new Insets(3, 4, 3, 4);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        for (var category : categories) {
            var row = new Row(category, original == null ? null : original.conditions().get(category.id()));
            constraints.gridy = rows.size();
            rows.add(row);
            for (var field : List.of(new JLabel(category.name()), row.operator, row.first, row.last)) {
                panel.add(field, constraints);
            }
        }
        var scroll = new JScrollPane(panel);
        Dimension size = panel.getPreferredSize();
        scroll.setPreferredSize(new Dimension(Math.min(740, size.width + 35), Math.min(390, size.height + 28)));
        Object[] fields = {"Rule name", name, "Match all conditions. Ignored categories still have separate columns.",
                scroll, "For a range, enter the lower and upper bounds. Both are included."};
        while (JOptionPane.showConfirmDialog(parent, fields, original == null ? "New rule" : "Edit rule",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                var conditions = new HashMap<String, Condition>();
                for (var row : rows) {
                    Condition condition = row.read();
                    if (condition != null) conditions.put(row.category.id(), condition);
                }
                var rule = new Rule(name.getText(), conditions);
                var rules = new ArrayList<>(settings.rules());
                if (original == null) rules.add(rule);
                else rules.set(rules.indexOf(original), rule);
                var result = new Settings(settings.split(), rules);
                result.validate(categories);
                return result;
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(parent, invalid.getMessage(), "Counting rule", JOptionPane.ERROR_MESSAGE);
            }
        }
        return null;
    }

    private static final class Row {
        final Category category;
        final JComboBox<Object> operator = new JComboBox<>();
        final JComponent first, last;

        Row(Category category, Condition condition) {
            this.category = category;
            operator.addItem("Ignore");
            for (Op op : Op.values()) if (op.supports(category.type())) operator.addItem(op);
            if (condition != null) operator.setSelectedItem(condition.op());
            first = field(condition == null ? null : condition.first());
            last = field(condition == null ? null : condition.last());
            operator.addActionListener(e -> update());
            update();
        }

        private void update() {
            Object op = operator.getSelectedItem();
            first.setEnabled(op instanceof Op test && test.needsValue());
            last.setEnabled(op == Op.RANGE);
        }

        private JComponent field(Integer value) {
            if (category.type() == Category.Type.PLAIN) return new JLabel();
            if (category.type() == Category.Type.INTEGER) return new JTextField(value == null ? "" : value.toString(), 9);
            var choices = new JComboBox<String>();
            for (var level : category.levels()) {
                choices.addItem(level.label());
                if (value != null && level.id() == value) choices.setSelectedItem(level.label());
            }
            return choices;
        }

        private int value(JComponent field) {
            if (field instanceof JComboBox<?> box) return category.levels().get(box.getSelectedIndex()).id();
            try {
                return Integer.parseInt(((JTextField) field).getText().strip());
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Enter a whole number for " + category.name());
            }
        }

        Condition read() {
            if (!(operator.getSelectedItem() instanceof Op op)) return null;
            return new Condition(op, op.needsValue() ? value(first) : null, op == Op.RANGE ? value(last) : null);
        }
    }
}
