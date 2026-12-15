package cc3d;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CountFolderTest {
    @Test void partialScanSelectionAndRevalidation(@TempDir Path root) throws Exception {
        String file = """
                [file]
                format=1
                [image]
                name=test
                x=30
                y=20
                z=5
                c=1
                t=1
                [categories]
                order=a,b
                [a]
                name=A
                type=plain
                visible=true
                color=123456
                [b]
                name=B
                type=plain
                visible=true
                color=FF0000
                [markers]
                1=1,2,4,a
                """;
        Files.writeString(root.resolve("one.cc3dini"),file);
        Files.writeString(root.resolve("bad.cc3dini"),file.replace("z=5","z=0"));
        Files.writeString(root.resolve("ignored.ini"),"");
        var next = Files.createDirectory(root.resolve("sub")).resolve("two.CC3DINI");
        Files.writeString(next,file.replace("4,a","4,a,b"));
        var shallow = CountFolder.scan(root,false);
        assertEquals(1,shallow.sources().size());
        assertTrue(shallow.problems().getFirst().contains("bad.cc3dini"));
        var deep = CountFolder.scan(root,true);
        assertEquals(2,deep.sources().size());
        var auto = new CountCsv.Options(true,Set.of(),List.of(),List.of());
        assertFalse(CountCsv.render(shallow.sources(),auto).contains("A & B"));
        assertTrue(CountCsv.render(deep.sources(),auto).contains("A & B"));
        Files.writeString(next,file);
        assertThrows(java.io.IOException.class, () -> CountCsv.render(deep.sources(),auto));
    }
}
