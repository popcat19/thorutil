package dev.popcat19.thorutil.display_saturation

import android.app.Application
import android.content.Context
import dev.popcat19.thorutil.Priv
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Purpose: Exercise observed Thor transforms, rollback and opt-in boot policy without device access.
internal class PanelShell(var level: Int = 100) {
    val writes = mutableListOf<Int>()
    var denied = false
    var mismatch = false
    var splitAt: Int? = null
    var live = true
    val display = SurfaceSaturation(::run, { live }, {})

    private fun run(command: String): Priv.Result {
        if (command.startsWith("dumpsys SurfaceFlinger")) {
            val second = if (mismatch || level == splitAt) level + 1 else level
            return Priv.Result(0, matrix(level) + "\n  " + matrix(second))
        }
        check(command.startsWith("service call SurfaceFlinger 1022 f "))
        val requested = (command.substringAfterLast(' ').toDouble() * 100).roundToInt()
        writes.add(requested)
        if (denied) return Priv.Result(0, "Result: Parcel(Error: Operation not permitted)")
        level = requested
        return Priv.Result(0, "Result: Parcel(NULL)")
    }

    private fun matrix(percent: Int): String {
        val scale = percent / 100.0
        val weights = listOf(0.213, 0.715, 0.072)
        val rgb = listOf(1.0, 0.778, 0.567).mapIndexed { i, gain ->
            weights.mapIndexed { j, weight ->
                val value = (weight * (1 - scale) + if (i == j) scale else 0.0) * gain
                String.format(Locale.ROOT, "%.3f", value)
            }.joinToString(",", "[", ",0.000]")
        }
        return rgb.joinToString("", "colorTransformMatrix=[", "[0.000,0.000,0.000,1.000]]")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SaturationTest {
    private val shell = PanelShell()
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("test-display", Context.MODE_PRIVATE)
    private val control by lazy { SaturationControl(prefs, shell.display) }

    @Test fun resolvesNightLightWithAllWholePercentFactors() {
        for (value in 0..200) {
            shell.level = value
            assertEquals(value, shell.display.read())
        }
    }

    @Test fun bothNightLightMatricesFromThorAgree() {
        val matrix = "colorTransformMatrix=[[0.843,0.143,0.014,0.000][0.033,0.734,0.011,0.000]" +
            "[0.024,0.081,0.462,0.000][0.000,0.000,0.000,1.000]]"
        fun read(line: String) = SurfaceSaturation({ Priv.Result(0, line) }, { true }).read()
        assertEquals(80, read("$matrix\n$matrix"))
        assertNull(read(matrix))
        for (invalid in listOf("NaN", "0.333", "unknown", "Infinity")) {
            val altered = matrix.replace("0.734", invalid)
            assertNull(read("$altered\n$altered"))
        }
    }

    @Test fun repeatedAdjustmentsPreserveOriginalAcrossReleaseAndRecreation() {
        shell.level = 87
        control.apply(70)
        control.apply(80)
        control.compare(true)
        control.compare(true)
        assertEquals(87, shell.level)
        control.compare(false)
        assertEquals(80, shell.level)
        val reopened = SaturationControl(prefs, shell.display)
        reopened.apply(100)
        reopened.restore()
        assertEquals(listOf(70, 80, 87, 80, 100, 87), shell.writes)
        assertFalse(reopened.automatic)
    }

    @Test fun externalOverrideBecomesNewBaselineAndComparisonCannotClobberIt() {
        control.apply(80)
        control.compare(true)
        shell.level = 110
        assertEquals(110, control.compare(false).level)
        control.apply(74)
        assertEquals(110, control.restore().level)
        assertEquals(110, shell.level)
    }

    @Test fun stockStaysUntouchedUntilOptInAndRestoreDisablesAuto() {
        assertEquals(SaturationState(100, 100, false), control.inspect())
        assertEquals(70, control.optInLevel(100))
        control.reapply()
        assertTrue(shell.writes.isEmpty())
        assertEquals(SaturationState(70, 100, true), control.auto(true))
        assertEquals(70, shell.level)
        shell.level = 100
        SaturationControl(prefs, shell.display).reapply()
        assertEquals(70, shell.level)
        assertEquals(SaturationState(100, 100, false), control.restore())
        control.reapply()
        assertEquals(listOf(70, 70, 100), shell.writes)
    }

    @Test fun optingInRespectsCustomAndExplicitStockSelections() {
        shell.level = 87
        assertEquals(SaturationState(87, 87, true), control.auto(true))
        assertTrue(shell.writes.isEmpty())
        control.auto(false)
        for (level in listOf(0, 79, 100)) {
            control.apply(level)
            shell.level = 100
            assertEquals(level, control.auto(true)?.level)
            assertEquals(level, shell.level)
            control.auto(false)
        }
    }

    @Test fun failedOptInDoesNotEnableAutoOrSaveAnUnverifiedTarget() {
        shell.denied = true
        assertThrows(IllegalStateException::class.java) { control.auto(true) }
        assertFalse(control.automatic)
        assertTrue(prefs.all.isEmpty())
        assertEquals(100, shell.level)
    }

    @Test fun onlyVerifiedExplicitTargetsReturnAfterBoot() {
        control.apply(80)
        shell.level = 100
        control.reapply()
        assertEquals(100, shell.level)
        control.apply(80)
        control.auto(true)
        control.apply(79)
        shell.level = 90
        val reboot = SaturationControl(prefs, shell.display)
        reboot.reapply()
        assertEquals(79, shell.level)
        reboot.compare(true)
        reboot.reapply()
        assertEquals(90, shell.level)
        reboot.compare(false)
        reboot.restore()
        assertFalse(reboot.automatic)
        reboot.reapply()
        assertEquals(90, shell.level)
    }

    @Test fun rejectsUntrustedReadingsAndBoundsBeforeWrites() {
        shell.live = false
        assertThrows(IllegalStateException::class.java) { control.apply(80) }
        shell.live = true
        shell.mismatch = true
        assertThrows(IllegalStateException::class.java) { control.apply(80) }
        for (invalid in listOf(-1, 101)) assertThrows(IllegalArgumentException::class.java) { control.apply(invalid) }
        assertTrue(shell.writes.isEmpty())
    }

    @Test fun checksBinderResultAndRestoresBothPanelsAfterPartialWrites() {
        shell.denied = true
        assertThrows(IllegalStateException::class.java) { control.apply(80) }
        assertEquals(100, shell.level)
        shell.denied = false
        control.apply(75)
        control.auto(true)
        shell.splitAt = 85
        assertThrows(IllegalStateException::class.java) { control.apply(85) }
        assertEquals(listOf(80, 75, 85, 75), shell.writes)
        assertEquals(SaturationState(75, 100, true), control.inspect())
        shell.live = false
        control.auto(false)
        assertFalse(control.automatic)
    }
}
