package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Gradient;
import cc3d.model.Category.Level;
import cc3d.model.Category.Type;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Dialog-local edits. The session only receives a complete, validated definition on OK. */
final class CategoryProperties extends JPanel {
    private final Category original;
    private final boolean empty;
    private final JTextField name;
    private final JComboBox<Type> type = new JComboBox<>(Type.values());
    private final ColorButton color;
    private final JCheckBox gradient = new JCheckBox("Use gradient");
    private final ColorButton low, high;
    private final JTextField minimum = new JTextField(10), maximum = new JTextField(10);
    private final JPanel scale = new JPanel(new BorderLayout(0, 5));
    private final JPanel single;
    private final JPanel limits = new JPanel(new GridLayout(1, 2, 8, 0));
    private final JTextArea ordinal = new JTextArea(4, 26);
    private final JPanel levelPanel = new JPanel(new BorderLayout(0, 4));
    private final JPanel choicePanel = new JPanel(new BorderLayout(0, 4));
    private final JPanel rows = new JPanel();
    private final List<Choice> choices = new ArrayList<>();
    private int nextChoiceId = 1;
    private record Choice(int id, JTextField name, ColorButton color) {}

    CategoryProperties(Category original, boolean empty) {
        this.original = original;
        this.empty = empty;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        name = new JTextField(original.name(), 26);
        type.setSelectedItem(original.type());
        type.setEnabled(empty);
        color = new ColorButton(original.color());
        single = section("Marker color", color);
        add(section("Name", name));
        add(section("Type", type));

        ordinal.setText(original.type() == Type.ORDINAL ? original.levels().stream()
                .map(Level::label).collect(Collectors.joining("\n")) : "Low\nMedium\nHigh");
        ordinal.setEditable(empty);
        ordinal.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { scale.repaint(); }
            public void removeUpdate(DocumentEvent e) { scale.repaint(); }
            public void changedUpdate(DocumentEvent e) { scale.repaint(); }
        });
        levelPanel.add(new JLabel("Ordinal levels, lowest first (one per line)"), BorderLayout.NORTH);
        levelPanel.add(new JScrollPane(ordinal));
        add(levelPanel);

        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        choicePanel.add(new JLabel("Choices"), BorderLayout.NORTH);
        var scroll = new JScrollPane(rows);
        scroll.setPreferredSize(new Dimension(400, 178));
        choicePanel.add(scroll);
        if (original.type() == Type.CATEGORICAL) {
            for (Level level : original.levels()) addChoice(level.id(), level.label(), level.color());
        } else addChoice(1, "", original.color());
        if (empty) {
            var plus = new JButton("+ Add choice");
            plus.addActionListener(e -> {
                var label = addChoice(nextChoiceId, "", Color.getHSBColor(choices.size() * .38f, .85f, 1f));
                SwingUtilities.invokeLater(() -> {
                    label.scrollRectToVisible(new Rectangle(label.getSize()));
                    label.requestFocusInWindow();
                });
            });
            choicePanel.add(plus, BorderLayout.SOUTH);
        }
        add(choicePanel);

        Gradient saved = original.gradient();
        gradient.setSelected(saved != null);
        low = new ColorButton(saved == null ? new Color(0x2675FF) : saved.low());
        high = new ColorButton(saved == null ? new Color(0xFF3939) : saved.high());
        boolean hasRange = saved != null && original.type() == Type.INTEGER;
        minimum.setText(hasRange ? Integer.toString(saved.minimum()) : "0");
        maximum.setText(hasRange ? Integer.toString(saved.maximum()) : "10");
        limits.add(section("Minimum", minimum));
        limits.add(section("Maximum", maximum));
        scale.add(limits, BorderLayout.NORTH);
        var colors = new JPanel(new GridLayout(1, 2, 8, 0));
        colors.add(section("Low color", low));
        colors.add(section("High color", high));
        scale.add(colors);
        var preview = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                int steps = type.getSelectedItem() == Type.ORDINAL ? Math.max(1, ordinalLabels().size()) : 0;
                PanelIcons.paintGradient(g, new Gradient(low.value, high.value, 0, 1), steps, getWidth(), getHeight());
            }
        };
        preview.setPreferredSize(new Dimension(240, 22));
        scale.add(preview, BorderLayout.SOUTH);
        gradient.setAlignmentX(CENTER_ALIGNMENT);
        add(gradient);
        add(single);
        add(scale);
        if (!empty) {
            var note = new JLabel("Assigned markers lock the type and labels. Colors remain editable.");
            note.setAlignmentX(CENTER_ALIGNMENT);
            add(note);
        }
        type.addActionListener(e -> updateFields());
        gradient.addActionListener(e -> updateFields());
        updateFields();
    }

    private static JPanel section(String caption, JComponent input) {
        var panel = new JPanel(new BorderLayout(0, 3));
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        panel.add(new JLabel(caption), BorderLayout.NORTH);
        panel.add(input);
        return panel;
    }

    private void updateFields() {
        Type kind = (Type) type.getSelectedItem();
        boolean numeric = kind == Type.INTEGER || kind == Type.ORDINAL;
        levelPanel.setVisible(kind == Type.ORDINAL);
        choicePanel.setVisible(kind == Type.CATEGORICAL);
        gradient.setVisible(numeric);
        scale.setVisible(numeric && gradient.isSelected());
        limits.setVisible(kind == Type.INTEGER);
        single.setVisible(kind != Type.CATEGORICAL && !scale.isVisible());
        revalidate();
        if (SwingUtilities.getWindowAncestor(this) instanceof JDialog dialog) dialog.pack();
        repaint();
    }

    private JTextField addChoice(int id, String text, Color initial) {
        nextChoiceId = Math.max(nextChoiceId, id + 1);
        var row = new JPanel(new BorderLayout(5, 0));
        row.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        var label = new JTextField(text, 12);
        label.setEditable(empty);
        var choice = new Choice(id, label, new ColorButton(initial));
        choices.add(choice);
        row.add(choice.color, BorderLayout.WEST);
        row.add(label);
        if (empty) {
            var remove = new JButton("Remove");
            remove.addActionListener(e -> {
                choices.remove(choice);
                rows.remove(row);
                rows.revalidate();
                rows.repaint();
            });
            row.add(remove, BorderLayout.EAST);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        rows.add(row);
        rows.revalidate();
        return label;
    }

    private final class ColorButton extends JButton {
        private Color value;

        ColorButton(Color initial) {
            setColor(initial);
            setToolTipText("Choose color");
            addActionListener(e -> {
                Color next = JColorChooser.showDialog(this, "Choose color", value);
                if (next != null) {
                    setColor(new Color(next.getRGB()));
                    scale.repaint();
                }
            });
        }

        private void setColor(Color next) {
            value = next;
            setIcon(PanelIcons.swatch(next));
            setText("#%06X".formatted(next.getRGB() & 0xffffff));
        }
    }

    private List<String> ordinalLabels() {
        String text = ordinal.getText();
        // Accept the previous single-line comma syntax without splitting an imported label.
        if (!text.contains("\n") && !(original.type() == Type.ORDINAL && original.levels().size() == 1
                && text.equals(original.levels().getFirst().label()))) text = text.replace(',', '\n');
        return text.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    Category definition() {
        Type kind = (Type) type.getSelectedItem();
        var levels = new ArrayList<Level>();
        if (kind == Type.CATEGORICAL) {
            for (Choice choice : choices) {
                levels.add(new Level(choice.id, choice.name.getText().strip(), choice.color.value));
            }
        } else if (kind == Type.ORDINAL) {
            List<String> labels = ordinalLabels();
            if (original.type() == kind && labels.equals(original.levels().stream().map(Level::label).toList())) {
                levels.addAll(original.levels());
            } else {
                for (String label : labels) levels.add(new Level(levels.size() + 1, label));
            }
        }
        Gradient ramp = null;
        if (gradient.isSelected() && (kind == Type.INTEGER || kind == Type.ORDINAL)) {
            try {
                int min = kind == Type.INTEGER ? Integer.parseInt(minimum.getText().strip()) : 0;
                int max = kind == Type.INTEGER ? Integer.parseInt(maximum.getText().strip()) : 1;
                ramp = new Gradient(low.value, high.value, min, max);
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Enter whole numbers for the minimum and maximum.");
            }
        }
        return new Category(original.id(), name.getText().strip(), kind, color.value, original.visible(), levels, ramp);
    }
}
