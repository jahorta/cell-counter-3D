package cc3d;

import ij.IJ;
import ij.ImagePlus;
import ij.gui.ImageCanvas;
import ij.gui.ImageWindow;
import ij.gui.Toolbar;

import java.awt.Cursor;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Routes a gesture to one owner, chosen when the button goes down. */
final class CanvasInput extends MouseAdapter {
    final ImageCanvas canvas;
    final ImageWindow window;
    private final ImagePlus image;
    private final Session session;
    private final BooleanSupplier editing;
    private final Consumer<MouseEvent> press;
    private final Runnable changed;
    private final Predicate<MouseEvent> inspect;
    private final boolean nativeMouse;
    private final boolean nativeMotion;
    // A right-button cancellation can finish before or after the left button is released.
    private final BitSet captured = new BitSet();
    private final BitSet suppressClick = new BitSet();
    private Cursor previousCursor;
    private Point pointer;
    private boolean shift;
    private record Drag(int id, int startX, int startY) {}
    private Drag drag;

    CanvasInput(Session session, BooleanSupplier editing, Consumer<MouseEvent> press, Runnable changed,
                Predicate<MouseEvent> inspect) {
        this.session = session;
        this.image = session.image;
        this.editing = editing;
        this.canvas = image.getCanvas();
        this.window = image.getWindow();
        this.press = press;
        this.changed = changed;
        this.inspect = inspect;
        // ImageCanvas registers itself and does not generally check isConsumed().
        // Replace only its own handlers, leaving other listeners in place.
        nativeMouse = Arrays.stream(canvas.getMouseListeners()).anyMatch(listener -> listener == canvas);
        nativeMotion = Arrays.stream(canvas.getMouseMotionListeners()).anyMatch(listener -> listener == canvas);
        if (nativeMouse) canvas.removeMouseListener(canvas);
        if (nativeMotion) canvas.removeMouseMotionListener(canvas);
        canvas.addMouseListener(this);
        canvas.addMouseMotionListener(this);
    }

    void detach() {
        reset();
        canvas.removeMouseListener(this);
        canvas.removeMouseMotionListener(this);
        if (nativeMouse) canvas.addMouseListener(canvas);
        if (nativeMotion) canvas.addMouseMotionListener(canvas);
    }

    static boolean countingTool(int id) {
        // Arrow shares LINE, multipoint shares POINT. Custom tools always pass through.
        return switch (id) {
            case Toolbar.RECTANGLE, Toolbar.OVAL, Toolbar.POLYGON, Toolbar.FREEROI,
                    Toolbar.LINE, Toolbar.POLYLINE, Toolbar.FREELINE, Toolbar.ANGLE,
                    Toolbar.POINT, Toolbar.WAND, Toolbar.TEXT -> true;
            default -> false;
        };
    }

    boolean enabled() {
        return image.getCanvas() == canvas && canvas.getImage() == image && countingTool(Toolbar.getToolId());
    }

    boolean dragging() { return drag != null; }

    void beginDrag(int id, MouseEvent e) {
        drag = new Drag(id, e.getX(), e.getY());
        session.layer.previewMove(id, 0, 0);
        overrideCursor(Cursor.MOVE_CURSOR);
    }

    void cancelDrag() {
        if (drag == null) return;
        drag = null;
        session.layer.previewMove(0, 0, 0);
        canvas.repaint();
        restoreCursor();
    }

    void reset() {
        cancelDrag();
        restoreCursor();
        pointer = null;
        shift = false;
        captured.clear();
        suppressClick.clear();
    }

    private void finishDrag(MouseEvent e) {
        Drag move = drag;
        cancelDrag();
        if (!enabled() || !editing.getAsBoolean() || !canvas.contains(e.getPoint())) return;
        var marker = session.store.marker(move.id);
        // Use the displacement from the grab point so catching an outer ring never snaps the center.
        double zoom = canvas.getMagnification();
        int x = marker.x() + (int) Math.round((e.getX() - move.startX) / zoom);
        int y = marker.y() + (int) Math.round((e.getY() - move.startY) / zoom);
        if (!CounterPanel.valid(image, x, y)) return;
        session.move(move.id, x, y);
        changed.run();
    }

    private void overrideCursor(int type) {
        if (previousCursor == null) previousCursor = canvas.getCursor();
        canvas.setCursor(Cursor.getPredefinedCursor(type));
    }

    private void restoreCursor() {
        if (previousCursor == null) return;
        canvas.setCursor(previousCursor);
        previousCursor = null;
    }

    void shiftChanged(boolean down) {
        shift = down;
        if (down && pointer == null && canvas.isShowing()) pointer = canvas.getMousePosition();
        updateCursor();
    }

    void updateCursor() {
        if (drag != null) {
            overrideCursor(Cursor.MOVE_CURSOR);
        } else if (shift && pointer != null && captured.isEmpty() && editing.getAsBoolean()
                && enabled() && !IJ.spaceBarDown() && !image.getHideOverlay()
                && session.layer.hit(canvas, pointer.x, pointer.y, image.getZ()) != 0) {
            overrideCursor(Cursor.HAND_CURSOR);
        } else restoreCursor();
    }

    private void track(MouseEvent e) {
        pointer = canvas.contains(e.getPoint()) ? e.getPoint() : null;
        shift = e.isShiftDown();
        updateCursor();
    }

    @Override public void mousePressed(MouseEvent e) {
        int button = e.getButton();
        suppressClick.clear(button);
        // Windows often marks only the release as a popup trigger. ImageJ handles the press.
        boolean popup = button == MouseEvent.BUTTON3 || e.isPopupTrigger();
        if (popup && drag != null) {
            captured.set(button);
            e.consume();
            cancelDrag();
            return;
        }
        if (captured.isEmpty() && enabled() && !IJ.spaceBarDown()) {
            if (popup ? inspect.test(e) : button == MouseEvent.BUTTON1) {
                captured.set(button);
                e.consume();
                track(e);
                if (!popup) press.accept(e);
                return;
            }
        }
        if (nativeMouse) canvas.mousePressed(e);
    }

    @Override public void mouseDragged(MouseEvent e) {
        if (captured.isEmpty()) {
            if (nativeMotion) canvas.mouseDragged(e);
            return;
        }
        e.consume();
        if (drag != null) {
            session.layer.previewMove(drag.id, e.getX() - drag.startX, e.getY() - drag.startY);
            canvas.repaint();
        }
    }

    @Override public void mouseReleased(MouseEvent e) {
        int button = e.getButton();
        if (captured.get(button)) {
            suppressClick.set(button);
            captured.clear(button);
            e.consume();
            if (button == MouseEvent.BUTTON1 && drag != null) finishDrag(e);
            track(e);
        } else if (nativeMouse) canvas.mouseReleased(e);
    }

    @Override public void mouseClicked(MouseEvent e) {
        if (suppressClick.get(e.getButton())) {
            suppressClick.clear(e.getButton());
            e.consume();
        } else if (nativeMouse) canvas.mouseClicked(e);
    }

    @Override public void mouseMoved(MouseEvent e) {
        restoreCursor();
        if (nativeMotion) canvas.mouseMoved(e);
        track(e);
    }

    @Override public void mouseEntered(MouseEvent e) {
        if (nativeMouse) canvas.mouseEntered(e);
        track(e);
    }

    @Override public void mouseExited(MouseEvent e) {
        pointer = null;
        restoreCursor();
        if (nativeMouse) canvas.mouseExited(e);
    }
}
