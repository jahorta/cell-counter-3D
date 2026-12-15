package cc3d;

import java.awt.event.KeyEvent;
import java.util.function.IntConsumer;

/** Keep one digit per press and prevent ImageJ shortcuts during marker value entry. */
final class NumericKeys {
    private NumericKeys() {}

    static boolean dispatch(KeyEvent event, boolean pending, boolean canStartEdit, IntConsumer append) {
        if (!pending && !canStartEdit) return false;
        boolean modified = event.isControlDown() || event.isMetaDown() || event.isAltDown();
        boolean enterDigit = event.getID() == KeyEvent.KEY_PRESSED && !modified;
        if (!pending && !enterDigit) return false;

        char ch = event.getKeyChar();
        int digit;
        if (ch >= '0' && ch <= '9') {
            digit = ch - '0';
        } else {
            // Some keyboards provide only the key code on press. Preserve printable
            // non-digits such as Shift+1 on a US keyboard.
            if (ch != KeyEvent.CHAR_UNDEFINED && !modified) return false;
            int code = event.getKeyCode();
            if (code >= KeyEvent.VK_0 && code <= KeyEvent.VK_9) digit = code - KeyEvent.VK_0;
            else if (code >= KeyEvent.VK_NUMPAD0 && code <= KeyEvent.VK_NUMPAD9) digit = code - KeyEvent.VK_NUMPAD0;
            else return false;
        }

        event.consume();
        if (enterDigit) append.accept(digit);
        return true;
    }
}
