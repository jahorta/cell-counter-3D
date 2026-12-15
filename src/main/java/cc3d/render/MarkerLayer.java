package cc3d.render;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import ij.ImagePlus;
import ij.gui.ImageCanvas;
import ij.gui.Overlay;
import ij.gui.Roi;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.stream.IntStream;
import java.util.Objects;

/** One transient ImageJ overlay ROI for all markers. Mutate on the AWT event thread. */
public final class MarkerLayer extends Roi {
    private static final int CENTER_RADIUS = 2;
    private static final int RING_STEP = 3;
    private MarkerStore store;
    private transient RingTile tile;
    private final int depth;
    private final boolean createdOverlay;
    private int radius = 2;
    private boolean showAll;
    private boolean hidden;
    public enum Nonmatches { SHOW, DIM, HIDE }
    private Nonmatches nonmatches = Nonmatches.SHOW;
    private java.util.function.IntPredicate matches = id -> true;

    public void review(Nonmatches mode, java.util.function.IntPredicate test) {
        nonmatches = mode;
        matches = test;
    }
    private int selected;
    private int moving, moveDX, moveDY;
    private int inputX, inputY, inputZ;
    private String input;

    public void preview(int x, int y, int z, String text) {
        inputX = x;
        inputY = y;
        inputZ = z;
        input = text;
    }

    /** Transient screen displacement. The store keeps the original coordinates until release. */
    public void previewMove(int id, int dx, int dy) {
        moving = id;
        moveDX = dx;
        moveDY = dy;
    }

    public int hit(ImageCanvas canvas, int x, int y, int z) {
        if (hidden || z < 1 || z > depth || store.visibleCategories().isEmpty()) return 0;
        int tolerance = CENTER_RADIUS + RING_STEP * store.visibleCategories().size();
        // Hover runs on every Shift-move. Visit indexed slices without copying the whole stack.
        class Nearest {
            double best = (double) tolerance * tolerance;
            int id;
            void check(MarkerStore.Marker m) {
                if (nonmatches == Nonmatches.HIDE && !matches.test(m.id())) return;
                double dx = canvas.screenXD(m.x() + 0.5) - x;
                double dy = canvas.screenYD(m.y() + 0.5) - y;
                double distance = dx * dx + dy * dy;
                if (distance < best || (distance == best && (id == 0 || m.id() < id))) {
                    best = distance;
                    id = m.id();
                }
            }
        }
        var nearest = new Nearest();
        store.forEachNear(z, showAll ? depth : radius, nearest::check);
        return nearest.id;
    }
    private Color highlight = Color.WHITE;

    private MarkerLayer(ImagePlus image, MarkerStore store, boolean createdOverlay) {
        super(0, 0, image.getWidth(), image.getHeight());
        this.store = Objects.requireNonNull(store);
        this.depth = image.getNSlices();
        this.createdOverlay = createdOverlay;
        setIsCursor(true); // Suppress ImageJ's automatic ROI number.
    }

    public static MarkerLayer attach(ImagePlus image, MarkerStore store) {
        Overlay overlay = image.getOverlay();
        MarkerLayer layer = new MarkerLayer(image, store, overlay == null);
        if (overlay == null) {
            boolean hidden = image.getHideOverlay();
            image.setOverlay(new Overlay(layer));
            if (hidden) image.setHideOverlay(true);
        } else {
            overlay.add(layer);
            image.draw();
        }
        return layer;
    }

    public void detach(ImagePlus image) {
        Overlay overlay = image.getOverlay();
        if (overlay == null) return;
        // Roi.equals compares geometry and could remove a user's full-image ROI.
        for (int i = 0; i < overlay.size(); i++) {
            if (overlay.get(i) != this) continue;
            overlay.remove(i);
            if (createdOverlay && overlay.size() == 0) {
                boolean wasHidden = image.getHideOverlay();
                image.setOverlay((Overlay) null);
                if (wasHidden) image.setHideOverlay(true);
            }
            image.draw();
            return;
        }
    }

    public void setVisibility(int radius, boolean showAll, boolean hidden) {
        if (radius < 0) throw new IllegalArgumentException("Negative slice radius");
        this.radius = radius;
        this.showAll = showAll;
        this.hidden = hidden;
    }

    public void select(int id, Color color) {
        selected = id;
        highlight = Objects.requireNonNull(color);
    }

    public void replaceStore(MarkerStore replacement) {
        store = Objects.requireNonNull(replacement);
        selected = 0;
        moving = 0;
        input = null;
    }

    @Override public boolean contains(int x, int y) { return false; }
    @Override public boolean containsPoint(double x, double y) { return false; }

