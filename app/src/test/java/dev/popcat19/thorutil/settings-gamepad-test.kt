package dev.popcat19.thorutil

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.popcat19.thorutil.audio.AppVolumeStore
import dev.popcat19.thorutil.audio.dsp.DspRoute
import dev.popcat19.thorutil.audio.dsp.DspStore
import dev.popcat19.thorutil.display_saturation.PanelShell
import dev.popcat19.thorutil.display_saturation.SaturationControl
import dev.popcat19.thorutil.onboarding.ProfileAction
import dev.popcat19.thorutil.pmd.PromptGlyph
import dev.popcat19.thorutil.pmd.PromptPress
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

// Purpose: Exercise the real settings focus tree and controller bindings through Android key dispatch.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w1097dp-h617dp-land-mdpi")
class SettingsGamepadTest {
    private lateinit var activity: MainActivity
    private lateinit var frame: Bitmap
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val view get() = activity.window.decorView

    // Robolectric can advance the clock without laying out newly expanded Compose bodies.
    private fun settle(window: View = view) {
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(350))
        window.measure(MeasureSpec.makeMeasureSpec(view.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(view.height, MeasureSpec.EXACTLY))
        window.layout(0, 0, view.width, view.height)
        window.draw(Canvas(frame))
        main.idleFor(Duration.ofMillis(350))
    }

    private fun send(code: Int, action: Int, repeat: Int = 0) {
        activity.window.callback.dispatchKeyEvent(KeyEvent(0, 0, action, code, repeat))
    }

    private fun key(code: Int) {
        send(code, KeyEvent.ACTION_DOWN)
        send(code, KeyEvent.ACTION_UP)
        settle()
    }

    private fun nodes(window: View = view): List<SemanticsNode> {
        fun composeRoot(child: View): RootForTest? = when (child) {
            is RootForTest -> child
            is ViewGroup -> (0 until child.childCount).firstNotNullOfOrNull { composeRoot(child.getChildAt(it)) }
            else -> null
        }
        val root = checkNotNull(composeRoot(window)).semanticsOwner.rootSemanticsNode
        fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        return flatten(root)
    }

    private fun SemanticsNode.labels() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun focused(label: String): Int {
        val node = nodes().single { it.config.getOrNull(SemanticsProperties.Focused) == true }
        assertTrue("Expected $label, focused ${node.labels()}", label in node.labels())
        assertFalse("$label outside viewport", node.boundsInRoot.isEmpty)
        return node.id
    }

    private fun checkMute() {
        repeat(2) { key(KeyEvent.KEYCODE_BUTTON_R1) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        repeat(5) { if (nodes().count { "Mute" in it.labels() } < 2) settle() }
        focused("Per-app volume")
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        val first = focused("Mute")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("100%")
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(first, focused("Mute"))
        send(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN)
        send(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, repeat = 1)
        send(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP)
        settle()
        assertTrue(AppVolumeStore.get(ctx, "one.player").muted)
        assertFalse(AppVolumeStore.get(ctx, "two.player").muted)
        assertEquals(first, focused("Unmute"))
        key(KeyEvent.KEYCODE_BUTTON_A)
        assertFalse(AppVolumeStore.get(ctx, "one.player").muted)
        repeat(2) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertNotEquals(first, focused("Mute"))
        repeat(2) { key(KeyEvent.KEYCODE_DPAD_UP) }
        assertEquals(first, focused("Mute"))
        repeat(5) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        val offset = Prefs.volumeOffset(ctx)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(offset + 1, Prefs.volumeOffset(ctx))
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(offset, Prefs.volumeOffset(ctx))
        key(KeyEvent.KEYCODE_BUTTON_B)
    }

    private fun checkControllerInputs() {
        repeat(2) { key(KeyEvent.KEYCODE_BUTTON_R1) }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_BUTTON_A)
        val aim = nodes().filter { "Aim" in it.labels() }.map { it.id }
        assertEquals(4, aim.size)
        val limit = nodes().size
        for (i in 0 until limit) {
            if (nodes().any { it.id == aim.first() && it.config.getOrNull(SemanticsProperties.Focused) == true }) break
            key(KeyEvent.KEYCODE_DPAD_DOWN)
        }
        for (id in aim) {
            assertEquals(id, focused("Aim"))
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            focused("Tap")
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            focused("Disabled")
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            focused("Disabled")
            key(KeyEvent.KEYCODE_DPAD_DOWN)
        }
        key(KeyEvent.KEYCODE_BUTTON_B)
    }

