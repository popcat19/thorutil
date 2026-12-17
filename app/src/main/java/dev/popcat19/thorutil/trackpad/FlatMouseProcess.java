package dev.popcat19.thorutil.trackpad;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

// Purpose: Send flat mouse, keyboard and aim events to the upper display.
public final class FlatMouseProcess {
    static final int AIM_TOUCH_SLOT = 2;
    private static final int TOP_DISPLAY = 0;
    private static final int WAIT_FOR_RESULT = 1;
    // Android 13 MotionEvent.FLAG_NO_FOCUS_CHANGE keeps the IME on the lower deck during clicks.
    private static final int NO_FOCUS_CHANGE = 0x40;
    private static final int CLICK_BUTTONS = MotionEvent.BUTTON_PRIMARY | MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY;

    private final int mouseFlags;
    private final Object manager;
    private final Method inject;
    private final Method setMotionDisplayId;
    private final Method setKeyDisplayId;
    private final Method setActionButton;
    private final MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
    private final MotionEvent.PointerCoords[] points = {coords};
    private final MotionEvent.PointerProperties[] properties = {new MotionEvent.PointerProperties()};
    private final Map<Integer, Long> keyDownTimes = new LinkedHashMap<>();
    private final Map<Integer, MotionEvent.PointerCoords> touchSlots = new LinkedHashMap<>();
    private long touchDownTime;
    private int heldButtons;
    private int modifiers;
    private long mouseDownTime;

    private FlatMouseProcess(boolean keepImeFocus) throws Exception {
        mouseFlags = keepImeFocus ? NO_FOCUS_CHANGE : 0;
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
        run(Integer.parseInt(args[0]), Integer.parseInt(args[1]), null, false);
    }