    @Override
    public void drawOverlay(Graphics graphics) {
        // ImageCanvas supplies imp and ic only for the duration of this callback.
        if (hidden || ic == null || store.visibleCategories().isEmpty()) return;
        int z = imp.getZ();
        if (z < 1 || z > depth) return;
        ImageCanvas canvas = ic;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setStroke(Roi.onePixelWide);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            int outer = CENTER_RADIUS + RING_STEP * (store.visibleCategories().size() - 1);
            store.forEachNear(z, showAll ? depth : radius, marker -> {
                if (marker.id() == moving) return;
                // Integer coordinates identify pixels. Anchor at the pixel center even at high zoom.
                int x = canvas.screenXD(marker.x() + 0.5);
                int y = canvas.screenYD(marker.y() + 0.5);
                int extent = outer + 4;
                if (!g.hitClip(x - extent, y - extent, 2 * extent + 1, 2 * extent + 1)) return;
                boolean filled = Math.abs(marker.z() - z) <= radius;
                drawMarker(g, marker.id(), x, y, filled);
            });
            if (moving != 0) {
                var marker = store.marker(moving);
                boolean near = Math.abs(marker.z() - z) <= radius;
                if (showAll || near) {
                    drawMarker(g, moving, canvas.screenXD(marker.x() + 0.5) + moveDX,
                            canvas.screenYD(marker.y() + 0.5) + moveDY, near);
                }
            }
            if (input != null && inputZ == z) {
                int x = canvas.screenXD(inputX + 0.5), y = canvas.screenYD(inputY + 0.5);
                int w = g.getFontMetrics().stringWidth(input) + 8;
                int left = Math.max(0, Math.min(x + 8, canvas.getWidth() - w));
                int top = Math.max(0, Math.min(y - 10, canvas.getHeight() - 20));
                g.setColor(Color.BLACK);
                g.fillRect(left, top, w, 20);
                g.setColor(Color.WHITE);
                g.drawString(input, left + 4, top + 15);
                g.drawOval(x - 3, y - 3, 6, 6);
            }
        } finally {
            g.dispose();
        }
    }

    private void drawMarker(Graphics2D g, int id, int x, int y, boolean filled) {
        Composite previous = g.getComposite();
        if (nonmatches != Nonmatches.SHOW && !matches.test(id)) {
            if (nonmatches == Nonmatches.HIDE) return;
            g.setComposite(AlphaComposite.SrcOver.derive(0.25f));
        }
        int count = store.visibleCategories().size();
        if (count <= RingTile.MAX_RINGS) {
            if (tile == null || tile.rings.length != count) tile = new RingTile(count);
            tile.draw(g, store, id, x, y, filled);
        } else drawRings(g, store, id, x, y, filled);
        if (previous != g.getComposite()) g.setComposite(previous);
        if (id == selected) {
            int r = CENTER_RADIUS + RING_STEP * store.visibleCategories().size();
            g.setColor(highlight);
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dy = -1; dy <= 1; dy += 2) {
                    int cx = x + dx * r;
                    int cy = y + dy * r;
                    g.drawLine(cx, cy, cx - 3 * dx, cy);
                    g.drawLine(cx, cy, cx, cy - 3 * dy);
                }
            }
        }
    }

    /** Render committed annotations in source pixel coordinates, without editor decorations. */
    public static void paintPlane(Graphics2D g, MarkerStore store, int z, int radius, boolean all) {
        g.setStroke(Roi.onePixelWide);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        int count = store.visibleCategories().size();
        if (count == 0) return;
        RingTile tile = count <= RingTile.MAX_RINGS ? new RingTile(count) : null;
        store.forEachNear(z, all ? Integer.MAX_VALUE : radius, m -> {
            boolean filled = Math.abs(m.z() - z) <= radius;
            if (tile == null) drawRings(g, store, m.id(), m.x(), m.y(), filled);
            else tile.draw(g, store, m.id(), m.x(), m.y(), filled);
        });
    }

    // Cache only geometry. Each marker supplies fresh colors, including after undo or reordering.
    // Reuse a single small ARGB tile instead of rasterizing every oval on every repaint.
    private static final class RingTile {
        static final int MAX_RINGS = 48;
        final BufferedImage image;
        final int center;
        final int[] pixels;
        final int[][] rings;
        final int[] interior;

        RingTile(int count) {
            center = CENTER_RADIUS + RING_STEP * (count - 1);
            image = new BufferedImage(2 * center + 1, 2 * center + 1, BufferedImage.TYPE_INT_ARGB);
            pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            rings = new int[count][];
            Graphics2D pen = image.createGraphics();
            try {
                pen.setStroke(Roi.onePixelWide);
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
                pen.setColor(Color.WHITE);
                pen.fillOval(center - CENTER_RADIUS, center - CENTER_RADIUS, 2 * CENTER_RADIUS, 2 * CENTER_RADIUS);
                for (int i = 0; i < count; i++) {
                    int r = CENTER_RADIUS + RING_STEP * i;
                    pen.setColor(new Color(i));
                    pen.drawOval(center - r, center - r, 2 * r, 2 * r);
                }
            } finally {
                pen.dispose();
            }
            interior = indices(Color.WHITE.getRGB());
            for (int i = 0; i < count; i++) rings[i] = indices(new Color(i).getRGB());
        }

        private int[] indices(int color) {
            return IntStream.range(0, pixels.length).filter(i -> pixels[i] == color).toArray();
        }

        void draw(Graphics2D g, MarkerStore store, int id, int x, int y, boolean filled) {
            var categories = store.visibleCategories();
            for (int i = 0; i < rings.length; i++) {
                int rgb = color(store, id, categories.get(i)).getRGB();
                for (int index : rings[i]) pixels[index] = rgb;
                if (i == 0) for (int index : interior) pixels[index] = filled ? rgb : 0;
            }
            g.drawImage(image, x - center, y - center, null);
        }
    }

    private static Color color(MarkerStore store, int id, Category c) {
        if (!store.assigned(id, c.id())) return Color.BLACK;
        return c.gradient() != null || c.type() == Category.Type.CATEGORICAL
                ? c.colorFor(store.value(id, c.id()).orElseThrow()) : c.color();
    }

    private static void drawRings(Graphics2D g, MarkerStore store, int id, int x, int y, boolean filled) {
        var categories = store.visibleCategories();
        int r = CENTER_RADIUS;
        for (int i = 0; i < categories.size(); i++, r += RING_STEP) {
            g.setColor(color(store, id, categories.get(i)));
            // drawOval includes both endpoints, giving diameters of 5, 11, 17, ...
            g.drawOval(x - r, y - r, 2 * r, 2 * r);
            if (i == 0 && filled) g.fillOval(x - r, y - r, 2 * r, 2 * r);
        }
    }
}
