package cc3d;

import org.junit.jupiter.api.Test;

import java.awt.Canvas;
import java.awt.event.KeyEvent;

import static java.awt.event.KeyEvent.*;
import static org.junit.jupiter.api.Assertions.*;

class NumericKeysTest {
    private final Canvas source = new Canvas();
    private final StringBuilder digits = new StringBuilder();

    @Test void numberRowAndKeypadContributeOnceEvenWithoutAPressCharacter() {
        for (int base : new int[]{VK_0, VK_NUMPAD0}) {
            for (int i = 0; i < 10; i++) {
                for (int phase : new int[]{KEY_PRESSED, KEY_TYPED, KEY_RELEASED}) {
                    KeyEvent event = phase == KEY_TYPED
                            ? new KeyEvent(source, phase, 0, 0, VK_UNDEFINED, (char) ('0' + i))
                            : new KeyEvent(source, phase, 0, 0, base + i, CHAR_UNDEFINED);
                    assertTrue(NumericKeys.dispatch(event, true, false, digits::append));
                    assertTrue(event.isConsumed());
                }
            }
        }
        assertEquals("01234567890123456789", digits.toString());
    }

    @Test void digitsPassThroughUntilPlacementOrAnEditableMarkerIsSelected() {
        var key = new KeyEvent(source, KEY_PRESSED, 0, 0, VK_1, '1');
        assertFalse(NumericKeys.dispatch(key, false, false, digits::append));
        assertFalse(key.isConsumed());
        assertTrue(NumericKeys.dispatch(key, false, true, digits::append));
        assertEquals("1", digits.toString());
    }

    @Test void modifiedDigitShortcutsAreBlockedOnlyDuringEntryWithoutChangingTheValue() {
        var shortcut = new KeyEvent(source, KEY_PRESSED, 0, CTRL_DOWN_MASK, VK_2, '2');
        assertFalse(NumericKeys.dispatch(shortcut, false, true, digits::append));
        assertTrue(NumericKeys.dispatch(shortcut, true, true, digits::append));
        var enter = new KeyEvent(source, KEY_PRESSED, 0, 0, VK_ENTER, '\n');
        assertFalse(NumericKeys.dispatch(enter, true, false, digits::append));
        assertTrue(digits.isEmpty());
    }
}
