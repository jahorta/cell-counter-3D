package cc3d;

import cc3d.model.Category;
import ij.IJ;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.nio.file.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RecoveryTest {
    @TempDir Path directory;

    private Session session(String name, int z) {
        return new Session(IJ.createImage(name, "8-bit black", 10, 10, z),
                List.of(new Category("n", "Count", Category.Type.INTEGER, Color.BLUE)));
    }

    @Test void recoveryIsIndependentOfTheSavedFileAndRetiresOnlyAfterConfirmation() throws Exception {
        var s = session("A.tif", 3);
        Path manual = directory.resolve("manual.cc3dini");
        AnnotationText.save(manual, s);
        String original = Files.readString(manual);
        try (var recovery = new Recovery(directory.resolve("autosave"), message -> fail(message))) {
            recovery.capture(s).get();
            assertTrue(recovery.scan(s).isEmpty());
            s.place(1, 2, 3, 0);
            recovery.capture(s).get();
            s.apply(7);
            recovery.capture(s).get();
            assertTrue(s.dirty);
            assertEquals(original, Files.readString(manual));
            assertTrue(recovery.scan(session("Other.tif", 3)).isEmpty());
            assertTrue(recovery.scan(session("A.tif", 2)).isEmpty());
        }
        try (var recovery = new Recovery(directory.resolve("autosave"), message -> fail(message))) {
            var target = session("A.tif", 3);
            var copies = recovery.scan(target);
            assertEquals(1, copies.size());
            var copy = copies.getFirst();
            target.replace(NativeFile.read(Files.readString(copy.path()), target.dimensions).store(), null);
            recovery.resume(target, copy);
            assertEquals(7, target.store.value(1, "n").orElseThrow());
            assertTrue(target.dirty);
            assertNull(target.annotationPath);
            recovery.capture(target);
            recovery.retire(target).get();
            assertTrue(recovery.scan(target).isEmpty());
            assertEquals(original, Files.readString(manual));
        }
    }

    @Test void equalTitlesHaveIndependentCopies() throws Exception {
        var a = session("Same", 2);
        var b = session("Same", 2);
        try (var recovery = new Recovery(directory, message -> fail(message))) {
            a.place(1, 1, 2, 4);
            b.place(1, 1, 2, 8);
            recovery.capture(a);
            recovery.capture(b).get();
            assertEquals(2, recovery.scan(a).size());
            recovery.retire(a).get();
            assertEquals(AnnotationText.snapshot(b), Files.readString(recovery.scan(a).getFirst().path()));
        }
    }
}
