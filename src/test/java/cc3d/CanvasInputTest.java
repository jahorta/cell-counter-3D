package cc3d;

import cc3d.model.Category;
import ij.ImagePlus;
import ij.gui.ImageCanvas;
import ij.gui.Toolbar;
import ij.process.ByteProcessor;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import static java.awt.event.MouseEvent.*;
import static org.junit.jupiter.api.Assertions.*;

class CanvasInputTest {
    @Test void onlyBuiltInAnnotationToolsCount() {
        for (int id : new int[]{Toolbar.RECTANGLE, Toolbar.OVAL, Toolbar.POLYGON, Toolbar.FREEROI,
                Toolbar.LINE, Toolbar.POLYLINE, Toolbar.FREELINE, Toolbar.ANGLE,
                Toolbar.POINT, Toolbar.WAND, Toolbar.TEXT}) {
            assertTrue(CanvasInput.countingTool(id), "tool " + id);
        }
        for (int id : new int[]{Toolbar.HAND, Toolbar.MAGNIFIER, Toolbar.DROPPER, Toolbar.UNUSED,
                Toolbar.CUSTOM1, Toolbar.CUSTOM7, -1, 99}) {
            assertFalse(CanvasInput.countingTool(id), "tool " + id);
        }
    }

    private static class Image extends ImagePlus {
        final List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(this) {
            @Override public void mousePressed(MouseEvent e) { events.add("press"); }
            @Override public void mouseDragged(MouseEvent e) { events.add("drag"); }
            @Override public void mouseReleased(MouseEvent e) { events.add("release"); }
            @Override public void mouseClicked(MouseEvent e) { events.add("click"); }
        };

        Image() { super("Stack", new ByteProcessor(10, 10)); }
        @Override public ImageCanvas getCanvas() { return canvas; }

        void gesture(int button) {
            canvas.dispatchEvent(event(MOUSE_PRESSED, button));
            canvas.dispatchEvent(event(MOUSE_DRAGGED, NOBUTTON));
            canvas.dispatchEvent(event(MOUSE_RELEASED, button));
            canvas.dispatchEvent(event(MOUSE_CLICKED, button));
        }

        private MouseEvent event(int id, int button) {
            return new MouseEvent(canvas, id, 0, 0, 3, 4, 1, false, button);
        }

        void send(int id, int button, int x, int y, int modifiers) {
            canvas.dispatchEvent(new MouseEvent(canvas, id, 0, modifiers, x, y, 1,
                    id == MOUSE_RELEASED && button == BUTTON3, button));
        }
    }

