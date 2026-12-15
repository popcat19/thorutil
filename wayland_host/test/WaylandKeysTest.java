// Purpose: Check US key translation and modifier lifetimes without an Android device.
package app.trierarch.wayland;

import static android.view.KeyEvent.*;

final class WaylandKeysTest implements WaylandKeys.Sink {
    private final WaylandKeys keys = new WaylandKeys(this);
    private final StringBuilder events = new StringBuilder();

    @Override public boolean androidKey(int key, boolean down) {
        events.append(down ? "+a" : "-a").append(key);
        return true;
    }

    @Override public boolean evdev(int key, boolean down) {
        events.append(down ? "+" : "-").append(key);
        return true;
    }

    private void expect(String expected) {
        if (!expected.contentEquals(events)) throw new AssertionError(expected + " != " + events);
        events.setLength(0);
    }

    private void text() {
        keys.text("Ab1! \t\r\n\b");
        expect("+a59+30-30-a59+48-48+2-2+a59+2-2-a59+57-57+15-15+28-28+14-14");
        keys.text("`~\\|/?");
        expect("+41-41+a59+41-41-a59+43-43+a59+43-43-a59+53-53+a59+53-53-a59");
        if (keys.text("skip é\n")) throw new AssertionError("partial commit");
        expect("");
        java.util.Set<String> strokes = new java.util.HashSet<>();
        for (char ch = ' '; ch <= '~'; ch++) {
            if (!keys.text(String.valueOf(ch)) || !strokes.add(events.toString()))
                throw new AssertionError("bad mapping for " + ch);
            events.setLength(0);
        }
    }

    private void shortcuts() {
        keys.key(KEYCODE_ALT_LEFT, true, META_ALT_ON);
        keys.key(KEYCODE_SPACE, true, META_ALT_ON);
        keys.key(KEYCODE_SPACE, false, META_ALT_ON);
        keys.key(KEYCODE_ALT_LEFT, false, META_ALT_ON);
        expect("+a57+a62-a62-a57");
        keys.key(KEYCODE_META_LEFT, true, META_META_ON);
        keys.key(KEYCODE_A, true, META_META_ON);
        keys.key(KEYCODE_A, false, META_META_ON);
        keys.key(KEYCODE_META_LEFT, false, 0);
        expect("+a117+a29-a29-a117");
        keys.key(KEYCODE_DEL, true, META_CTRL_ON);
        keys.key(KEYCODE_DEL, false, META_CTRL_ON);
        expect("+a113+a67-a113-a67");
        keys.key(KEYCODE_SHIFT_RIGHT, true, META_SHIFT_ON);
        keys.text("!");
        keys.reset();
        keys.reset();
        expect("+a60+2-2-a60");
    }

    public static void main(String[] args) {
        WaylandKeysTest test = new WaylandKeysTest();
        test.text();
        test.shortcuts();
    }
}