    private fun checkFeedback() {
        repeat(3) { key(KeyEvent.KEYCODE_BUTTON_L1) }
        repeat(5) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        focused("Mouse mode toast")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("Mouse mode haptic feedback")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        focused("Pointer screen toast")
        val target = nodes().single { "Test" in it.labels() }.boundsInRoot
        fun badge(): Bitmap {
            settle()
            return Bitmap.createBitmap(frame, target.left.toInt(), target.top.toInt(), target.width.toInt(), target.height.toInt())
        }
        val rest = badge()
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_DOWN)
        val held = badge()
        assertFalse("Y must visibly press Test", rest.sameAs(held))
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_DOWN, repeat = 1)
        assertTrue(held.sameAs(badge()))
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_UP)
        assertTrue(rest.sameAs(badge()))
        key(KeyEvent.KEYCODE_BUTTON_B)
    }

    private fun checkBootApps() {
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_UP) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        focused("Remove")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        focused("Boot")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("Keep alive")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        focused("Remove")
        key(KeyEvent.KEYCODE_DPAD_UP)
        focused("Boot")
        val boot = nodes().first { "Boot" in it.labels() }.boundsInRoot.center
        val now = android.os.SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, boot.x, boot.y, 0)
            activity.dispatchTouchEvent(event)
            event.recycle()
        }
        settle()
        assertFalse(AutoLaunch.list(ctx).first().onBoot)
        assertTrue(AutoLaunch.list(ctx).last().onBoot)
    }

    @Test fun heldPromptsAreIsolatedByDeviceAndCancelledWithoutARelease() {
        val keys = PromptPress()
        val glyph = PromptGlyph.Y
        fun down(device: Int) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y, 0, 0, device, 0)
        keys.observe(down(10))
        keys.observe(down(11))
        keys.onInputDeviceRemoved(10)
        assertTrue(glyph in keys)
        keys.onInputDeviceRemoved(11)
        assertFalse(glyph in keys)
        keys.observe(down(10))
        keys.clear()
        assertFalse(glyph in keys)
    }

    private fun settleDisplay() {
        settle()
        val drained = CountDownLatch(1)
        Bg.post { drained.countDown() }
        assertTrue(drained.await(3, TimeUnit.SECONDS))
        settle()
    }

    private fun answerDspWarning(code: Int) {
        val dialog = checkNotNull(ShadowDialog.getLatestDialog())
        assertTrue(dialog.isShowing)
        val decor = checkNotNull(dialog.window).decorView
        decor.dispatchWindowFocusChanged(true)
        settle(decor)
        val labels = nodes(decor).flatMap { it.labels() }
        for (label in listOf("Live DSP tuning", "Wired", "101%", "Cancel", "Continue")) assertTrue(label, label in labels)
        assertEquals(100, DspStore.read(ctx).level(DspRoute.WIRED))
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            decor.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0))
        }
        settle()
        assertFalse(dialog.isShowing)
    }

    private fun checkLiveDsp() {
        val original = DspStore.read(ctx)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val model = Build.MODEL
        val sdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build::class.java, "MODEL", "AYN Thor")
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 33)
            key(KeyEvent.KEYCODE_BUTTON_A)
            focused("Speakers 100%")
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            focused("Wired 100%")
            key(KeyEvent.KEYCODE_BUTTON_A)
            assertTrue(nodes().any { "Wired (%)" in it.labels() })
            assertFalse(nodes().any { "Import APO" in it.labels() })
            repeat(2) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            key(KeyEvent.KEYCODE_BUTTON_A)
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            answerDspWarning(KeyEvent.KEYCODE_BUTTON_B)
            assertEquals(original, DspStore.read(ctx))
            assertTrue(nodes().any { "Wired 100%" in it.labels() })
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            answerDspWarning(KeyEvent.KEYCODE_BUTTON_START)
            assertEquals(101, DspStore.read(ctx).level(DspRoute.WIRED))
            assertTrue(nodes().any { "Wired 101%" in it.labels() })
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
            assertEquals(102, DspStore.read(ctx).level(DspRoute.WIRED))
            assertTrue(nodes().any { "Wired 102%" in it.labels() })
            key(KeyEvent.KEYCODE_BUTTON_B)
            key(KeyEvent.KEYCODE_BUTTON_B)
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
            ReflectionHelpers.setStaticField(Build::class.java, "MODEL", model)
            DspStore.save(ctx, original)
        }
    }

    private fun checkSaturation(shell: PanelShell) {
        key(KeyEvent.KEYCODE_BUTTON_L1)
        repeat(2) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        settleDisplay()
        focused("70%")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        focused("80%")
        key(KeyEvent.KEYCODE_BUTTON_A)
        settleDisplay()
        assertEquals(80, shell.level)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_DOWN)
        settleDisplay()
        assertEquals(87, shell.level)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_UP)
        settleDisplay()
        assertEquals(80, shell.level)
        val prompt = nodes().single { "Hold to compare" in it.labels() }.boundsInRoot.center
        val down = android.os.SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, prompt.x, prompt.y, 0)
            activity.dispatchTouchEvent(event)
            event.recycle()
            settleDisplay()
            assertEquals(if (action == MotionEvent.ACTION_DOWN) 87 else 80, shell.level)
        }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_BUTTON_A)
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        settleDisplay()
        assertEquals(79, shell.level)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_DOWN)
        settleDisplay()
        assertEquals(87, shell.level)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_UP)
        settleDisplay()
        assertEquals(79, shell.level)
        key(KeyEvent.KEYCODE_BUTTON_B)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_DOWN)
        settleDisplay()
        assertEquals(87, shell.level)
        key(KeyEvent.KEYCODE_BUTTON_B)
        settleDisplay()
        assertEquals(79, shell.level)
        send(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.ACTION_UP)
        assertEquals(listOf(80, 87, 80, 87, 80, 79, 87, 79, 87, 79), shell.writes)
    }

    @Test fun settingsControllerRoute() {
        Prefs.updateProfile(ctx, ProfileAction.NOT_NOW)
        Prefs.setAppVolumeEnabled(ctx, true)
        Prefs.setAppVolumeLevels(ctx, """{"one.player":60,"two.player":80}""")
        AutoLaunch.save(ctx, listOf(ManagedApp("one.player", "One"), ManagedApp("two.player", "Two")))
        val shell = PanelShell(87)
        val prefs = ctx.getSharedPreferences("gamepad-display", 0)
        ReflectionHelpers.setStaticField(SaturationControl::class.java, "instance", SaturationControl(prefs, shell.display))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            controller.windowFocusChanged(true)
            activity = controller.get()
            frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            settle()
            checkMute()
            checkLiveDsp()
            checkSaturation(shell)
            checkControllerInputs()
            checkFeedback()
            checkBootApps()
        } finally {
            controller.pause().stop().destroy()
            ReflectionHelpers.setStaticField(SaturationControl::class.java, "instance", null)
        }
    }
}