    @Test void onlyTheBoundCanvasCapturesPrimaryGesturesAndDetachRestoresNativeInput() {
        Image a = new Image();
        Image b = new Image();
        var observer = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { a.events.add("observer"); }
        };
        a.canvas.addMouseListener(observer);
        var input = new CanvasInput(new Session(a, List.of()), () -> false,
                e -> a.events.add("place"), () -> fail("Unexpected move"), e -> false);
        a.gesture(BUTTON1);
        assertEquals(List.of("observer", "place"), a.events);
        b.gesture(BUTTON1);
        assertEquals(List.of("press", "drag", "release", "click"), b.events);
        a.events.clear();
        a.gesture(BUTTON3);
        assertEquals(List.of("observer", "press", "drag", "release", "click"), a.events);
        input.detach();
        a.events.clear();
        a.gesture(BUTTON1);
        assertEquals(List.of("observer", "press", "drag", "release", "click"), a.events);
    }

    @Test void inspectionOwnsTheWholeRightClickOnlyWhenItHitsAMarker() {
        Image a = new Image();
        var input = new CanvasInput(new Session(a, List.of()), () -> false, e -> a.events.add("place"),
                () -> fail("Unexpected move"),
                e -> a.events.add("inspect"));
        a.gesture(BUTTON3);
        assertEquals(List.of("inspect"), a.events);
        a.gesture(BUTTON1);
        assertEquals(List.of("inspect", "place"), a.events);
        input.detach();
        a.events.clear();
        a.gesture(BUTTON3);
        assertEquals(List.of("press", "drag", "release", "click"), a.events);
    }

    private static final class DragFixture {
        final Image image = new Image();
        final Session session = new Session(image, List.of(
                new Category("c", "Count", Category.Type.INTEGER, Color.GREEN)));
        final CanvasInput input = new CanvasInput(session, () -> true, this::begin,
                () -> image.events.add("move"), e -> image.events.add("inspect"));

        DragFixture() {
            image.canvas.setSize(20, 20);
            image.canvas.setMagnification(2);
            session.store.add(3, 4, 1);
            session.store.setValue(1, "c", 7);
        }

        private void begin(MouseEvent e) {
            int id = session.layer.hit(image.canvas, e.getX(), e.getY(), 1);
            assertEquals(1, id);
            input.beginDrag(id, e);
        }

        void start() {
            image.send(MOUSE_PRESSED, BUTTON1, 9, 9, SHIFT_DOWN_MASK | BUTTON1_DOWN_MASK);
            image.send(MOUSE_DRAGGED, NOBUTTON, 15, 5, BUTTON1_DOWN_MASK);
            assertTrue(input.dragging());
            assertEquals(3, session.store.marker(1).x());
            assertFalse(session.canUndo());
        }

        void assertUnchanged() {
            assertFalse(input.dragging());
            assertFalse(session.dirty);
            assertFalse(session.canUndo());
            assertEquals(3, session.store.marker(1).x());
            assertEquals(4, session.store.marker(1).y());
            assertEquals(List.of(), image.events);
        }
    }

    @Test void shiftHoverAndOffsetDragKeepOneUndoStepAtZoom() {
        var f = new DragFixture();
        var canvas = f.image.canvas;
        canvas.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        f.image.send(MOUSE_MOVED, NOBUTTON, 9, 9, 0);
        f.input.shiftChanged(true);
        assertEquals(Cursor.HAND_CURSOR, canvas.getCursor().getType());
        f.input.shiftChanged(false);
        assertEquals(Cursor.CROSSHAIR_CURSOR, canvas.getCursor().getType());
        f.start();
        assertEquals(Cursor.MOVE_CURSOR, canvas.getCursor().getType());
        f.image.send(MOUSE_RELEASED, BUTTON1, 15, 5, 0);
        assertEquals(Cursor.CROSSHAIR_CURSOR, canvas.getCursor().getType());
        assertEquals(List.of("move"), f.image.events);
        var marker = f.session.store.marker(1);
        assertEquals(6, marker.x());
        assertEquals(2, marker.y());
        assertEquals(1, marker.z());
        assertEquals(7, f.session.store.value(1, "c").orElseThrow());
        f.session.history(true);
        assertEquals(3, marker.x());
        assertEquals(4, marker.y());
        assertFalse(f.session.canUndo());
    }

    @Test void rightPressCancelsImmediatelyAndOwnsBothReleasesInEitherOrder() {
        for (int first : new int[]{BUTTON1, BUTTON3}) {
            var f = new DragFixture();
            f.start();
            f.image.send(MOUSE_PRESSED, BUTTON3, 15, 5, BUTTON1_DOWN_MASK | BUTTON3_DOWN_MASK);
            f.assertUnchanged();
            for (int button : new int[]{first, first == BUTTON1 ? BUTTON3 : BUTTON1}) {
                f.image.send(MOUSE_RELEASED, button, 15, 5, 0);
                f.image.send(MOUSE_CLICKED, button, 15, 5, 0);
            }
            f.assertUnchanged();
            f.image.gesture(BUTTON3);
            assertEquals(List.of("inspect"), f.image.events);
        }
    }

    @Test void cancelledDragAndOutsideDropDoNotCommit() {
        var f = new DragFixture();
        f.start();
        f.input.cancelDrag();
        f.image.send(MOUSE_RELEASED, BUTTON1, 15, 5, 0);
        f.assertUnchanged();
        f.start();
        f.image.send(MOUSE_RELEASED, BUTTON1, 20, 5, 0);
        f.assertUnchanged();
    }
}
