package dev.popcat19.thorutil.trackpad;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

public final class FlatMouseProcess {
    private static final int TOP_DISPLAY = 0;
    private static final int WAIT_FOR_RESULT = 1;
    private static final int WAIT_FOR_FINISH = 2;

    private final Object manager;
    private final Method inject;
    private final Method setMotionDisplayId;
    private final Method setKeyDisplayId;
    private final Method setActionButton;
    private final MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
    private final MotionEvent.PointerCoords[] points = {coords};
    private final MotionEvent.PointerProperties[] properties = {new MotionEvent.PointerProperties()};

    private FlatMouseProcess() throws Exception {
        Class<?> inputManager = Class.forName("android.hardware.input.InputManager");
        manager = inputManager.getMethod("getInstance").invoke(null);
        inject = inputManager.getMethod("injectInputEvent", InputEvent.class, int.class);
        setMotionDisplayId = MotionEvent.class.getMethod("setDisplayId", int.class);
        setKeyDisplayId = KeyEvent.class.getMethod("setDisplayId", int.class);
        setActionButton = MotionEvent.class.getMethod("setActionButton", int.class);
        properties[0].id = 0;
        properties[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
    }

    public static void main(String[] args) throws Exception {
        FlatMouseProcess mouse = new FlatMouseProcess();
        int width = Integer.parseInt(args[0]);
        int height = Integer.parseInt(args[1]);
        try (BufferedReader commands = new BufferedReader(new InputStreamReader(System.in))) {
            System.out.println("ready");
            for (String line; (line = commands.readLine()) != null; ) {
                String[] parts = line.split(" ");
                if (parts.length != 3 && parts.length != 5) continue;
                try {
                    int x = Integer.parseInt(parts[1]);
                    int y = Integer.parseInt(parts[2]);
                    if (x < 0 || x >= width || y < 0 || y >= height) continue;
                    mouse.coords.x = x;
                    mouse.coords.y = y;
                    if (parts.length == 3) {
                        switch (parts[0]) {
                            case "click" -> mouse.click(MotionEvent.BUTTON_PRIMARY);
                            case "right" -> mouse.click(MotionEvent.BUTTON_SECONDARY);
                            case "middle" -> mouse.click(MotionEvent.BUTTON_TERTIARY);
                            case "back" -> mouse.navigate(MotionEvent.BUTTON_BACK, KeyEvent.KEYCODE_BACK);
                            case "forward" -> mouse.navigate(MotionEvent.BUTTON_FORWARD, KeyEvent.KEYCODE_FORWARD);
                            case "hover" -> mouse.hover();
                        }
                    } else if (parts[0].equals("scroll")) {
                        float horizontal = Float.parseFloat(parts[3]);
                        float vertical = Float.parseFloat(parts[4]);
                        if (Math.abs(horizontal) <= 32f && Math.abs(vertical) <= 32f) {
                            mouse.scroll(horizontal, vertical);
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private void hover() throws Exception {
        send(MotionEvent.ACTION_HOVER_MOVE, 0, 0, SystemClock.uptimeMillis());
    }

    private void scroll(float horizontal, float vertical) throws Exception {
        if (horizontal == 0f && vertical == 0f) return;
        coords.setAxisValue(MotionEvent.AXIS_HSCROLL, horizontal);
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL, vertical);
        try {
            send(MotionEvent.ACTION_SCROLL, 0, 0, SystemClock.uptimeMillis());
        } finally {
            coords.setAxisValue(MotionEvent.AXIS_HSCROLL, 0);
            coords.setAxisValue(MotionEvent.AXIS_VSCROLL, 0);
        }
    }

    private void click(int button) throws Exception {
        long downTime = SystemClock.uptimeMillis();
        if (!send(MotionEvent.ACTION_DOWN, button, 0, downTime)) return;
        try {
            send(MotionEvent.ACTION_BUTTON_PRESS, button, button, downTime);
            send(MotionEvent.ACTION_BUTTON_RELEASE, 0, button, downTime);
        } finally {
            send(MotionEvent.ACTION_UP, 0, 0, downTime);
        }
        hover();
    }

    private void navigate(int button, int keyCode) throws Exception {
        // InputReader synthesizes key events for mouse navigation buttons without a pointer down.
        long downTime = SystemClock.uptimeMillis();
        sendNavigationKey(KeyEvent.ACTION_DOWN, keyCode, downTime);
        try {
            send(MotionEvent.ACTION_HOVER_MOVE, button, 0, downTime);
            send(MotionEvent.ACTION_BUTTON_PRESS, button, button, downTime);
            send(MotionEvent.ACTION_BUTTON_RELEASE, 0, button, downTime);
            hover();
        } finally {
            sendNavigationKey(KeyEvent.ACTION_UP, keyCode, downTime);
        }
    }

    private void sendNavigationKey(int action, int keyCode, long downTime) throws Exception {
        KeyEvent event = new KeyEvent(downTime, SystemClock.uptimeMillis(), action, keyCode, 0,
                0, 0, 0, 0, InputDevice.SOURCE_MOUSE);
        setKeyDisplayId.invoke(event, TOP_DISPLAY);
        inject.invoke(manager, event, WAIT_FOR_FINISH);
    }

    private boolean send(int action, int buttons, int actionButton, long downTime) throws Exception {
        int clickButtons = MotionEvent.BUTTON_PRIMARY | MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY;
        coords.pressure = (buttons & clickButtons) != 0 ? 1f : 0f;
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 1,
                properties, points, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try {
            setMotionDisplayId.invoke(event, TOP_DISPLAY);
            if (actionButton != 0) setActionButton.invoke(event, actionButton);
            return Boolean.TRUE.equals(inject.invoke(manager, event, WAIT_FOR_RESULT));
        } finally {
            event.recycle();
        }
    }
}
