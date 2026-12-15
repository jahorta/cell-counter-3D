package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Gradient;
import cc3d.model.Category.Level;
import cc3d.model.Category.Type;
import ij.IJ;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MarkerColorsTest {
    private final Gradient ramp = new Gradient(Color.BLUE, Color.RED, 0, 10);
    private final Color middle = new Color(128, 0, 128);
    private final Category count = new Category("n", "Count", Type.INTEGER, Color.GREEN, true, List.of(), ramp);
    private final Category stage = new Category("s", "Stage", Type.CATEGORICAL, Color.GREEN, false,
            List.of(new Level(4, "Early", Color.GREEN), new Level(2, "Late", Color.PINK)));
    private final Category rating = new Category("r", "Intensity", Type.ORDINAL, Color.WHITE, true,
            List.of(new Level(8, "Low"), new Level(3, "Medium"), new Level(1, "High")), ramp);

    private Session session() {
        return new Session(IJ.createImage("Test", "8-bit black", 10, 10, 3), List.of(count, stage, rating));
    }

    @Test void gradientsAreOptionalAndOnlyClampColors() {
        assertEquals(Color.GREEN, new Category("n", "Count", Type.INTEGER, Color.GREEN).colorFor(7));
        assertEquals(Color.WHITE, new Category("r", "Rating", Type.ORDINAL, Color.WHITE, true,
                rating.levels()).colorFor(8));
        assertEquals(Color.BLUE, count.colorFor(-15));
        assertEquals(Color.BLUE, count.colorFor(0));
        assertEquals(middle, count.colorFor(5));
        assertEquals(Color.RED, count.colorFor(15));
        assertTrue(count.accepts(-15));
        assertTrue(count.accepts(15));
        var full = new Gradient(Color.BLUE, Color.RED, Integer.MIN_VALUE, Integer.MAX_VALUE);
        var c = new Category("n", "Count", Type.INTEGER, Color.WHITE, true, List.of(), full);
        assertEquals(Color.RED, c.colorFor(Integer.MAX_VALUE));
        assertEquals(Color.BLUE, c.colorFor(Integer.MIN_VALUE));
        assertThrows(IllegalArgumentException.class, () -> new Gradient(Color.BLUE, Color.RED, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Gradient(Color.BLUE, Color.RED, 2, 1));
        assertThrows(IllegalArgumentException.class, () ->
                new Category("p", "Plain", Type.PLAIN, Color.WHITE, true, List.of(), ramp));
    }

    @Test void ordinalPositionsFollowTheListRegardlessOfIdsAndIntegerLimits() {
        assertEquals(Color.BLUE, rating.colorFor(8));
        assertEquals(middle, rating.colorFor(3));
        assertEquals(Color.RED, rating.colorFor(1));
        var single = new Category("r", "Rating", Type.ORDINAL, Color.WHITE, true,
                List.of(new Level(14, "Only")), ramp);
        assertEquals(Color.BLUE, single.colorFor(14));
    }

    @Test void inspectIncludesHiddenAssignmentsAndZeroWithoutChangingTheSelection() {
        var s = session();
        s.place(3, 4, 1, 0);
        s.activate("s");
        s.apply(2);
        s.activate("r");
        s.apply(3);
        s.place(2, 2, 2, 1);
        assertEquals(List.of(new MarkerTooltip.Row("Count", "0", Color.BLUE),
                new MarkerTooltip.Row("Stage", "Late", Color.PINK),
                new MarkerTooltip.Row("Intensity", "Medium", middle)), MarkerTooltip.rows(s, 1));
        assertEquals(List.of(new MarkerTooltip.Row("Intensity", "High", Color.RED)), MarkerTooltip.rows(s, 2));
        assertEquals(2, s.selected);
        assertSame(rating, s.active());
        s.apply(null);
        assertTrue(MarkerTooltip.rows(s, 2).isEmpty());
    }

    @Test void colorEditsOnLiveMarkersPreserveHistoryAndSaveWithTheActualValues() {
        var s = session();
        s.place(2, 2, 2, 27);
        s.activate("s");
        s.apply(4);
        var recolored = new Category("s", "Stage", Type.CATEGORICAL, stage.color(), false,
                List.of(new Level(4, "Early", Color.CYAN), stage.levels().getLast()));
        s.updateCategory(recolored);
        assertEquals(Color.CYAN, MarkerTooltip.rows(s, 1).getLast().color());
        var text = AnnotationText.snapshot(s);
        assertTrue(text.contains("gradientLow=0000FF\ngradientHigh=FF0000\ngradientMin=0\ngradientMax=10"));
        assertTrue(text.contains("gradientHigh=FF0000\nlevel8=Low"));
        assertTrue(text.contains("level4=Early\ncolor4=00FFFF"));
        assertTrue(text.endsWith("1=2,2,2,n:27,s:4\n"));
        s.history(true);
        assertEquals(Color.GREEN, s.active().colorFor(4));
        assertEquals(4, s.assignment(1, stage));
        s.history(true);
        assertFalse(s.hasActiveAssignment());
        s.history(false);
        s.history(false);
        assertEquals(4, s.assignment(1, recolored));
        assertEquals(Color.CYAN, s.active().colorFor(4));
    }

    @Test void formatUndoRestoresTheApplicablePalette() {
        var s = session();
        s.updateCategory(new Category("n", "Count", Type.PLAIN, Color.GREEN));
        assertNull(s.active().gradient());
        s.history(true);
        assertEquals(ramp, s.active().gradient());
        s.history(false);
        assertNull(s.active().gradient());
    }
}
