package dev.popcat19.thorutil

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Purpose: Verify that legacy mouse tuning survives a config round trip using the daemon's resolved values.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MouseTuningTest {
    @Test fun malformedTuningIsResolvedBeforeSerializationAndRestoresAsFloats() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = Prefs.prefs(ctx)
        prefs.edit().clear()
            .putFloat(Prefs.DEADZONE, Float.NaN)
            .putFloat(Prefs.POINTER, 5000f)
            .putString(Prefs.SCROLL, "invalid")
            .apply()
        val mouse = setOf(Export.Section.MOUSE)
        val backup = Export.export(ctx, mouse)
        val other = JSONObject(Export.export(ctx, setOf(Export.Section.PIN))).getJSONObject("prefs")
        for (key in listOf(Prefs.DEADZONE, Prefs.POINTER, Prefs.SCROLL)) assertFalse(other.has(key))
        assertEquals("invalid", prefs.getString(Prefs.SCROLL, null))
        prefs.edit().clear().apply()
        Export.stage(backup, mouse).apply(prefs)
        assertEquals(0.02f, prefs.getFloat(Prefs.DEADZONE, -1f), 0f)
        assertEquals(4000f, prefs.getFloat(Prefs.POINTER, -1f), 0f)
        assertEquals(12f, prefs.getFloat(Prefs.SCROLL, -1f), 0f)
    }
}
