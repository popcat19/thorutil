// Purpose: Present the unprivileged Thor Wayland guest on a dedicated Android surface.
package app.trierarch.wayland;

import android.app.Activity;
import android.app.Presentation;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.FrameLayout;
import dev.popcat19.thorutil.trackpad.TrackpadButton;
import dev.popcat19.thorutil.trackpad.TrackpadTouchView;
import kotlin.Unit;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.*;
import java.io.File;

// JNI names are fixed by Trierarch v0.6.1's WaylandBridge ABI.
final class WaylandBridge {
    static {
        System.loadLibrary("ffi");
        System.loadLibrary("wayland-server");
        System.loadLibrary("trierarch-wayland-host");
    }
    native boolean nativeStart(String directory, String mode, int scale);
    native void nativeStop();
    native void nativeConfigureVulkanProbe(String tools, String drivers, String libs, String tmp);
    native void nativeAttachSurface(Surface surface);
    native void nativeSetOutputSize(int width, int height);
    native boolean nativeSetKeyboardKey(int code, int scan, boolean pressed, int time);
    native void nativeMovePointerAbsolute(float x, float y, int time);
    native void nativeMovePointerRelative(float x, float y, int time);
    native boolean nativeSetKeyboardEvdevKey(int code, boolean pressed, int time);
    native void nativeSetPointerButton(int button, boolean pressed, int time);
    native void nativeScrollPointer(float dx, float dy, int source, int time);
    native void nativeResetPointer(int time);
}

