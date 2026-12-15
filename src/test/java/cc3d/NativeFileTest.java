package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.Category.Level;
import ij.IJ;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.nio.file.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NativeFileTest {
    private final Session s = new Session(IJ.createImage("A=B.tif", "8-bit black", 10, 10, 4), List.of(
            new Category("tag", "Type = A", Type.PLAIN, Color.BLUE),
            new Category("n", "Count", Type.INTEGER, Color.GREEN, false, List.of(),
                    new Category.Gradient(Color.RED, Color.BLUE, -1, 9)),
            new Category("r", "Intensity", Type.ORDINAL, Color.ORANGE, true,
                    List.of(new Level(7, "Low"), new Level(2, "High"))),
            new Category("s", "Stage", Type.CATEGORICAL, Color.GRAY, true,
                    List.of(new Level(4, "First", Color.WHITE), new Level(6, "Second", Color.CYAN)))));

    @Test void nativeRoundTripPreservesLevelsColorsZeroMissingAndStableOrder(@TempDir Path dir) throws Exception {
        s.place(0, 9, 4, 1);
        s.activate("n");
        s.apply(0);
        s.activate("r");
        s.apply(2);
        s.activate("s");
        s.apply(6);
        s.place(3, 4, 1, 4);
        s.delete(2);
        s.place(6, 7, 2, 4);
        s.apply(null);
        s.filter = "n";
        s.store.moveCategory("s", 0);
        Path path = dir.resolve("test.cc3dini");
        AnnotationText.save(path, s);
        String text = Files.readString(path);
        var parsed = NativeFile.read(text, s.dimensions);
        assertEquals(s.title, parsed.image());
        assertEquals(s.store.categories(), parsed.store().categories());
        assertEquals(0, parsed.store().value(1, "n").orElseThrow());
        assertFalse(parsed.store().assigned(2, "n"));
        s.replace(parsed.store(), path);
        assertFalse(s.dirty);
        assertFalse(s.canUndo());
        assertNull(s.filter);
        assertEquals(text, AnnotationText.snapshot(s));
        assertEquals(2, s.store.size());
    }

    @Test void outOfOrderKeysAndEmptyFiles() {
        var empty = new Session(IJ.createImage("Test", "8-bit black", 10, 10, 4), List.of());
        String text = AnnotationText.snapshot(empty);
        assertTrue(NativeFile.read(text, empty.dimensions).store().categories().isEmpty());
        var parsed = NativeFile.read(text + "2=7,8,3\n1=1,1,2\n", s.dimensions);
        assertEquals(1, parsed.store().marker(1).x());
        assertEquals(7, parsed.store().marker(2).x());
    }

    @Test void invalidRowsAndDefinitionsNeverReplaceTheLiveStore() {
        s.place(2, 2, 3, 1);
        String text = AnnotationText.snapshot(s);
        for (String invalid : List.of("1=1,1,1", "3=1,1,1", "2=10,2,1", "2=1,1,0", "2=1,1,1,unknown",
                "2=1,1,1,n:3,n:4", "2=1,1,1,tag:1", "2=1,1,1,r:5", "2=1,1,1,s", "2=1,1,1,n:3.4")) {
            assertThrows(IllegalArgumentException.class, () -> NativeFile.read(text + invalid, s.dimensions), invalid);
        }
        for (String invalid : List.of(text.replace("format=1","format=2"), text.replace("t=1\n","t=2\n"),
                text.replace("visible=true","visible=maybe"), text.replace("level6","level4"),
                text.replace("gradientMax=9","gradientMax=-2"), text + "[image]\n")) {
            assertThrows(IllegalArgumentException.class, () -> NativeFile.read(invalid, s.dimensions));
        }
        assertEquals(text, AnnotationText.snapshot(s));
        assertTrue(s.canUndo());
    }
}
