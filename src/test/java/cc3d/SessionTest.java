package cc3d;

import cc3d.model.Category;
import ij.IJ;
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
