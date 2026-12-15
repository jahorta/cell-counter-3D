package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.stream.IntStream;

/** The only place where different source categories may be combined. */
final class LegacyImportDialog {
    private final LegacyImport plan;
    private final JTable preview;
    private final JLabel summary = new JLabel();

    static LegacyImport.Result open(JFrame owner, Session session, boolean categoriesOnly) {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Cell Counter X XML", "xml"));
        chooser.setDialogTitle(categoriesOnly ? "Import category definitions" : "Import Cell Counter X annotations");
        if (chooser.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return null;
        var path = chooser.getSelectedFile().toPath();
        int[] d = session.dimensions;
        try {
            LegacyXml xml = load(owner, () -> {
                try (var stream = Files.newInputStream(path)) {
                    var document = LegacyXml.read(stream);
                    if (!categoriesOnly) document.validateTarget(d[0], d[1], d[3]);
                    return document;
                }
            });
            var dialog = new LegacyImportDialog(xml);
            if (!dialog.review(owner, session, categoriesOnly)) return null;
            return load(owner, () -> dialog.plan.prepare(d[0], d[1], d[3], categoriesOnly));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException ex) {
            JOptionPane.showMessageDialog(owner, ex.getCause().getMessage(), "Import failed", JOptionPane.ERROR_MESSAGE);
        }
        return null;
    }

    private static <T> T load(JFrame owner, Callable<T> task) throws InterruptedException, ExecutionException {
        var busy = new JDialog(owner, "Import", true);
        busy.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        busy.add(new JLabel("Preparing Cell Counter X data...", SwingConstants.CENTER));
        busy.setSize(330, 100);
        busy.setLocationRelativeTo(owner);
        var worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() { busy.dispose(); }
        };
        worker.execute();
        busy.setVisible(true);
        return worker.get();
    }

