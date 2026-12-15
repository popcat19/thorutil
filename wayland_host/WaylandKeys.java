// Purpose: Translate Android IME text and shortcuts into Wayland keyboard events.
package app.trierarch.wayland;

import android.view.KeyEvent;
import java.util.HashSet;
import java.util.Set;

final class WaylandKeys {
    interface Sink {
        boolean androidKey(int key, boolean down);
        boolean evdev(int key, boolean down);
    }

    // US keyboard rows in Linux evdev order. The host has no text-input protocol.
    private static final String PLAIN = "1234567890-=\b\tqwertyuiop[]\n\0asdfghjkl;'`\0\\zxcvbnm,./";
    private static final String SHIFT = "!@#$%^&*()_+\0\0QWERTYUIOP{}\0\0ASDFGHJKL:\"~\0|ZXCVBNM<>?";
    private static final int[] MODIFIERS = {
        KeyEvent.META_SHIFT_ON, KeyEvent.META_CTRL_ON, KeyEvent.META_ALT_ON, KeyEvent.META_META_ON
    };
    private static final int[] KEYS = {
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_META_LEFT
    };
    private final Sink sink;
    private final Set<Integer> down = new HashSet<>();

    WaylandKeys(Sink sink) { this.sink = sink; }

    // Unexpected Keyboard sends explicit modifier pairs for chords and meta-only events for edits.
    private int pressMissing(int meta) {
        int added = 0;
        for (int i = 0; i < KEYS.length; i++) {
            int key = KEYS[i];
            if ((meta & MODIFIERS[i]) != 0 && !down.contains(key) && !down.contains(key + 1)
                    && sink.androidKey(key, true)) added |= MODIFIERS[i];
        }
        return added;
    }

    private void release(int added) {
        for (int i = KEYS.length - 1; i >= 0; i--)
            if ((added & MODIFIERS[i]) != 0) sink.androidKey(KEYS[i], false);
    }

    boolean key(int code, boolean pressed, int meta) {
        boolean modifier = false;
        for (int key : KEYS) modifier |= code == key || code == key + 1;
        int added = pressed && !modifier ? pressMissing(meta) : 0;
        boolean accepted = sink.androidKey(code, pressed);
        if (accepted && pressed) down.add(code);
        else down.remove(code);
        release(added);
        return accepted;
    }

    void reset() {
        for (int code : down) sink.androidKey(code, false);
        down.clear();
    }

    boolean tap(int evdev) {
        return sink.evdev(evdev, true) && sink.evdev(evdev, false);
    }

    boolean text(CharSequence text) {
        // Reject unsupported commits as a whole to avoid partial shell commands.
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ((ch < ' ' || ch > '~') && "\b\t\r\n".indexOf(ch) < 0) return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                ch = '\n';
            }
            int shifted = SHIFT.indexOf(ch);
            int added = shifted < 0 ? 0 : pressMissing(KeyEvent.META_SHIFT_ON);
            int code = ch == ' ' ? 57 : 2 + (shifted < 0 ? PLAIN.indexOf(ch) : shifted);
            boolean accepted = tap(code);
            release(added);
            if (!accepted) return false;
        }
        return true;
    }
}
