package cc3d;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import cc3d.model.MarkerStore.Marker;
import cc3d.render.MarkerLayer;
import ij.ImagePlus;

import java.util.ArrayDeque;
import java.util.List;

/** One image's state. Accessed only on the event thread. */
final class Session {
    final ImagePlus image;
    final MarkerStore store;
    final MarkerLayer layer;
    final String title;
    final int[] dimensions;
    String category;
    int selected;
    boolean dirty;
    String filter;
    boolean assigned = true;
    private record Change(Runnable undo, Runnable redo) {}
    private final ArrayDeque<Change> undo = new ArrayDeque<>();
    private final ArrayDeque<Change> redo = new ArrayDeque<>();

    Session(ImagePlus image, List<Category> definitions) {
        this.image = image;
        title = image.getTitle();
        dimensions = image.getDimensions();
        store = new MarkerStore(dimensions[0], dimensions[1], dimensions[3]);
        definitions.forEach(store::addCategory);
        layer = MarkerLayer.attach(image, store);
        activate(null);
    }

    @Override public String toString() {
        return title + " [" + image.getID() + "]" + (dirty ? " *" : "");
    }

    void activate(String preferred) {
        var categories = store.categories();
        if (categories.stream().anyMatch(c -> c.id().equals(preferred))) category = preferred;
        if (categories.stream().noneMatch(c -> c.id().equals(category))) {
            category = categories.isEmpty() ? null : categories.getFirst().id();
        }
    }

    Category active() {
        return store.categories().stream().filter(c -> c.id().equals(category)).findFirst().orElse(null);
    }

    List<Marker> matches() {
        return filter == null ? store.inCreationOrder() : store.matching(filter, assigned);
    }

    boolean step(boolean forward) {
        var list = matches();
        for (var marker : forward ? list : list.reversed()) {
            if (selected == 0 || (forward ? marker.id() > selected : marker.id() < selected)) {
                selected = marker.id();
                return true;
            }
        }
        return false;
    }

    private void record(Runnable reverse, Runnable repeat) {
        undo.push(new Change(reverse, repeat));
        redo.clear();
        dirty = true;
    }

    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }

    void history(boolean backwards) {
        var from = backwards ? undo : redo;
        if (from.isEmpty()) return;
        Change change = from.pop();
        if (backwards) change.undo.run();
        else change.redo.run();
        (backwards ? redo : undo).push(change);
        dirty = true;
    }

    // Null clears an assignment. Plain membership uses 1 internally.
    Integer assignment(int id, Category c) {
        if (!store.assigned(id, c.id())) return null;
        return store.value(id, c.id()).orElse(1);
    }

    private void write(int id, Category c, Integer value) {
        if (value == null) store.clear(id, c.id());
        else if (c.type() == Category.Type.PLAIN) store.assign(id, c.id());
        else store.setValue(id, c.id(), value);
    }

    void apply(Integer value) {
        Category c = active();
        int id = selected;
        if (id == 0 || c == null) return;
        Integer previous = assignment(id, c);
        if (java.util.Objects.equals(previous, value)) return;
        write(id, c, value);
        record(() -> write(id, c, previous), () -> write(id, c, value));
    }

    void place(int x, int y, int z, int value) {
        Category c = active();
        if (c == null || (c.type() != Category.Type.PLAIN && !c.accepts(value))) {
            throw new IllegalArgumentException("Select a valid category value");
        }
        int id = store.add(x, y, z).id();
        write(id, c, value);
        selected = id;
        record(() -> remove(id), () -> restore(id));
    }

    void delete(int id) {
        remove(id);
        record(() -> restore(id), () -> remove(id));
    }

    private void remove(int id) {
        store.remove(id);
        if (selected == id) selected = 0;
    }

    private void restore(int id) {
        store.restore(id);
        selected = id;
    }

    void move(int id, int x, int y) {
        Marker m = store.marker(id);
        int ox = m.x(), oy = m.y(), z = m.z();
        if (ox == x && oy == y) return;
        store.move(id, x, y, z);
        record(() -> store.move(id, ox, oy, z), () -> store.move(id, x, y, z));
    }
}
