package cc3d;

import cc3d.model.Category;
import cc3d.model.Combinations.Settings;
import cc3d.model.MarkerStore;
import cc3d.model.MarkerStore.Marker;
import cc3d.render.MarkerLayer;
import ij.ImagePlus;
import ij.gui.Overlay;

import java.awt.Color;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One image's state. Accessed only on the event thread. */
final class Session {
    private static final String TITLE_PREFIX = "CC3D - ";
    final ImagePlus image;
    MarkerStore store;
    final MarkerLayer layer;
    final String title;
    private String titleBeforePrefix;
    final int[] dimensions;
    String category;
    int selected;
    boolean dirty;
    Path annotationPath;
    String filter;
    boolean assigned = true;
    Integer filterChoice;
    private final HashMap<String, Integer> choices = new HashMap<>();
    private Settings combinations = Settings.EMPTY;
    private long version;
    private record Change(Runnable undo, Runnable redo, boolean annotations) {}
    private final ArrayDeque<Change> undo = new ArrayDeque<>();
    private final ArrayDeque<Change> redo = new ArrayDeque<>();

    Session(ImagePlus image, List<Category> definitions) {
        this.image = image;
        title = image.getTitle();
        dimensions = image.getDimensions();
        store = new MarkerStore(dimensions[0], dimensions[1], dimensions[3]);
        definitions.forEach(store::addCategory);
        layer = MarkerLayer.attach(image, store);
        markImageTitle();
        activate(null);
    }

    Session(ImagePlus image, Session source) {
        this(image, source == null ? List.of() : source.store.categories());
        if (source != null) combinations = source.combinations;
    }

    Settings combinations() { return combinations; }
    long version() { return version; }

    void setCombinations(Settings settings) {
        if (settings.equals(combinations)) return;
        settings.validate(store.categories());
        var before = combinations;
        combinations = settings;
        version++;
        undo.push(new Change(() -> combinations = before, () -> combinations = settings, false));
        redo.clear();
    }

    void markImageTitle() {
        String name = image.getTitle();
        if (name.startsWith(TITLE_PREFIX)) return;
        titleBeforePrefix = name;
        image.setTitle(TITLE_PREFIX + name);
    }

    void restoreImageTitle() {
        if (titleBeforePrefix != null && image.getTitle().equals(TITLE_PREFIX + titleBeforePrefix)) {
            image.setTitle(titleBeforePrefix);
        }
    }

