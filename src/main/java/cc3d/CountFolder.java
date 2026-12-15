package cc3d;

import cc3d.CountCsv.Source;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CountFolder {
    private CountFolder() {}
    record Scan(List<Source> sources, List<String> problems) {}

    private static byte[] digest(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static Scan scan(Path root, boolean recursive) throws IOException {
        var paths = new ArrayList<Path>();
        var sources = new ArrayList<Source>();
        var errors = new ArrayList<String>();
        Files.walkFileTree(root, java.util.Set.of(), recursive ? Integer.MAX_VALUE : 1, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && file.toString().toLowerCase(Locale.ROOT).endsWith(".cc3dini")) paths.add(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                errors.add(file + " - " + error.getMessage());
                return FileVisitResult.CONTINUE;
            }
        });
        paths.sort(Path::compareTo);
        for (Path path : paths) {
            String label = root.relativize(path).toString();
            try {
                String text = Files.readString(path);
                var annotations = NativeFile.read(text, null);
                byte[] signature = digest(text);
                sources.add(Source.inspect(label, annotations.image() + " [" + label + "]", annotations.store(), () -> {
                    String current = Files.readString(path);
                    if (!MessageDigest.isEqual(signature, digest(current))) {
                        throw new IOException(label + " changed after preview. Scan again before exporting.");
                    }
                    return NativeFile.read(current, null).store();
                }));
            } catch (IllegalArgumentException | IOException ex) {
                errors.add(label + " - " + ex.getMessage());
            }
        }
        return new Scan(sources, errors);
    }

    static boolean open(JFrame owner, CountExport export, Session active) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle("Folder of saved annotations");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        var recursive = new JCheckBox("Include subfolders");
        chooser.setAccessory(recursive);
        if (chooser.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return false;
        Path root = chooser.getSelectedFile().toPath();
        boolean recurse = recursive.isSelected();
        Scan scan = FileTask.run(owner, "Check saved counts", () -> scan(root, recurse));
        if (scan == null) return false;
        var model = new DefaultTableModel(new String[]{"Include", "Annotation file"}, 0) {
            @Override public Class<?> getColumnClass(int col) { return col == 0 ? Boolean.class : String.class; }
            @Override public boolean isCellEditable(int row, int col) { return col == 0; }
        };
        for (Source source : scan.sources) model.addRow(new Object[]{true, source.label()});
        var table = new JTable(model);
        table.getColumnModel().getColumn(0).setMaxWidth(72);
        table.setPreferredScrollableViewportSize(new Dimension(600, 180));
        var details = new JTextArea(8, 55);
        details.setEditable(false);
        var selected = new ArrayList<Source>();
        Runnable update = () -> {
            selected.clear();
            for (int i = 0; i < scan.sources.size(); i++) {
                if (Boolean.TRUE.equals(model.getValueAt(i, 0))) selected.add(scan.sources.get(i));
            }
            var messages = new ArrayList<String>();
            messages.add(selected.size() + " selected, " + scan.problems.size() + " unreadable");
            messages.addAll(scan.problems);
            messages.addAll(CountCsv.warnings(selected));
            details.setText(String.join("\n", messages));
            details.setCaretPosition(0);
        };
        model.addTableModelListener(e -> update.run());
        update.run();
        Object[] content = {root.toString(), new JScrollPane(table), new JScrollPane(details)};
        if (scan.sources.isEmpty()) {
            JOptionPane.showMessageDialog(owner, content, "No valid annotation files", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        while (JOptionPane.showConfirmDialog(owner, content, "Select saved counts to export",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (!selected.isEmpty()) return export.save(List.copyOf(selected), false, active);
            JOptionPane.showMessageDialog(owner, "Select at least one file.");
        }
        return false;
    }
}
