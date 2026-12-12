package cc3d.model;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static cc3d.model.Category.Type.*;
import static org.junit.jupiter.api.Assertions.*;

class MarkerStoreTest {
    private final MarkerStore store = new MarkerStore(100, 100, 10);
    private final Category tag = new Category("gfp", "GFP+", PLAIN, Color.GREEN);
    private final Category count = new Category("p", "Puncta", INTEGER, Color.YELLOW);
    private final Category intensity = new Category("i", "Intensity", ORDINAL, Color.RED, true,
            List.of(new Category.Level(2, "Low"), new Category.Level(7, "High")));

    private List<MarkerStore.Marker> near(int slice, int radius) {
        var result = new ArrayList<MarkerStore.Marker>();
        store.forEachNear(slice, radius, result::add);
        return result;
    }

    @Test
    void thickSlicesClipAtBothEndsAndMoveWithoutDuplicates() {
        var a = store.add(0, 0, 1);
        var b = store.add(99, 99, 3);
        assertEquals(List.of(a, b), near(1, 2));
        assertEquals(List.of(a), near(1, 1));
        store.move(a.id(), 42, 23, 10);
        assertEquals(42, a.x());
        assertEquals(23, a.y());
        assertEquals(List.of(a), near(10, 2));
        assertEquals(List.of(b), near(1, 2));
        assertEquals(List.of(b, a), near(1, Integer.MAX_VALUE));
        assertEquals(List.of(a, b), store.inCreationOrder());
    }

    @Test
    void zeroIsAssignedAndTagsAreIndependent() {
        store.addCategory(tag);
        store.addCategory(count);
        var a = store.add(1, 1, 1);
        var b = store.add(2, 2, 1);
        store.assign(a.id(), "gfp");
        store.assign(a.id(), "gfp");
        store.setValue(a.id(), "p", 7);
        store.setValue(a.id(), "p", 0);
        assertEquals(1, store.count("gfp"));
        assertEquals(1, store.count("p"));
        assertEquals(0, store.value(a.id(), "p").orElseThrow());
        assertEquals(List.of(a), store.matching("p", true));
        assertEquals(List.of(b), store.matching("p", false));
        store.clear(a.id(), "p");
        assertEquals(0, store.count("p"));
        assertTrue(store.value(a.id(), "p").isEmpty());
        assertTrue(store.assigned(a.id(), "gfp"));
    }

    @Test
    void deletedRowsKeepIdsAndAssignmentsButDoNotContributeToCounts() {
        store.addCategory(count);
        for (int i = 1; i <= 3; i++) store.add(i, i, i);
        var second = store.marker(2);
        store.setValue(2, "p", 5);
        store.remove(2);
        assertThrows(IllegalArgumentException.class, () -> store.remove(2));
        assertThrows(IllegalArgumentException.class, () -> store.marker(2));
        assertEquals(0, store.count("p"));
        assertEquals(2, store.size());
        assertTrue(near(2, 0).isEmpty());
        assertTrue(store.matching("p", true).isEmpty());
        assertEquals(List.of(1, 3), store.inCreationOrder().stream().map(MarkerStore.Marker::id).toList());
        assertEquals(4, store.add(4, 4, 4).id());
        store.restore(2);
        assertSame(second, store.inCreationOrder().get(1));
        assertEquals(5, store.value(2, "p").orElseThrow());
        assertEquals(1, store.count("p"));
        assertThrows(IllegalArgumentException.class, () -> store.restore(2));
    }

    @Test
    void definitionChangesPreserveStableLevelIdsAndImageIsolation() {
        store.add(0, 0, 1);
        store.addCategory(tag);
        store.addCategory(intensity);
        var other = new MarkerStore(100, 100, 10);
        store.categories().forEach(other::addCategory);
        store.setValue(1, "i", 7);
        store.moveCategory("i", 0);
        store.updateCategory(new Category("i", "Signal", ORDINAL, Color.BLUE, false,
                intensity.levels().reversed()));
        assertEquals("Signal", store.categories().getFirst().name());
        assertEquals(List.of(tag), store.visibleCategories());
        assertEquals(7, store.value(1, "i").orElseThrow());
        assertEquals(0, other.count("i"));
        assertEquals(List.of(tag, intensity), other.visibleCategories());
        store.removeCategory("i");
        assertEquals(1, store.size());
    }