    // ImageJ may save the image during close. Keep the original overlay intact for cancellation.
    boolean closeImage(BooleanSupplier closeWindow) {
        Overlay original = image.getOverlay();
        boolean hidden = image.getHideOverlay();
        String displayedTitle = image.getTitle();
        boolean closed = false;
        try {
            restoreImageTitle();
            if (original != null) {
                Overlay user = original.create();
                for (var roi : original) if (roi != layer) user.add(roi);
                if (user.size() != original.size()) {
                    image.setOverlay(user.size() == 0 ? null : user);
                    image.setHideOverlay(hidden);
                }
            }
            closed = closeWindow.getAsBoolean();
            return closed;
        } finally {
            if (!closed) {
                image.setTitle(displayedTitle);
                image.setOverlay(original);
                image.setHideOverlay(hidden);
            }
        }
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

    private record CategoryState(String active, String filter, boolean assigned, Integer filterChoice,
                                 Map<String, Integer> choices, Settings combinations) {}

    private CategoryState categoryState() {
        return new CategoryState(category, filter, assigned, filterChoice, Map.copyOf(choices), combinations);
    }

    private void restoreCategories(Runnable restore, CategoryState state) {
        restore.run();
        category = state.active;
        filter = state.filter;
        assigned = state.assigned;
        filterChoice = state.filterChoice;
        choices.clear();
        choices.putAll(state.choices);
        combinations = state.combinations;
    }

    private void editCategories(Runnable operation, String preferred) {
        editCategories(operation, preferred, null, null);
    }

    private void editCategories(Runnable operation, String preferred, Integer choice, Settings settings) {
        var before = categoryState();
        var previous = List.copyOf(store.categories());
        var change = store.editCategories(operation);
        activate(preferred);
        for (var old : previous) {
            if (store.categories().stream().noneMatch(c -> c.id().equals(old.id()) && c.sameFormat(old))) {
                choices.remove(old.id());
                if (old.id().equals(filter)) filterChoice = null;
            }
        }
        if (filter != null && store.categories().stream().noneMatch(c -> c.id().equals(filter))) {
            filter = null;
            filterChoice = null;
            assigned = true;
        }
        if (choice != null) choose(choice);
        combinations = settings == null ? combinations.compatible(previous, store.categories()) : settings;
        var after = categoryState();
        record(() -> restoreCategories(change.undo(), before), () -> restoreCategories(change.redo(), after));
    }

    int assignmentsAtRisk(List<Category> incoming) {
        return store.categories().stream().filter(c -> incoming.stream().noneMatch(next ->
                next.id().equals(c.id()) && next.sameFormat(c))).mapToInt(c -> store.count(c.id())).sum();
    }

    void applyCategories(List<Category> incoming, boolean replace) {
        applyTemplate(incoming, replace, null);
    }

    void applyTemplate(List<Category> incoming, boolean replace, Settings settings) {
        applyCategories(incoming, replace, incoming.isEmpty() ? null : incoming.getFirst().id(), null, settings);
    }

    private void applyCategories(List<Category> incoming, boolean replace, String preferred, Integer choice,
                                 Settings settings) {
        var names = new HashSet<String>();
        if (!replace) store.categories().forEach(c -> names.add(c.name()));
        for (Category c : incoming) {
            if (!names.add(c.name())) throw new IllegalArgumentException("Duplicate category " + c.name());
        }
        if (settings != null) {
            var definitions = new java.util.ArrayList<Category>();
            if (!replace) definitions.addAll(store.categories());
            definitions.addAll(incoming);
            settings.validate(definitions);
        }
        if (replace ? store.categories().equals(incoming) : incoming.isEmpty()) {
            if (settings != null) setCombinations(settings);
            return;
        }
        editCategories(() -> {
            var retained = new HashSet<String>();
            if (replace) {
                for (var old : List.copyOf(store.categories())) {
                    if (incoming.stream().anyMatch(c -> c.id().equals(old.id()) && c.sameFormat(old))) {
                        retained.add(old.id());
                    } else store.removeCategory(old.id());
                }
            }
            int index = 0;
            for (Category c : incoming) {
                if (retained.contains(c.id())) store.updateCategory(c);
                else store.addCategory(c);
                if (replace) store.moveCategory(c.id(), index++);
            }
        }, preferred, choice, settings);
    }

    void replace(MarkerStore replacement, Path path) {
        version++;
        combinations = combinations.compatible(store.categories(), replacement.categories());
        store = replacement;
        layer.replaceStore(store);
        undo.clear();
        redo.clear();
        choices.clear();
        selected = 0;
        filter = null;
        filterChoice = null;
        assigned = true;
        category = null;
        activate(null);
        annotationPath = path;
        dirty = path == null;
    }

    // A complete import is staged separately, so the live overlay never sees a partial file.
    void install(LegacyImport.Result result, boolean categoriesOnly) {
        if (categoriesOnly) {
            applyCategories(result.store().categories(), false, result.active(), result.choice(), null);
            return;
        }
        replace(result.store(), null);
        category = result.active();
        if (result.choice() != null) choose(result.choice());
        dirty = true;
    }

    int choice() {
        Category c = active();
        Integer value = choices.get(category);
        return value != null && c.accepts(value) ? value : c.levels().getFirst().id();
    }

    void choose(int value) {
        Category c = active();
        if (c.type() != Category.Type.CATEGORICAL || !c.accepts(value)) {
            throw new IllegalArgumentException("Unknown category choice");
        }
        choices.put(category, value);
    }

    void addPlainCategory() {
        var names = new HashSet<String>();
        store.categories().forEach(c -> names.add(c.name()));
        int number = 1;
        while (names.contains("Category " + number)) number++;
        Color color = Color.getHSBColor((names.size() * .38f + .5f) % 1, .85f, 1f);
        var next = new Category(UUID.randomUUID().toString(), "Category " + number, Category.Type.PLAIN, color);
        editCategories(() -> store.addCategory(next), next.id());
    }

    void duplicateCategory(String name, boolean copyAssignments) {
        Category old = active();
        if (old == null) return;
        String id = UUID.randomUUID().toString();
        var copy = new Category(id, name.strip(), old.type(), old.color(), old.visible(), old.levels(), old.gradient());
        if (store.categories().stream().anyMatch(c -> c.name().equals(copy.name()))) {
            throw new IllegalArgumentException("That category name is already in use.");
        }
        editCategories(() -> {
            store.addCategory(copy);
            store.moveCategory(id, store.categories().indexOf(old) + 1);
            if (copyAssignments) {
                for (Marker m : store.matching(old.id(), true)) write(m.id(), copy, assignment(m.id(), old));
            }
        }, id);
    }

    void deleteCategory() {
        String id = category;
        if (id != null) editCategories(() -> store.removeCategory(id), null);
    }

    void moveCategory(int to) {
        if (store.categories().indexOf(active()) != to) {
            editCategories(() -> store.moveCategory(category, to), category);
        }
    }

    void updateCategory(Category next) { updateCategory(next, null); }

    void updateCategory(Category next, Map<Integer, Integer> mapping) {
        Category old = store.categories().stream().filter(c -> c.id().equals(next.id())).findFirst().orElseThrow();
        if (old.equals(next)) return;
        if (store.categories().stream().anyMatch(c -> c != old && c.name().equals(next.name()))) {
            throw new IllegalArgumentException("That category name is already in use.");
        }
        if (next.sameFormat(old)) {
            editCategories(() -> store.updateCategory(next), category);
            return;
        }
        if (mapping == null && store.count(old.id()) != 0) {
            throw new IllegalStateException("Review the existing assignments before changing the format.");
        }
        editCategories(() -> store.convertLiveCategory(next, value -> {
            Integer replacement = mapping == null ? null : mapping.get(value);
            if (replacement == null) throw new IllegalArgumentException("Missing mapping for " + value);
            return replacement;
        }), category);
    }

    boolean hasActiveAssignment() {
        return selected != 0 && category != null && store.assigned(selected, category);
    }

    boolean matches(int marker) {
        if (filter == null) return true;
        if (filterChoice == null) return store.assigned(marker, filter) == assigned;
        return store.value(marker, filter).orElse(0) == filterChoice;
    }

    List<Marker> matches() {
        if (filter == null) return store.inCreationOrder();
        if (filterChoice == null) return store.matching(filter, assigned);
        return store.matching(filter, true).stream()
                .filter(m -> store.value(m.id(), filter).orElseThrow() == filterChoice).toList();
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
        version++;
        undo.push(new Change(reverse, repeat, true));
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
        version++;
        if (change.annotations) dirty = true;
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
