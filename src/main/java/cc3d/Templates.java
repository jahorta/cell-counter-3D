package cc3d;

import cc3d.model.Category;
import cc3d.model.Combinations.*;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

/** Shared definition-only workflow for named templates, standalone INI and native annotations. */
final class Templates {
    enum Action { SAVE, LOAD, EXPORT, IMPORT, FROM_ANNOTATIONS }

    private final JFrame owner;
    private final Path directory;

    Templates(JFrame owner, Path directory) {
        this.owner = owner;
        this.directory = directory;
    }

    static String fileName(String name) {
        String value = name.strip();
        if (value.isEmpty() || value.length() > 100 || value.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) {
            throw new IllegalArgumentException("Choose a short template name without path or special characters.");
        }
        return "template-" + value + ".ini";
    }

    private Path select(Action action) {
        if (action == Action.SAVE) {
            String name = JOptionPane.showInputDialog(owner, "Template name");
            return name == null ? null : directory.resolve(fileName(name));
        }
        if (action == Action.LOAD) {
            var names = FileTask.run(owner, "Find templates", () -> {
                if (!Files.isDirectory(directory)) return List.<String>of();
                try (var files = Files.list(directory)) {
                    return files.filter(Files::isRegularFile).map(p -> p.getFileName().toString())
                            .filter(n -> n.startsWith("template-") && n.endsWith(".ini") && n.length() > 13)
                            .map(n -> n.substring(9, n.length() - 4)).sorted().toList();
                }
            });
            if (names == null) return null;
            if (names.isEmpty()) {
                JOptionPane.showMessageDialog(owner, "No saved templates yet.");
                return null;
            }
            var name = (String) JOptionPane.showInputDialog(owner, "Choose a template", "Load template",
                    JOptionPane.PLAIN_MESSAGE, null, names.toArray(), names.getFirst());
            return name == null ? null : directory.resolve(fileName(name));
        }
        var chooser = new JFileChooser();
        boolean nativeFile = action == Action.FROM_ANNOTATIONS;
        chooser.setFileFilter(nativeFile ? new FileNameExtensionFilter("Cell Counter 3D annotations", "cc3dini")
                : new FileNameExtensionFilter("Category templates", "ini"));
        boolean export = action == Action.EXPORT;
        int answer = export ? chooser.showSaveDialog(owner) : chooser.showOpenDialog(owner);
        if (answer != JFileChooser.APPROVE_OPTION) return null;
        Path path = chooser.getSelectedFile().toPath().toAbsolutePath();
        if (export && !path.toString().toLowerCase(Locale.ROOT).endsWith(".ini")) return Path.of(path + ".ini");
        return path;
    }

    boolean run(Action action, Session session) {
        Path path = select(action);
        if (path == null) return false;
        if (action == Action.SAVE || action == Action.EXPORT) {
            if (Files.exists(path) && JOptionPane.showConfirmDialog(owner, "Replace " + path.getFileName() + "?",
                    "Save template", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
            String text = AnnotationText.template(session.store.categories(), session.combinations());
            return Boolean.TRUE.equals(FileTask.run(owner, "Save template", () -> {
                Files.createDirectories(path.getParent());
                AnnotationText.write(path, text);
                return true;
            }));
        }
        var template = FileTask.run(owner, "Read categories", () -> NativeFile.template(Files.readString(path)));
        if (template == null) return false;
        var definitions = template.categories();
        var settings = template.settings();
        var list = new JList<>(definitions.stream().map(c -> c.name() + "  (" + c.type() + ")").toArray(String[]::new));
        list.setVisibleRowCount(Math.clamp(definitions.size(), 2, 10));
        int risk = session.assignmentsAtRisk(definitions);
        Object[] message = {"Apply " + definitions.size() + " definitions to " + session.title + "?",
                new JScrollPane(list), "Add keeps existing categories separate.",
                action == Action.FROM_ANNOTATIONS ? "Compatible counting rules are retained." :
                        "Replace also replaces counting settings (" + settings.rules().size() + " incoming rules).",
                "Replace removes " + risk + " assignments. Marker positions are preserved."};
        int answer = JOptionPane.showOptionDialog(owner, message, "Apply categories",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                new String[]{"Add", "Replace", "Cancel"}, "Add");
        if (answer == 0) {
            var mapping = new HashMap<String, String>();
            definitions = additions(session.store.categories(), definitions, mapping);
            if (definitions == null) return false;
            settings = merge(session.combinations(), settings, mapping);
            int omitted = session.combinations().rules().size() + template.settings().rules().size()
                    - settings.rules().size();
            if (omitted > 0 && JOptionPane.showConfirmDialog(owner,
                    "Skip " + omitted + " rules that require skipped or incompatible categories?",
                    "Apply categories", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return false;
        }
        else if (answer == 1) {
            if (risk > 0 && JOptionPane.showConfirmDialog(owner, "Remove " + risk + " existing assignments?",
                    "Replace categories", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) {
                return false;
            }
        } else return false;
        session.applyTemplate(definitions, answer == 1, action == Action.FROM_ANNOTATIONS ? null : settings);
        return true;
    }

    static Settings merge(Settings existing, Settings incoming, Map<String, String> mapping) {
        var split = new HashSet<>(existing.split());
        for (String id : incoming.split()) if (mapping.containsKey(id)) split.add(mapping.get(id));
        var rules = new ArrayList<>(existing.rules());
        var names = rules.stream().map(Rule::name).collect(Collectors.toCollection(HashSet::new));
        for (var rule : incoming.rules()) {
            if (!mapping.keySet().containsAll(rule.conditions().keySet())) continue;
            var tests = new HashMap<String, Condition>();
            rule.conditions().forEach((id, condition) -> tests.put(mapping.get(id), condition));
            String name = rule.name();
            int suffix = 2;
            while (!names.add(name)) name = rule.name() + " (" + suffix++ + ")";
            rules.add(new Rule(name, tests));
        }
        return new Settings(split, rules);
    }

    private List<Category> additions(List<Category> existing, List<Category> incoming, Map<String, String> mapping) {
        var names = existing.stream().map(Category::name).collect(Collectors.toCollection(HashSet::new));
        var ids = existing.stream().map(Category::id).collect(Collectors.toCollection(HashSet::new));
        List<Category> result = new ArrayList<>();
        for (Category c : incoming) {
            String name = c.name();
            while (names.contains(name)) {
                var field = new JTextField(name + " copy", 22);
                int answer = JOptionPane.showOptionDialog(owner, new Object[]{"Already in use: " + name, field,
                                "Skip reuses an existing matching name and format for counting rules."},
                        "Category name conflict", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                        null, new String[]{"Rename incoming", "Skip", "Cancel"}, "Skip");
                if (answer == 1) break;
                if (answer != 0) return null;
                if (!field.getText().isBlank()) name = field.getText().strip();
            }
            if (!names.add(name)) {
                existing.stream().filter(old -> old.name().equals(c.name()) && old.sameFormat(c))
                        .findFirst().ifPresent(old -> mapping.put(c.id(), old.id()));
                continue;
            }
            String id = ids.contains(c.id()) ? UUID.randomUUID().toString() : c.id();
            ids.add(id);
            mapping.put(c.id(), id);
            result.add(new Category(id, name, c.type(), c.color(), c.visible(), c.levels(), c.gradient()));
        }
        return result;
    }
}
