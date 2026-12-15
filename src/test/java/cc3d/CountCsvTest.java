package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.Combinations.*;
import cc3d.model.MarkerStore;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CountCsvTest {
    final CountCsv.Options auto = new CountCsv.Options(true, Set.of(), List.of(), List.of());

    private static CountCsv.Source source(String title, String... names) {
        var s = new MarkerStore(8, 8, 2);
        int i = 0;
        for (String n : names) s.addCategory(new Category("k" + i++, n, n.equals("B") ? Type.INTEGER : Type.PLAIN, Color.RED));
        s.add(1, 2, 1);
        s.assign(1, CountCsv.byName(s.categories()).get("A").id());
        if (title.startsWith("both")) s.setValue(1, CountCsv.byName(s.categories()).get("B").id(), 0);
        return CountCsv.Source.inspect(title, title, s, () -> s);
    }

    @Test void unionIgnoresOrderAndIdsButPreservesMissingAndZero() throws Exception {
        var a = source("single","A","B");
        var b = source("both","B","A");
        var c = source("other","A");
        assertTrue(CountCsv.warnings(List.of(a,b)).isEmpty());
        assertFalse(a.multiple());
        assertTrue(b.multiple());
        assertEquals("Image,Total,A,B,A & B\r\nsingle,1,1,0,0\r\nboth,1,1,1,1\r\nother,1,1,,\r\n",
                CountCsv.render(List.of(a,b,c), auto));
        assertEquals("Image,Total,A,B\r\nsingle,1,1,0\r\nother,1,1,\r\n", CountCsv.render(List.of(a,c), auto));
        assertEquals(1, CountCsv.warnings(List.of(a,b,c)).size());
    }

    @Test void namedRulesRespectAbsentDefinitionsAndZero() throws Exception {
        var a = source("both","B","A","C");
        var b = source("both2","A","B");
        var rule = new Rule("Zero", Map.of("k0", new Condition(Op.EQ,0,null),
                "k2",new Condition(Op.UNASSIGNED,null,null)));
        var options = new CountCsv.Options(false,Set.of("B"),a.categories(),List.of(rule));
        assertEquals("Image,Total,B,A,C,Zero / A & B=0\r\nboth,1,1,1,0,1\r\nboth2,1,1,1,,\r\n",
                CountCsv.render(List.of(a,b), options));
    }

    @Test void escapeHeadersAndPreserveDistinctNames() throws Exception {
        String csv = CountCsv.render(List.of(source("I,\"a","A","a","A ","A,2","Total")), auto);
        assertEquals("Image,Total,A,a,A ,\"A,2\",Total (2)\r\n\"I,\"\"a\",1,1,0,0,0,0\r\n", csv);
    }
}
