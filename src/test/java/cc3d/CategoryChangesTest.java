package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Level;
import cc3d.model.Category.Type;
import ij.IJ;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CategoryChangesTest {
    private final Category n = new Category("n", "Count", Type.INTEGER, Color.BLUE);
    private final Category p = new Category("p", "Plain", Type.PLAIN, Color.RED);
    private final Category stage = new Category("n", "Stage", Type.CATEGORICAL, Color.GREEN, true,
            List.of(new Level(3, "Early", Color.BLUE), new Level(5, "Late", Color.GREEN)));
    private final Session s = new Session(IJ.createImage("Image", "8-bit black", 20, 20, 3), List.of(n, p));

    @Test void duplicationCopiesOnlyRequestedAssignmentsAndDeletionIsReversible() {
        s.place(4, 3, 2, 0);
        s.place(4, 4, 2, 7);
        s.duplicateCategory("Empty", false);
        assertEquals(0, s.store.count(s.category));
        s.history(true);
        assertEquals(n, s.active());
        s.duplicateCategory("Independent", true);
        Category copy = s.active();
        assertNotEquals(n.id(), copy.id());
        assertEquals(2, s.store.count(copy.id()));
        assertEquals(0, s.assignment(1, copy));
        s.apply(12);
        assertEquals(7, s.assignment(2, n));
        s.filter = copy.id();
        s.deleteCategory();
        assertNull(s.filter);
        assertEquals(2, s.store.size());
        s.history(true);
        assertEquals(copy.id(), s.filter);
        assertEquals(12, s.assignment(2, copy));
        s.history(true);
        assertEquals(7, s.assignment(2, copy));
        s.history(true);
        assertEquals(List.of(n, p), s.store.categories());
        s.history(false);
        assertEquals(7, s.assignment(2, copy));
    }

    @Test void explicitConversionIsAtomicAndKeepsDeletedValuesForUndo() {
        s.place(1, 1, 1, -1);
        s.delete(1);
        s.place(2, 2, 2, 0);
        s.place(3, 3, 3, 7);
        s.activate("p");
        s.apply(1);
        s.place(4, 4, 1, 1);
        s.activate("n");
        String previous = AnnotationText.snapshot(s);
        assertThrows(IllegalArgumentException.class, () -> s.updateCategory(stage, Map.of(0, 3)));
        assertThrows(IllegalArgumentException.class, () -> s.updateCategory(stage, Map.of(0, 3, 7, 9)));
        assertEquals(previous, AnnotationText.snapshot(s));
        s.updateCategory(stage, Map.of(0, 3, 7, 5));
        assertEquals(3, s.assignment(2, stage));
        assertEquals(5, s.assignment(3, stage));
        assertNull(s.assignment(4, stage));
        assertEquals(1, s.assignment(3, p));
        assertEquals(2, s.store.count("n"));
        s.history(true);
        assertEquals(previous, AnnotationText.snapshot(s));
        s.history(false);
        assertEquals(5, s.assignment(3, stage));
        for (int i = 0; i < 6; i++) s.history(true);
        assertEquals(-1, s.assignment(1, n));
    }

    @Test void metadataAndOrderUndoTogetherWithAssignments() {
        s.place(1, 2, 3, 7);
        var renamed = new Category("n", "New name", Type.INTEGER, Color.GREEN, false, List.of());
        s.updateCategory(renamed);
        s.moveCategory(1);
        s.addPlainCategory();
        s.history(true);
        assertEquals(List.of(p, renamed), s.store.categories());
        s.history(true);
        s.history(true);
        assertEquals(List.of(n, p), s.store.categories());
        assertEquals(7, s.assignment(1, n));
        s.history(false);
        s.history(false);
        assertEquals(List.of(p, renamed), s.store.categories());
        assertEquals(List.of(p), s.store.visibleCategories());
    }

    @Test void conversionToPlainPreservesMembershipIncludingZero() {
        s.place(1, 1, 1, 0);
        var plain = new Category("n", "Tagged", Type.PLAIN, Color.RED);
        s.updateCategory(plain, Map.of());
        assertTrue(s.store.assigned(1, "n"));
        assertTrue(s.store.value(1, "n").isEmpty());
        s.updateCategory(n, Map.of(1, 42));
        assertEquals(42, s.assignment(1, n));
        s.history(true);
        s.history(true);
        assertEquals(0, s.assignment(1, n));
    }
}
