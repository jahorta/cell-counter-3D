package cc3d.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

/**
 * Single-owner annotation store for one image. X/Y are zero-based pixels and
 * Z is the one-based logical ImageJ slice. All writes go through this store.
 */
public final class MarkerStore {
    public static final class Marker {
        private final int id;
        private int x, y, z;

        private Marker(int id, int x, int y, int z) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int id() { return id; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
    }

    private static final class Column {
        Category definition;
        final BitSet assigned = new BitSet();
        int[] values;
        int count;

        Column(Category definition) {
            this.definition = definition;
            if (definition.type() != Category.Type.PLAIN) values = new int[0];
        }

        void setAssigned(int row, boolean present) {
            if (assigned.get(row) == present) return;
            assigned.set(row, present);
            count += present ? 1 : -1;
        }

        void setValue(int row, int value) {
            if (!definition.accepts(value)) throw new IllegalArgumentException("Invalid category value");
            if (row >= values.length) {
                values = Arrays.copyOf(values, Math.max(row + 1, 16 + values.length * 2));
            }
            values[row] = value;
            setAssigned(row, true);
        }
    }

    private final int width, height, depth;
    private final List<Marker> markers = new ArrayList<>();
    private final BitSet live = new BitSet();
    // Saved files can describe very deep stacks. Allocate only occupied planes.
    private final TreeMap<Integer, List<Marker>> slices = new TreeMap<>();
    private final Map<String, Column> columns = new HashMap<>();
    private final List<Category> order = new ArrayList<>();
    private List<Category> visible = List.of();
    private int size;
    private Column filtered;
    private boolean requireAssigned;
    private Integer requiredChoice;
    private final BitSet matches = new BitSet();

    private void refreshMatch(int row) {
        if (filtered != null) {
            matches.set(row, live.get(row) && filtered.assigned.get(row) == requireAssigned
                    && (requiredChoice == null || filtered.values[row] == requiredChoice));
        }
    }

    public MarkerStore(int width, int height, int depth) {
        if (width <= 0 || height <= 0 || depth <= 0) throw new IllegalArgumentException("Invalid dimensions");
        this.width = width;
        this.height = height;
        this.depth = depth;
    }

    public int size() { return size; }

    private void checkPosition(int x, int y, int z) {
        if (x < 0 || x >= width || y < 0 || y >= height || z < 1 || z > depth) {
            throw new IllegalArgumentException("Position outside image");
        }
    }

    public Marker add(int x, int y, int z) {
        checkPosition(x, y, z);
        Marker marker = new Marker(markers.size() + 1, x, y, z);
        markers.add(marker);
        slices.computeIfAbsent(z, ignored -> new ArrayList<>()).add(marker);
        live.set(marker.id - 1);
        size++;
        refreshMatch(marker.id - 1);
        return marker;
    }

    private int row(int id) {
        if (id < 1 || !live.get(id - 1)) throw new IllegalArgumentException("No live marker " + id);
        return id - 1;
    }

    public Marker marker(int id) { return markers.get(row(id)); }

    public void move(int id, int x, int y, int z) {
        checkPosition(x, y, z);
        Marker marker = marker(id);
        if (marker.z != z) {
            unindex(marker);
            slices.computeIfAbsent(z, ignored -> new ArrayList<>()).add(marker);
            marker.z = z;
        }
        marker.x = x;
        marker.y = y;
    }

    private void unindex(Marker marker) {
        var plane = slices.get(marker.z);
        plane.remove(marker);
        if (plane.isEmpty()) slices.remove(marker.z);
    }

    // Retain the row and its values so undo can restore the original object.
    public void remove(int id) {
        Marker marker = marker(id);
        unindex(marker);
        live.clear(id - 1);
        size--;
        refreshMatch(id - 1);
        for (Column c : columns.values()) if (c.assigned.get(id - 1)) c.count--;
    }

    public void restore(int id) {
        if (id < 1 || id > markers.size() || live.get(id - 1)) {
            throw new IllegalArgumentException("No deleted marker " + id);
        }
        Marker marker = markers.get(id - 1);
        slices.computeIfAbsent(marker.z, ignored -> new ArrayList<>()).add(marker);
        live.set(id - 1);
        size++;
        refreshMatch(id - 1);
        for (Column c : columns.values()) if (c.assigned.get(id - 1)) c.count++;
    }