    @Test
    void conversionsValidateBeforeReplacingTheOriginal() {
        store.addCategory(count);
        store.add(2, 2, 1);
        store.add(3, 3, 1);
        store.setValue(1, "p", 2);
        store.setValue(2, "p", 9);
        var target = new Category("p", "Rating", ORDINAL, Color.RED, true, intensity.levels());
        assertThrows(IllegalArgumentException.class, () -> store.convertCategory(target, n -> n));
        assertEquals(9, store.value(2, "p").orElseThrow());
        store.convertCategory(target, n -> n > 2 ? 7 : 2);
        assertEquals(7, store.value(2, "p").orElseThrow());
        assertEquals(2, store.count("p"));
    }

    @Test
    void invalidInputDoesNotMutateTheModel() {
        store.addCategory(tag);
        store.addCategory(intensity);
        store.add(1, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> store.add(100, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> store.move(1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> store.addCategory(tag));
        assertThrows(IllegalArgumentException.class, () -> store.setValue(1, "gfp", 1));
        assertThrows(IllegalArgumentException.class, () -> store.assign(1, "i"));
        assertThrows(IllegalArgumentException.class, () -> store.setValue(1, "i", 1));
        assertEquals(0, store.count("i"));
        assertEquals(List.of(store.marker(1)), near(1, 0));
    }

    @Test
    void cachedNavigationFollowsEditsAndStopsAtEnds() {
        store.addCategory(tag);
        store.add(1, 1, 1);
        store.add(2, 2, 1);
        assertTrue(store.adjacent(1, "gfp", true, true).isEmpty());
        store.assign(2, "gfp");
        assertEquals(2, store.adjacent(1, "gfp", true, true).orElseThrow());
        store.remove(2);
        assertTrue(store.matching("gfp", true).isEmpty());
        store.restore(2);
        assertEquals(1, store.matching("gfp", true).size());
        store.clear(2, "gfp");
        assertTrue(store.matching("gfp", true).isEmpty());
        assertEquals(1, store.adjacent(2, "gfp", false, false).orElseThrow());
        assertTrue(store.adjacent(1, "gfp", false, false).isEmpty());
        store.add(3, 3, 1);
        assertEquals(3, store.adjacent(2, "gfp", false, true).orElseThrow());
    }

    @Test
    void indexesMatchFullScanAfterMixedEdits() {
        var random = new Random(42);
        store.addCategory(count);
        int n = 3000;
        boolean[] deleted = new boolean[n];
        boolean[] assigned = new boolean[n];
        for (int i = 0; i < n; i++) store.add(5, 5, random.nextInt(1, 11));
        for (int step = 0; step < 10000; step++) {
            int i = random.nextInt(n);
            int id = i + 1;
            if (deleted[i]) {
                store.restore(id);
                deleted[i] = false;
            } else switch (random.nextInt(4)) {
                case 0 -> { store.remove(id); deleted[i] = true; }
                case 1 -> store.move(id, 1, 2, random.nextInt(1, 11));
                case 2 -> { store.setValue(id, "p", 0); assigned[i] = true; }
                case 3 -> { store.clear(id, "p"); assigned[i] = false; }
            }
        }
        var expected = new ArrayList<MarkerStore.Marker>();
        for (int i = 0; i < n; i++) if (!deleted[i] && assigned[i]) expected.add(store.marker(i + 1));
        assertEquals(expected, store.matching("p", true));
        assertEquals(expected.size(), store.count("p"));
        for (int z = 1; z <= 10; z++) {
            int center = z;
            var scan = store.inCreationOrder().stream().filter(m -> Math.abs(m.z() - center) <= 2).toList();
            var indexed = near(z, 2);
            assertEquals(scan.size(), indexed.size());
            assertEquals(new HashSet<>(scan), new HashSet<>(indexed));
        }
    }
}
