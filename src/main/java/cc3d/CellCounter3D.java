package cc3d;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import cc3d.render.MarkerLayer;
import ij.IJ;
import ij.ImagePlus;
import ij.WindowManager;
import ij.plugin.PlugIn;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Random;

/** Temporary controls for exercising the renderer on an open image. */
public final class CellCounter3D implements PlugIn {
    @Override
    public void run(String argument) {
        ImagePlus image = WindowManager.getCurrentImage();
        if (image == null || image.getWindow() == null) {
            IJ.showStatus("Cell Counter 3D preview requires an open image.");
            return;
        }
        EventQueue.invokeLater(() -> {
            if (image.getWindow() == null) return;
            for (Window window : image.getWindow().getOwnedWindows()) {
                if (window instanceof Preview preview && preview.isDisplayable()) {
                    preview.toFront();
                    return;
                }
            }
            new Preview(image).setVisible(true);
        });
    }

    private static final class Preview extends JDialog {
        private final ImagePlus image;
        private final JSpinner radius = new JSpinner(new SpinnerNumberModel(2, 0, Integer.MAX_VALUE, 1));
        private final JCheckBox showAll = new JCheckBox("Show on all slices");
        private final JCheckBox hide = new JCheckBox("Hide preview");
        private final JComboBox<Integer> count = new JComboBox<>(new Integer[]{12, 100, 1000, 3000});
        private MarkerLayer layer;
        private Color highlight = Color.WHITE;

        Preview(ImagePlus image) {
            super(image.getWindow(), "Cell Counter 3D preview", false);
            this.image = image;
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
            panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            panel.add(new JLabel("Simulated markers on " + image.getShortTitle()));
            panel.add(row("Markers", count));
            panel.add(row("Z radius ±", radius));
            panel.add(showAll);
            panel.add(hide);
            JButton color = new JButton("Selection color…");
            color.addActionListener(e -> {
                Color next = JColorChooser.showDialog(this, "Selection color", highlight);
                if (next != null) {
                    highlight = next;
                    refresh();
                }
            });
            panel.add(color);
            JButton close = new JButton("Remove preview");
            close.addActionListener(e -> dispose());
            panel.add(close);
            setContentPane(panel);
            pack();
            setLocationRelativeTo(image.getWindow());
            count.addActionListener(e -> generate());
            radius.addChangeListener(e -> refresh());
            showAll.addActionListener(e -> refresh());
            hide.addActionListener(e -> refresh());
            addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent e) {
                    layer.detach(image);
                }
            });
            generate();
        }

        private JPanel row(String label, JComponent control) {
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.add(new JLabel(label), BorderLayout.WEST);
            row.add(control, BorderLayout.CENTER);
            return row;
        }

        private void generate() {
            if (layer != null) layer.detach(image);
            layer = MarkerLayer.attach(image, sample(image, (int) count.getSelectedItem()));
            refresh();
        }

        private void refresh() {
            layer.select(1, highlight);
            layer.setVisibility((int) radius.getValue(), showAll.isSelected(), hide.isSelected());
            image.draw();
        }
    }

    static MarkerStore sample(ImagePlus image, int count) {
        int width = image.getWidth(), height = image.getHeight(), depth = image.getNSlices();
        MarkerStore store = new MarkerStore(width, height, depth);
        store.addCategory(new Category("n", "Nucleus", Category.Type.PLAIN, Color.CYAN));
        store.addCategory(new Category("g", "GFP+", Category.Type.PLAIN, Color.GREEN));
        store.addCategory(new Category("p", "Puncta", Category.Type.INTEGER, Color.ORANGE));
        Random random = new Random(42);
        for (int i = 0; i < count; i++) {
            int x = i == 0 ? width / 2 : random.nextInt(width);
            int y = i == 0 ? height / 2 : random.nextInt(height);
            int z = i < 4 ? image.getZ() : 1 + random.nextInt(depth);
            int id = store.add(x, y, z).id();
            store.assign(id, "n");
            if (i % 2 == 0) store.assign(id, "g");
            if (i % 3 != 2) store.setValue(id, "p", i % 10);
        }
        return store;
    }
}
