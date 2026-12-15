package cc3d;

import ij.Prefs;
import org.junit.jupiter.api.Test;
import javax.swing.KeyStroke;
import java.awt.Canvas;
import java.awt.event.KeyEvent;
import static cc3d.Shortcuts.Action.*;
import static java.awt.event.KeyEvent.*;
import static org.junit.jupiter.api.Assertions.*;

class ShortcutsTest {
    private static KeyEvent key(int code, int modifiers, char character) {
        return new KeyEvent(new Canvas(), KEY_PRESSED, 10, modifiers, code, character);
    }
    @Test void defaultsAndRemappingPreserveNumericInput() {
        var shortcuts = new Shortcuts();
        assertEquals(HIDE,shortcuts.lookup(key(VK_H,0,'h')));
        assertEquals(INCREASE,shortcuts.lookup(key(VK_EQUALS,SHIFT_DOWN_MASK,'+')));
        assertEquals(DECREASE,shortcuts.lookup(key(VK_SUBTRACT,0,'-')));
        assertEquals(REDO,shortcuts.lookup(key(VK_Z, REDO.standard.getModifiers(), 'Z')));
        assertFalse(Shortcuts.valid(KeyStroke.getKeyStroke(VK_NUMPAD9,0)));
        assertFalse(Shortcuts.valid(KeyStroke.getKeyStroke(VK_1,0)));
        String before = Prefs.get(HIDE.preference(),HIDE.standard.toString());
        try {
            Prefs.set(HIDE.preference(),KeyStroke.getKeyStroke(VK_J,CTRL_DOWN_MASK).toString());
            shortcuts = new Shortcuts();
            assertNull(shortcuts.lookup(key(VK_H,0,'h')));
            assertEquals(HIDE,shortcuts.lookup(key(VK_J,CTRL_DOWN_MASK,'j')));
        } finally {
            Prefs.set(HIDE.preference(),before);
        }
    }
}
