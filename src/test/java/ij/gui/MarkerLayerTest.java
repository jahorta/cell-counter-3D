package ij.gui;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import cc3d.render.MarkerLayer;
import ij.ImagePlus;
import ij.ImageStack;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/** In ij.gui to exercise ImageCanvas.drawOverlay on an offscreen surface. */
class MarkerLayerTest {
    private static final class Stack extends ImagePlus {
        private final ImageCanvas canvas;

        Stack() {
            super("Test", ImageStack.create(100, 100, 36, 8));
            setDimensions(2, 9, 2);
            canvas = new ImageCanvas(this);
        }

        @Override public ImageCanvas getCanvas() { return canvas; }
    }

    private final Stack image = new Stack();
    private final MarkerStore store = new MarkerStore(100, 100, 9);

    private MarkerLayer attach() {
        store.addCategory(new Category("n", "Nucleus", Category.Type.PLAIN, Color.CYAN));
        store.addCategory(new Category("g", "GFP+", Category.Type.PLAIN, Color.GREEN));
        store.addCategory(new Category("p", "Puncta", Category.Type.INTEGER, Color.ORANGE));
        store.add(30, 40, 5);
        store.assign(1, "n");
        store.setValue(1, "p", 0);
        image.setPosition(1, 5, 1);
        return MarkerLayer.attach(image, store);
    }

    private BufferedImage paint() {
        var result = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        try {
            image.canvas.drawOverlay(g);
            return result;
        } finally {
            g.dispose();
        }
    }

    @Test void cachedRingsMatchUnclippedOvalsAndExportAtImageEdges() {
        MarkerLayer layer = attach();
        for (int i = 0; i < 17; i++) {
            String key = "tag" + i;
            store.addCategory(new Category(key, key, Category.Type.PLAIN, Color.MAGENTA));
            if (i % 2 == 0) store.assign(1, key);
        }
        store.move(1,50,50,5);
        layer.setVisibility(0,true,false);
        for (int z : new int[]{5,6,5}) {
            image.setPosition(1,z,1);
            BufferedImage actual = paint();
            var direct = new BufferedImage(200,200,BufferedImage.TYPE_INT_ARGB);
            var g = direct.createGraphics();
            // Rasterize full circles before clipping. AWT approximates partially clipped arcs differently.
            g.translate(30,30);
            g.setStroke(Roi.onePixelWide);
            int radius = 2;
            for (var c : store.visibleCategories()) {
                g.setColor(store.assigned(1,c.id()) ? c.color() : Color.BLACK);
                g.drawOval(50-radius,50-radius,2*radius,2*radius);
                if (radius == 2 && z == 5) g.fillOval(48,48,4,4);
                radius += 3;
            }
            g.dispose();
            var export = new BufferedImage(100,100,BufferedImage.TYPE_INT_ARGB);
            g = export.createGraphics();
            MarkerLayer.paintPlane(g,store,z,0,true);
            g.dispose();
            for (int y = 0; y < 100; y++) for (int x = 0; x < 100; x++) {
                assertEquals(direct.getRGB(x+30,y+30),actual.getRGB(x,y));
                assertEquals(actual.getRGB(x,y),export.getRGB(x,y));
            }
            store.clear(1,"tag0");
            store.assign(1,"g");
        }
    }

    @Test void dimmedMarkersRemainInspectableWhileHiddenOnesCannotBeHit() {
        var layer = attach();
        layer.review(MarkerLayer.Nonmatches.DIM, id -> false);
        int alpha = paint().getRGB(30,40) >>> 24;
        assertTrue(alpha > 0 && alpha < 255);
        assertEquals(1, layer.hit(image.canvas,30,40,5));
        layer.review(MarkerLayer.Nonmatches.HIDE, id -> false);
        assertEquals(0, paint().getRGB(30,40));
        assertEquals(0, layer.hit(image.canvas,30,40,5));
        assertEquals(1, store.count("p"));
    }

    @Test
    void fixedScreenRingsAlignToPixelCentersAcrossZoomAndPan() {
        attach();
        image.canvas.setSourceRect(new Rectangle(10, 20, 50, 50));
        for (double zoom : new double[]{0.5, 1, 2, 4}) {
            image.canvas.setMagnification(zoom);
            int center = (int) (20.5 * zoom);
            var pixels = paint();
            assertEquals(Color.CYAN.getRGB(), pixels.getRGB(center, center));
            for (int side : new int[]{1, -1}) {
                for (int r = 2; r <= 9; r++) {
                    int expected = switch (r) {
                        case 2 -> Color.CYAN.getRGB();
                        case 5 -> Color.BLACK.getRGB();
                        case 8 -> Color.ORANGE.getRGB();
                        default -> 0;
                    };
                    assertEquals(expected, pixels.getRGB(center + side * r, center), "radius " + r);
                }
            }
        }
    }

    @Test
    void logicalZAndThickSliceBoundariesAcrossChannelsAndFrames() {
        var layer = attach();
        for (int z = 1; z <= 9; z++) {
            image.setPosition(2, z, 2);
            boolean near = z >= 3 && z <= 7;
            layer.setVisibility(2, false, false);
            assertEquals(near ? Color.CYAN.getRGB() : 0, paint().getRGB(32, 40));
            layer.setVisibility(2, true, false);
            var all = paint();
            assertEquals(near ? Color.CYAN.getRGB() : 0, all.getRGB(30, 40));
            assertEquals(Color.CYAN.getRGB(), all.getRGB(32, 40));
            assertEquals(Color.ORANGE.getRGB(), all.getRGB(38, 40));
        }
    }

    @Test
    void reflectsEditsVisibilityAndSelectionWithoutReattaching() {
        var layer = attach();
        store.assign(1, "g");
        assertEquals(Color.GREEN.getRGB(), paint().getRGB(35, 40));
        store.updateCategory(new Category("g", "GFP+", Category.Type.PLAIN, Color.GREEN, false, java.util.List.of()));
        layer.select(1, Color.MAGENTA);
        var selected = paint();
        assertEquals(Color.ORANGE.getRGB(), selected.getRGB(35, 40));
        assertEquals(Color.MAGENTA.getRGB(), selected.getRGB(38, 48));
        store.move(1, 60, 40, 5);
        assertEquals(0, paint().getRGB(30, 40));
        assertEquals(Color.CYAN.getRGB(), paint().getRGB(60, 40));
        layer.setVisibility(2, false, true);
        assertEquals(0, paint().getRGB(60, 40));
        layer.detach(image);
        assertNull(image.getOverlay());
    }

    @Test
    void respectsHiddenOverlayAndRemovesOnlyItsOwnRoi() {
        var original = new Roi(0, 0, 100, 100);
        var overlay = new Overlay(original);
        image.setOverlay(overlay);
        image.setHideOverlay(true);
        var layer = attach();
        assertTrue(image.getHideOverlay());
        assertEquals(0, paint().getRGB(30, 40));
        assertFalse(layer.contains(30, 40));
        image.setHideOverlay(false);
        assertEquals(Color.CYAN.getRGB(), paint().getRGB(30, 40));
        assertEquals(0, image.getProcessor().getPixel(30, 40));
        layer.detach(image);
        layer.detach(image);
        assertSame(overlay, image.getOverlay());
        assertEquals(1, overlay.size());
        assertSame(original, overlay.get(0));
    }
}
