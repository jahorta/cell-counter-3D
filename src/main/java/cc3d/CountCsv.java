package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.Combinations;
import cc3d.model.Combinations.*;
import cc3d.model.MarkerStore;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/** Resolve stable IDs locally. Only exact names and recorded labels cross image boundaries. */
final class CountCsv {
    private CountCsv() {}

    @FunctionalInterface interface Loader { MarkerStore load() throws IOException; }

    record Source(String label, String image, List<Category> categories, boolean multiple, Loader loader) {
        static Source inspect(String label, String image, MarkerStore store, Loader loader) {
            var categories = List.copyOf(store.categories());
            boolean multiple = store.inCreationOrder().stream().anyMatch(marker -> {
                int n = 0;
                for (var c : categories) if (store.assigned(marker.id(), c.id()) && ++n == 2) return true;
                return false;
            });
            return new Source(label, image, categories, multiple, loader);
        }
    }

    record Options(boolean automatic, Set<String> splitNames, List<Category> definitions, List<Rule> rules) {
        static final Options TOTALS = new Options(false, Set.of(), List.of(), List.of());
    }

    static Map<String, Category> byName(List<Category> categories) {
        var map = new LinkedHashMap<String, Category>();
        categories.forEach(c -> map.put(c.name(), c));
        return map;
    }

    static List<String> warnings(List<Source> sources) {
        var union = new LinkedHashMap<String, Set<Type>>();
        for (var source : sources) for (var c : source.categories)
            union.computeIfAbsent(c.name(), ignored -> EnumSet.noneOf(Type.class)).add(c.type());
        var messages = new ArrayList<String>();
        for (var source : sources) {
            var names = byName(source.categories);
            union.forEach((name, types) -> {
                if (!names.containsKey(name)) messages.add(source.label + " - missing " + name);
                else if (types.size() > 1) messages.add(source.label + " - " + name + " is " + names.get(name).type());
            });
        }
        return messages;
    }

    private record Tag(String name, Type type, String value) {
        boolean defined(Map<String, Category> names) {
            var c = names.get(name);
            if (c == null) return false;
            if (type == null) return true;
            return c.type() == type && (type == Type.INTEGER || type == Type.PLAIN
                    || c.levels().stream().anyMatch(l -> l.label().equals(value)));
        }
        String display() { return value == null ? name : name + "=" + value; }
    }

    private record Column(String rule, List<Tag> tags) {
        String header() {
            String label = tags.isEmpty() ? "(unassigned)" :
                    tags.stream().map(Tag::display).collect(Collectors.joining(" & "));
            return rule == null ? label : rule + " / " + label;
        }
    }

    private record Row(Source source, int total, Map<String, Integer> individual,
                       Map<Column, Integer> groups, Set<String> unavailable) {}

    private static Integer translate(Category from, Category to, Integer id) {
        if (id == null || from.type() == Type.INTEGER) return id;
        String label = CategoryList.describe(from, id);
        return to.levels().stream().filter(l -> l.label().equals(label)).map(Category.Level::id).findFirst().orElse(null);
    }

    // A missing definition cannot satisfy even an explicit Unassigned condition.
    private static Rule local(Rule rule, List<Category> definitions, Map<String, Category> names) {
        var tests = new HashMap<String, Condition>();
        for (Category from : definitions) {
            var test = rule.conditions().get(from.id());
            if (test == null) continue;
            Category to = names.get(from.name());
            if (to == null) return null;
            if (test.op().needsValue()) {
                if (from.type() != to.type()) return null;
                if (from.type() == Type.ORDINAL && test.op() != Op.EQ &&
                        !from.levels().stream().map(Category.Level::label).toList()
                                .equals(to.levels().stream().map(Category.Level::label).toList())) return null;
                Integer first = translate(from, to, test.first()), last = translate(from, to, test.last());
                if (first == null || (test.last() != null && last == null)) return null;
                test = new Condition(test.op(), first, last);
            }
            tests.put(to.id(), test);
        }
        return tests.size() == rule.conditions().size() ? new Rule(rule.name(), tests) : null;
    }

    private static Row count(Source source, Options options) throws IOException {
        MarkerStore store = source.loader.load();
        var names = byName(store.categories());
        var ids = new HashMap<String, Category>();
        var individual = new LinkedHashMap<String, Integer>();
        var split = new HashSet<String>();
        for (Category c : store.categories()) {
            ids.put(c.id(), c);
            individual.put(c.name(), store.count(c.id()));
            if (c.type() != Type.PLAIN && options.splitNames.contains(c.name())) split.add(c.id());
        }
        var groups = new LinkedHashMap<Column, Integer>();
        var unavailable = new HashSet<String>();
        var rules = new ArrayList<Rule>();
        if (options.automatic) rules.add(null);
        for (var rule : options.rules) {
            Rule translated = local(rule, options.definitions, names);
            if (translated == null) unavailable.add(rule.name());
            else rules.add(translated);
        }
        for (Rule rule : rules) {
            for (Group group : Combinations.count(store, split, rule).groups()) {
                if (rule == null && group.parts().size() < 2) continue;
                var tags = new ArrayList<Tag>();
                for (Part part : group.parts()) {
                    Category c = ids.get(part.id());
                    Type type = options.splitNames.contains(c.name()) ? c.type() : null;
                    tags.add(part.value() == null ? new Tag(c.name(), type, null)
                            : new Tag(c.name(), c.type(), CategoryList.describe(c, part.value())));
                }
                tags.sort(Comparator.comparing(Tag::name));
                groups.put(new Column(rule == null ? null : rule.name(), tags), group.count());
            }
        }
        return new Row(source, store.size(), individual, groups, unavailable);
    }

    static String render(List<Source> sources, Options options) throws IOException {
        var rows = new ArrayList<Row>();
        var individual = new LinkedHashSet<String>();
        var columns = new LinkedHashSet<Column>();
        for (var source : sources) {
            Row row = count(source, options);
            rows.add(row);
            individual.addAll(row.individual.keySet());
            columns.addAll(row.groups.keySet());
        }
        var output = new StringBuilder();
        var headers = new LinkedHashSet<>(List.of("Image", "Total"));
        for (String name : individual) addHeader(headers, name);
        for (Column column : columns) addHeader(headers, column.header());
        line(output, headers);
        for (Row row : rows) {
            var names = byName(row.source.categories);
            var fields = new ArrayList<String>();
            fields.add(row.source.image);
            fields.add(Integer.toString(row.total));
            for (String name : individual) fields.add(Objects.toString(row.individual.get(name), ""));
            for (Column col : columns) {
                boolean missing = row.unavailable.contains(col.rule) || col.tags.stream().anyMatch(t -> !t.defined(names));
                fields.add(missing ? "" : row.groups.getOrDefault(col, 0).toString());
            }
            line(output, fields);
        }
        return output.toString();
    }

    private static void addHeader(Set<String> headers, String name) {
        String value = name;
        int i = 2;
        while (!headers.add(value)) value = name + " (" + i++ + ")";
    }

    private static void line(StringBuilder out, Collection<String> fields) {
        var join = new StringJoiner(",");
        for (String s : fields) {
            boolean quote = s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r");
            join.add(quote ? "\"" + s.replace("\"", "\"\"") + "\"" : s);
        }
        out.append(join).append("\r\n");
    }
}
