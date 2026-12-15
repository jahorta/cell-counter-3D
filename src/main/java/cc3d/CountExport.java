package cc3d;

import cc3d.CountCsv.Options;
import cc3d.CountCsv.Source;
import cc3d.model.Category;
import cc3d.model.Combinations.Rule;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

final class CountExport {
    private final JFrame owner;

    CountExport(JFrame owner) { this.owner = owner; }

    boolean openImages(Session active, List<Session> sessions) {
        Object scope = JOptionPane.showInputDialog(owner, "Export committed counts from", "Export counts",
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"Active image", "All images together",
                        "Separate CSV per image"}, "Active image");
        if (scope == null) return false;
        List<Session> selection = scope.equals("Active image") ? List.of(active) : sessions;
        var sources = new ArrayList<Source>();
        for (Session s : selection) {
            String text = AnnotationText.snapshot(s);
            String label = s.title + " [" + s.image.getID() + "]";
            boolean repeated = selection.stream().filter(other -> other.title.equals(s.title)).count() > 1;
            sources.add(Source.inspect(label, repeated ? label : s.title, s.store,
                    () -> NativeFile.read(text, s.dimensions).store()));
        }
        return save(sources, scope.equals("Separate CSV per image"), active);
    }

    private Options options(List<Source> sources, Session active) {
        boolean multiple = sources.stream().anyMatch(Source::multiple);
        var warnings = CountCsv.warnings(sources);
        if (!multiple && warnings.isEmpty()) return Options.TOTALS;
        var template = active == null ? null : new NativeFile.Template(
                List.copyOf(active.store.categories()), active.combinations());
        while (true) {
            var panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            if (!warnings.isEmpty()) {
                panel.add(new JLabel("Category differences. Missing definitions leave blank cells."));
                var details = new JTextArea(String.join("\n", warnings), Math.min(6, warnings.size()), 44);
                details.setEditable(false);
                panel.add(new JScrollPane(details));
            }
            var automatic = new JCheckBox("Include observed combinations of two or more categories", true);
            var splits = new LinkedHashMap<String, JCheckBox>();
            var rules = new LinkedHashMap<Rule, JCheckBox>();
            if (multiple) {
                panel.add(automatic);
                var selected = new HashSet<String>();
                if (template != null) {
                    for (var c : template.categories()) if (template.settings().split().contains(c.id())) selected.add(c.name());
                }
                for (var source : sources) for (var c : source.categories()) {
                    if (c.type() != Category.Type.PLAIN) splits.computeIfAbsent(c.name(), name ->
                            new JCheckBox(name, selected.contains(name)));
                }
                if (!splits.isEmpty()) panel.add(new JLabel("Separate by value"));
                splits.values().forEach(panel::add);
                if (template != null && !template.settings().rules().isEmpty()) {
                    panel.add(new JLabel("Include named rules"));
                    for (Rule rule : template.settings().rules()) {
                        var check = new JCheckBox(rule.name());
                        panel.add(check);
                        rules.put(rule, check);
                    }
                }
            }
            var scroll = new JScrollPane(panel);
            scroll.setPreferredSize(new Dimension(510, Math.min(390, panel.getPreferredSize().height + 30)));
            String[] choices = multiple ? new String[]{"Continue", "Load template...", "Cancel"} :
                    new String[]{"Continue", "Cancel"};
            int answer = JOptionPane.showOptionDialog(owner, scroll, "Count columns",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
            if (answer == 1 && multiple) {
                var chooser = new JFileChooser(Path.of(ij.Prefs.getPrefsDir(), "CellCounter3D", "templates").toFile());
                chooser.setFileFilter(new FileNameExtensionFilter("Category templates", "ini"));
                if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
                    Path path = chooser.getSelectedFile().toPath();
                    var next = FileTask.run(owner, "Load rules", () -> NativeFile.template(Files.readString(path)));
                    if (next != null) template = next;
                }
                continue;
            }
            if (answer != 0) return null;
            if (!multiple) return Options.TOTALS;
            splits.entrySet().removeIf(e -> !e.getValue().isSelected());
            rules.entrySet().removeIf(e -> !e.getValue().isSelected());
            return new Options(automatic.isSelected(), Set.copyOf(splits.keySet()),
                    template == null ? List.of() : template.categories(), List.copyOf(rules.keySet()));
        }
    }

    boolean save(List<Source> sources, boolean separate, Session active) {
        Options options = options(sources, active);
        if (options == null) return false;
        var chooser = new JFileChooser();
        if (separate) chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        else {
            chooser.setFileFilter(new FileNameExtensionFilter("Count CSV", "csv"));
            chooser.setSelectedFile(new java.io.File("counts.csv"));
        }
        if (chooser.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return false;
        Path destination = chooser.getSelectedFile().toPath().toAbsolutePath();
        var jobs = new LinkedHashMap<Path, List<Source>>();
        if (separate) {
            int i = 0;
            for (var source : sources) {
                String safe = source.image().replaceAll("[^\\p{L}\\p{N}._-]", "_");
                jobs.put(destination.resolve(++i + "-" + safe + ".csv"), List.of(source));
            }
        } else {
            if (!destination.toString().toLowerCase(Locale.ROOT).endsWith(".csv")) destination = Path.of(destination + ".csv");
            jobs.put(destination, sources);
        }
        long existing = jobs.keySet().stream().filter(Files::exists).count();
        if (existing > 0 && JOptionPane.showConfirmDialog(owner, "Replace " + existing + " existing CSV file(s)?",
                "Export counts", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return false;
        return Boolean.TRUE.equals(FileTask.run(owner, "Export counts", () -> {
            for (var job : jobs.entrySet()) AnnotationText.write(job.getKey(), CountCsv.render(job.getValue(), options));
            return true;
        }));
    }
}
