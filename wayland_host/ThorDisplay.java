// Purpose: Present the unprivileged Thor Wayland guest on a dedicated Android surface.
package app.trierarch.wayland;

import android.app.Activity;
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
    native void nativeSetPointerButton(int button, boolean pressed, int time);
    native void nativeScrollPointer(float dx, float dy, int source, int time);
    native void nativeResetPointer(int time);
}

public final class ThorDisplay extends Activity implements SurfaceHolder.Callback {
    private final WaylandBridge host = new WaylandBridge();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running;
    private SurfaceView view;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new SurfaceView(this);
        view.getHolder().setFixedSize(1280, 720);
        view.getHolder().addCallback(this);
        view.setOnTouchListener((v, e) -> pointer(e));
        view.setOnGenericMotionListener((v, e) -> pointer(e));
        setContentView(view);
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

    private boolean pointer(MotionEvent e) {
        if (!running || view.getWidth() == 0 || view.getHeight() == 0) return false;
        int time = (int)e.getEventTime();
        host.nativeMovePointerAbsolute(e.getX() * 1280 / view.getWidth(),
                e.getY() * 720 / view.getHeight(), time);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: host.nativeSetPointerButton(0x110, true, time); break;
            case MotionEvent.ACTION_UP: host.nativeSetPointerButton(0x110, false, time); break;
            case MotionEvent.ACTION_CANCEL: host.nativeResetPointer(time); break;
            case MotionEvent.ACTION_SCROLL:
                host.nativeScrollPointer(e.getAxisValue(MotionEvent.AXIS_HSCROLL) * 12,
                        -e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 12, 0, time);
                break;
        }
        return true;
    }
}
