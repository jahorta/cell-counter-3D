package cc3d;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import ij.IJ;
import org.junit.jupiter.api.Test;
import java.awt.Color;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class IndexedReviewTest {
    @Test void indexedNavigationAndSliceMembershipAgreeWithScanAfterEditsAndHistory() {
        var stage = new Category("s","Stage", Category.Type.CATEGORICAL, Color.GREEN,true,
                List.of(new Category.Level(2,"L",Color.BLUE),new Category.Level(7,"H",Color.GREEN)));
        var session = new Session(IJ.createImage("test","8-bit black",20,20,5), List.of(stage));
        var store = session.store;
        var random = new Random(5351);
        for (int iteration = 0; iteration < 1000; iteration++) {
            var live = store.inCreationOrder();
            if (live.isEmpty()) session.place(1,2,1,2);
            else {
                var m = live.get(random.nextInt(live.size()));
                session.selected = m.id();
                switch (random.nextInt(10)) {
                    case 0,1,2 -> session.place(1,1,random.nextInt(5)+1,7);
                    case 3 -> session.delete(m.id());
                    case 4 -> session.apply(null);
                    case 5 -> session.move(m.id(),random.nextInt(20),random.nextInt(20));
                    case 6 -> session.history(true);
                    case 7 -> session.history(false);
                    default -> session.apply(2);
                }
            }
            live = store.inCreationOrder();
            int z = random.nextInt(5)+1;
            var indexed = new HashSet<MarkerStore.Marker>();
            store.forEachNear(z,1,indexed::add);
            assertEquals(new HashSet<>(live.stream().filter(m -> Math.abs(m.z()-z)<=1).toList()),indexed);
            session.filter = iteration % 7 == 0 ? null : "s";
            session.assigned = iteration % 5 != 0;
            session.filterChoice = session.filter != null && session.assigned && iteration % 4 != 0 ? 2 : null;
            var ids = live.stream().map(MarkerStore.Marker::id).filter(session::matches).toList();
            var where = store.position(session.selected,session.filter,session.assigned,session.filterChoice);
            assertEquals(ids.indexOf(session.selected)+1,where.index());
            assertEquals(ids.size(),where.total());
            boolean forward = random.nextBoolean();
            int before = session.selected;
            var expected = (forward ? ids : ids.reversed()).stream()
                    .filter(id -> before == 0 || (forward ? id > before : id < before)).findFirst();
            assertEquals(expected.isPresent(), session.step(forward));
            assertEquals(expected.orElse(before),session.selected);
        }
    }
}
