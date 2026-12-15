package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.Combinations.*;
import cc3d.model.MarkerStore;

import java.awt.Color;
import java.util.*;

/** Parse a complete version-1 file into detached data before touching any live session. */
final class NativeFile {
    record Annotations(String image, MarkerStore store) {}
    record Template(List<Category> categories, Settings settings) {}

    private final Map<String, Map<String, String>> sections = new LinkedHashMap<>();

    NativeFile(String text) {
        Map<String, String> current = null;
        int line = 0;
        for (String raw : text.replaceFirst("^\uFEFF", "").lines().toList()) {
            line++;
            String trimmed = raw.strip();
            if (trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("#")) continue;
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                String name = trimmed.substring(1, trimmed.length() - 1);
                current = new LinkedHashMap<>();
                if (name.isBlank() || sections.putIfAbsent(name, current) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate section at line " + line);
                }
            } else {
                int split = raw.indexOf('=');
                if (split < 1 || current == null) throw new IllegalArgumentException("Invalid line " + line);
                String key = raw.substring(0, split).strip();
                if (key.isEmpty() || current.putIfAbsent(key, raw.substring(split + 1)) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate key at line " + line + " (" + key + ")");
                }
            }
        }
        var file = section("file");
        if (!required(file, "format").equals("1")) throw new IllegalArgumentException("Unsupported file version.");
        file.remove("plugin");
        checkEmpty(file);
    }

    private Map<String, String> section(String name) {
        var fields = sections.remove(name);
        if (fields == null) throw new IllegalArgumentException("Missing section [" + name + "]");
        return fields;
    }

    private static String required(Map<String, String> fields, String key) {
        String value = fields.remove(key);
        if (value == null) throw new IllegalArgumentException("Missing " + key);
        return value;
    }

    private static void checkEmpty(Map<String, ?> remaining) {
        if (!remaining.isEmpty()) throw new IllegalArgumentException("Unexpected field or section " + remaining.keySet().iterator().next());
    }

    private static Color color(Map<String, String> fields, String key) {
        String rgb = required(fields, key);
        if (!rgb.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid " + key + " color");
        return new Color(Integer.parseInt(rgb, 16));
    }

    private Category category(String id) {
        var fields = section(id);
        String name = required(fields, "name");
        Type type = Type.valueOf(required(fields, "type").toUpperCase(Locale.ROOT));
        Color base = color(fields, "color");
        String visible = required(fields, "visible");
        if (!visible.matches("true|false")) throw new IllegalArgumentException("Invalid visibility");
        Category.Gradient gradient = null;
        if (fields.containsKey("gradientLow")) {
            int min = type == Type.INTEGER ? Integer.parseInt(required(fields, "gradientMin")) : 0;
            int max = type == Type.INTEGER ? Integer.parseInt(required(fields, "gradientMax")) : 1;
            gradient = new Category.Gradient(color(fields, "gradientLow"), color(fields, "gradientHigh"), min, max);
        }
        var levels = new ArrayList<Category.Level>();
        // Level order is significant. IDs need not be consecutive.
        for (String key : List.copyOf(fields.keySet())) {
            if (!key.startsWith("level")) continue;
            int number = Integer.parseInt(key.substring(5));
            levels.add(new Category.Level(number, required(fields, key),
                    type == Type.CATEGORICAL ? color(fields, "color" + number) : null));
        }
        checkEmpty(fields);
        return new Category(id, name, type, base, Boolean.parseBoolean(visible), levels, gradient);
    }

    private List<Category> definitions() {
        var fields = section("categories");
        String order = required(fields, "order");
        checkEmpty(fields);
        if (order.isEmpty()) return List.of();
        var definitions = new ArrayList<Category>();
        var names = new HashSet<String>();
        for (String id : order.split(",", -1)) {
            try {
                Category c = category(id);
                if (!names.add(c.name())) throw new IllegalArgumentException("Duplicate name " + c.name());
                definitions.add(c);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Category " + id + " - " + invalid.getMessage(), invalid);
            }
        }
        return List.copyOf(definitions);
    }

    static List<Category> categoriesOnly(String text) {
        return template(text).categories();
    }

    private Settings combinations() {
        if (!sections.containsKey("combination.settings")) return Settings.EMPTY;
        var fields = section("combination.settings");
        String split = required(fields, "split");
        int count = Integer.parseInt(required(fields, "rules"));
        checkEmpty(fields);
        if (count < 0 || count > sections.size()) throw new IllegalArgumentException("Invalid rule count.");
        var rules = new ArrayList<Rule>();
        for (int i = 1; i <= count; i++) {
            var rule = section("combination." + i);
            String name = required(rule, "name");
            var tests = new LinkedHashMap<String, Condition>();
            rule.forEach((key, value) -> {
                String[] parts = value.split(",", -1);
                if (!key.startsWith("on.") || parts.length > 3) {
                    throw new IllegalArgumentException("Invalid condition in " + name);
                }
                tests.put(key.substring(3), new Condition(Op.valueOf(parts[0]),
                        parts.length > 1 ? Integer.valueOf(parts[1]) : null,
                        parts.length > 2 ? Integer.valueOf(parts[2]) : null));
            });
            rules.add(new Rule(name, tests));
        }
        return new Settings(split.isEmpty() ? Set.of() : Set.of(split.split(",", -1)), rules);
    }

    static Template template(String text) {
        var file = new NativeFile(text);
        if (file.sections.containsKey("image") || file.sections.containsKey("markers")) {
            file.section("image");
            file.section("markers");
        }
        var categories = file.definitions();
        var settings = file.combinations();
        settings.validate(categories);
        checkEmpty(file.sections);
        return new Template(categories, settings);
    }

    static Annotations read(String text, int[] dimensions) {
        var file = new NativeFile(text);
        var image = file.section("image");
        String title = required(image, "name");
        String[] axes = {"x", "y", "c", "z", "t"};
        int[] actual = new int[5];
        for (int i = 0; i < axes.length; i++) {
            int value = Integer.parseInt(required(image, axes[i]));
            if (value <= 0) throw new IllegalArgumentException("Invalid image dimension " + axes[i]);
            actual[i] = value;
            if (dimensions != null && value != dimensions[i]) throw new IllegalArgumentException(
                    "Image dimension " + axes[i] + " differs (file " + value + ", image " + dimensions[i] + ").");
        }
        checkEmpty(image);
        if ((long) actual[0] * actual[1] > Integer.MAX_VALUE ||
                (long) actual[2] * actual[3] > Integer.MAX_VALUE / actual[4]) {
            throw new IllegalArgumentException("Image dimensions exceed ImageJ limits");
        }
        var store = new MarkerStore(actual[0], actual[1], actual[3]);
        var categories = new HashMap<String, Category>();
        for (Category c : file.definitions()) {
            store.addCategory(c);
            categories.put(c.id(), c);
        }
        var markers = file.section("markers");
        checkEmpty(file.sections);
        int count = markers.size();
        for (int key = 1; key <= count; key++) {
            try {
                String[] row = required(markers, Integer.toString(key)).split(",", -1);
                if (row.length < 3) throw new IllegalArgumentException("Expected X, Y and Z");
                int id = store.add(Integer.parseInt(row[0]), Integer.parseInt(row[1]), Integer.parseInt(row[2])).id();
                for (int j = 3; j < row.length; j++) {
                    String[] tag = row[j].split(":", -1);
                    Category c = categories.get(tag[0]);
                    if (c == null || store.assigned(id, c.id())) {
                        throw new IllegalArgumentException("Unknown or repeated category " + tag[0]);
                    }
                    if (tag.length == 1 && c.type() == Type.PLAIN) store.assign(id, c.id());
                    else if (tag.length == 2 && c.type() != Type.PLAIN) store.setValue(id, c.id(), Integer.parseInt(tag[1]));
                    else throw new IllegalArgumentException("Invalid assignment for " + c.name());
                }
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Marker " + key + " - " + invalid.getMessage(), invalid);
            }
        }
        return new Annotations(title, store);
    }
}
