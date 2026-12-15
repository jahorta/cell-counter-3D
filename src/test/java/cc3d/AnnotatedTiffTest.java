package cc3d;

import cc3d.model.Category;
import ij.*;
import ij.process.LUT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.awt.Color;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AnnotatedTiffTest {
    final Category tag = new Category("a","Red", Category.Type.PLAIN, Color.RED);

    @Test void exportsStackAndCurrentSliceWithoutTouchingSource(@TempDir Path dir) throws Exception {
        var image = IJ.createImage("Source", "8-bit black", 20, 20, 3);
        image.setZ(2);
        var s = new Session(image, List.of(tag));
        s.place(10, 10, 2, 1);
        var overlay = image.getOverlay();
        for (boolean stack : new boolean[]{false,true}) {
            var path = dir.resolve(stack + ".tif");
            new AnnotatedTiff(image,s.store,stack,0,false).write(path);
            var copy = IJ.openImage(path.toString());
            assertEquals(stack ? 3 : 1,copy.getStackSize());
            assertEquals(24,copy.getBitDepth());
            assertEquals(0xff0000,copy.getStack().getProcessor(stack ? 2 : 1).get(10,10) & 0xffffff);
            if (stack) assertEquals(0,copy.getProcessor().get(10,10) & 0xffffff);
            assertEquals(2,image.getZ());
            assertSame(overlay,image.getOverlay());
            assertEquals(0,image.getProcessor().get(10,10));
        }
    }

    @Test void compositeUsesCurrentFrameAndChannelColors() {
        var base = IJ.createImage("Source","8-bit black",20,20,8);
        base.setDimensions(2,2,2);
        var image = new CompositeImage(base, CompositeImage.COMPOSITE);
        image.setChannelLut(LUT.createLutFromColor(Color.GREEN), 2);
        image.getStack().getProcessor(8).set(4,4,255);
        image.setPosition(1,1,2);
        var s = new Session(image,List.of(tag));
        var copy = new AnnotatedTiff(image,s.store,true,2,false);
        assertEquals(0x00ff00,copy.getProcessor(2).get(4,4) & 0xffffff);
        assertEquals(0,copy.getProcessor(1).get(4,4) & 0xffffff);
        assertEquals(1,image.getC());
        assertEquals(1,image.getZ());
        assertEquals(2,image.getT());
    }
}
