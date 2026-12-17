package dev.popcat19.thorutil.trackpad;

import android.annotation.SuppressLint;
import android.view.Display;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;

// Purpose: Bind the session keyboard to the upper display for HID and Absolute aim.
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
            if (args.length == 3 || args.length == 4) {
                runFlat(args);
            } else {
                Process child = new ProcessBuilder(args[0], "-K").inheritIO().start();
                if (child.waitFor() != 0) throw new IllegalStateException("Keyboard disconnected");
            }
        } finally {
            remove.invoke(manager, PORT);
        }
    }

    private static void runFlat(String[] args) throws Exception {
        Process child = new ProcessBuilder(args[0], "-H").redirectErrorStream(true).start();
        try (BufferedReader status = new BufferedReader(new InputStreamReader(child.getInputStream()));
             BufferedWriter keys = new BufferedWriter(new OutputStreamWriter(child.getOutputStream()))) {
            if (!"ready".equals(status.readLine())) throw new IllegalStateException("Keyboard unavailable");
            FlatMouseProcess.run(Integer.parseInt(args[1]), Integer.parseInt(args[2]), keys, args.length == 3);
        } finally {
            child.waitFor();
        }
    }
}