public final class ThorDisplay extends Activity implements SurfaceHolder.Callback {
    private final WaylandBridge host = new WaylandBridge();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running;
    private SurfaceView view;
    private PadEditor editor;
    private Pad pad;
    private boolean tested;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new SurfaceView(this);
        view.getHolder().setFixedSize(1280, 720);
        view.getHolder().addCallback(this);
        view.setFocusable(false);
        view.setOnTouchListener((v, e) -> pointer(e));
        view.setOnGenericMotionListener((v, e) -> pointer(e));
        // Thor routes the pinned IME through the activity's display, even for Presentation windows.
        editor = new PadEditor(this, new WaylandKeys.Sink() {
            @Override public boolean androidKey(int key, boolean down) {
                return running && host.nativeSetKeyboardKey(key, 0, down, now());
            }
            @Override public boolean evdev(int key, boolean down) {
                return running && host.nativeSetKeyboardEvdevKey(key, down, now());
            }
        });
        editor.addView(view);
        setContentView(editor);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        WindowInsetsController bars = getWindow().getInsetsController();
        bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsets.Type.systemBars());
        String libs = getApplicationInfo().nativeLibraryDir + "/";
        File runtime = new File(getFilesDir(), "runtime");
        if (!runtime.isDirectory() && !runtime.mkdir()) throw new IllegalStateException("runtime");
        host.nativeConfigureVulkanProbe(libs + "libadrenotools.so", libs, libs, getCacheDir() + "/");
        running = host.nativeStart(runtime.getPath(), "dmabuf", 100);
        if (!running) throw new IllegalStateException("Wayland host failed");
    }

    @Override protected void onStart() {
        super.onStart();
        if (!getIntent().getBooleanExtra("pad", false)) return;
        DisplayManager manager = getSystemService(DisplayManager.class);
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (!"Screen-2".equals(display.getName()) || display.getState() != Display.STATE_ON) continue;
            try {
                pad = new Pad(display);
                pad.show();
                return;
            } catch (WindowManager.InvalidDisplayException ex) {
                Log.w("ThorDisplay", "Lower display unavailable", ex);
                pad = null;
            }
        }
        Log.w("ThorDisplay", "Open Thor with Screen-2 enabled to use --pad");
    }

    @Override protected void onStop() {
        if (pad != null) pad.dismiss();
        pad = null;
        super.onStop();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        host.nativeSetOutputSize(1280, 720);
        host.nativeAttachSurface(holder.getSurface());
        if (getIntent().getBooleanExtra("check", false)) sample(24);
    }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {
        host.nativeSetOutputSize(w, height);
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        handler.removeCallbacksAndMessages(null);
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (running) host.nativeStop();
        running = false;
        super.onDestroy();
    }

    // Inspect only this SurfaceView, never the Android framebuffer or other apps.
    private void sample(int left) {
        handler.postDelayed(() -> {
            if (!running || !view.getHolder().getSurface().isValid()) return;
            Bitmap frame = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
            PixelCopy.request(view, frame, status -> {
                int different = 0;
                if (status == PixelCopy.SUCCESS) {
                    int first = frame.getPixel(0, 0);
                    for (int y = 0; y < frame.getHeight(); y++)
                        for (int x = 0; x < frame.getWidth(); x++)
                            if (frame.getPixel(x, y) != first) different++;
                }
                Log.i("ThorDisplay", "copy=" + status + " varied=" + different);
                if (different > 100 && pad != null && !tested) {
                    tested = true;
                    handler.postDelayed(pad::exerciseKeyboard, 2000);
                }
                frame.recycle();
                if (left > 1 && running) sample(left - 1);
            }, handler);
        }, 500);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        if (!running || key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_VOLUME_UP
                || key == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e);
        return host.nativeSetKeyboardKey(key, e.getScanCode(), e.getAction() == KeyEvent.ACTION_DOWN,
                (int)e.getEventTime()) || super.dispatchKeyEvent(e);
    }

    private int color(String key) {
        String hex = getIntent().getStringExtra(key);
        if (hex == null || !hex.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException(key);
        return Color.parseColor("#" + hex);
    }

    private static int now() { return (int)SystemClock.uptimeMillis(); }

    private void chord(int... keys) {
        if (!running) return;
        for (int key : keys) host.nativeSetKeyboardEvdevKey(key, true, now());
        for (int i = keys.length - 1; i >= 0; i--) host.nativeSetKeyboardEvdevKey(keys[i], false, now());
    }

    // Trierarch's PointerEventSink takes logical buttons, then translates to evdev.
    private static final int LEFT = 1, MIDDLE = 2, RIGHT = 3;

    // Trierarch converts 100 units of wheel motion into one discrete step.
    private void wheel(float horizontal, float vertical) {
        if (running) host.nativeScrollPointer(-100f * horizontal, -100f * vertical, 0, now());
    }

    private void click(int button) {
        if (!running) return;
        host.nativeSetPointerButton(button, true, now());
        host.nativeSetPointerButton(button, false, now());
    }

    private final class Pad extends Presentation {
        private final float density;
        private TrackpadTouchView area;
        private boolean dragging;
        private Button left, right;
        private Button keyboard;

        Pad(Display display) {
            super(ThorDisplay.this, display);
            density = getContext().getResources().getDisplayMetrics().density;
        }

        private int dp(int value) { return Math.round(density * value); }

        private void tile(TextView view, String text, int stroke) {
            view.setText(text);
            view.setGravity(Gravity.CENTER);
            view.setTextColor(color("foreground"));
            GradientDrawable background = new GradientDrawable();
            background.setColor(color("background"));
            background.setStroke(dp(1), stroke);
            background.setCornerRadius(dp(16));
            view.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(color("color8")), background, null));
        }

        private Button key(LinearLayout row, String text, Runnable action) {
            Button button = new Button(getContext());
            button.setAllCaps(false);
            button.setTextSize(14);
            button.setPadding(0, 0, 0, 0);
            tile(button, text, color("color4"));
            button.setOnClickListener(v -> action.run());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(56), 1);
            params.setMargins(dp(3), dp(4), dp(3), 0);
            row.addView(button, params);
            return button;
        }

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            LinearLayout root = new LinearLayout(getContext());
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(12), dp(12), dp(12), dp(12));
            root.setBackgroundColor(color("background"));
            FrameLayout surface = new FrameLayout(getContext());
            TextView hint = new TextView(getContext());
            tile(hint, "Tap to click  ·  Two fingers to scroll\nTwo-finger tap for right click", color("color8"));
            hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            surface.addView(hint);
            area = new TrackpadTouchView(getContext(), (dx, dy) -> {
                if (running) host.nativeMovePointerRelative(dx, dy, now());
                return Unit.INSTANCE;
            }, this::tap, true, (horizontal, vertical) -> {
                wheel(horizontal, vertical);
                return Unit.INSTANCE;
            }, this::hold, hint.getText(), () -> 100);
            surface.addView(area);
            root.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout mouse = new LinearLayout(getContext());
            root.addView(mouse);
            left = key(mouse, "Left", () -> click(LEFT));
            right = key(mouse, "Right", () -> click(RIGHT));
            key(mouse, "Esc", () -> chord(1));
            key(mouse, "Enter", () -> chord(28));
            LinearLayout keys = new LinearLayout(getContext());
            // Floating keyboards can cover the bottom row without reporting their full height.
            root.addView(keys, 0);
            // Linux evdev Alt+Space, Alt+Return and Alt+Q.
            key(keys, "Launcher", () -> chord(56, 57));
            key(keys, "Terminal", () -> chord(56, 28));
            key(keys, "Close", () -> chord(56, 16));
            keyboard = key(keys, "Keyboard", () -> editor.toggle(root));
            Window window = getWindow();
            window.getAttributes().setFitInsetsTypes(0);
            // Keep the activity as Android's input target and let the IME draw above the pad.
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets space = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.ime());
                root.setPadding(dp(12) + space.left, dp(12) + space.top,
                        dp(12) + space.right, dp(12) + space.bottom);
                return insets;
            });
            setContentView(root);
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            root.post(() -> Log.i("ThorDisplay", "pad display=" + getDisplay().getDisplayId()
                    + " size=" + root.getWidth() + "x" + root.getHeight()));
        }

        private Unit tap(TrackpadButton button) {
            switch (button) {
                case PRIMARY: click(LEFT); break;
                case SECONDARY: click(RIGHT); break;
                case TERTIARY: click(MIDDLE); break;
                // Passthrough belongs to the standalone ThorUtil overlay.
                case EXIT: break;
                default: break;
            }
            return Unit.INSTANCE;
        }

        private Unit hold(boolean pressed) {
            if (running && dragging != pressed) host.nativeSetPointerButton(LEFT, pressed, now());
            dragging = pressed;
            return Unit.INSTANCE;
        }

        @Override protected void onStop() {
            editor.hideKeyboard();
            hold(false);
            super.onStop();
        }

        // Check only this presentation's listeners. Never inject global Android events.
        private void exerciseKeyboard() {
            if (!running || !isShowing()) return;
            host.nativeMovePointerAbsolute(640, 360, now());
            keyboard.performClick();
            editor.postDelayed(() -> {
                if (!running || !isShowing() || !editor.exercise(area)) {
                    Log.w("ThorDisplay", "IME input check failed");
                    return;
                }
                handler.postDelayed(() -> {
                    if (!running || !isShowing()) return;
                    exerciseGesture(2, true);
                    handler.postDelayed(() -> {
                        if (!running || !isShowing()) return;
                        chord(28);
                        keyboard.performClick();
                        handler.postDelayed(() -> {
                            if (!running || !isShowing()) return;
                            if (!editor.showing(area)) Log.i("ThorDisplay", "IME show, input and hide passed");
                            exercise();
                        }, 900);
                    }, 350);
                }, 400);
            }, 1000);
        }

        void exercise() {
            if (!running || !isShowing() || !area.isShown()) return;
            long start = SystemClock.uptimeMillis();
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
                float px = action == MotionEvent.ACTION_DOWN ? 40 : 135;
                MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, px, 80, 0);
                event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                area.dispatchTouchEvent(event);
                event.recycle();
            }
            handler.postDelayed(() -> {
                if (!running || !isShowing()) return;
                left.performClick();
                right.performClick();
                for (int count = 1; count <= 4; count++) exerciseGesture(count, false);
                handler.postDelayed(() -> {
                    if (!running || pad != this || !isShowing() || !area.isShown()) return;
                    if (editor.exerciseMeta()) Log.i("ThorDisplay", "pad retained and Meta+A sent");
                }, 350);
            }, 250);
        }

        private void exerciseGesture(int count, boolean scroll) {
            long start = SystemClock.uptimeMillis();
            MotionEvent.PointerProperties[] fingers = new MotionEvent.PointerProperties[4];
            MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[4];
            for (int i = 0; i < 4; i++) {
                fingers[i] = new MotionEvent.PointerProperties();
                fingers[i].id = i;
                fingers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
                points[i] = new MotionEvent.PointerCoords();
                // Separate the gestures so the next down cannot arm double-tap drag.
                points[i].x = 80 + count * 80 + i * 60;
                points[i].y = scroll ? dp(150) : 100;
            }
            for (int step = 0; step < count * 2; step++) {
                if (scroll && step == count) {
                    for (MotionEvent.PointerCoords point : points) point.y -= dp(100);
                    MotionEvent swipe = MotionEvent.obtain(start, SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_MOVE, count, fingers, points, 0, 0, 1, 1,
                            0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
                    area.dispatchTouchEvent(swipe);
                    swipe.recycle();
                }
                int index = Math.min(step, count * 2 - 1 - step);
                int action = step < count ? MotionEvent.ACTION_POINTER_DOWN : MotionEvent.ACTION_POINTER_UP;
                if (index == 0) action = step == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP;
                MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(),
                        action | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT), index + 1,
                        fingers, points, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
                area.dispatchTouchEvent(event);
                event.recycle();
            }
        }
    }

    private boolean pointer(MotionEvent e) {
        if (!running || view.getWidth() == 0 || view.getHeight() == 0) return false;
        int time = (int)e.getEventTime();
        host.nativeMovePointerAbsolute(e.getX() * 1280 / view.getWidth(),
                e.getY() * 720 / view.getHeight(), time);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: host.nativeSetPointerButton(LEFT, true, time); break;
            case MotionEvent.ACTION_UP: host.nativeSetPointerButton(LEFT, false, time); break;
            case MotionEvent.ACTION_CANCEL: host.nativeResetPointer(time); break;
            case MotionEvent.ACTION_SCROLL:
                wheel(e.getAxisValue(MotionEvent.AXIS_HSCROLL), e.getAxisValue(MotionEvent.AXIS_VSCROLL));
                break;
        }
        return true;
    }
}
