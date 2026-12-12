package cc3d;

import cc3d.model.Category;
import cc3d.model.MarkerStore.Marker;
import ij.ImagePlus;
import ij.WindowManager;
import ij.gui.ImageCanvas;
import ij.gui.Toolbar;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

final class CounterPanel extends JFrame implements KeyEventDispatcher {
    private Session current;
    private final List<Session> sessions = new ArrayList<>();
    private final JComboBox<Session> images = new JComboBox<>();
    private final JToggleButton edit = new JToggleButton("Edit");
    private final JButton save = button("Save", () -> save(current));
    private final JButton undo = button("Undo", () -> history(true));
    private final JButton redo = button("Redo", () -> history(false));
    private final JLabel status = new JLabel("Activate an image and click Initialize");
    private final JLabel total = new JLabel("0 markers");
    private final JLabel position = new JLabel("—", SwingConstants.CENTER);
    private final JTextArea reference = new JTextArea();
    private final JComboBox<String> filter = new JComboBox<>();
    private final JComboBox<String> condition = new JComboBox<>(new String[]{"Assigned", "Unassigned"});
    private final JCheckBox all = new JCheckBox("All slices");
    private final JCheckBox hidden = new JCheckBox("Hide markers");
    private final JSpinner radius = new JSpinner(new SpinnerNumberModel(2, 0, 99999, 1));
    private final CategoryList categories = new CategoryList(this::categoryChanged);
    private final JPanel controls = new JPanel();
    private final JPanel extra = new JPanel();
    private Color bracket = Color.WHITE;
    private boolean refreshing;
    private int dragging;
    private Pending pending;
    private String digits = "";
    private record Pending(int x, int y, int z, boolean placement) {}

    // ImageJ normally receives wheel events by propagation to the image window.
    // Forward everything except Alt-wheel on an active numeric target.
    private final MouseWheelListener wheel = e -> {
        ImageCanvas canvas = (ImageCanvas) e.getComponent();
        if (current != null && current.image.getCanvas() == canvas && e.isAltDown()
                && Toolbar.getPlugInTool() instanceof CellCounter3D
                && current.active() != null && current.active().type() != Category.Type.PLAIN
                && (pending != null || (edit.isSelected() && current.selected != 0))) {
            increment(-e.getWheelRotation());
            e.consume();
        } else if (canvas.getParent() != null) {
            Container parent = canvas.getParent();
            parent.dispatchEvent(SwingUtilities.convertMouseEvent(canvas, e, parent));
        }
    };

    private final WindowAdapter windows = new WindowAdapter() {
        @Override public void windowActivated(WindowEvent e) {
            for (Session s : sessions) if (s.image.getWindow() == e.getWindow()) activate(s);
        }
        @Override public void windowClosed(WindowEvent e) {
            for (Session s : List.copyOf(sessions)) {
                if (s.image.getWindow() != null) continue;
                if (s == current) cancelInput();
                if (!s.dirty) detach(s);
            }
            refresh();
        }
    };

