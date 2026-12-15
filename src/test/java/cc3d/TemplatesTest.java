package cc3d;

import cc3d.model.Category;
import cc3d.model.Category.Type;
import cc3d.model.Combinations.*;
import ij.IJ;
import org.junit.jupiter.api.Test;
import java.awt.Color;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TemplatesTest {
    final Category n = new Category("n", "Nucleus", Type.PLAIN, Color.GREEN);
    final Category p = new Category("p", "Count", Type.INTEGER, Color.RED, false, List.of(),
            new Category.Gradient(Color.BLUE, Color.GREEN, -10, 15));
    final Category stage = new Category("s", "Stage", Type.CATEGORICAL, Color.RED, true,
            List.of(new Category.Level(7, "Late", Color.MAGENTA)));
    final Session s = new Session(IJ.createImage("A", "8-bit black", 30, 30, 5), List.of(n, p));
    final Rule few = new Rule("Nucleus = few", Map.of("n", new Condition(Op.ASSIGNED, null, null),
            "p", new Condition(Op.RANGE, 0, 3)));
    final Settings settings = new Settings(Set.of("p"), List.of(few));

    @Test void countingSettingsRoundTripOnlyThroughTemplates() {
        var categories = s.store.categories();
        var original = AnnotationText.snapshot(s);
        s.setCombinations(settings);
        assertFalse(s.dirty);
        assertEquals(original, AnnotationText.snapshot(s));
        String text = AnnotationText.template(categories, settings);
        assertEquals(settings, NativeFile.template(text).settings());
        assertEquals(Settings.EMPTY, NativeFile.template(AnnotationText.template(categories)).settings());
        assertThrows(IllegalArgumentException.class, () -> NativeFile.template(text.replace("on.p=", "on.unknown=")));
        assertThrows(IllegalArgumentException.class, () -> NativeFile.template(text.replace("RANGE,0,3", "RANGE,0")));
        assertThrows(IllegalArgumentException.class, () -> NativeFile.template(text.replace("split=p", "split=n")));
        var copy = new Session(IJ.createImage("B", "8-bit black", 30, 30, 5), s);
        s.history(true);
        assertEquals(Settings.EMPTY, s.combinations());
        assertEquals(settings, copy.combinations());
        assertFalse(s.dirty);
        s.history(false);
        assertEquals(settings, s.combinations());
        assertFalse(s.dirty);
    }

    @Test void remappingNeverDropsJustOneConditionOrOverwritesAnExistingRule() {
        var merged = Templates.merge(settings, settings, Map.of("n", "n2", "p", "p2"));
        assertEquals(Set.of("p", "p2"), merged.split());
        assertEquals(few, merged.rules().getFirst());
        assertEquals(Set.of("n2", "p2"), merged.rules().getLast().conditions().keySet());
        assertNotEquals(few.name(), merged.rules().getLast().name());
        assertEquals(settings, Templates.merge(settings, settings, Map.of("n", "n2")));
    }

    @Test void templateAndCategoryEditsRestoreRulesWithDefinitions() {
        s.applyTemplate(List.of(n, p), true, settings);
        s.updateCategory(new Category("n", "Renamed", Type.PLAIN, Color.BLACK));
        assertEquals(settings, s.combinations());
        s.activate("p");
        s.deleteCategory();
        assertEquals(Settings.EMPTY, s.combinations());
        s.history(true);
        assertEquals(settings, s.combinations());
        s.updateCategory(new Category("p", "Count", Type.PLAIN, Color.RED));
        assertEquals(Settings.EMPTY, s.combinations());
        s.history(true);
        assertEquals(settings, s.combinations());
        s.applyTemplate(List.of(stage), true, Settings.EMPTY);
        assertEquals(Settings.EMPTY, s.combinations());
        s.history(true);
        assertEquals(settings, s.combinations());
        assertEquals(2, s.store.categories().size());
        s.history(false);
        assertEquals(Settings.EMPTY, s.combinations());
    }

    @Test void templateAndNativeDefinitionsRoundTripIndependently() {
        s.place(2, 3, 4, 1);
        s.applyCategories(List.of(stage), false);
        var categories = s.store.categories();
        String text = AnnotationText.template(categories);
        assertFalse(text.contains("[markers]"));
        assertFalse(text.contains("[image]"));
        assertEquals(categories, NativeFile.categoriesOnly(text));
        assertEquals(categories, NativeFile.categoriesOnly(AnnotationText.snapshot(s)));
        assertThrows(IllegalArgumentException.class, () -> NativeFile.read(text, s.dimensions));
        assertThrows(IllegalArgumentException.class, () -> Templates.fileName("../Bad"));
        assertEquals("template-Experiment 1.ini", Templates.fileName("Experiment 1"));
    }

    @Test void replacePreservesCompatibleAssignmentsAndIsReversible() {
        s.place(2, 3, 4, 1);
        s.activate("p");
        s.apply(0);
        s.filter = "n";
        var next = List.of(stage, p);
        assertEquals(1, s.assignmentsAtRisk(next));
        s.applyCategories(next, true);
        assertEquals(next, s.store.categories());
        assertEquals(0, s.assignment(1, p));
        assertNull(s.filter);
        assertEquals(1, s.store.size());
        assertEquals(4, s.store.marker(1).z());
        s.history(true);
        assertEquals(List.of(n, p), s.store.categories());
        assertEquals(1, s.store.count("n"));
        assertEquals("n", s.filter);
        s.history(false);
        assertEquals(next, s.store.categories());
    }

    @Test void failedAdditionLeavesEverythingInPlace() {
        s.place(2, 3, 4, 1);
        var collision = new Category("n", "Other", Type.PLAIN, Color.RED);
        assertThrows(IllegalArgumentException.class, () -> s.applyCategories(List.of(stage, collision), false));
        assertEquals(List.of(n, p), s.store.categories());
        assertTrue(s.hasActiveAssignment());
        s.history(true);
        assertEquals(0, s.store.size());
    }
}
