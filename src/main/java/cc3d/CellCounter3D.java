package cc3d;

import ij.IJ;
import ij.plugin.PlugIn;

/** Fiji entry point for the foundation build. */
public final class CellCounter3D implements PlugIn {
    @Override
    public void run(String argument) {
        IJ.showStatus("Cell Counter 3D loaded. Annotation controls are still in development.");
    }
}
