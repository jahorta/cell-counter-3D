package cc3d;

import cc3d.model.Category;
import cc3d.model.MarkerStore.Marker;
import cc3d.render.MarkerLayer.Nonmatches;
import cc3d.Shortcuts.Action;
import ij.ImagePlus;
import ij.Executer;
import ij.Prefs;
import ij.WindowManager;
import ij.gui.ImageCanvas;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class CounterPanel extends JFrame implements KeyEventDispatcher {
    private Session current;
    private final List<Session> sessions = new ArrayList<>();
    private final Map<Session, CanvasInput> inputs = new IdentityHashMap<>();
    private final MarkerTooltip tooltip = new MarkerTooltip();
    private final Shortcuts shortcuts = new Shortcuts();
    private int hideKey;
    private final java.beans.PropertyChangeListener focusChanged = e -> releaseHide();
    private final JComboBox<Session> images = new JComboBox<>();
    private final JToggleButton edit = new JToggleButton("Edit");
    private final JToggleButton add = new JToggleButton("Add / Remove", true);
    private final JButton save = button("Save", () -> save(current));
    private final JButton undo = button("Undo", () -> history(true));
    private final JButton redo = button("Redo", () -> history(false));
    private final JLabel status = new JLabel("Activate an image and click Initialize");
    private final Recovery recovery = new Recovery(Path.of(Prefs.getPrefsDir(), "CellCounter3D", "recovery"), message -> {
        status.setText(message);
        status.setToolTipText(message);
    });
    private final Timer recoveryTimer = new Timer(60_000, e -> sessions.forEach(recovery::capture));
    private final ij.CommandListener closeGuard = this::guardClose;
    private boolean closing;
    private final JLabel total = new JLabel("0 markers");
    private final JLabel position = new JLabel("\u2014", SwingConstants.CENTER);
    private final JTextArea reference = new JTextArea();
    private final JComboBox<Category.Level> choices = new JComboBox<>();
    private final Map<Integer, Integer> choiceCounts = new HashMap<>();
    private final JPanel choiceRow = new JPanel(new BorderLayout(4, 0));
    private final JButton applyChoice = button("Apply", this::applyChoice);
    private final JComboBox<String> filter = new JComboBox<>();
    private final JComboBox<String> condition = new JComboBox<>(new String[]{"Assigned", "Unassigned"});
    private final JCheckBox all = new JCheckBox("All slices");
    private final JCheckBox hidden = new JCheckBox("Hide markers");
    private final JSpinner radius = new JSpinner(new SpinnerNumberModel(2, 0, 99999, 1));
    private final CategoryList categories = new CategoryList(this::categoryChanged);
    private final JPanel controls = new JPanel();
    private final JButton addCategory = button("+ Category", categories::create);
    private final JButton clear = button("Clear tag", this::clearTag);
    private final JPanel historyRow = row(undo, redo);
    private final JPanel navigation = row(button("Previous", () -> step(false)), position, button("Next", () -> step(true)));
    private final JPanel filters = row(filter, condition);
    private final JComboBox<String> nonmatches = new JComboBox<>(new String[]{"Show", "Dim", "Hide"});
    private final JPanel outsideFilter = row(new JLabel("Other markers"), nonmatches);
    private final JPanel bottom = new JPanel();
    private final JPanel display = new JPanel();
    private final JPanel displaySettings = new JPanel();
    private final JToggleButton navigationHeader = section("Navigation");
    private final JToggleButton filterHeader = section("Filter");
    private final JToggleButton displayHeader = section("Display");
    private final JCheckBox compact = new JCheckBox("Compact");
    private final JCheckBox top = new JCheckBox("On top");
    private final JMenuItem properties = item("Properties\u2026", categories::properties);
    private final JMenuItem rename = item("Rename", categories::rename);
    private final JMenuItem duplicate = item("Duplicate category\u2026", categories::duplicate);
    private final JMenuItem delete = item("Delete category\u2026", categories::delete);
    private final JMenuItem load = item("Load annotations\u2026", () -> load(current, null));
    private final JMenuItem recover = item("Recover annotations\u2026", () -> findRecovery(current, true));
    private final JMenuItem saveAs = item("Save annotations as\u2026", () -> saveAs(current, null));
    private final JMenuItem importAnnotations = item("Import Cell Counter X XML\u2026", () -> importLegacy(false));
    private final JMenuItem importDefinitions = item("Import categories from XML\u2026", () -> importLegacy(true));
    private final Templates templates = new Templates(this, Path.of(Prefs.getPrefsDir(), "CellCounter3D", "templates"));
    private final JMenu templateMenu = new JMenu("Templates");
    private final JMenuItem combinations = item("Combinations...", this::showCombinations);
    private CountsDialog countsDialog;
    private final CountExport countExport = new CountExport(this);
    private final JMenuItem exportImage = item("Annotated TIFF...", this::exportImage);
    private final JMenuItem exportCounts = item("Image counts (CSV)...", () -> {
        if (countExport.openImages(current, List.copyOf(sessions))) status.setText("Exported counts");
    });
    private final JMenuItem fromFile = item("Load categories from annotations\u2026",
            () -> template(Templates.Action.FROM_ANNOTATIONS));
    private Color bracket = Color.WHITE;
    private boolean refreshing;
    private Pending pending;
    private String digits = "";
    private record Pending(int x, int y, int z, boolean placement) {}
    private record Draft(Pending anchor, String digits, String category, int selected) {}
    private final Map<Session, Draft> suspended = new IdentityHashMap<>();

    // ImageJ normally receives wheel events by propagation to the image window.
    // Forward everything except Alt-wheel on an active numeric target.
    private final MouseWheelListener wheel = e -> {
        ImageCanvas canvas = (ImageCanvas) e.getComponent();
        CanvasInput input = inputs.get(current);
        if (input != null && canvas == input.canvas && input.dragging()) {
            e.consume();
            return;
        }
        if (e.isAltDown() && countingEnabled() && current.image.getCanvas() == canvas
                && adjustable(current.active())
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
        @Override public void windowDeactivated(WindowEvent e) {
            for (CanvasInput input : inputs.values()) if (input.window == e.getWindow()) input.reset();
        }
        @Override public void windowClosed(WindowEvent e) {
            for (Session s : List.copyOf(sessions)) {
                CanvasInput input = inputs.get(s);
                if (input == null || input.window != e.getWindow()) continue;
                detachInput(s);
                if (s == current) cancelInput();
                if (s.image.getWindow() != null && s.image.getWindow() != e.getWindow()) {
                    attachInput(s);
                    continue;
                }
                suspended.remove(s);
                if (!s.dirty) detach(s);
                else recovery.capture(s);
            }
            refresh();
        }
    };

    CounterPanel(Runnable closed) {
        super("Cell Counter 3D");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(0, 5));
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(7, 7, 7, 7));
        // Fiji's FlatLaf otherwise embeds the menu in the narrow window title.
        getRootPane().putClientProperty("JRootPane.menuBarEmbedded", false);
        setJMenuBar(menuBar());
        setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport support) {
                return load.isEnabled() && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    var files = (List<?>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (files.size() != 1 || !(files.getFirst() instanceof java.io.File file)) return false;
                    Session target = current;
                    SwingUtilities.invokeLater(() -> load(target, file.toPath()));
                    return true;
                } catch (IOException | java.awt.datatransfer.UnsupportedFlavorException ex) {
                    status.setText("Could not read the dropped file");
                    return false;
                }
            }
        });
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(row(button("Initialize", this::initialize), save));
        controls.add(Box.createVerticalStrut(3));
        controls.add(images);
        controls.add(Box.createVerticalStrut(5));
        images.addActionListener(e -> {
            if (refreshing || !(images.getSelectedItem() instanceof Session s)) return;
            activate(s);
            if (s.image.getWindow() != null) {
                WindowManager.setCurrentWindow(s.image.getWindow());
                s.image.getWindow().toFront();
            }
        });
        var modes = new ButtonGroup();
        modes.add(add);
        modes.add(edit);
        add.addActionListener(e -> changeMode());
        edit.addActionListener(e -> changeMode());
        controls.add(row(add, edit));
        controls.add(Box.createVerticalStrut(5));
        controls.add(row(total, addCategory));
        add(controls, BorderLayout.NORTH);
        add(new JScrollPane(categories), BorderLayout.CENTER);

        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        choices.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                     boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, "", index, selected, focus);
                if (value instanceof Category.Level level) {
                    setIcon(PanelIcons.swatch(level.color()));
                    setText(level.id() + "  " + level.label() + " (" + choiceCounts.getOrDefault(level.id(), 0) + ")");
                }
                return this;
            }
        });
        choices.setToolTipText("Choose a value for placement or Apply. Counts are in parentheses.");
        choices.addActionListener(e -> {
            if (refreshing || !(choices.getSelectedItem() instanceof Category.Level level)) return;
            cancelInput();
            current.choose(level.id());
            categories.requestFocusInWindow();
            refresh();
        });
        choiceRow.add(choices);
        choiceRow.add(applyChoice, BorderLayout.EAST);
        bottom.add(choiceRow);
        reference.setEditable(false);
        reference.setLineWrap(true);
        reference.setWrapStyleWord(true);
        reference.setBackground(bottom.getBackground());
        bottom.add(reference);
        bottom.add(navigationHeader);
        bottom.add(navigation);
        historyRow.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        bottom.add(historyRow);
        filter.addActionListener(e -> filterChanged());
        condition.addActionListener(e -> filterChanged());
        bottom.add(filterHeader);
        bottom.add(filters);
        bottom.add(outsideFilter);
        nonmatches.addActionListener(e -> draw());

        bottom.add(displayHeader);
        display.setLayout(new BoxLayout(display, BoxLayout.Y_AXIS));
        displaySettings.setLayout(new BoxLayout(displaySettings, BoxLayout.Y_AXIS));
        displaySettings.add(row(new JLabel("Z radius \u00b1"), radius, all));
        displaySettings.add(row(hidden, button("Brackets\u2026", this::chooseBrackets)));
        display.add(displaySettings);
        display.add(row(compact, top));
        radius.addChangeListener(e -> draw());
        all.addActionListener(e -> draw());
        hidden.addActionListener(e -> draw());
        bottom.add(display);
        compact.addActionListener(e -> resizeSections());
        top.addActionListener(e -> setAlwaysOnTop(top.isSelected()));
        status.setAlignmentX(Component.CENTER_ALIGNMENT);
        status.setMaximumSize(new Dimension(Integer.MAX_VALUE, status.getPreferredSize().height + 4));
        status.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        bottom.add(status);
        add(bottom, BorderLayout.SOUTH);
        restorePreferences();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("activeWindow", focusChanged);
        Executer.addCommandListener(closeGuard);
        recoveryTimer.start();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (closeSessions(List.copyOf(sessions))) dispose();
            }
            @Override public void windowClosed(WindowEvent event) {
                savePreferences();
                Executer.removeCommandListener(closeGuard);
                recoveryTimer.stop();
                recovery.close();
                tooltip.dismiss();
                KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(CounterPanel.this);
                KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("activeWindow", focusChanged);
                List.copyOf(sessions).forEach(CounterPanel.this::detach);
                closed.run();
            }
        });
        updateSections();
        refresh();
    }

    // ImageWindow's own listener issues ImageJ's Close command before other window listeners run.
    private String guardClose(String command) {
        boolean allImages = "Close All".equals(command);
        if (!allImages && !"Close".equals(command)) return command;
        Window active = WindowManager.getActiveWindow();
        if (!allImages && active != null && !(active instanceof ij.gui.ImageWindow)) return command;
        ImagePlus target = WindowManager.getCurrentImage();
        var task = new java.util.concurrent.FutureTask<String>(() -> {
            var affected = sessions.stream().filter(s -> (allImages || s.image == target)
                    && s.image.getWindow() != null).toList();
            if (affected.isEmpty()) return command;
            // Let ImageJ finish Close All for images that do not belong to this panel.
            return closeSessions(affected) && allImages ? command : null;
        });
        if (EventQueue.isDispatchThread()) task.run();
        else EventQueue.invokeLater(task);
        try {
            return task.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException ex) {
            ij.IJ.handleException(ex.getCause());
        }
        return null;
    }

    private boolean closeSessions(List<Session> targets) {
        if (closing || !categories.finishRename(true)) return false;
        closing = true;
        try {
            for (Session s : targets) {
                if ((s == current && pending != null) || suspended.containsKey(s)) {
                    activate(s);
                    JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value on " + s + " before closing.");
                    return false;
                }
            }
            for (Session s : targets) {
                if (!s.dirty) continue;
                int answer = JOptionPane.showOptionDialog(this, "Save changes to " + s.title + "?",
                        "Unsaved annotations", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                        null, new String[]{"Save", "Discard", "Cancel"}, "Save");
                if (answer != 1 && (answer != 0 || !save(s))) return false;
            }
            for (Session s : targets) {
                var window = s.image.getWindow();
                if (window != null && !window.isClosed() && window.getImagePlus() == s.image
                        && !s.closeImage(window::close)) return false;
                recovery.retire(s);
                if (sessions.contains(s)) detach(s);
            }
            return true;
        } finally {
            closing = false;
            refresh();
        }
    }

    private JMenuBar menuBar() {
        var bar = new JMenuBar();
        var file = bar.add(new JMenu("File"));
        file.add(item("Initialize image", this::initialize));
        file.add(load);
        file.add(recover);
        file.add(importAnnotations);
        file.add(linkedItem("Save annotations", save));
        file.add(saveAs);
        file.addSeparator();
        file.add(item("Close panel", () -> dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING))));

        var category = bar.add(new JMenu("Categories"));
        category.add(linkedItem("Add category", addCategory));
        category.add(rename);
        category.add(properties);
        category.add(duplicate);
        category.add(delete);
        category.addSeparator();
        templateMenu.add(item("Save named template\u2026", () -> template(Templates.Action.SAVE)));
        templateMenu.add(item("Load named template\u2026", () -> template(Templates.Action.LOAD)));
        templateMenu.addSeparator();
        templateMenu.add(item("Export template INI\u2026", () -> template(Templates.Action.EXPORT)));
        templateMenu.add(item("Import template INI\u2026", () -> template(Templates.Action.IMPORT)));
        category.add(templateMenu);
        category.add(fromFile);
        category.add(importDefinitions);
        var counts = bar.add(new JMenu("Counts"));
        counts.add(combinations);
        var export = bar.add(new JMenu("Export"));
        export.add(exportCounts);
        export.add(exportImage);
        export.add(item("Count folder (CSV)...", () -> {
            if (CountFolder.open(this, countExport, current)) status.setText("Exported folder counts");
        }));

        // FlatLaf reserves an icon column even in text-only menus. Settings uses it for checkmarks.
        for (JMenu menu : List.of(file, category, templateMenu, counts, export)) {
            for (Component entry : menu.getMenuComponents()) {
                if (entry instanceof JMenuItem item) {
                    item.putClientProperty("FlatLaf.style", "minimumIconSize: 0,16");
                    item.setIconTextGap(0);
                }
            }
        }

        bar.add(Box.createHorizontalGlue());
        var settings = bar.add(new JMenu());
        settings.setIcon(PanelIcons.GEAR);
        settings.setToolTipText("Settings");
        settings.getAccessibleContext().setAccessibleName("Settings");
        settings.add(item("Keyboard shortcuts...", () -> shortcuts.configure(this)));
        settings.add(item("Selection brackets\u2026", this::chooseBrackets));
        settings.addSeparator();
        settings.add(toggleItem("Compact mode", compact));
        settings.add(toggleItem("Always on top", top));
        return bar;
    }

    private static JMenuItem item(String text, Runnable action) {
        var item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        return item;
    }

    private static JMenuItem linkedItem(String text, JButton button) {
        var item = item(text, () -> button.doClick(0));
        item.setEnabled(button.isEnabled());
        button.addPropertyChangeListener("enabled", e -> item.setEnabled(button.isEnabled()));
        return item;
    }

    private static JCheckBoxMenuItem toggleItem(String text, JCheckBox box) {
        var item = new JCheckBoxMenuItem(text);
        box.addItemListener(e -> item.setSelected(box.isSelected()));
        item.addActionListener(e -> box.doClick(0));
        return item;
    }

    private void chooseBrackets() {
        Color value = JColorChooser.showDialog(this, "Selection brackets", bracket);
        if (value != null) {
            bracket = value;
            draw();
        }
    }

    private JToggleButton section(String name) {
        var header = new JToggleButton(name);
        header.setHorizontalAlignment(SwingConstants.LEFT);
        header.setContentAreaFilled(false);
        header.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, header.getPreferredSize().height));
        header.setAlignmentX(Component.CENTER_ALIGNMENT);
        header.addItemListener(e -> header.setText((header.isSelected() ? "\u25be  " : "\u25b8  ") + name));
        header.setSelected(true);
        header.setSelected(Prefs.get("cc3d.open" + name, true));
        header.addActionListener(e -> resizeSections());
        return header;
    }

    private void restorePreferences() {
        compact.setSelected(Prefs.get("cc3d.compact", false));
        top.setSelected(Prefs.get("cc3d.top", false));
        setAlwaysOnTop(top.isSelected());
        radius.setValue(Math.clamp((int) Prefs.get("cc3d.radius", 2), 0, 99999));
        all.setSelected(Prefs.get("cc3d.all", false));
        bracket = new Color((int) Prefs.get("cc3d.bracket", Color.WHITE.getRGB()));
        nonmatches.setSelectedIndex(Math.clamp((int) Prefs.get("cc3d.nonmatches", 0), 0, 2));
        int x = (int) Prefs.get("cc3d.x", -100000);
        int y = (int) Prefs.get("cc3d.y", -100000);
        int width = (int) Prefs.get("cc3d.width", 340);
        int height = (int) Prefs.get("cc3d.height", 565);
        for (var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            var config = device.getDefaultConfiguration();
            Rectangle screen = config.getBounds();
            if (!screen.contains(x, y)) continue;
            var inset = Toolkit.getDefaultToolkit().getScreenInsets(config);
            screen.x += inset.left;
            screen.y += inset.top;
            screen.width -= inset.left + inset.right;
            screen.height -= inset.top + inset.bottom;
            width = Math.min(screen.width, Math.max(340, width));
            height = Math.min(screen.height, Math.max(360, height));
            setBounds(Math.clamp(x, screen.x, screen.x + screen.width - width),
                    Math.clamp(y, screen.y, screen.y + screen.height - height), width, height);
            return;
        }
        setSize(340, 565);
        setLocationByPlatform(true);
    }

    private void savePreferences() {
        Prefs.set("cc3d.x", getX());
        Prefs.set("cc3d.y", getY());
        Prefs.set("cc3d.width", getWidth());
        Prefs.set("cc3d.height", getHeight());
        Prefs.set("cc3d.openNavigation", navigationHeader.isSelected());
        Prefs.set("cc3d.openFilter", filterHeader.isSelected());
        Prefs.set("cc3d.openDisplay", displayHeader.isSelected());
        Prefs.set("cc3d.compact", compact.isSelected());
        Prefs.set("cc3d.top", top.isSelected());
        Prefs.set("cc3d.radius", (int) radius.getValue());
        Prefs.set("cc3d.all", all.isSelected());
        Prefs.set("cc3d.bracket", bracket.getRGB());
        Prefs.set("cc3d.nonmatches", nonmatches.getSelectedIndex());
    }

    private void resizeSections() {
        // Keep the user's category viewport height as the bottom controls grow or shrink.
        int above = getHeight() - bottom.getPreferredSize().height;
        updateSections();
        setSize(getWidth(), above + bottom.getPreferredSize().height);
    }

    private void updateSections() {
        boolean review = edit.isSelected();
        navigationHeader.setVisible(review);
        navigation.setVisible(review && navigationHeader.isSelected());
        if (review && clear.getParent() == null) historyRow.add(clear);
        if (!review && clear.getParent() != null) historyRow.remove(clear);
        filterHeader.setVisible(review && !compact.isSelected());
        filters.setVisible(filterHeader.isVisible() && filterHeader.isSelected());
        outsideFilter.setVisible(filters.isVisible());
        displaySettings.setVisible(!compact.isSelected());
        display.setVisible(displayHeader.isSelected());
        int minimumHeight = 360;
        if (review) minimumHeight += navigationHeader.getPreferredSize().height;
        if (filterHeader.isVisible()) minimumHeight += filterHeader.getPreferredSize().height;
        if (filters.isVisible()) minimumHeight += filters.getPreferredSize().height + outsideFilter.getPreferredSize().height;
        if (display.isVisible()) minimumHeight += display.getPreferredSize().height;
        setMinimumSize(new Dimension(Math.max(340, getJMenuBar().getPreferredSize().width + 24), minimumHeight));
        revalidate();
    }

    private void clearTag() {
        if (!edit.isSelected() || current == null || !current.hasActiveAssignment()) return;
        cancelInput();
        current.apply(null);
        refresh();
    }

    private void applyChoice() {
        if (!edit.isSelected() || current == null || current.selected == 0) return;
        cancelInput();
        current.apply(current.choice());
        refresh();
    }

    private static JButton button(String title, Runnable action) {
        JButton b = new JButton(title);
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JPanel row(Component... components) {
        JPanel p = new JPanel(new GridLayout(1, 0, 3, 0));
        for (Component component : components) p.add(component);
        return p;
    }

    private void exportImage() {
        if (pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value before export.");
            return;
        }
        if (AnnotatedTiff.export(this, current, (int) radius.getValue(), all.isSelected())) {
            status.setText("Exported annotated TIFF");
        }
    }

    private void showCombinations() {
        if (current == null) return;
        if (countsDialog == null) countsDialog = new CountsDialog(this, this::refresh);
        countsDialog.updateSession(current);
        countsDialog.setVisible(true);
        countsDialog.toFront();
    }

    private void initialize() {
        ImagePlus image = WindowManager.getCurrentImage();
        if (image == null || image.getWindow() == null) {
            status.setText("Open an image first");
            return;
        }
        for (Session s : sessions) {
            if (s.image == image) {
                s.markImageTitle();
                attachInput(s);
                activate(s);
                return;
            }
        }
        Session s = new Session(image, current);
        sessions.add(s);
        attachInput(s);
        activate(s);
        findRecovery(s, false);
    }

    private void findRecovery(Session target, boolean manual) {
        if (!validTarget(target)) return;
        recovery.find(target, copies -> {
            if (!validTarget(target) || closing || (!manual && (target.dirty || target.annotationPath != null))) return;
            if (copies.isEmpty()) {
                if (manual) status.setText("No recovery copies for this image");
                return;
            }
            var copy = (Recovery.Copy) JOptionPane.showInputDialog(this,
                    "Recovery copies for " + target.title + " [" + target.image.getID() + "]\n"
                    + "Check the image and choose a copy to review. Cancel keeps the copies for later.",
                    "Recover annotations", JOptionPane.QUESTION_MESSAGE, null, copies.toArray(), copies.getFirst());
            if (copy != null) load(target, copy.path(), copy);
        });
    }

    private boolean countingEnabled() {
        CanvasInput input = inputs.get(current);
        return input != null && input.enabled();
    }

    private void attachInput(Session s) {
        CanvasInput old = inputs.get(s);
        if (old != null && old.canvas == s.image.getCanvas() && old.window == s.image.getWindow()) return;
        detachInput(s);
        var input = new CanvasInput(s, () -> edit.isSelected() && !suspended.containsKey(s)
                && (s != current || pending == null), e -> press(s, e), this::refresh, e -> tooltip.show(s, e));
        inputs.put(s, input);
        input.window.addWindowListener(windows);
        input.canvas.addMouseWheelListener(wheel);
    }

    private void detachInput(Session s) {
        CanvasInput input = inputs.remove(s);
        if (input == null) return;
        input.window.removeWindowListener(windows);
        input.canvas.removeMouseWheelListener(wheel);
        input.detach();
    }

    private void detach(Session s) {
        detachInput(s);
        s.layer.detach(s.image);
        s.restoreImageTitle();
        sessions.remove(s);
        suspended.remove(s);
        if (current == s) {
            cancelInput();
            current = sessions.isEmpty() ? null : sessions.getFirst();
            restoreDraft();
        }
    }

    private void activate(Session s) {
        if (s == current) return;
        if (pending != null) suspended.put(current, new Draft(pending, digits, current.category, current.selected));
        cancelInput();
        s.activate(current == null ? null : current.category);
        current = s;
        restoreDraft();
        refresh();
    }

    private void restoreDraft() {
        Draft draft = suspended.remove(current);
        if (draft == null) return;
        current.category = draft.category();
        current.selected = draft.selected();
        pending = draft.anchor();
        digits = draft.digits();
        (pending.placement() ? add : edit).setSelected(true);
        updateSections();
    }

    private void changeMode() {
        updateSections();
        cancelInput();
        if (current != null && edit.isSelected() && current.selected == 0) step(true);
        else refresh();
    }

    private void categoryChanged() {
        cancelInput();
        refresh();
    }

    private void filterChanged() {
        if (refreshing || current == null) return;
        int index = filter.getSelectedIndex();
        Category c = index <= 0 ? null : current.store.categories().get(index - 1);
        int option = condition.getSelectedIndex();
        current.filterChoice = c != null && c.id().equals(current.filter) && option >= 2
                ? c.levels().get(option - 2).id() : null;
        current.filter = c == null ? null : c.id();
        current.assigned = option != 1;
        cancelInput();
        current.selected = 0;
        if (edit.isSelected()) step(true);
        else refresh();
    }

    private void refreshChoices(Category c) {
        boolean categorical = c != null && c.type() == Category.Type.CATEGORICAL;
        choiceRow.setVisible(categorical);
        if (!categorical) return;
        choiceCounts.clear();
        for (Marker m : current.store.matching(c.id(), true)) {
            choiceCounts.merge(current.store.value(m.id(), c.id()).orElseThrow(), 1, Integer::sum);
        }
        choices.setModel(new DefaultComboBoxModel<>(c.levels().toArray(Category.Level[]::new)));
        int value = current.choice();
        for (Category.Level level : c.levels()) if (level.id() == value) choices.setSelectedItem(level);
        applyChoice.setVisible(edit.isSelected());
        applyChoice.setEnabled(current.selected != 0);
    }

    private void refresh() {
        refreshing = true;
        try {
            images.setModel(new DefaultComboBoxModel<>(sessions.toArray(Session[]::new)));
            images.setSelectedItem(current);
            categories.update(current, edit.isSelected());
            combinations.setEnabled(current != null);
            exportCounts.setEnabled(current != null);
            exportImage.setEnabled(current != null && current.image.getWindow() != null);
            if (countsDialog != null) countsDialog.updateSession(countsDialog.isVisible() ? current : null);
            save.setEnabled(current != null);
            saveAs.setEnabled(save.isEnabled());
            importAnnotations.setEnabled(current != null && current.image.getWindow() != null);
            load.setEnabled(importAnnotations.isEnabled());
            recover.setEnabled(load.isEnabled());
            importDefinitions.setEnabled(importAnnotations.isEnabled());
            templateMenu.setEnabled(importAnnotations.isEnabled());
            fromFile.setEnabled(importAnnotations.isEnabled());
            addCategory.setEnabled(current != null);
            properties.setEnabled(current != null && current.active() != null);
            rename.setEnabled(properties.isEnabled());
            duplicate.setEnabled(properties.isEnabled());
            delete.setEnabled(properties.isEnabled());
            clear.setEnabled(edit.isSelected() && current != null && current.hasActiveAssignment());
            undo.setEnabled(current != null && current.canUndo());
            redo.setEnabled(current != null && current.canRedo());
            filter.removeAllItems();
            filter.addItem("All markers");
            condition.removeAllItems();
            condition.addItem("Assigned");
            condition.addItem("Unassigned");
            condition.setEnabled(current != null && current.filter != null);
            nonmatches.setEnabled(condition.isEnabled());
            int count = current == null ? 0 : current.store.size();
            total.setText(count + (count == 1 ? " marker" : " markers"));
            reference.setVisible(false);
            refreshChoices(current == null ? null : current.active());
            position.setText("\u2014");
            if (current == null) {
                status.setText("Activate an image and click Initialize");
                return;
            }
            int option = current.assigned ? 0 : 1;
            for (Category c : current.store.categories()) {
                filter.addItem(c.name());
                if (!c.id().equals(current.filter)) continue;
                filter.setSelectedIndex(filter.getItemCount() - 1);
                if (c.type() == Category.Type.CATEGORICAL) {
                    for (Category.Level level : c.levels()) {
                        condition.addItem("Is " + level.label());
                        if (Integer.valueOf(level.id()).equals(current.filterChoice)) option = condition.getItemCount() - 1;
                    }
                }
            }
            if (option < 2) current.filterChoice = null;
            condition.setSelectedIndex(option);
            Category c = current.active();
            if (c != null && c.type() == Category.Type.ORDINAL) {
                ordinalReference(c);
                reference.setVisible(true);
            }
            var matches = current.matches();
            int i = current.selected == 0 ? -1 : matches.indexOf(current.store.marker(current.selected));
            position.setText((i < 0 ? "\u2014" : i + 1) + " / " + matches.size());
            status.setText(current.image.getWindow() == null ? "Image closed \u2022 save annotations" :
                    c == null ? "Create your first category" : edit.isSelected() ?
                    "Click a marker to edit" : "Click to add \u2022 Alt-click to remove");
            if (pending != null) preview();
            draw();
        } finally {
            refreshing = false;
        }
    }

    private void draw() {
        tooltip.dismiss();
        for (Session s : sessions) {
            s.layer.setVisibility((int) radius.getValue(), all.isSelected(), hidden.isSelected() || hideKey != 0);
            s.layer.review(edit.isSelected() && s.filter != null ?
                    Nonmatches.values()[nonmatches.getSelectedIndex()] : Nonmatches.SHOW, s::matches);
            s.layer.select(edit.isSelected() ? s.selected : 0, bracket);
            CanvasInput input = inputs.get(s);
            if (input != null) input.updateCursor();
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

    private void template(Templates.Action action) {
        Session target = current;
        if (!validTarget(target) || !categories.finishRename(true)) return;
        if (pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value first.");
            return;
        }
        try {
            if (!templates.run(action, target)) return;
            refresh();
            status.setText(action == Templates.Action.EXPORT || action == Templates.Action.SAVE
                    ? "Saved category template" : "Applied categories");
        } catch (IllegalArgumentException invalid) {
            JOptionPane.showMessageDialog(this, invalid.getMessage(), "Category templates", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void importLegacy(boolean categoriesOnly) {
        Session target = current;
        if (target == null || !categories.finishRename(true)) return;
        if (pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value before importing.");
            return;
        }
        var result = LegacyImportDialog.open(this, target, categoriesOnly);
        if (result == null) return;
        if (!categoriesOnly && target.dirty) {
            int answer = JOptionPane.showOptionDialog(this,
                    "Replace the unsaved annotations and undo history for " + target.title + "?",
                    "Unsaved annotations", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                    new String[]{"Save first", "Replace", "Cancel"}, "Cancel");
            if (answer != 1 && (answer != 0 || !save(target))) return;
        }
        if (current != target || target.image.getWindow() == null
                || !Arrays.equals(target.dimensions, target.image.getDimensions())) {
            JOptionPane.showMessageDialog(this, "The target image changed. Import cancelled.");
            return;
        }
        cancelInput();
        try {
            target.install(result, categoriesOnly);
            if (!categoriesOnly) recovery.retire(target);
        } catch (IllegalArgumentException invalid) {
            JOptionPane.showMessageDialog(this, invalid.getMessage(), "Import failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (!categoriesOnly && edit.isSelected() && target.step(true)) center();
        refresh();
        status.setText("Imported " + result.store().categories().size() + " categories"
                + (categoriesOnly ? "" : " and " + result.store().size() + " markers"));
    }

    private boolean validTarget(Session target) {
        return target != null && current == target && target.image.getWindow() != null
                && Arrays.equals(target.dimensions, target.image.getDimensions());
    }

    private void load(Session target, Path dropped) {
        load(target, dropped, null);
    }

    private void load(Session target, Path dropped, Recovery.Copy copy) {
        if (!validTarget(target) || !categories.finishRename(true)) return;
        if (pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value before loading.");
            return;
        }
        if (dropped == null) {
            var chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Cell Counter 3D annotations", "cc3dini"));
            if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
            dropped = chooser.getSelectedFile().toPath();
        }
        Path path = dropped.toAbsolutePath().normalize();
        var data = FileTask.run(this, "Load annotations",
                () -> NativeFile.read(Files.readString(path), target.dimensions));
        if (data == null || !validTarget(target)) return;
        String message = "Load " + data.store().size() + " markers from " + path.getFileName() + " into "
                + target.title + " [" + target.image.getID() + "]?";
        if (!data.image().equals(target.title)) message += "\nImage name differs. The file refers to " + data.image() + ".";
        message += "\nThis replaces all categories, markers and undo history for this image.";
        if (target.dirty) {
            int answer = JOptionPane.showOptionDialog(this, message + "\nSave unsaved changes separately first?",
                    "Load annotations", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                    new String[]{"Save copy first", "Replace", "Cancel"}, "Cancel");
            if (answer != 1 && (answer != 0 || !saveAs(target, path))) return;
        } else if (JOptionPane.showConfirmDialog(this, message, "Load annotations",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        if (!validTarget(target)) return;
        cancelInput();
        recovery.retire(target);
        target.replace(data.store(), recovery.managed(path) ? null : path);
        if (copy != null) recovery.resume(target, copy);
        if (edit.isSelected() && target.step(true)) center();
        refresh();
        status.setText(copy == null ? "Loaded " + path.getFileName() : "Recovered annotations. Save to keep them.");
    }

    private boolean save(Session s) {
        if (s == null || s.annotationPath == null) return saveAs(s, null);
        return readyToSave(s) && write(s, s.annotationPath);
    }

    private boolean readyToSave(Session s) {
        if (s == null || !categories.finishRename(true)) return false;
        if (s == current && pending != null) {
            JOptionPane.showMessageDialog(this, "Confirm or cancel the pending value before saving.");
            return false;
        }
        return true;
    }

    private boolean saveAs(Session s, Path protectedFile) {
        if (!readyToSave(s)) return false;
        var chooser = new JFileChooser();
        chooser.setSelectedFile(s.annotationPath == null ? new java.io.File(s.title + ".cc3dini") : s.annotationPath.toFile());
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return false;
        Path path = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (!path.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".cc3dini")) path = Path.of(path + ".cc3dini");
        if (path.equals(protectedFile) || recovery.managed(path)) {
            JOptionPane.showMessageDialog(this, "Choose a different file to preserve the annotations being loaded.");
            return false;
        }
        if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Replace " + path + "?",
                "Save annotations", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
        return write(s, path);
    }

    private boolean write(Session s, Path path) {
        String snapshot = AnnotationText.snapshot(s);
        Boolean success = FileTask.run(this, "Save annotations", () -> {
            AnnotationText.write(path, snapshot);
            return true;
        });
        if (success == null) return false;
        s.annotationPath = path;
        s.dirty = false;
        recovery.retire(s);
        refresh();
        status.setText("Saved " + path.getFileName());
        return true;
    }

    private void press(Session s, MouseEvent event) {
        if (hideKey != 0) return;
        boolean resuming = suspended.containsKey(s);
        activate(s);
        if (resuming) return;
        ImagePlus image = s.image;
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
                else if (c.type() == Category.Type.CATEGORICAL) s.place(x, y, image.getZ(), s.choice());
                else {
                    pending = new Pending(x, y, image.getZ(), true);
                    preview();
                    return;
                }
            }
        } else if (hit != 0) {
            s.selected = hit;
            if (event.isShiftDown()) inputs.get(s).beginDrag(hit, event);
            else {
                center();
                if (event.isAltDown()) {
                    if (c.type() == Category.Type.PLAIN) s.apply(1);
                    else if (c.type() == Category.Type.CATEGORICAL) s.apply(s.choice());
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

    private void cancelInput() {
        if (pending != null) {
            current.layer.preview(0, 0, 0, null);
            current.image.draw();
        }
        pending = null;
        digits = "";
        CanvasInput input = inputs.get(current);
        if (input != null) input.cancelDrag();
    }

    private void beginEdit() {
        Marker m = current.store.marker(current.selected);
        pending = new Pending(m.x(), m.y(), m.z(), false);
    }

    private void ordinalReference(Category c) {
        reference.setText(c.levels().stream().map(level -> {
            String label = level.id() + " " + level.label();
            return pending != null && Integer.toString(level.id()).equals(digits) ? "[" + label + "]" : label;
        }).collect(Collectors.joining("   ")));
    }

    private void preview() {
        if (current.active().type() == Category.Type.ORDINAL) ordinalReference(current.active());
        current.layer.preview(pending.x(), pending.y(), pending.z(), digits.isEmpty() ? "?" : digits);
        status.setText(current.active().name() + "  " + digits + "   Confirm or cancel value");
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
            status.setText("Choose a listed level or choice");
            return;
        }
        boolean placing = pending.placement();
        if (placing) current.place(pending.x(), pending.y(), pending.z(), value);
        else current.apply(value);
        cancelInput();
        if (placing) refresh();
        else step(true);
    }

    private static boolean adjustable(Category c) {
        return c != null && (c.type() == Category.Type.INTEGER || c.type() == Category.Type.ORDINAL);
    }

    private void increment(int direction) {
        Category c = current.active();
        if (!adjustable(c)) return;
        Integer previous = pending == null ? current.assignment(current.selected, c) : null;
        long value;
        try {
            value = digits.isEmpty() ? (previous == null ? 0 : previous) : Integer.parseInt(digits);
        } catch (NumberFormatException invalid) {
            return;
        }
        if (c.type() == Category.Type.ORDINAL) {
            int at = -1;
            for (int i = 0; i < c.levels().size(); i++) if (c.levels().get(i).id() == value) at = i;
            int next = Math.clamp((long) at + direction, 0, c.levels().size() - 1);
            value = c.levels().get(next).id();
        } else value += direction;
        int n = Math.clamp(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (pending != null) {
            digits = String.valueOf(n);
            preview();
        } else {
            current.apply(n);
            refresh();
        }
    }

    private void appendDigit(int digit) {
        if (pending == null) beginEdit();
        if (digits.length() < 11) digits += digit;
        preview();
    }

    private void releaseHide() {
        if (hideKey == 0) return;
        hideKey = 0;
        draw();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (hideKey != 0 && e.getID() == KeyEvent.KEY_RELEASED && e.getKeyCode() == hideKey) {
            releaseHide();
            e.consume();
            return true;
        }
        Action action = shortcuts.lookup(e);
        if (e.getKeyCode() == KeyEvent.VK_SHIFT) {
            for (CanvasInput input : inputs.values()) input.shiftChanged(e.getID() == KeyEvent.KEY_PRESSED);
        }
        CanvasInput input = inputs.get(current);
        if (input != null && input.dragging() && e.getID() == KeyEvent.KEY_PRESSED) {
            if (action == Action.CANCEL) {
                input.cancelDrag();
                e.consume();
                return true;
            }
            // Keep review navigation and numeric edits from changing the target during a drag.
            if (!e.isActionKey() && e.getKeyChar() == KeyEvent.CHAR_UNDEFINED) return false;
            if (e.getComponent() == input.canvas || e.getComponent() == input.window) {
                e.consume();
                return true;
            }
            return false;
        }
        if (e.getID() == KeyEvent.KEY_PRESSED && tooltip.dismiss() && action == Action.CANCEL) {
            e.consume();
            return true;
        }
        if (MenuSelectionManager.defaultManager().getSelectedPath().length > 0) return false;
        Component focus = e.getComponent();
        if (focus == null || !countingEnabled()) return false;
        // ImageJ registers its shortcuts on both the image window and the canvas.
        if (focus != current.image.getCanvas() && focus != current.image.getWindow()
                && !(SwingUtilities.isDescendingFrom(focus, this)
                && (focus == categories || focus instanceof JButton || focus == edit))) {
            return false;
        }
        Category c = current.active();
        boolean canStartEdit = edit.isSelected() && current.selected != 0
                && c != null && c.type() != Category.Type.PLAIN;
        if (NumericKeys.dispatch(e, pending != null, canStartEdit, this::appendDigit)) return true;
        if (action == null) return false;
        if (action == Action.HIDE) {
            if (hideKey == 0) {
                hideKey = e.getKeyCode();
                draw();
            }
            return true;
        }
        if (action == Action.UNDO || action == Action.REDO) {
            history(action == Action.UNDO);
            return true;
        }
        if (action == Action.CANCEL) {
            cancelInput();
            refresh();
            return true;
        }
        if (c == null) return false;
        if (pending == null && (action == Action.UP || action == Action.DOWN)) {
            var list = current.store.categories();
            int i = list.indexOf(c) + (action == Action.UP ? -1 : 1);
            if (i >= 0 && i < list.size()) {
                current.category = list.get(i).id();
                refresh();
            }
            return true;
        }
        if (pending == null && edit.isSelected() && (action == Action.NEXT || action == Action.PREVIOUS)) {
            step(action == Action.NEXT);
            return true;
        }
        if (pending == null && (!edit.isSelected() || current.selected == 0)) return false;
        if (pending != null && action == Action.CLEAR) {
            if (!digits.isEmpty()) digits = digits.substring(0, digits.length() - 1);
            preview();
        } else if (action == Action.CLEAR) {
            clearTag();
        } else if (action == Action.CONFIRM) {
            if (pending != null) commit();
            else {
                if (c.type() == Category.Type.PLAIN) current.apply(1);
                step(true);
            }
        } else if (c.type() == Category.Type.PLAIN && action == Action.TOGGLE) {
            current.apply(current.assignment(current.selected, c) == null ? 1 : null);
            refresh();
        } else if (adjustable(c) && (action == Action.INCREASE || action == Action.DECREASE)) {
            increment(action == Action.DECREASE ? -1 : 1);
        } else return false;
        return true;
    }
}
