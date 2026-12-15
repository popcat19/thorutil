package dev.popcat19.thorutil.trackpad;

import android.annotation.SuppressLint;
import android.view.Display;
import java.lang.reflect.Method;

// Purpose: Bind the session keyboard to the upper display while the IME owns lower focus.
public final class KeyboardRoute {
    private static final String PORT = "thorutil/trackpad-kbd";

    // The Thor Android 13 display association API is available only to this rooted app_process helper.
    @SuppressLint("PrivateApi")
    public static void main(String[] args) throws Exception {
        Class<?> displays = Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object global = displays.getMethod("getInstance").invoke(null);
        Object info = displays.getMethod("getDisplayInfo", int.class).invoke(global, Display.DEFAULT_DISPLAY);
        String id = (String) info.getClass().getField("uniqueId").get(info);
        if (id == null || id.isEmpty()) throw new IllegalStateException("No upper display");
        Class<?> inputs = Class.forName("android.hardware.input.InputManager");
        Object manager = inputs.getMethod("getInstance").invoke(null);
        Method remove = inputs.getMethod("removeUniqueIdAssociation", String.class);
        inputs.getMethod("addUniqueIdAssociation", String.class, String.class).invoke(manager, PORT, id);
        try {
            Process child = new ProcessBuilder(args[0], "-K").inheritIO().start();
            if (child.waitFor() != 0) throw new IllegalStateException("Keyboard disconnected");
        } finally {
            remove.invoke(manager, PORT);
        }
    }
}