    private LegacyImportDialog(LegacyXml xml) {
        plan = new LegacyImport(xml);
        preview = new JTable(new DefaultTableModel(
                new String[]{"Type", "Source", "Markers", "Color", "Visible", "Destination", "Format", "Value"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        }) {
            @Override public String getToolTipText(java.awt.event.MouseEvent event) {
                int row = rowAtPoint(event.getPoint()), col = columnAtPoint(event.getPoint());
                return row < 0 || col < 0 ? null : getValueAt(row, col).toString();
            }
        };
        preview.getTableHeader().setReorderingAllowed(false);
        preview.getColumnModel().getColumn(3).setCellRenderer(new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value);
                setIcon(PanelIcons.swatch(Color.decode(value.toString())));
            }
        });
        preview.setRowHeight(Math.max(preview.getRowHeight(), 24));
        int[] widths = {45, 210, 70, 105, 60, 160, 120, 190};
        for (int i = 0; i < widths.length; i++) preview.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        preview.setPreferredScrollableViewportSize(new Dimension(915, Math.clamp(xml.sources().size(), 5, 14) * preview.getRowHeight()));
        refresh();
    }

    private void refresh() {
        var model = (DefaultTableModel) preview.getModel();
        model.setRowCount(0);
        for (int i = 0; i < plan.xml.sources().size(); i++) {
            var source = plan.xml.sources().get(i);
            var mapping = plan.row(i);
            model.addRow(new Object[]{source.id(), source.name(), source.points().size(),
                    "#%06X".formatted(source.color().getRGB() & 0xffffff), source.visible() ? "Yes" : "No",
                    mapping.target().name(), mapping.target().type(), mapping.description()});
        }
        summary.setText(plan.xml.count() + " source markers     " + plan.definitions().size() + " destination categories");
    }

    private boolean review(JFrame owner, Session session, boolean categoriesOnly) {
        var xml = plan.xml;
        String action = categoriesOnly ? "Add categories" : "Import annotations";
        String details = "XML     " + xml.filename() + "   (" + xml.width() + " x " + xml.height() + ")\n"
                + "Image   " + session.title + "   [" + session.image.getID() + "]";
        if (categoriesOnly) details += "\nOnly new category definitions will be added. No markers will be imported.";
        else {
            if (!xml.filename().equals(session.title)) details += "\nWarning: filenames differ. Check the target image before importing.";
            if (session.dimensions[4] > 1) details += "\nWarning: XML has no time axis. Imported Z positions will apply to every frame.";
            if (!session.store.categories().isEmpty() || session.store.size() > 0) {
                details += "\nThis replaces this image's categories, " + session.store.size() + " markers and undo history.";
            }
        }
        var message = new JTextArea(details);
        message.setEditable(false);
        message.setOpaque(false);

        var map = new JButton("Map selected...");
        var reset = new JButton("Reset selected groups");
        map.setEnabled(false);
        reset.setEnabled(false);
        preview.getSelectionModel().addListSelectionListener(e -> {
            map.setEnabled(preview.getSelectedRowCount() > 0);
            reset.setEnabled(preview.getSelectedRowCount() > 0);
        });
        map.addActionListener(e -> editGroup(preview.getSelectedRows()));
        reset.addActionListener(e -> {
            plan.resetGroups(preview.getSelectedRows());
            refresh();
        });
        var controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        controls.add(map);
        controls.add(reset);
        controls.add(summary);
        Object[] content = {message, "Select one row to rename it or several rows to combine them. Use Ctrl or Shift for multiple rows.",
                new JScrollPane(preview), controls};
        while (JOptionPane.showOptionDialog(owner, content, "Import Cell Counter X XML",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                new String[]{action, "Cancel"}, "Cancel") == 0) {
            var names = new java.util.HashSet<String>();
            if (categoriesOnly) session.store.categories().forEach(c -> names.add(c.name()));
            var conflict = plan.definitions().stream().filter(c -> !names.add(c.name())).findFirst();
            if (conflict.isEmpty()) return true;
            JOptionPane.showMessageDialog(owner, "Choose a different destination name for " + conflict.get().name() + ".");
        }
        return false;
    }

    private void editGroup(int[] selection) {
        if (selection.length == 0) return;
        Category first = plan.row(selection[0]).target();
        boolean same = Arrays.stream(selection).allMatch(i -> plan.row(i).target() == first);
        // Opening one member of an existing group edits that whole group.
        var indices = same ? IntStream.range(0, plan.xml.sources().size())
                .filter(i -> plan.row(i).target() == first).boxed().toList() : Arrays.stream(selection).boxed().toList();
        var name = new JTextField(same ? first.name() : "", 25);
        var type = new JComboBox<>(indices.size() == 1 ? Type.values()
                : new Type[]{Type.CATEGORICAL, Type.INTEGER, Type.ORDINAL});
        type.setSelectedItem(same ? first.type() : Type.CATEGORICAL);
        var model = new DefaultTableModel(new String[]{"Index", "Source", "Choice / level", "Integer"}, 0) {
            @Override public boolean isCellEditable(int row, int column) {
                return column == 2 && (type.getSelectedItem() == Type.ORDINAL || type.getSelectedItem() == Type.CATEGORICAL)
                        || column == 3 && type.getSelectedItem() == Type.INTEGER;
            }
        };
        if (same && !first.levels().isEmpty()) {
            indices = indices.stream().sorted(Comparator.comparing(i -> plan.row(i).value())).toList();
        }
        var guesses = LegacyImport.inferNumbers(indices.stream().map(i -> plan.xml.sources().get(i).name()).toList());
        for (int k = 0; k < indices.size(); k++) {
            int index = indices.get(k);
            var source = plan.xml.sources().get(index);
            var mapping = plan.row(index);
            String label = mapping.target().levels().isEmpty() ? source.name()
                    : mapping.target().levels().get(mapping.value() - 1).label();
            String number = mapping.target().type() == Type.INTEGER ? mapping.description() : guesses.get(k);
            model.addRow(new Object[]{index, source.name(), label, number});
        }

        var table = new JTable(model);
        table.removeColumn(table.getColumnModel().getColumn(0));
        var labelColumn = table.getColumnModel().getColumn(1);
        var numberColumn = table.getColumnModel().getColumn(2);
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(Math.max(24, table.getRowHeight()));
        table.setPreferredScrollableViewportSize(new Dimension(620, Math.min(10, model.getRowCount()) * table.getRowHeight()));
        table.putClientProperty("terminateEditOnFocusLost", true);
        var tools = new JPanel(new FlowLayout(FlowLayout.LEFT));
        var up = new JButton("Move up");
        var down = new JButton("Move down");
        up.addActionListener(e -> move(table, -1));
        down.addActionListener(e -> move(table, 1));
        tools.add(up);
        tools.add(down);
        var hint = new JLabel();
        Runnable update = () -> {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            Type kind = (Type) type.getSelectedItem();
            hint.setText(switch (kind) {
                case PLAIN -> "Keep the source as a plain category.";
                case INTEGER -> "Check the suggested integers. Enter a whole number for every blank.";
                case ORDINAL -> "Edit level names and arrange them from lowest to highest.";
                case CATEGORICAL -> "Edit choice names. Each choice retains its source color.";
            });
            boolean ordered = kind == Type.ORDINAL || kind == Type.CATEGORICAL;
            up.setEnabled(ordered && model.getRowCount() > 1);
            down.setEnabled(up.isEnabled());
            table.removeColumn(labelColumn);
            table.removeColumn(numberColumn);
            if (ordered) table.addColumn(labelColumn);
            if (kind == Type.INTEGER) table.addColumn(numberColumn);
            table.setEnabled(kind != Type.PLAIN);
            table.repaint();
        };
        type.addActionListener(e -> update.run());
        update.run();
        Object[] fields = {"Destination name", name, "Format", type, hint, new JScrollPane(table), tools,
                "Grouped categories are visible if any source is visible. Integer and ordinal groups use the first color."};
        while (JOptionPane.showConfirmDialog(preview, fields, "Map legacy types",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            List<LegacyImport.Entry> rows = new ArrayList<>();
            for (int i = 0; i < model.getRowCount(); i++) {
                rows.add(new LegacyImport.Entry((int) model.getValueAt(i, 0),
                        java.util.Objects.toString(model.getValueAt(i, 2), ""),
                        java.util.Objects.toString(model.getValueAt(i, 3), "")));
            }
            try {
                plan.map(name.getText(), (Type) type.getSelectedItem(), rows);
                refresh();
                return;
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(preview, invalid.getMessage());
            }
        }
    }

    private static void move(JTable table, int delta) {
        if (table.isEditing()) table.getCellEditor().stopCellEditing();
        int i = table.getSelectedRow(), to = i + delta;
        if (i < 0 || to < 0 || to >= table.getRowCount()) return;
        ((DefaultTableModel) table.getModel()).moveRow(i, i, to);
        table.setRowSelectionInterval(to, to);
    }
}
