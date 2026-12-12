package cc3d;

import ij.ImagePlus;
import ij.gui.Toolbar;
import ij.plugin.tool.PlugInTool;

import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;

/** ImageJ invokes these mouse callbacks only while the counting tool is active. */
public final class CellCounter3D extends PlugInTool {
    private static CounterPanel panel;

    @Override public String getToolName() { return "Cell Counter 3D Tool"; }
    @Override public String getToolIcon() { return "C037O11ddO5588C0aaF6633"; }

    @Override public void run(String argument) {
        if (GraphicsEnvironment.isHeadless()) return;
        EventQueue.invokeLater(() -> {
            if (panel == null) panel = new CounterPanel(() -> panel = null);
            panel.setVisible(true);
            panel.toFront();
            activate();
        });
    }

    static void activate() {
        Toolbar bar = Toolbar.getInstance();
        if (bar != null && !bar.setTool("Cell Counter 3D Tool")) {
            Toolbar.addPlugInTool(new CellCounter3D());
        }
    }

    @Override public void mousePressed(ImagePlus image, MouseEvent event) {
        event.consume();
        if (panel != null) panel.press(image, event);
    }

    @Override public void mouseReleased(ImagePlus image, MouseEvent event) {
        event.consume();
        if (panel != null) panel.release(image, event);
    }
}
