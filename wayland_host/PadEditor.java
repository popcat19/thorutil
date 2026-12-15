// Purpose: Serve the current Android IME for the lower pad without a local text field.
package app.trierarch.wayland;

import android.content.Context;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

final class PadEditor extends FrameLayout {
    private final WaylandKeys keys;
    private final InputMethodManager ime;
    private Connection current;
    private boolean requested;
    private final Runnable bindKeyboard = this::bindKeyboard;

    private void bindKeyboard() {
        if (!requested || !isAttachedToWindow() || !hasWindowFocus() || !requestFocus()) return;
        ime.restartInput(this);
        ime.showSoftInput(this, 0);
        getWindowInsetsController().show(WindowInsets.Type.ime());
    }

    PadEditor(Context context, WaylandKeys.Sink sink) {
        super(context);
        keys = new WaylandKeys(sink);
        ime = context.getSystemService(InputMethodManager.class);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setFocusableInTouchMode(true);
    }

    @Override public boolean onCheckIsTextEditor() { return true; }

    @Override public InputConnection onCreateInputConnection(EditorInfo info) {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        info.imeOptions = EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        info.initialSelStart = info.initialSelEnd = 0;
        if (current != null) current.closeConnection();
        current = new Connection();
        return current;
    }

    boolean showing(View pad) { return visible(this) || visible(pad); }

    private static boolean visible(View view) {
        WindowInsets insets = view.getRootWindowInsets();
        return insets != null && insets.isVisible(WindowInsets.Type.ime());
    }

    void toggle(View pad) {
        if (showing(pad) && isFocused() && ime.isActive(this)) {
            hideKeyboard();
            return;
        }
        requested = true;
        requestFocusFromTouch();
        removeCallbacks(bindKeyboard);
        post(bindKeyboard);
    }

    void hideKeyboard() {
        requested = false;
        removeCallbacks(bindKeyboard);
        if (isAttachedToWindow() && ime.isActive(this)) ime.hideSoftInputFromWindow(getWindowToken(), 0);
        keys.reset();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) keys.reset();
        else if (requested) {
            removeCallbacks(bindKeyboard);
            post(bindKeyboard);
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (current != null) current.closeConnection();
        super.onDetachedFromWindow();
    }

    boolean exercise(View pad) {
        InputConnection input = current;
        if (input == null || !isFocused() || !hasWindowFocus() || !ime.isActive(this) || !showing(pad)) return false;
        return input.commitText("thorx", 1) && input.deleteSurroundingText(1, 0);
    }

    boolean exerciseMeta() {
        InputConnection input = current;
        if (input == null) return false;
        boolean accepted = input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_META_LEFT));
        accepted &= input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A));
        accepted &= input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A));
        accepted &= input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_META_LEFT));
        return accepted;
    }

    private final class Connection extends BaseInputConnection {
        private String composing = "";

        Connection() { super(PadEditor.this, true); }

        @Override public void closeConnection() {
            if (current != this) return;
            current = null;
            composing = "";
            keys.reset();
            super.closeConnection();
        }

        @Override public boolean setComposingText(CharSequence text, int cursor) {
            if (current != this) return false;
            composing = text.toString();
            return true;
        }

        @Override public boolean finishComposingText() { return commitText(composing, 1); }

        @Override public boolean commitText(CharSequence text, int cursor) {
            composing = "";
            return current == this && keys.text(text);
        }

        @Override public boolean sendKeyEvent(KeyEvent event) {
            if (current != this) return false;
            int action = event.getAction();
            if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
            return keys.key(event.getKeyCode(), action == KeyEvent.ACTION_DOWN,
                    KeyEvent.normalizeMetaState(event.getMetaState()));
        }

        @Override public boolean performEditorAction(int action) { return current == this && keys.tap(28); }

        @Override public boolean deleteSurroundingText(int before, int after) {
            if (current != this || before < 0 || after < 0 || before > 4096 || after > 4096) return false;
            for (int i = 0; i < before; i++) if (!keys.tap(14)) return false;
            for (int i = 0; i < after; i++) if (!keys.tap(111)) return false;
            return true;
        }

        @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
            return deleteSurroundingText(before, after);
        }
    }
}
