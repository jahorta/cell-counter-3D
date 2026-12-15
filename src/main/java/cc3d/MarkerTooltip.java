package cc3d;

import javax.swing.*;
import java.awt.*;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/** One non-focusable inspector over ImageJ's heavyweight canvas. */
final class MarkerTooltip {
    private JWindow popup;
    private final AWTEventListener outside = this::onEvent;

    record Row(String name, String value, Color color) {}

    static List<Row> rows(Session session, int id) {
        var rows = new ArrayList<Row>();
        for (var category : session.store.categories()) {
            Integer value = session.assignment(id, category);
            if (value != null) {
                rows.add(new Row(category.name(), CategoryList.describe(category, value), category.colorFor(value)));
            }
        }
        return rows;
    }

    boolean show(Session session, MouseEvent event) {
        var image = session.image;
        var canvas = image.getCanvas();
        if (image.getHideOverlay() || !canvas.isShowing()) return false;
        int id = session.layer.hit(canvas, event.getX(), event.getY(), image.getZ());
        if (id == 0) return false;
        dismiss();
        var marker = session.store.marker(id);
        var content = new JPanel(new BorderLayout(0, 6));
        content.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Label.foreground")), BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        var header = new JLabel("Marker #" + id + "        Z " + marker.z());
        header.setFont(header.getFont().deriveFont(Font.BOLD));
        content.add(header, BorderLayout.NORTH);
        var body = new JPanel(new GridBagLayout());
        var cell = new GridBagConstraints();
        cell.insets = new Insets(2, 0, 2, 0);
        cell.gridy = 0;
        for (Row row : rows(session, id)) {
            cell.gridx = 0;
            cell.anchor = GridBagConstraints.WEST;
            cell.weightx = 1;
            var name = label(row.name());
            name.setIcon(PanelIcons.swatch(row.color()));
            name.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 20));
            body.add(name, cell);
            cell.gridx = 1;
            cell.anchor = GridBagConstraints.EAST;
            cell.weightx = 0;
            body.add(label(row.value()), cell);
            cell.gridy++;
        }
        if (cell.gridy == 0) body.add(new JLabel("No assignments"));
        var screen = canvas.getGraphicsConfiguration();
        var bounds = screen.getBounds();
        var edges = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        bounds.x += edges.left;
        bounds.y += edges.top;
        bounds.width -= edges.left + edges.right;
        bounds.height -= edges.top + edges.bottom;
        Dimension size = body.getPreferredSize();
        if (size.height > bounds.height / 2 || size.width > bounds.width / 2) {
            var scroll = new JScrollPane(body);
            scroll.setBorder(null);
            scroll.setPreferredSize(new Dimension(Math.min(bounds.width / 2, size.width + 22),
                    Math.min(bounds.height / 2, size.height + 22)));
            content.add(scroll);
        } else content.add(body);
        popup = new JWindow(image.getWindow(), screen);
        popup.setFocusableWindowState(false);
        popup.setAutoRequestFocus(false);
        popup.setType(Window.Type.POPUP);
        popup.setContentPane(content);
        popup.pack();
        Point point = event.getLocationOnScreen();
        popup.setLocation(position(point.x, popup.getWidth(), bounds.x, bounds.width),
                position(point.y, popup.getHeight(), bounds.y, bounds.height));
        popup.setVisible(true);
        Toolkit.getDefaultToolkit().addAWTEventListener(outside, AWTEvent.MOUSE_EVENT_MASK
                | AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.WINDOW_EVENT_MASK | AWTEvent.COMPONENT_EVENT_MASK);
        return true;
    }

    private static JLabel label(String text) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }

    private static int position(int point, int size, int origin, int span) {
        if (point + 12 + size <= origin + span) return point + 12;
        return Math.max(origin, point - 12 - size);
    }

    private void onEvent(AWTEvent event) {
        if (popup == null) return;
        if (event instanceof MouseEvent mouse) {
            if ((mouse.getID() == MouseEvent.MOUSE_PRESSED || mouse.getID() == MouseEvent.MOUSE_WHEEL)
                    && !SwingUtilities.isDescendingFrom(mouse.getComponent(), popup)) dismiss();
        } else if (event.getSource() == popup.getOwner()) {
            switch (event.getID()) {
                case WindowEvent.WINDOW_DEACTIVATED, WindowEvent.WINDOW_CLOSED, ComponentEvent.COMPONENT_HIDDEN,
                        ComponentEvent.COMPONENT_MOVED, ComponentEvent.COMPONENT_RESIZED -> dismiss();
            }
        }
    }

    boolean dismiss() {
        if (popup == null) return false;
        Toolkit.getDefaultToolkit().removeAWTEventListener(outside);
        popup.dispose();
        popup = null;
        return true;
    }
}
