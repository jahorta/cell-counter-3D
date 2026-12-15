package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.MarkerStore;

import java.util.*;
import java.util.regex.Pattern;

/** A temporary mapping from XML rows to new definitions. Never groups existing session categories. */
final class LegacyImport {
    record Mapping(Category target, Integer value) {
        String description() {
            return value == null ? "" : target.type() == Type.INTEGER ? value.toString()
                    : value + "  " + target.levels().get(value - 1).label();
        }
    }

    record Result(MarkerStore store, String active, Integer choice) {}

    final LegacyXml xml;
    private final Mapping[] rows;

    LegacyImport(LegacyXml xml) {
        this.xml = xml;
        rows = new Mapping[xml.sources().size()];
        for (int i = 0; i < rows.length; i++) reset(i);
    }

    Mapping row(int index) { return rows[index]; }

    private void reset(int index) {
        var source = xml.sources().get(index);
        rows[index] = new Mapping(new Category(UUID.randomUUID().toString(), source.name(),
                Type.PLAIN, source.color(), source.visible(), List.of()), null);
    }

    void resetGroups(int[] selection) {
        Set<Category> targets = new HashSet<>();
        for (int i : selection) targets.add(rows[i].target);
        for (int i = 0; i < rows.length; i++) if (targets.contains(rows[i].target)) reset(i);
    }

    // Source index stays fixed even when the user changes the order of levels.
    record Entry(int index, String label, String number) {}

    void map(String name, Type type, List<Entry> entries) {
        if (name.isBlank()) throw new IllegalArgumentException("Enter a category name.");
        if (entries.isEmpty() || (type == Type.PLAIN && entries.size() != 1)) {
            throw new IllegalArgumentException("Each plain category must have its own source.");
        }
        var indices = new HashSet<Integer>();
        var targets = new HashSet<Category>();
        var levels = new ArrayList<Category.Level>();
        var values = new ArrayList<Integer>();
        boolean visible = false;
        for (Entry entry : entries) {
            if (!indices.add(entry.index)) throw new IllegalArgumentException("Duplicate source type.");
            targets.add(rows[entry.index].target);
            var source = xml.sources().get(entry.index);
            visible |= source.visible();
            switch (type) {
                case PLAIN -> values.add(null);
                case INTEGER -> {
                    try {
                        values.add(Integer.valueOf(entry.number.strip()));
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Enter a whole number for " + source.name() + ".");
                    }
                }
                case ORDINAL, CATEGORICAL -> {
                    int id = levels.size() + 1;
                    levels.add(new Category.Level(id, entry.label.strip(), type == Type.CATEGORICAL ? source.color() : null));
                    values.add(id);
                }
            }
        }
        for (int i = 0; i < rows.length; i++) {
            if (targets.contains(rows[i].target) && !indices.contains(i)) {
                throw new IllegalArgumentException("Select the entire group or reset its mapping first.");
            }
        }
        var first = xml.sources().get(entries.getFirst().index);
        var target = new Category(UUID.randomUUID().toString(), name.strip(), type, first.color(), visible, levels);
        for (int i = 0; i < entries.size(); i++) {
            rows[entries.get(i).index] = new Mapping(target, values.get(i));
        }
    }

    List<Category> definitions() {
        return Arrays.stream(rows).map(Mapping::target).distinct().toList();
    }

    Result prepare(int width, int height, int depth, boolean categoriesOnly) {
        if (!categoriesOnly) xml.validateTarget(width, height, depth);
        MarkerStore store = new MarkerStore(width, height, depth);
        var names = new HashSet<String>();
        for (Category c : definitions()) {
            if (!names.add(c.name())) throw new IllegalArgumentException("Duplicate destination name: " + c.name());
            store.addCategory(c);
        }
        if (!categoriesOnly) {
            for (int i = 0; i < rows.length; i++) {
                var mapping = rows[i];
                for (var p : xml.sources().get(i).points()) {
                    int id = store.add(p.x(), p.y(), p.z()).id();
                    if (mapping.value == null) store.assign(id, mapping.target.id());
                    else store.setValue(id, mapping.target.id(), mapping.value);
                }
            }
        }
        int index = xml.currentIndex();
        var active = rows[index >= 0 && index < rows.length ? index : 0];
        return new Result(store, active.target.id(), active.target.type() == Type.CATEGORICAL ? active.value : null);
    }

    private static final Pattern NUMBER = Pattern.compile("[0-9]+");
    private static final List<String> NUMBER_NAMES = List.of("zero", "one", "two", "three", "four", "five",
            "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen",
            "sixteen", "seventeen", "eighteen", "nineteen", "twenty");
    private static final Pattern AMBIGUOUS = Pattern.compile(
            "(?i)^type\\s+\\d+$|[<>+~\\u2264\\u2265]|\\b(less|more|over|under|above|below|least|most|than|plus|to|or|approx)\\b"
                    + "|\\d\\s*[-/.,\\u2013\\u2014]\\s*\\d|(?:^|[^a-z0-9])-\\s*\\d");

    /** Suggest a single isolated number, or one varying number in an otherwise identical pattern. */
    static List<String> inferNumbers(List<String> names) {
        var tokens = new ArrayList<List<String>>();
        var patterns = new HashSet<List<String>>();
        for (String name : names) {
            tokens.add(NUMBER.matcher(name).results().map(m -> m.group()).toList());
            patterns.add(Arrays.asList(NUMBER.split(name, -1)));
        }
        int varying = -1;
        if (patterns.size() == 1) {
            for (int i = 0; i < tokens.getFirst().size(); i++) {
                int column = i;
                if (tokens.stream().map(row -> row.get(column)).distinct().count() > 1) {
                    if (varying >= 0) return Collections.nCopies(names.size(), "");
                    varying = i;
                }
            }
        }
        var result = new ArrayList<String>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i).strip();
            var numbers = tokens.get(i);
            int spelled = NUMBER_NAMES.indexOf(name.toLowerCase(Locale.ROOT));
            String suggestion = "";
            if (spelled >= 0) suggestion = Integer.toString(spelled);
            else if (name.matches("-?[0-9]+")) suggestion = name;
            else if (!AMBIGUOUS.matcher(name).find()) {
                if (varying >= 0) suggestion = numbers.get(varying);
                else if (numbers.size() == 1 && !name.matches(".*[A-Za-z]-\\d+.*")) suggestion = numbers.getFirst();
            }
            result.add(suggestion);
        }
        return result;
    }
}