    /** Visits only indexed slices. Callbacks must not modify the store. */
    public void forEachNear(int z, int radius, Consumer<Marker> draw) {
        if (z < 1 || z > depth || radius < 0) throw new IllegalArgumentException("Invalid slice range");
        int last = z + Math.min(depth - z, radius);
        for (var plane : slices.subMap(Math.max(1, z - radius), true, last, true).values()) plane.forEach(draw);
    }

    /** Live markers in creation order. Position + 1 gives the contiguous file key. */
    public List<Marker> inCreationOrder() {
        return live.stream().mapToObj(markers::get).toList();
    }

    public List<Category> categories() { return Collections.unmodifiableList(order); }
    public List<Category> visibleCategories() { return visible; }

    private void refreshVisibility() {
        visible = order.stream().filter(Category::visible).toList();
    }

    private Column column(String key) {
        Column c = columns.get(key);
        if (c == null) throw new IllegalArgumentException("Unknown category " + key);
        return c;
    }

    public void addCategory(Category category) {
        if (columns.putIfAbsent(category.id(), new Column(category)) != null) {
            throw new IllegalArgumentException("Duplicate category ID");
        }
        order.add(category);
        refreshVisibility();
    }

    public void removeCategory(String key) {
        order.remove(column(key).definition);
        Column removed = columns.remove(key);
        if (filtered == removed) filtered = null;
        refreshVisibility();
    }

    public void moveCategory(String key, int index) {
        if (index < 0 || index >= order.size()) throw new IndexOutOfBoundsException(index);
        Category category = column(key).definition;
        order.remove(category);
        order.add(index, category);
        refreshVisibility();
    }

    /** Retain both columns so undoing a format change also restores values on deleted rows. */
    public record FormatChange(Runnable undo, Runnable redo) {}

    // Marker edits and configuration changes share the same undo stack. Retain column
    // objects (including deleted rows), without copying every marker for a rename.
    private Runnable configuration() {
        var definitions = List.copyOf(order);
        var saved = Map.copyOf(columns);
        return () -> {
            columns.clear();
            columns.putAll(saved);
            order.clear();
            order.addAll(definitions);
            for (Category c : order) column(c.id()).definition = c;
            filtered = null;
            refreshVisibility();
        };
    }

    public FormatChange editCategories(Runnable change) {
        Runnable before = configuration();
        try {
            change.run();
            return new FormatChange(before, configuration());
        } catch (RuntimeException ex) {
            before.run();
            throw ex;
        }
    }

    public FormatChange changeEmptyFormat(String key, Category.Type type, List<Category.Level> levels) {
        Column before = column(key);
        if (before.count != 0) throw new IllegalStateException("Category still has assignments");
        Category c = before.definition;
        Column after = new Column(new Category(key, c.name(), type, c.color(), c.visible(), levels));
        FormatChange change = new FormatChange(() -> restoreFormat(before), () -> restoreFormat(after));
        change.redo().run();
        return change;
    }

    private void restoreFormat(Column next) {
        Category format = next.definition;
        Column previous = column(format.id());
        Category c = previous.definition;
        // Name, color, visibility and order can change independently of the recorded format.
        next.definition = new Category(c.id(), c.name(), format.type(), c.color(), c.visible(), format.levels(),
                format.gradient());
        order.set(order.indexOf(c), next.definition);
        columns.put(c.id(), next);
        if (filtered == previous) filtered = null;
        refreshVisibility();
    }

    /** Change display metadata or reorder levels without silently converting data. */
    public void updateCategory(Category category) {
        Column c = column(category.id());
        if (category.type() != c.definition.type()) {
            throw new IllegalArgumentException("Type changes require explicit value conversion");
        }
        if (!category.levels().isEmpty() &&
                c.assigned.stream().anyMatch(i -> !category.accepts(c.values[i]))) {
            throw new IllegalArgumentException("A removed level is still assigned");
        }
        order.set(order.indexOf(c.definition), category);
        c.definition = category;
        refreshVisibility();
    }

