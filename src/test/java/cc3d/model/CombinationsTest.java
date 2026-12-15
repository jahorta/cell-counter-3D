package cc3d.model;

import cc3d.model.Category.Level;
import cc3d.model.Category.Type;
import cc3d.model.Combinations.*;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CombinationsTest {
    final MarkerStore store = new MarkerStore(100, 100, 4);
    final Condition assigned = new Condition(Op.ASSIGNED, null, null);
    final Condition unassigned = new Condition(Op.UNASSIGNED, null, null);

    CombinationsTest() {
        store.addCategory(new Category("a", "A", Type.PLAIN, Color.BLUE));
        store.addCategory(new Category("b", "B", Type.INTEGER, Color.RED, false, List.of()));
        store.addCategory(new Category("c", "C", Type.ORDINAL, Color.YELLOW, true,
                List.of(new Level(9, "Low"), new Level(2, "Medium"), new Level(4, "High"))));
        store.addCategory(new Category("d", "D", Type.CATEGORICAL, Color.RED, true,
                List.of(new Level(2, "Early", Color.BLUE), new Level(3, "Late", Color.RED))));
        for (int i = 1; i <= 6; i++) {
            store.add(i, i, i % 4 + 1);
            if (i <= 5) store.assign(i, "a");
            if (i <= 4) store.setValue(i, "b", i % 2 == 0 ? 7 : 0);
            if (i == 3 || i == 4) store.setValue(i, "c", i == 3 ? 9 : 2);
        }
    }

    @Test void observedGroupsAreExclusiveAndIndependentOfVisibilityAndNavigation() {
        store.matching("a", false);
        var result = Combinations.count(store, Set.of(), null);
        assertEquals(6, result.total());
        assertEquals(6, result.matched());
        Part a = new Part("a", null), b = new Part("b", null), c = new Part("c", null);
        assertEquals(List.of(new Group(List.of(a, b), 2), new Group(List.of(a, b, c), 2),
                new Group(List.of(a), 1), new Group(List.of(), 1)), result.groups());
        assertEquals(5, store.count("a"));
        assertEquals(4, store.count("b"));
        var rule = new Rule("Both", Map.of("a", assigned, "b", assigned));
        assertEquals(result.groups().subList(0, 2), Combinations.count(store, Set.of(), rule).groups());
        store.remove(3);
        assertEquals(3, Combinations.count(store, Set.of(), rule).matched());
        store.restore(3);
        assertEquals(4, Combinations.count(store, Set.of(), rule).matched());
    }

    @Test void zeroMissingAndUndefinedAreDistinct() {
        var split = Combinations.count(store, Set.of("b"), null);
        assertEquals(6, split.groups().size());
        assertEquals(new Part("b", 0), split.groups().getFirst().parts().getLast());
        assertEquals(2, matches("b", new Condition(Op.EQ, 0, null)));
        assertEquals(2, matches("b", unassigned));
        assertEquals(0, matches("missing", unassigned));
        var onlyAB = new Rule("No C", Map.of("a", assigned, "b", assigned, "c", unassigned));
        assertEquals(2, Combinations.count(store, Set.of(), onlyAB).matched());
        store.clear(1, "b");
        assertEquals(1, matches("b", new Condition(Op.EQ, 0, null)));
    }

    @Test void valueTestsRunBeforeGroupingAndRangesAreInclusive() {
        store.setValue(1, "b", -2);
        assertEquals(1, matches("b", new Condition(Op.LT, 0, null)));
        assertEquals(2, matches("b", new Condition(Op.LE, 0, null)));
        assertEquals(2, matches("b", new Condition(Op.GT, 0, null)));
        assertEquals(3, matches("b", new Condition(Op.GE, 0, null)));
        assertEquals(2, matches("b", new Condition(Op.RANGE, -2, 0)));
        assertEquals(4, matches("b", new Condition(Op.RANGE, Integer.MIN_VALUE, Integer.MAX_VALUE)));
        var result = Combinations.count(store, Set.of(), new Rule("Seven", Map.of("b", new Condition(Op.EQ, 7, null))));
        assertEquals(List.of(1, 1), result.groups().stream().map(Group::count).toList());
    }

    @Test void ordinalUsesLevelOrderAndCategoricalUsesChoiceIdentity() {
        assertEquals(1, matches("c", new Condition(Op.LT, 2, null)));
        assertEquals(1, matches("c", new Condition(Op.GE, 2, null)));
        assertEquals(2, matches("c", new Condition(Op.RANGE, 9, 2)));
        assertEquals(5, Combinations.count(store, Set.of("c"), null).groups().size());
        store.setValue(1, "d", 2);
        store.setValue(2, "d", 3);
        assertEquals(1, matches("d", new Condition(Op.EQ, 3, null)));
        assertEquals(5, Combinations.count(store, Set.of("d"), null).groups().size());
        assertEquals(6, Combinations.count(store, Set.of("c", "d"), null).groups().size());
    }

    @Test void invalidRulesAreRejectedAtDefinitionTime() {
        invalid("c", new Condition(Op.RANGE, 2, 9));
        invalid("b", new Condition(Op.RANGE, 3, -1));
        invalid("a", new Condition(Op.EQ, 1, null));
        invalid("d", new Condition(Op.EQ, 4, null));
        invalid("d", new Condition(Op.GE, 2, null));
        invalid("unknown", unassigned);
        assertThrows(IllegalArgumentException.class, () -> new Condition(Op.EQ, null, null));
        assertThrows(IllegalArgumentException.class, () -> new Settings(Set.of("a"), List.of()).validate(store.categories()));
    }

    private int matches(String id, Condition condition) {
        return Combinations.count(store, Set.of(), new Rule("Test", Map.of(id, condition))).matched();
    }

    private void invalid(String id, Condition condition) {
        var settings = new Settings(Set.of(), List.of(new Rule("Test", Map.of(id, condition))));
        assertThrows(IllegalArgumentException.class, () -> settings.validate(store.categories()));
    }
}
