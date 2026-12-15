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

    @Test void conflictingFormatsWarnAndDoNotInventZerosForSplitValues() throws Exception {
        var numeric = source("both","A","B");
        var plain = new MarkerStore(8,8,2);
        plain.addCategory(new Category("a","A",Type.PLAIN,Color.BLUE));
        plain.addCategory(new Category("b","B",Type.PLAIN,Color.RED));
        plain.add(1,1,1);
        plain.assign(1,"a");
        plain.assign(1,"b");
        var other = CountCsv.Source.inspect("plain","plain",plain,()->plain);
        var sources = List.of(numeric,other);
        assertEquals(List.of("both - B is INTEGER","plain - B is PLAIN"),CountCsv.warnings(sources));
        assertEquals("Image,Total,A,B,A & B=0,A & B\r\nboth,1,1,1,1,\r\nplain,1,1,1,,1\r\n",
                CountCsv.render(sources,new CountCsv.Options(true,Set.of("B"),List.of(),List.of())));
    }

    @Test void ordinalThresholdUsesLabelsAcrossFilesWithDifferentLocalIds() throws Exception {
        var a = new Category("a","A",Type.PLAIN,Color.BLUE);
        var levels = new Category("o","Stage",Type.ORDINAL,Color.RED,true,
                List.of(new Category.Level(3,"Early"),new Category.Level(9,"Late")));
        var store = new MarkerStore(8,8,2);
        store.addCategory(a);
        store.addCategory(new Category("s","Stage",Type.ORDINAL,Color.RED,true,
                List.of(new Category.Level(7,"Early"),new Category.Level(2,"Late"))));
        store.add(1,1,1);
        store.assign(1,"a");
        store.setValue(1,"s",2);
        var image = CountCsv.Source.inspect("image","image",store,()->store);
        var rule = new Rule("Review", Map.of("o",new Condition(Op.GT,3,null)));
        var options = new CountCsv.Options(false,Set.of("Stage"),List.of(a,levels),List.of(rule));
        assertEquals("Image,Total,A,Stage,Review / A & Stage=Late\r\nimage,1,1,1,1\r\n",
                CountCsv.render(List.of(image),options));
    }
}