    /**
     * Reclassify assigned rows atomically, including rows retained for undo.
     * Plain source tags supply 1. Plain destinations preserve membership only.
     */
    public void convertCategory(Category target, IntUnaryOperator convert) {
        convertCategory(target, convert, false);
    }

    /** For a reversible edit, the previous column retains deleted rows for undo. */
    public void convertLiveCategory(Category target, IntUnaryOperator convert) {
        convertCategory(target, convert, true);
    }

    private void convertCategory(Category target, IntUnaryOperator convert, boolean liveOnly) {
        Column source = column(target.id());
        Column replacement = new Column(target);
        source.assigned.stream().filter(i -> !liveOnly || live.get(i)).forEach(i -> {
            if (target.type() == Category.Type.PLAIN) {
                replacement.setAssigned(i, true);
            } else {
                int oldValue = source.values == null ? 1 : source.values[i];
                replacement.setValue(i, convert.applyAsInt(oldValue));
            }
        });
        replacement.count = source.count;
        order.set(order.indexOf(source.definition), target);
        columns.put(target.id(), replacement);
        if (filtered == source) filtered = null;
        refreshVisibility();
    }

    public int count(String key) { return column(key).count; }

    public boolean assigned(int id, String key) {
        return column(key).assigned.get(row(id));
    }

    public OptionalInt value(int id, String key) {
        Column c = column(key);
        int i = row(id);
        return c.values != null && c.assigned.get(i) ? OptionalInt.of(c.values[i]) : OptionalInt.empty();
    }

    public void assign(int id, String key) {
        Column c = column(key);
        if (c.values != null) throw new IllegalArgumentException("Value required");
        c.setAssigned(row(id), true);
        refreshMatch(id - 1);
    }

    public void setValue(int id, String key, int value) {
        column(key).setValue(row(id), value);
        refreshMatch(id - 1);
    }

    public void clear(int id, String key) {
        column(key).setAssigned(row(id), false);
        refreshMatch(id - 1);
    }

    // Cache only the most recent filter. Never expose the mutable membership bits.
    private BitSet filter(String key, boolean assigned, Integer choice) {
        if (key == null) return live;
        Column c = column(key);
        if (filtered != c || requireAssigned != assigned || !java.util.Objects.equals(requiredChoice, choice)) {
            if (choice != null && (!assigned || !c.definition.accepts(choice))) {
                throw new IllegalArgumentException("Invalid filter choice");
            }
            filtered = c;
            requireAssigned = assigned;
            requiredChoice = choice;
            matches.clear();
            matches.or(live);
            if (assigned) matches.and(c.assigned);
            else matches.andNot(c.assigned);
            if (choice != null) {
                for (int i = matches.nextSetBit(0); i >= 0; i = matches.nextSetBit(i + 1)) {
                    if (c.values[i] != choice) matches.clear(i);
                }
            }
        }
        return matches;
    }

    public List<Marker> matching(String key, boolean assigned) {
        return filter(key, assigned, null).stream().mapToObj(markers::get).toList();
    }

    public void forEachValue(String key, java.util.function.IntConsumer visit) {
        Column c = column(key);
        if (c.values == null) throw new IllegalArgumentException("Expected a value category");
        for (int i = c.assigned.nextSetBit(0); i >= 0; i = c.assigned.nextSetBit(i + 1)) {
            if (live.get(i)) visit.accept(c.values[i]);
        }
    }

    public record Position(int index, int total) {}

    public Position position(int id, String key, boolean assigned, Integer choice) {
        BitSet rows = filter(key, assigned, choice);
        int index = id > 0 && rows.get(id - 1) ? rows.get(0, id).cardinality() : 0;
        return new Position(index, rows.cardinality());
    }

    /** Return the adjacent match in creation order, without wrapping. */
    public OptionalInt adjacent(int id, String key, boolean assigned, boolean forward) {
        return adjacent(id, key, assigned, null, forward);
    }

    public OptionalInt adjacent(int id, String key, boolean assigned, Integer choice, boolean forward) {
        BitSet rows = filter(key, assigned, choice);
        int current = id == 0 ? (forward ? -1 : markers.size()) : row(id);
        int next = forward ? rows.nextSetBit(current + 1) : rows.previousSetBit(current - 1);
        return next < 0 ? OptionalInt.empty() : OptionalInt.of(next + 1);
    }
}