    CounterPanel(Runnable closed) {
        super("Cell Counter 3D");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(0, 5));
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(7, 7, 7, 7));
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(row(button("Initialize", this::initialize), save));
        controls.add(images);
        images.addActionListener(e -> {
            if (refreshing || !(images.getSelectedItem() instanceof Session s)) return;
            activate(s);
            if (s.image.getWindow() != null) {
                WindowManager.setCurrentWindow(s.image.getWindow());
                s.image.getWindow().toFront();
            }
        });
        var add = new JToggleButton("Add / Remove", true);
        var modes = new ButtonGroup();
        modes.add(add);
        modes.add(edit);
        add.addActionListener(e -> changeMode());
        edit.addActionListener(e -> changeMode());
        controls.add(row(add, edit));
        controls.add(row(total, button("+ Category", () -> categories.edit(null))));
        add(controls, BorderLayout.NORTH);
        add(new JScrollPane(categories), BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        reference.setEditable(false);
        reference.setLineWrap(true);
        reference.setWrapStyleWord(true);
        reference.setBackground(bottom.getBackground());
        bottom.add(reference);
        bottom.add(row(button("Previous", () -> step(false)), position, button("Next", () -> step(true))));
        bottom.add(row(undo, redo, button("Clear tag", () -> {
            if (current != null && edit.isSelected()) {
                cancelInput();
                current.apply(null);
                refresh();
            }
        })));
        extra.setLayout(new BoxLayout(extra, BoxLayout.Y_AXIS));
        filter.addActionListener(e -> filterChanged());
        condition.addActionListener(e -> filterChanged());
        extra.add(row(filter, condition));
        extra.add(row(new JLabel("Z radius ±"), radius, all));
        extra.add(row(hidden, button("Brackets…", () -> {
            Color value = JColorChooser.showDialog(this, "Selection brackets", bracket);
            if (value != null) bracket = value;
            draw();
        })));
        radius.addChangeListener(e -> draw());
        all.addActionListener(e -> draw());
        hidden.addActionListener(e -> draw());
        bottom.add(extra);
        var compact = new JCheckBox("Compact");
        compact.addActionListener(e -> {
            int delta = extra.getPreferredSize().height;
            extra.setVisible(!compact.isSelected());
            setSize(getWidth(), getHeight() + (compact.isSelected() ? -delta : delta));
        });
        var top = new JCheckBox("On top");
        top.addActionListener(e -> setAlwaysOnTop(top.isSelected()));
        bottom.add(row(compact, top));
        bottom.add(status);
        add(bottom, BorderLayout.SOUTH);
        setSize(310, 530);
        setLocationByPlatform(true);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                for (Session s : sessions) {
                    if (!s.dirty) continue;
                    int answer = JOptionPane.showOptionDialog(CounterPanel.this, "Save changes to " + s.title + "?",
                            "Unsaved annotations", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                            null, new String[]{"Save", "Discard", "Cancel"}, "Save");
                    if (answer != 1 && (answer != 0 || !save(s))) return;
                }
                dispose();
            }
            @Override public void windowClosed(WindowEvent event) {
                KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(CounterPanel.this);
                List.copyOf(sessions).forEach(CounterPanel.this::detach);
                if (Toolbar.getPlugInTool() instanceof CellCounter3D) Toolbar.getInstance().setTool(Toolbar.RECTANGLE);
                closed.run();
            }
        });
        refresh();
    }


    private static JButton button(String title, Runnable action) {
        JButton b = new JButton(title);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JPanel row(Component... components) {
        JPanel p = new JPanel(new GridLayout(1, components.length, 3, 0));
        for (Component component : components) p.add(component);
        return p;
    }

    private void initialize() {
        ImagePlus image = WindowManager.getCurrentImage();
        if (image == null || image.getWindow() == null) {
            status.setText("Open an image first");
            return;
        }
        CellCounter3D.activate();
        for (Session s : sessions) {
            if (s.image == image) {
                activate(s);
                return;
            }
        }
        Session s = new Session(image, current == null ? List.of() : current.store.categories());
        sessions.add(s);
        image.getWindow().addWindowListener(windows);
        image.getCanvas().addMouseWheelListener(wheel);
        activate(s);
    }

    private void detach(Session s) {
        if (s.image.getWindow() != null) {
            s.image.getWindow().removeWindowListener(windows);
            s.image.getCanvas().removeMouseWheelListener(wheel);
        }
        s.layer.detach(s.image);
        sessions.remove(s);
        if (current == s) {
            cancelInput();
            current = sessions.isEmpty() ? null : sessions.getFirst();
        }
    }

    private void activate(Session s) {
        if (s == current) return;
        cancelInput();
        s.activate(current == null ? null : current.category);
        current = s;
        refresh();
    }

    private void changeMode() {
        cancelInput();
        CellCounter3D.activate();
        if (current != null && edit.isSelected() && current.selected == 0) step(true);
        else refresh();
    }

    private void categoryChanged() {
        cancelInput();
        CellCounter3D.activate();
        refresh();
    }

    private void filterChanged() {
        if (refreshing || current == null) return;
        int index = filter.getSelectedIndex();
        current.filter = index <= 0 ? null : current.store.categories().get(index - 1).id();
        current.assigned = condition.getSelectedIndex() == 0;
        cancelInput();
        current.selected = 0;
        if (edit.isSelected()) step(true);
        else refresh();
    }

    private void refresh() {
        refreshing = true;
        try {
            images.setModel(new DefaultComboBoxModel<>(sessions.toArray(Session[]::new)));
            images.setSelectedItem(current);
            categories.update(current, edit.isSelected());
            save.setEnabled(current != null);
            undo.setEnabled(current != null && current.canUndo());
            redo.setEnabled(current != null && current.canRedo());
            filter.removeAllItems();
            filter.addItem("All markers");
            condition.setEnabled(current != null && current.filter != null);
            total.setText((current == null ? 0 : current.store.size()) + " markers");
            reference.setVisible(false);
            position.setText("—");
            if (current == null) {
                status.setText("Activate an image and click Initialize");
                return;
            }
            for (Category c : current.store.categories()) {
                filter.addItem(c.name());
                if (c.id().equals(current.filter)) filter.setSelectedIndex(filter.getItemCount() - 1);
            }
            condition.setSelectedIndex(current.assigned ? 0 : 1);
            Category c = current.active();
            if (c != null && c.type() == Category.Type.ORDINAL) {
                reference.setText(c.levels().stream().map(l -> l.id() + " " + l.label())
                        .collect(Collectors.joining("   ")));
                reference.setVisible(true);
            }
            var matches = current.matches();
            int i = current.selected == 0 ? -1 : matches.indexOf(current.store.marker(current.selected));
            position.setText((i < 0 ? "—" : i + 1) + " / " + matches.size());
            status.setText(current.image.getWindow() == null ? "Image closed • save annotations" :
                    c == null ? "Create your first category" : edit.isSelected() ?
                    "Click a marker to edit • Enter advances" : "Click to add • Alt-click to remove");
            draw();
        } finally {
            refreshing = false;
        }
    }

    private void draw() {
        for (Session s : sessions) {
            s.layer.setVisibility((int) radius.getValue(), all.isSelected(), hidden.isSelected());
            s.layer.select(s.selected, bracket);
            s.image.draw();
        }
    }

    private void history(boolean backwards) {
        if (current == null) return;
        cancelInput();
        current.history(backwards);
        refresh();
    }

    private void step(boolean forward) {
        if (current == null || !edit.isSelected()) return;
        cancelInput();
        boolean moved = current.step(forward);
        if (moved) center();
        refresh();
        if (!moved) status.setText(forward ? "End of review" : "Start of review");
    }

    private void center() {
        ImagePlus image = current.image;
        ImageCanvas canvas = image.getCanvas();
        if (canvas == null) return;
        Marker m = current.store.marker(current.selected);
        image.setZ(m.z());
        Rectangle view = new Rectangle(canvas.getSrcRect());
        view.setLocation(m.x() - view.width / 2, m.y() - view.height / 2);
        double zoom = canvas.getMagnification();
        canvas.setSourceRect(view);
        canvas.setMagnification(zoom);
    }

    private boolean save(Session s) {
        if (s == null) return false;
        if (s == current && pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value before saving.");
            return false;
        }
        var chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File(s.title + ".cc3dini"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return false;
        Path path = chooser.getSelectedFile().toPath();
        if (!path.toString().endsWith(".cc3dini")) path = Path.of(path + ".cc3dini");
        if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Replace " + path + "?",
                "Save annotations", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
        try {
            AnnotationText.save(path, s);
            s.dirty = false;
            refresh();
            status.setText("Saved " + path.getFileName());
            return true;
        } catch (IOException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Save failed", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    void press(ImagePlus image, MouseEvent event) {
        if (!SwingUtilities.isLeftMouseButton(event)) return;
        Session s = sessions.stream().filter(it -> it.image == image).findFirst().orElse(null);
        if (s == null) {
            status.setText("Click Initialize for this image");
            return;
        }
        activate(s);
        ImageCanvas canvas = image.getCanvas();
        if (pending != null && pending.placement()) {
            commit();
            return;
        }
        cancelInput();
        Category c = s.active();
        if (c == null || s.store.visibleCategories().isEmpty() || hidden.isSelected() || image.getHideOverlay()) {
            status.setText("Choose a category and show markers");
            return;
        }
        int hit = s.layer.hit(canvas, event.getX(), event.getY(), image.getZ());
        if (!edit.isSelected()) {
            if (event.isAltDown()) {
                if (hit != 0) s.delete(hit);
            } else {
                int x = canvas.offScreenX(event.getX()), y = canvas.offScreenY(event.getY());
                if (!valid(image, x, y)) return;
                if (c.type() == Category.Type.PLAIN) s.place(x, y, image.getZ(), 1);
                else {
                    pending = new Pending(x, y, image.getZ(), true);
                    preview();
                    return;
                }
            }
        } else if (hit != 0) {
            s.selected = hit;
            if (event.isShiftDown()) dragging = hit;
            else {
                center();
                if (event.isAltDown()) {
                    if (c.type() == Category.Type.PLAIN) s.apply(1);
                    else {
                        beginEdit();
                        refresh();
                        preview();
                        return;
                    }
                }
            }
        }
        refresh();
    }

    static boolean valid(ImagePlus image, int x, int y) {
        return x >= 0 && x < image.getWidth() && y >= 0 && y < image.getHeight();
    }

    void release(ImagePlus image, MouseEvent event) {
        if (current == null || image != current.image || dragging == 0) return;
        int x = image.getCanvas().offScreenX(event.getX()), y = image.getCanvas().offScreenY(event.getY());
        if (valid(image, x, y)) current.move(dragging, x, y);
        dragging = 0;
        refresh();
    }

    private void cancelInput() {
        if (pending != null) {
            current.layer.preview(0, 0, 0, null);
            current.image.draw();
        }
        pending = null;
        digits = "";
        dragging = 0;
    }

    private void beginEdit() {
        Marker m = current.store.marker(current.selected);
        pending = new Pending(m.x(), m.y(), m.z(), false);
    }

    private void preview() {
        current.layer.preview(pending.x(), pending.y(), pending.z(), digits.isEmpty() ? "?" : digits);
        status.setText(current.active().name() + "  " + digits + "   Enter to confirm • Esc to cancel");
        current.image.draw();
    }

    private void commit() {
        int value;
        try {
            value = Integer.parseInt(digits);
        } catch (NumberFormatException ex) {
            status.setText("Enter a valid whole number");
            return;
        }
        if (!current.active().accepts(value)) {
            status.setText("Choose a listed ordinal level");
            return;
        }
        boolean placing = pending.placement();
        if (placing) current.place(pending.x(), pending.y(), pending.z(), value);
        else current.apply(value);
        cancelInput();
        if (placing) refresh();
        else step(true);
    }

    private void increment(int direction) {
        Category c = current.active();
        if (c.type() == Category.Type.PLAIN) return;
        Integer previous = pending == null ? current.assignment(current.selected, c) : null;
        long value;
        try {
            value = digits.isEmpty() ? (previous == null ? 0 : previous) : Integer.parseInt(digits);
        } catch (NumberFormatException invalid) {
            return;
        }
        value += direction;
        if (c.type() == Category.Type.ORDINAL) value = Math.clamp(value, 1, c.levels().size());
        int n = Math.clamp(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (pending != null) {
            digits = String.valueOf(n);
            preview();
        } else {
            current.apply(n);
            refresh();
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        Component focus = e.getComponent();
        if (current == null || e.getID() != KeyEvent.KEY_PRESSED || focus == null ||
                current.image.getCanvas() == null || !(Toolbar.getPlugInTool() instanceof CellCounter3D)) {
            return false;
        }
        if (focus != current.image.getCanvas() && !(SwingUtilities.isDescendingFrom(focus, this)
                && (focus == categories || focus instanceof JButton || focus == edit))) {
            return false;
        }
        int key = e.getKeyCode();
        if (e.isControlDown() || e.isMetaDown()) {
            if (key != KeyEvent.VK_Z && key != KeyEvent.VK_Y) return false;
            history(key == KeyEvent.VK_Z && !e.isShiftDown());
            return true;
        }
        if (e.isAltDown()) return false;
        if (key == KeyEvent.VK_ESCAPE) {
            cancelInput();
            refresh();
            return true;
        }
        Category c = current.active();
        if (c == null) return false;
        if (pending == null && (key == KeyEvent.VK_UP || key == KeyEvent.VK_DOWN)) {
            var list = current.store.categories();
            int i = list.indexOf(c) + (key == KeyEvent.VK_UP ? -1 : 1);
            if (i >= 0 && i < list.size()) {
                current.category = list.get(i).id();
                refresh();
            }
            return true;
        }
        if (pending == null && edit.isSelected() && (key == KeyEvent.VK_RIGHT || key == KeyEvent.VK_LEFT)) {
            step(key == KeyEvent.VK_RIGHT);
            return true;
        }
        if (pending == null && (!edit.isSelected() || current.selected == 0)) return false;
        char ch = e.getKeyChar();
        if (pending != null && key == KeyEvent.VK_BACK_SPACE) {
            if (!digits.isEmpty()) digits = digits.substring(0, digits.length() - 1);
            preview();
        } else if (key == KeyEvent.VK_BACK_SPACE) {
            current.apply(null);
            refresh();
        } else if (key == KeyEvent.VK_ENTER) {
            if (pending != null) commit();
            else {
                if (c.type() == Category.Type.PLAIN) current.apply(1);
                step(true);
            }
        } else if (c.type() == Category.Type.PLAIN && key == KeyEvent.VK_SPACE) {
            current.apply(current.assignment(current.selected, c) == null ? 1 : null);
            refresh();
        } else if (c.type() != Category.Type.PLAIN && ch >= '0' && ch <= '9') {
            if (pending == null) beginEdit();
            if (digits.length() < 11) digits += ch;
            preview();
        } else if (c.type() != Category.Type.PLAIN && (ch == '+' || ch == '-' || ch == '=')) {
            increment(ch == '-' ? -1 : 1);
        } else return false;
        return true;
    }
}
