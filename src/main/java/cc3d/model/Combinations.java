package cc3d.model;

import cc3d.model.Category.Type;

import java.util.*;

/** Exclusive groups of live markers, independent of display and review state. */
public final class Combinations {
    private Combinations() {}

    public enum Op {
        ASSIGNED("Assigned"), UNASSIGNED("Unassigned"), EQ("="), LT("<"), LE("<="),
        GT(">"), GE(">="), RANGE("Between (inclusive)");

        private final String label;
        Op(String label) { this.label = label; }
        @Override public String toString() { return label; }

        public boolean needsValue() { return this != ASSIGNED && this != UNASSIGNED; }

        public boolean supports(Type type) {
            return !needsValue() || type == Type.INTEGER || type == Type.ORDINAL
                    || (type == Type.CATEGORICAL && this == EQ);
        }
    }

    public record Condition(Op op, Integer first, Integer last) {
        public Condition {
            if (op.needsValue() != (first != null) || (op == Op.RANGE) != (last != null)) {
                throw new IllegalArgumentException("Wrong number of values for " + op);
            }
        }

        private void validate(Category category) {
            if (!op.supports(category.type()) || (first != null && !category.accepts(first))
                    || (last != null && !category.accepts(last))) {
                throw new IllegalArgumentException("Invalid condition on " + category.name());
            }
            if (last != null && rank(category, first) > rank(category, last)) {
                throw new IllegalArgumentException("Reversed range for " + category.name());
            }
        }

        private static int rank(Category category, int value) {
            if (category.type() != Type.ORDINAL) return value;
            var levels = category.levels();
            for (int i = 0; i < levels.size(); i++) if (levels.get(i).id() == value) return i;
            throw new IllegalArgumentException("Unknown level in " + category.name());
        }

        private boolean matches(MarkerStore store, int marker, Category category) {
            if (!store.assigned(marker, category.id())) return op == Op.UNASSIGNED;
            if (op == Op.ASSIGNED) return true;
            if (op == Op.UNASSIGNED) return false;
            int value = rank(category, store.value(marker, category.id()).orElseThrow());
            int limit = rank(category, first);
            return switch (op) {
                case EQ -> value == limit;
                case LT -> value < limit;
                case LE -> value <= limit;
                case GT -> value > limit;
                case GE -> value >= limit;
                case RANGE -> value >= limit && value <= rank(category, last);
                default -> throw new AssertionError(op);
            };
        }
    }

    /** Omit ignored categories from the predicates. They still participate in the exact group. */
    public record Rule(String name, Map<String, Condition> conditions) {
        public Rule {
            name = name.strip();
            if (name.isEmpty() || name.contains("\n") || name.contains("\r")) {
                throw new IllegalArgumentException("Enter a single-line rule name.");
            }
            conditions = Map.copyOf(conditions);
            if (conditions.isEmpty()) throw new IllegalArgumentException("Choose at least one condition.");
        }

        private boolean matches(MarkerStore store, int id, Map<String, Category> definitions) {
            for (var entry : conditions.entrySet()) {
                Category c = definitions.get(entry.getKey());
                if (c == null || !entry.getValue().matches(store, id, c)) return false;
            }
            return true;
        }
    }

    public record Settings(Set<String> split, List<Rule> rules) {
        public static final Settings EMPTY = new Settings(Set.of(), List.of());

        public Settings {
            split = Set.copyOf(split);
            rules = List.copyOf(rules);
            if (rules.stream().map(Rule::name).distinct().count() != rules.size()) {
                throw new IllegalArgumentException("Rule names must be unique.");
            }
        }

        public void validate(List<Category> categories) {
            var definitions = index(categories);
            for (String id : split) {
                if (!definitions.containsKey(id) || definitions.get(id).type() == Type.PLAIN) {
                    throw new IllegalArgumentException("Cannot separate values for " + id);
                }
            }
            for (Rule rule : rules) {
                rule.conditions.forEach((id, condition) -> {
                    if (!definitions.containsKey(id)) throw new IllegalArgumentException("Unknown category " + id);
                    condition.validate(definitions.get(id));
                });
            }
        }

        /** A missing predicate must never turn a rule into a less restrictive one. */
        public Settings compatible(List<Category> previous, List<Category> current) {
            var before = index(previous);
            var after = index(current);
            var keep = new HashSet<>(split);
            keep.removeIf(id -> !after.containsKey(id) || after.get(id).type() == Type.PLAIN);
            var valid = rules.stream().filter(rule -> rule.conditions.entrySet().stream().allMatch(entry -> {
                String id = entry.getKey();
                return after.containsKey(id) && (!entry.getValue().op.needsValue()
                        || after.get(id).sameFormat(before.get(id)));
            })).toList();
            return new Settings(keep, valid);
        }
    }

    private static Map<String, Category> index(List<Category> categories) {
        var byId = new HashMap<String, Category>();
        for (Category c : categories) byId.put(c.id(), c);
        return byId;
    }

    /** The key contains assigned IDs only. Null means grouped by assignment, zero is a recorded value. */
    public record Part(String id, Integer value) {}
    public record Group(List<Part> parts, int count) {}
    public record Result(int total, int matched, List<Group> groups) {}

    public static Result count(MarkerStore store, Set<String> split, Rule rule) {
        var categories = store.categories();
        var definitions = index(categories);
        var counts = new LinkedHashMap<List<Part>, Integer>();
        int matched = 0;
        for (var marker : store.inCreationOrder()) {
            int id = marker.id();
            if (rule != null && !rule.matches(store, id, definitions)) continue;
            matched++;
            var parts = new ArrayList<Part>();
            for (Category c : categories) {
                if (!store.assigned(id, c.id())) continue;
                Integer value = split.contains(c.id()) ? store.value(id, c.id()).orElseThrow() : null;
                parts.add(new Part(c.id(), value));
            }
            counts.merge(List.copyOf(parts), 1, Integer::sum);
        }
        var groups = counts.entrySet().stream().map(e -> new Group(e.getKey(), e.getValue())).toList();
        return new Result(store.size(), matched, groups);
    }
}
