package cc3d;

import cc3d.LegacyImport.Entry;
import cc3d.model.Category;
import cc3d.model.Category.Type;
import ij.IJ;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LegacyImportTest {
    // Sparse IDs, reversed mapping order, coincident markers and a hidden, empty type.
    private static final String XML = """
            <CellCounterX_Marker_File>
              <Image_Properties>
                <Image_Filename>Stack.tif</Image_Filename><Width>10</Width><Height>8</Height>
              </Image_Properties>
              <Marker_Data>
                <Current_Type>1</Current_Type>
                <Marker_Type>
                  <Type>7</Type><Color>#00FFFF</Color><Visible>true</Visible>
                  <Marker><MarkerX>0</MarkerX><MarkerY>7</MarkerY><MarkerZ>3</MarkerZ></Marker>
                </Marker_Type>
                <Marker_Type>
                  <Type>9</Type><Color>#00FF00</Color><Visible>false</Visible>
                  <Marker><MarkerX>0</MarkerX><MarkerY>7</MarkerY><MarkerZ>3</MarkerZ></Marker>
                </Marker_Type>
                <Marker_Type><Type>4</Type><Color>#FF0000</Color><Visible>false</Visible></Marker_Type>
              </Marker_Data>
              <Mapping_Data>
                <Mapping><MMarker_Type>9</MMarker_Type><MValue>Second</MValue></Mapping>
                <Mapping><MMarker_Type>7</MMarker_Type><MValue>First &amp; early</MValue></Mapping>
              </Mapping_Data>
            </CellCounterX_Marker_File>
            """;

    private static LegacyXml read(String xml) throws IOException {
        return LegacyXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static LegacyImport grouped() throws IOException {
        var plan = new LegacyImport(read(XML));
        plan.map("Stage", Type.CATEGORICAL, List.of(new Entry(0, "Early", ""), new Entry(1, "Late", "")));
        return plan;
    }

    @Test void plainByDefaultWithNamesByIdAndActiveByIndex() throws IOException {
        var plan = new LegacyImport(read(XML));
        var result = plan.prepare(10, 8, 3, false);
        var store = result.store();
        var definitions = store.categories();
        assertEquals(List.of("First & early", "Second", "Type 4"), definitions.stream().map(Category::name).toList());
        assertTrue(definitions.stream().allMatch(c -> c.type() == Type.PLAIN));
        assertEquals(definitions.get(1).id(), result.active());
        assertNull(result.choice());
        assertEquals(List.of(definitions.getFirst()), store.visibleCategories());
        assertEquals(Color.RED, definitions.getLast().color());
        assertEquals(0, store.count(definitions.getLast().id()));
        assertTrue(store.assigned(2, result.active()));
        assertFalse(store.assigned(1, result.active()));
        assertEquals(2, store.size());
        assertEquals(0, store.marker(1).x());
        assertEquals(7, store.marker(1).y());
        assertEquals(3, store.marker(1).z());
    }

    @Test void fullImportReplacesHistoryAndPreservesChoicesCoordinatesAndColors() throws IOException {
        var session = new Session(IJ.createImage("Stack.tif", "8-bit black", 10, 8, 3), List.of());
        session.addPlainCategory();
        session.place(1, 1, 1, 1);
        session.filter = session.category;
        session.install(grouped().prepare(10, 8, 3, false), false);
        var c = session.active();
        assertEquals("Stage", c.name());
        assertTrue(c.visible());
        assertNull(session.filter);
        assertEquals(0, session.selected);
        assertTrue(session.dirty);
        assertFalse(session.canUndo());
        assertSame(session.layer, session.image.getOverlay().get(0));
        assertEquals(2, session.choice());
        assertEquals(Color.CYAN, c.colorFor(1));
        assertEquals(Color.GREEN, c.colorFor(2));
        assertEquals(2, session.store.count(c.id()));
        assertEquals(1, session.assignment(1, c));
        assertEquals(2, session.assignment(2, c));
        String text = AnnotationText.snapshot(session);
        assertTrue(text.contains("type=categorical\n"));
        assertTrue(text.contains("level1=Early\ncolor1=00FFFF\nlevel2=Late\ncolor2=00FF00"));
        assertTrue(text.endsWith("1=0,7,3," + c.id() + ":1\n2=0,7,3," + c.id() + ":2\n"));
        session.filter = c.id();
        session.filterChoice = 2;
        assertTrue(session.step(true));
        assertEquals(2, session.selected);
        session.choose(1);
        session.apply(session.choice());
        assertTrue(session.matches().isEmpty());
        assertEquals(2, session.store.count(c.id()));
        assertThrows(IllegalArgumentException.class, () -> session.apply(3));
        session.history(true);
        assertEquals(1, session.matches().size());
        session.history(false);
        assertEquals(1, session.assignment(2, c));
        session.place(1, 2, 1, session.choice());
        assertEquals(1, session.assignment(3, c));
    }

    @Test void onlyDefinitionsCanBeAddedToAnExistingSessionWithoutReplacingMarkers() throws IOException {
        var s = new Session(IJ.createImage("Other.tif", "8-bit black", 2, 2, 1), List.of());
        s.addPlainCategory();
        s.place(1, 1, 1, 1);
        var result = grouped().prepare(2, 2, 1, true);
        assertEquals(0, result.store().size());
        s.install(result, true);
        assertEquals(3, s.store.categories().size());
        assertEquals(1, s.store.size());
        assertEquals(0, s.store.count(s.category));
        var conflicting = grouped();
        conflicting.map("Other", Type.CATEGORICAL, List.of(new Entry(0, "A", ""), new Entry(1, "B", "")));
        assertThrows(IllegalArgumentException.class, () -> s.install(conflicting.prepare(2, 2, 1, true), true));
        assertEquals(3, s.store.categories().size());
        s.history(true);
        assertEquals(1, s.store.categories().size());
        assertEquals(1, s.store.size());
        s.history(false);
        assertEquals("Stage", s.active().name());
        assertEquals(2, s.choice());
        s.history(true);
        s.history(true);
        assertEquals(0, s.store.size());
    }

    @Test void integerSuggestionsUseOnlyUnambiguousNames() {
        assertEquals(List.of("5", "6", "7", "8"), LegacyImport.inferNumbers(List.of("5", "6 foci", "Foci 7", "8")));
        assertEquals(List.of("5", "6", "7", "8"), LegacyImport.inferNumbers(List.of("Five", "six", "seven", "eight")));
        assertEquals(List.of("", ""), LegacyImport.inferNumbers(List.of("Count:-3", "RAD-51")));
        assertEquals(List.of("0", "5"), LegacyImport.inferNumbers(List.of("RAD-51 foci: 0", "RAD-51 foci: 5")));
        assertEquals(List.of("", ""), LegacyImport.inferNumbers(List.of("A1 B2", "A2 B4")));
        assertEquals(List.of("-3", "", "", "", "", "", "", "", ""),
                LegacyImport.inferNumbers(List.of("-3", "5-7", "8+", "1.2", "Type 4", "under 2", "1 to 5", "A", ">3")));
    }

    @Test void invalidGroupsDoNotChangeThePlanAndResetRestoresOriginalTypes() throws IOException {
        var plan = grouped();
        var before = plan.definitions();
        assertThrows(IllegalArgumentException.class, () -> plan.map("Partial", Type.PLAIN, List.of(new Entry(0, "", ""))));
        assertThrows(IllegalArgumentException.class, () -> plan.map("Count", Type.INTEGER,
                List.of(new Entry(0, "", "0"), new Entry(1, "", ""))));
        assertThrows(IllegalArgumentException.class, () -> plan.map("Stage", Type.CATEGORICAL,
                List.of(new Entry(0, "A", ""), new Entry(1, "A", ""))));
        assertEquals(before, plan.definitions());
        plan.resetGroups(new int[]{1});
        assertEquals(3, plan.definitions().size());
        assertEquals("First & early", plan.row(0).target().name());
        assertFalse(plan.row(1).target().visible());
        plan.map("Type 4", Type.PLAIN, List.of(new Entry(0, "", "")));
        assertThrows(IllegalArgumentException.class, () -> plan.prepare(10, 8, 3, false));
    }

    @Test void integerZeroSurvivesAndOrdinalOrderDoesNotMoveTheMarkers() throws IOException {
        var plan = new LegacyImport(read(XML));
        plan.map("Foci", Type.INTEGER, List.of(new Entry(0, "", "0"), new Entry(1, "", "8")));
        var integer = plan.prepare(10, 8, 3, false);
        assertEquals(0, integer.store().value(1, integer.active()).orElseThrow());
        assertEquals(8, integer.store().value(2, integer.active()).orElseThrow());
        plan.map("Rating", Type.ORDINAL, List.of(new Entry(1, "Low", ""), new Entry(0, "High", "")));
        var ordinal = plan.prepare(10, 8, 3, false);
        assertEquals(2, ordinal.store().value(1, ordinal.active()).orElseThrow());
        assertEquals(1, ordinal.store().value(2, ordinal.active()).orElseThrow());
        assertEquals("Low", plan.row(1).target().levels().getFirst().label());
    }

    @Test void multipleIndependentGroupsCanShareOneImport() throws IOException {
        var sources = new java.util.ArrayList<>(read(XML).sources());
        sources.add(new LegacyXml.Source(12, "5 foci", Color.YELLOW, true, List.of(new LegacyXml.Point(4, 3, 2))));
        sources.add(new LegacyXml.Source(13, "8 foci", Color.BLUE, true, List.of(new LegacyXml.Point(2, 3, 2))));
        var plan = new LegacyImport(new LegacyXml("Stack.tif", 10, 8, 3, sources));
        plan.map("Stage", Type.CATEGORICAL, List.of(new Entry(0, "Early", ""), new Entry(1, "Late", "")));
        plan.map("Foci", Type.INTEGER, List.of(new Entry(3, "", "5"), new Entry(4, "", "8")));
        var result = plan.prepare(10, 8, 3, false);
        assertEquals(List.of(Type.CATEGORICAL, Type.PLAIN, Type.INTEGER),
                result.store().categories().stream().map(Category::type).toList());
        assertEquals(5, result.store().value(3, result.active()).orElseThrow());
        assertEquals(8, result.store().value(4, result.active()).orElseThrow());
        assertFalse(result.store().assigned(1, result.active()));
        assertFalse(result.store().assigned(3, plan.row(0).target().id()));
    }

    @Test void rejectsMalformedFilesAndIncompatibleImages() throws IOException {
        assertThrows(IOException.class, () -> read("<!DOCTYPE CellCounterX_Marker_File>" + XML));
        assertThrows(IOException.class, () -> read("<broken>"));
        assertThrows(IllegalArgumentException.class, () -> read(XML.replace("<Type>9", "<Type>7")));
        assertThrows(IllegalArgumentException.class, () -> read(XML.replace("#00FFFF", "blue")));
        assertThrows(IllegalArgumentException.class, () -> read(XML.replace("MarkerX>0", "MarkerX>10")));
        assertThrows(IllegalArgumentException.class, () -> read(XML.replace("MarkerZ>3", "MarkerZ>0")));
        var plan = grouped();
        assertThrows(IllegalArgumentException.class, () -> plan.prepare(11, 8, 3, false));
        assertThrows(IllegalArgumentException.class, () -> plan.prepare(10, 8, 2, false));
    }
}
