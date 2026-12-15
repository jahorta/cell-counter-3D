package cc3d;

import ij.plugin.PlugIn;

import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;

public final class CellCounter3D implements PlugIn {
    private static CounterPanel panel;

    @Override public void run(String argument) {
        if (GraphicsEnvironment.isHeadless()) return;
        EventQueue.invokeLater(() -> {
            if (panel == null) panel = new CounterPanel(() -> panel = null);
            panel.setVisible(true);
            panel.toFront();
        });
    }
}
