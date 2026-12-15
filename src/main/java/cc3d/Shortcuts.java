package cc3d;

import ij.Prefs;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.EnumMap;
import java.util.HashSet;
import static java.awt.event.KeyEvent.*;

final class Shortcuts {
    private static final int PRIMARY = System.getProperty("os.name", "").startsWith("Mac") ? META_DOWN_MASK : CTRL_DOWN_MASK;

    enum Action {
        UP("Previous category", VK_UP), DOWN("Next category", VK_DOWN),
        PREVIOUS("Previous marker", VK_LEFT), NEXT("Next marker", VK_RIGHT),
        TOGGLE("Toggle plain tag", VK_SPACE), CONFIRM("Confirm / advance", VK_ENTER),
        CLEAR("Clear tag / last digit", VK_BACK_SPACE), CANCEL("Cancel", VK_ESCAPE),
        INCREASE("Increase", VK_EQUALS), DECREASE("Decrease", VK_MINUS),
        UNDO("Undo", VK_Z, PRIMARY), REDO("Redo", VK_Z, PRIMARY | SHIFT_DOWN_MASK),
        HIDE("Hide markers while held", VK_H);

        final String label;
        final KeyStroke standard;
        Action(String label, int key) { this(label, key, 0); }
        Action(String label, int key, int modifiers) {
            this.label = label;
            standard = KeyStroke.getKeyStroke(key, modifiers);
        }
        String preference() { return "cc3d.key." + name(); }
    }

    private final EnumMap<Action, KeyStroke> bindings = new EnumMap<>(Action.class);

    Shortcuts() {
        for (Action a : Action.values()) {
            var saved = KeyStroke.getKeyStroke(Prefs.get(a.preference(), a.standard.toString()));
            bindings.put(a, valid(saved) ? saved : a.standard);
        }
        if (duplicate(bindings)) for (Action a : Action.values()) bindings.put(a, a.standard);
    }

    static boolean valid(KeyStroke stroke) {
        if (stroke == null || stroke.isOnKeyRelease()) return false;
        int key = stroke.getKeyCode();
        return key != VK_UNDEFINED && key != VK_SHIFT && key != VK_CONTROL && key != VK_META && key != VK_ALT
                && key != VK_ALT_GRAPH && key != VK_TAB && !(key >= VK_0 && key <= VK_9)
                && !(key >= VK_NUMPAD0 && key <= VK_NUMPAD9);
    }

    private static boolean duplicate(EnumMap<Action,KeyStroke> keys) {
        return new HashSet<>(keys.values()).size() != keys.size();
    }

    Action lookup(KeyEvent event) {
        if (event.getID() != KEY_PRESSED) return null;
        var stroke = KeyStroke.getKeyStrokeForEvent(event);
        for (var entry : bindings.entrySet()) if (entry.getValue().equals(stroke)) return entry.getKey();
        // Keep keypad and platform aliases only while the original binding is in use.
        if (event.getKeyCode() == VK_Y && event.getModifiersEx() == PRIMARY) return alias(Action.REDO);
        if (event.isControlDown() || event.isMetaDown() || event.isAltDown()) return null;
        if (event.getKeyChar() == '+' || event.getKeyCode() == VK_ADD || event.getKeyCode() == VK_PLUS)
            return alias(Action.INCREASE);
        if (event.getKeyChar() == '-' || event.getKeyCode() == VK_SUBTRACT) return alias(Action.DECREASE);
        return null;
    }

    private Action alias(Action a) { return bindings.get(a).equals(a.standard) ? a : null; }

    private static String label(KeyStroke key) {
        String mods = InputEvent.getModifiersExText(key.getModifiers());
        return (mods.isEmpty() ? "" : mods + "+") + KeyEvent.getKeyText(key.getKeyCode());
    }

    void configure(JFrame owner) {
        var draft = new EnumMap<>(bindings);
        var fields = new EnumMap<Action, JTextField>(Action.class);
        var panel = new JPanel(new GridLayout(0, 2, 8, 4));
        for (Action action : Action.values()) {
            var field = new JTextField(label(draft.get(action)), 14);
            field.setEditable(false);
            fields.put(action, field);
            field.addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    var key = KeyStroke.getKeyStrokeForEvent(e);
                    if (valid(key)) {
                        field.setText(label(key));
                        draft.put(action, key);
                    }
                    e.consume();
                }
            });
            panel.add(new JLabel(action.label));
            panel.add(field);
        }
        var reset = new JButton("Restore defaults");
        reset.addActionListener(e -> fields.forEach((action, field) -> {
            draft.put(action, action.standard);
            field.setText(label(action.standard));
        }));
        Object[] form = {"Focus a field and press a key combination. Digits are reserved for entry.", panel, reset};
        while (JOptionPane.showConfirmDialog(owner, form, "Keyboard shortcuts", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (duplicate(draft)) {
                JOptionPane.showMessageDialog(owner, "Assign a different shortcut to each command.");
                continue;
            }
            bindings.putAll(draft);
            draft.forEach((action, key) -> Prefs.set(action.preference(), key.toString()));
            return;
        }
    }
}
