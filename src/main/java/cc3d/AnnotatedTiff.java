package cc3d;

import cc3d.model.MarkerStore;
import cc3d.render.MarkerLayer;
import ij.*;
import ij.io.FileInfo;
import ij.io.TiffEncoder;
import ij.process.ColorProcessor;
import ij.process.ImageProcessor;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Locale;

/** Stream one annotated RGB plane at a time. Never navigate or flatten the user's image. */
final class AnnotatedTiff extends VirtualStack {
    private final ImagePlus source;
    private final MarkerStore store;
    private final int channel, frame, first, planes, radius;
    private final boolean all;

    AnnotatedTiff(ImagePlus source, MarkerStore store, boolean stack, int radius, boolean all) {
        super(source.getWidth(), source.getHeight());
        this.source = source;
        this.store = store;
        this.radius = radius;
        this.all = all;
        channel = source.getC();
        frame = source.getT();
        first = stack ? 1 : source.getZ();
        planes = stack ? source.getNSlices() : 1;
    }

    @Override public int getSize() { return planes; }
    @Override public int size() { return planes; }

    private Image display(int z) {
        ImageStack stack = source.getStack();
        if (source instanceof CompositeImage composite && source.getNChannels() > 1) {
            var channels = new ImageStack(getWidth(), getHeight());
            for (int c = 1; c <= source.getNChannels(); c++) {
                channels.addSlice(stack.getProcessor(source.getStackIndex(c, z, frame)).duplicate());
            }
            var plane = new ImagePlus("", channels);
            plane.setDimensions(channels.size(), 1, 1);
            var copy = new CompositeImage(plane, composite.getMode());
            copy.copyLuts(composite);
            copy.setPosition(channel, 1, 1);
            boolean[] active = composite.getActiveChannels();
            System.arraycopy(active, 0, copy.getActiveChannels(), 0, active.length);
            copy.updateImage();
            return copy.getImage();
        }
        ImageProcessor ip = stack.getProcessor(source.getStackIndex(channel, z, frame)).duplicate();
        if (!(ip instanceof ColorProcessor)) {
            ip.setColorModel(source.getProcessor().getColorModel());
            ip.setMinAndMax(source.getDisplayRangeMin(), source.getDisplayRangeMax());
        }
        return ip.createImage();
    }

    @Override public ImageProcessor getProcessor(int index) {
        int z = first + index - 1;
        var image = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.drawImage(display(z), 0, 0, null);
            MarkerLayer.paintPlane(g, store, z, radius, all);
        } finally {
            g.dispose();
        }
        return new ColorProcessor(image);
    }

    void write(Path path) throws IOException {
        var original = source.getOriginalFileInfo();
        if (original != null && original.directory != null && original.fileName != null && Files.exists(path)) {
            Path input = Path.of(original.directory, original.fileName);
            if (Files.exists(input) && Files.isSameFile(path, input)) throw new IOException("Choose a new file for the copy.");
        }
        var info = new FileInfo();
        info.width = getWidth();
        info.height = getHeight();
        info.fileType = FileInfo.RGB;
        info.nImages = planes;
        info.description = "ImageJ=" + IJ.getVersion() + "\nimages=" + planes + "\nslices=" + planes + "\n";
        if (planes == 1) info.pixels = getProcessor(1).getPixels();
        else info.virtualStack = this;
        Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), ".cc3d-", ".tif");
        try {
            try (var out = new BufferedOutputStream(Files.newOutputStream(temp))) {
                new TiffEncoder(info).write(out);
            }
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static boolean export(JFrame owner, Session session, int radius, boolean all) {
        var source = session.image;
        int answer = JOptionPane.showOptionDialog(owner,
                "RGB copy of the current channel display and timepoint with visible category rings.",
                "Annotated TIFF", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                new String[]{"Current slice", "Entire Z-stack", "Cancel"}, "Current slice");
        if (answer != 0 && answer != 1) return false;
        var chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("TIFF", "tif", "tiff"));
        chooser.setSelectedFile(new java.io.File("annotated.tif"));
        if (chooser.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return false;
        String filename = chooser.getSelectedFile().getAbsolutePath();
        Path path = Path.of(filename.toLowerCase(Locale.ROOT).matches(".*\\.tiff?") ? filename : filename + ".tif");
        if (Files.exists(path) && JOptionPane.showConfirmDialog(owner, "Replace " + path.getFileName() + "?",
                "Export TIFF", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return false;
        if (source.getWindow() == null || !Arrays.equals(source.getDimensions(), session.dimensions) || !source.lockSilently()) {
            JOptionPane.showMessageDialog(owner, "The source is busy, closed or has changed dimensions.");
            return false;
        }
        try {
            String snapshot = AnnotationText.snapshot(session);
            return Boolean.TRUE.equals(FileTask.run(owner, "Export annotated TIFF", () -> {
                var store = NativeFile.read(snapshot, session.dimensions).store();
                new AnnotatedTiff(source, store, answer == 1, radius, all).write(path);
                return true;
            }));
        } finally {
            source.unlock();
        }
    }
}