    static void run(int width, int height, BufferedWriter keys, boolean keepImeFocus) throws Exception {
        FlatMouseProcess mouse = new FlatMouseProcess(keepImeFocus);
        try (BufferedReader commands = new BufferedReader(new InputStreamReader(System.in))) {
            System.out.println("ready");
            for (String line; (line = commands.readLine()) != null; ) {
                String[] parts = line.split(" ");
                try {
                    if (keys != null && parts.length == 3 && parts[0].equals("key")) {
                        int code = Integer.parseInt(parts[1]);
                        int state = Integer.parseInt(parts[2]);
                        if (state != 0 && state != 1) continue;
                        keys.write(line);
                        keys.newLine();
                        keys.flush();
                        mouse.modifiers = updateModifiers(mouse.modifiers, code, state == 1);
                        continue;
                    }
                    if (parts.length == 2) {
                        int code = Integer.parseInt(parts[1]);
                        switch (parts[0]) {
                            case "key-down" -> mouse.key(code, true);
                            case "key-up" -> mouse.key(code, false);
                            case "touch-up" -> mouse.liftTouch(code);
                        }
                        continue;
                    }
                    if (parts.length == 4) {
                        int slot = Integer.parseInt(parts[1]);
                        int x = Integer.parseInt(parts[2]);
                        int y = Integer.parseInt(parts[3]);
                        if (x < 0 || x >= width || y < 0 || y >= height) continue;
                        switch (parts[0]) {
                            case "touch-down" -> mouse.pressTouch(slot, x, y);
                            case "touch-move" -> mouse.moveTouch(slot, x, y);
                        }
                        continue;
                    }
                    if (parts.length != 3 && parts.length != 5) continue;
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
                            case "left-down" -> mouse.button(MotionEvent.BUTTON_PRIMARY, true);
                            case "left-up" -> mouse.button(MotionEvent.BUTTON_PRIMARY, false);
                            case "right-down" -> mouse.button(MotionEvent.BUTTON_SECONDARY, true);
                            case "right-up" -> mouse.button(MotionEvent.BUTTON_SECONDARY, false);
                            case "middle-down" -> mouse.button(MotionEvent.BUTTON_TERTIARY, true);
                            case "middle-up" -> mouse.button(MotionEvent.BUTTON_TERTIARY, false);
                            case "back-down" -> mouse.button(MotionEvent.BUTTON_BACK, true);
                            case "back-up" -> mouse.button(MotionEvent.BUTTON_BACK, false);
                            case "forward-down" -> mouse.button(MotionEvent.BUTTON_FORWARD, true);
                            case "forward-up" -> mouse.button(MotionEvent.BUTTON_FORWARD, false);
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
        } finally {
            if (!mouse.touchSlots.isEmpty()) mouse.sendTouch(MotionEvent.ACTION_CANCEL);
            mouse.key(KeyEvent.KEYCODE_Z, false);
            mouse.key(KeyEvent.KEYCODE_X, false);
            mouse.key(KeyEvent.KEYCODE_ENTER, false);
            mouse.key(KeyEvent.KEYCODE_TAB, false);
            mouse.key(KeyEvent.KEYCODE_DPAD_UP, false);
            mouse.key(KeyEvent.KEYCODE_DPAD_DOWN, false);
            mouse.key(KeyEvent.KEYCODE_DPAD_LEFT, false);
            mouse.key(KeyEvent.KEYCODE_DPAD_RIGHT, false);
            mouse.button(MotionEvent.BUTTON_PRIMARY, false);
            mouse.button(MotionEvent.BUTTON_SECONDARY, false);
            mouse.button(MotionEvent.BUTTON_TERTIARY, false);
            mouse.button(MotionEvent.BUTTON_BACK, false);
            mouse.button(MotionEvent.BUTTON_FORWARD, false);
        }
    }

    // Explicitly positioned mouse events do not inherit the hardware keyboard's meta state.
    static int updateModifiers(int current, int code, boolean down) {
        int mask = switch (code) {
            case 29 -> KeyEvent.META_CTRL_LEFT_ON;
            case 97 -> KeyEvent.META_CTRL_RIGHT_ON;
            case 42 -> KeyEvent.META_SHIFT_LEFT_ON;
            case 54 -> KeyEvent.META_SHIFT_RIGHT_ON;
            case 56 -> KeyEvent.META_ALT_LEFT_ON;
            case 100 -> KeyEvent.META_ALT_RIGHT_ON;
            case 125 -> KeyEvent.META_META_LEFT_ON;
            case 126 -> KeyEvent.META_META_RIGHT_ON;
            default -> 0;
        };
        return down ? current | mask : current & ~mask;
    }

    private void hover() throws Exception {
        if ((heldButtons & CLICK_BUTTONS) == 0) send(MotionEvent.ACTION_HOVER_MOVE, heldButtons, 0, SystemClock.uptimeMillis());
        else send(MotionEvent.ACTION_MOVE, heldButtons, 0, mouseDownTime);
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
        if ((heldButtons & button) != 0) return;
        try {
            button(button, true);
        } finally {
            button(button, false);
        }
        hover();
    }

    private void button(int button, boolean pressed) throws Exception {
        if (pressed == ((heldButtons & button) != 0)) return;
        boolean wasDown = (heldButtons & CLICK_BUTTONS) != 0;
        int next = pressed ? heldButtons | button : heldButtons & ~button;
        boolean isDown = (next & CLICK_BUTTONS) != 0;
        long time = wasDown ? mouseDownTime : SystemClock.uptimeMillis();
        if (!wasDown && isDown) {
            mouseDownTime = time;
            if (!send(MotionEvent.ACTION_DOWN, next, 0, time)) return;
        }
        heldButtons = next;
        int navigationKey = button == MotionEvent.BUTTON_BACK ? KeyEvent.KEYCODE_BACK :
                button == MotionEvent.BUTTON_FORWARD ? KeyEvent.KEYCODE_FORWARD : 0;
        if (navigationKey != 0 && pressed) key(navigationKey, true);
        send(pressed ? MotionEvent.ACTION_BUTTON_PRESS : MotionEvent.ACTION_BUTTON_RELEASE, next, button, time);
        if (wasDown && !isDown) send(MotionEvent.ACTION_UP, next, 0, time);
        if (navigationKey != 0 && !pressed) key(navigationKey, false);
    }

    private int pointerAction(int action, int slot) {
        int index = 0;
        for (int activeSlot : touchSlots.keySet()) {
            if (activeSlot == slot) break;
            index++;
        }
        return action | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
    }

    private void pressTouch(int slot, int x, int y) throws Exception {
        if (slot < 0 || slot > AIM_TOUCH_SLOT || touchSlots.containsKey(slot)) return;
        boolean first = touchSlots.isEmpty();
        if (first) touchDownTime = SystemClock.uptimeMillis();
        MotionEvent.PointerCoords point = new MotionEvent.PointerCoords();
        point.x = x;
        point.y = y;
        point.pressure = 1f;
        point.size = 1f;
        touchSlots.put(slot, point);
        if (!sendTouch(first ? MotionEvent.ACTION_DOWN : pointerAction(MotionEvent.ACTION_POINTER_DOWN, slot))) {
            touchSlots.remove(slot);
        }
    }

    private void moveTouch(int slot, int x, int y) throws Exception {
        MotionEvent.PointerCoords point = touchSlots.get(slot);
        if (point == null || (point.x == x && point.y == y)) return;
        point.x = x;
        point.y = y;
        sendTouch(MotionEvent.ACTION_MOVE);
    }

    private void liftTouch(int slot) throws Exception {
        if (!touchSlots.containsKey(slot)) return;
        int action = touchSlots.size() == 1 ? MotionEvent.ACTION_UP : pointerAction(MotionEvent.ACTION_POINTER_UP, slot);
        sendTouch(action);
        touchSlots.remove(slot);
    }

    private boolean sendTouch(int action) throws Exception {
        int count = touchSlots.size();
        MotionEvent.PointerProperties[] fingers = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] locations = new MotionEvent.PointerCoords[count];
        int index = 0;
        for (Map.Entry<Integer, MotionEvent.PointerCoords> contact : touchSlots.entrySet()) {
            MotionEvent.PointerProperties finger = new MotionEvent.PointerProperties();
            finger.id = contact.getKey();
            finger.toolType = MotionEvent.TOOL_TYPE_FINGER;
            fingers[index] = finger;
            locations[index++] = contact.getValue();
        }
        MotionEvent event = MotionEvent.obtain(touchDownTime, SystemClock.uptimeMillis(), action, count,
                fingers, locations, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            setMotionDisplayId.invoke(event, TOP_DISPLAY);
            return Boolean.TRUE.equals(inject.invoke(manager, event, WAIT_FOR_RESULT));
        } finally {
            event.recycle();
        }
    }

    private void key(int keyCode, boolean pressed) throws Exception {
        boolean navigation = keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_FORWARD;
        if (!navigation && keyCode != KeyEvent.KEYCODE_Z && keyCode != KeyEvent.KEYCODE_X &&
                keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_TAB &&
                keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN &&
                keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return;
        Long saved = keyDownTimes.get(keyCode);
        if (pressed == (saved != null)) return;
        long now = SystemClock.uptimeMillis();
        long downTime = pressed ? now : saved;
        if (pressed) keyDownTimes.put(keyCode, downTime);
        else keyDownTimes.remove(keyCode);
        KeyEvent event = new KeyEvent(downTime, now, pressed ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, navigation ? InputDevice.SOURCE_MOUSE : InputDevice.SOURCE_KEYBOARD);
        setKeyDisplayId.invoke(event, TOP_DISPLAY);
        inject.invoke(manager, event, WAIT_FOR_RESULT);
    }

    private boolean send(int action, int buttons, int actionButton, long downTime) throws Exception {
        coords.pressure = (buttons & CLICK_BUTTONS) != 0 ? 1f : 0f;
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 1,
                properties, points, KeyEvent.normalizeMetaState(modifiers), buttons, 1f, 1f, 0, 0,
                InputDevice.SOURCE_MOUSE, mouseFlags);
        try {
            setMotionDisplayId.invoke(event, TOP_DISPLAY);
            if (actionButton != 0) setActionButton.invoke(event, actionButton);
            return Boolean.TRUE.equals(inject.invoke(manager, event, WAIT_FOR_RESULT));
        } finally {
            event.recycle();
        }
    }
}
