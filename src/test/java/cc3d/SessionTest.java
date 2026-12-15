package cc3d;

import cc3d.model.Category;
import ij.IJ;
import ij.gui.Overlay;
import ij.gui.Roi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SessionTest {
    private final Category n = new Category("n", "Nucleus", Category.Type.PLAIN, Color.BLUE);
    private final Category p = new Category("p", "Puncta", Category.Type.INTEGER, Color.YELLOW);

    private Session session(List<Category> categories) {
        return new Session(IJ.createImage("Test.tif", "8-bit black", 50, 50, 5), categories);
    }

    @Test void initializationPrefixesOnceAndKeepsTheOriginalAnnotationName() {
        Session s = session(List.of(n));
        assertEquals("CC3D - Test.tif", s.image.getTitle());
        s.markImageTitle();
        assertEquals("CC3D - Test.tif", s.image.getTitle());
        assertTrue(AnnotationText.snapshot(s).contains("[image]\nname=Test.tif\n"));
        assertFalse(s.dirty);
        assertTrue(s.closeImage(() -> {
            assertEquals("Test.tif", s.image.getTitle());
            assertNull(s.image.getOverlay());
            return true;
        }));
    }

    @Test void existingPrefixAndSubsequentUserRenamesBelongToTheImage() {
        var image = IJ.createImage("CC3D - Original.tif", "8-bit black", 50, 50, 1);
        Session s = new Session(image, List.of());
        assertEquals("CC3D - Original.tif", image.getTitle());
        s.restoreImageTitle();
        assertEquals("CC3D - Original.tif", image.getTitle());
        image.setTitle("Renamed.tif");
        s.markImageTitle();
        assertEquals("CC3D - Renamed.tif", image.getTitle());
        image.setTitle("Another.tif");
        s.restoreImageTitle();
        assertEquals("Another.tif", image.getTitle());
    }

    @Test void cancelledImageCloseRestoresTheSessionAndOriginalOverlay() {
        var image = IJ.createImage("Stack.tif", "8-bit black", 50, 50, 3);
        var userRoi = new Roi(0, 0, 50, 50);
        var overlay = new Overlay(userRoi);
        image.setOverlay(overlay);
        image.setHideOverlay(true);
        Session s = new Session(image, List.of(n));
        s.place(1, 2, 3, 1);
        assertFalse(s.closeImage(() -> {
            assertEquals("Stack.tif", image.getTitle());
            assertEquals(1, image.getOverlay().size());
            assertSame(userRoi, image.getOverlay().get(0));
            assertTrue(image.getHideOverlay());
            return false;
        }));
        assertEquals("CC3D - Stack.tif", image.getTitle());
        assertSame(overlay, image.getOverlay());
        assertTrue(image.getHideOverlay());
        assertSame(s.layer, overlay.get(1));
        assertTrue(s.dirty);
        assertEquals(1, s.store.size());
    }

    @Test void quickAddSelectsAnUnusedPlainCategoryInThisSession() {
        Session a = session(List.of(new Category("first", "Category 1", Category.Type.INTEGER, Color.RED)));
        Session b = session(a.store.categories());
        a.addPlainCategory();
        Category c = a.active();
        assertEquals("Category 2", c.name());
        assertEquals(Category.Type.PLAIN, c.type());
        assertTrue(c.visible());
        assertTrue(a.dirty);
        assertEquals(1, b.store.categories().size());
        assertThrows(IllegalArgumentException.class, () -> a.updateCategory(
                new Category(c.id(), "Category 1", c.type(), c.color())));
        assertSame(c, a.active());
    }

    @Test void clearingRequiresAnAssignmentAndIncludesZero() {
        Session a = session(List.of(n, p));
        assertFalse(a.hasActiveAssignment());
        a.place(2, 3, 1, 1);
        assertTrue(a.hasActiveAssignment());
        a.activate("p");
        assertFalse(a.hasActiveAssignment());
        a.apply(0);
        assertTrue(a.hasActiveAssignment());
        a.apply(null);
        assertFalse(a.hasActiveAssignment());
        assertTrue(a.store.assigned(1, "n"));
        a.delete(1);
        assertFalse(a.hasActiveAssignment());
    }

    @Test void changingAnEmptyCategoryPreservesDeletedValuesAndRedo() {
        Session a = session(List.of(p));
        a.place(2, 3, 1, 7);
        Category rating = new Category("p", "Rating", Category.Type.ORDINAL, Color.RED, true,
                List.of(new Category.Level(1, "Low"), new Category.Level(2, "High")));
        assertThrows(IllegalStateException.class, () -> a.updateCategory(rating));
        assertEquals(7, a.assignment(1, p));
        a.delete(1);
        a.updateCategory(rating);
        a.place(3, 4, 2, 2);
        a.history(true);
        a.history(true);
        assertEquals(Category.Type.INTEGER, a.active().type());
        a.history(true);
        assertEquals(7, a.assignment(1, a.active()));
        a.history(false);
        a.history(false);
        a.history(false);
        assertEquals(rating, a.active());
        assertEquals(2, a.assignment(2, rating));
        assertEquals(1, a.store.count("p"));
    }

    @Test void inheritsDefinitionsAndKeepsIndependentHistories() {
        Session a = session(List.of(n));
        a.place(1, 2, 3, 1);
        Session b = session(a.store.categories());
        assertEquals(0, b.store.size());
        b.store.addCategory(p);
        b.activate("p");
        b.place(1, 2, 3, 0);
        a.activate(b.category);
        assertEquals("n", a.category);
        b.activate(a.category);
        assertEquals("n", b.category);
        b.history(true);
        assertEquals(1, a.store.size());
        assertEquals(0, b.store.size());
        a.history(true);
        b.history(false);
        assertEquals(0, a.store.size());
        assertEquals(1, b.store.count("p"));
    }

    @Test void reviewCanContinueAfterMarkerLeavesTheFilter() {
        Session a = session(List.of(n, p));
        for (int i = 0; i < 3; i++) a.place(i, i, 1, 1);
        a.selected = 0;
        a.activate("p");
        a.filter = "p";
        a.assigned = false;
        assertTrue(a.step(true));
        a.apply(0);
        assertEquals(1, a.selected);
        assertEquals(2, a.matches().size());
        assertTrue(a.step(true));
        assertEquals(2, a.selected);
        assertTrue(a.step(true));
        assertFalse(a.step(true));
        assertEquals(3, a.selected);
        a.history(true);
        assertEquals(3, a.matches().size());
    }

    @Test void snapshotIgnoresFilterAndPreservesSessionIds(@TempDir Path directory) throws IOException {
        Session a = session(List.of(n, p));
        a.place(1, 2, 1, 1);
        a.place(2, 3, 2, 1);
        a.activate("p");
        a.place(3, 4, 3, 0);
        a.delete(2);
        a.filter = "n";
        Path path = directory.resolve("image.cc3dini");
        AnnotationText.save(path, a);
        assertTrue(Files.readString(path).endsWith("[markers]\n1=1,2,1,n\n2=3,4,3,p:0\n"));
        assertEquals(3, a.selected);
        a.history(true);
        assertEquals(3, a.store.size());
        assertEquals(2, a.store.count("n"));
    }

    @Test void moveAndClearAreReversibleWithoutCreatingNewMarkers() {
        Session a = session(List.of(p));
        a.place(1, 2, 3, 7);
        a.move(1, 4, 5);
        a.apply(null);
        assertEquals(0, a.store.count("p"));
        a.history(true);
        assertEquals(7, a.assignment(1, p));
        a.history(true);
        assertEquals(1, a.store.marker(1).x());
        a.history(false);
        assertEquals(4, a.store.marker(1).x());
        assertEquals(1, a.store.size());
    }
}
