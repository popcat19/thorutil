// Purpose: Verify persisted onboarding transitions, legacy parity, and inactive DSP seeds.
package dev.popcat19.thorutil.onboarding

import android.content.SharedPreferences
import dev.popcat19.thorutil.Export
import dev.popcat19.thorutil.audio.dsp.DspStore
import dev.popcat19.thorutil.audio.dsp.SpeakerBundle
import java.lang.reflect.Proxy
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStoreTest {
    private val legacyToggles = listOf("lock_suspend", "rotation_lockscreen_landscape", "app_volume_enabled")

    @Test fun freshInstallStaysInactiveBeforeAndAfterProfileApply() {
        for (action in listOf(ProfileAction.APPLY_STOCK, ProfileAction.APPLY_THORUTIL)) {
            val disk = TestPrefs()
            ProfileStore.initialize(disk.prefs, 100, 100)
            assertEquals(ProfileState.PENDING, ProfileStore.state(disk.prefs))
            legacyToggles.forEach { assertFalse(ProfileStore.legacyToggle(disk.prefs, it)) }
            ProfileStore.update(disk.prefs, action)
            legacyToggles.forEach { assertFalse(ProfileStore.legacyToggle(disk.prefs, it)) }
            assertFalse(DspStore.read(disk.prefs).requested)
            assertTrue(disk.values.keys.none { it in legacyToggles || it.startsWith("dsp_") })
        }
    }

    @Test fun updateWithEmptyPreferencesKeepsImplicitLegacyBehavior() {
        val disk = TestPrefs()
        ProfileStore.initialize(disk.prefs, 100, 200)
        assertEquals(ProfileState.UNSELECTED, ProfileStore.state(disk.prefs))
        legacyToggles.forEach {
            assertTrue(ProfileStore.legacyToggle(disk.prefs, it))
            assertFalse(disk.values.containsKey(it))
        }
        ProfileOption.entries.forEach { assertFalse(ProfileStore.profileToggle(disk.prefs, it)) }
        ProfileStore.update(disk.prefs, ProfileAction.APPLY_STOCK)
        ProfileStore.update(disk.prefs, ProfileAction.RESET)
        legacyToggles.forEach { assertTrue(ProfileStore.legacyToggle(disk.prefs, it)) }
    }

    @Test fun upgradePreservesMixedExplicitAndImplicitValues() {
        val disk = TestPrefs(mapOf(
            "app_volume_enabled" to false,
            "rotation_lockscreen_landscape" to true,
            ProfileOption.HIDE_CURSOR.key to false,
            "daemon_on_boot" to true,
        ))
        val before = disk.values.toMap()
        ProfileStore.initialize(disk.prefs, 100, 200)
        assertEquals(ProfileState.UNSELECTED, ProfileStore.state(disk.prefs))
        assertFalse(ProfileStore.legacyToggle(disk.prefs, "app_volume_enabled"))
        assertTrue(ProfileStore.legacyToggle(disk.prefs, "rotation_lockscreen_landscape"))
        assertTrue(ProfileStore.legacyToggle(disk.prefs, "lock_suspend"))
        ProfileStore.update(disk.prefs, ProfileAction.APPLY_THORUTIL)
        assertFalse(ProfileStore.profileToggle(disk.prefs, ProfileOption.HIDE_CURSOR))
        assertTrue(ProfileStore.profileToggle(disk.prefs, ProfileOption.ROTATE_DPAD))
        before.forEach { (k, v) -> assertEquals(v, disk.values[k]) }
    }

    @Test fun preferencesIdentifyLegacyInstallEvenIfPackageTimesMatch() {
        val disk = TestPrefs(mapOf("density_presets" to "[]"))
        ProfileStore.initialize(disk.prefs, 100, 100)
        assertTrue(ProfileStore.legacyDefaults(disk.prefs))
        assertEquals(ProfileState.UNSELECTED, ProfileStore.state(disk.prefs))
    }

    @Test fun firstRunDismissalDoesNotApplyAndSurvivesRelaunchAndUpdate() {
        val disk = TestPrefs()
        ProfileStore.initialize(disk.prefs, 100, 100)
        assertTrue(ProfileOption.HIDE_CURSOR.enabled(Profile.THORUTIL, null))
        assertFalse(ProfileStore.profileToggle(disk.prefs, ProfileOption.HIDE_CURSOR))
        ProfileStore.update(disk.prefs, ProfileAction.NOT_NOW)
        val relaunched = TestPrefs(disk.values)
        ProfileStore.initialize(relaunched.prefs, 100, 200)
        assertEquals(ProfileState.UNSELECTED, ProfileStore.state(relaunched.prefs))
        assertFalse(ProfileStore.legacyDefaults(relaunched.prefs))
        assertEquals(disk.values, relaunched.values)
    }

    @Test fun configImportRequiresApplyAndCannotChangeOnboardingState() {
        val disk = TestPrefs()
        ProfileStore.initialize(disk.prefs, 100, 100)
        val before = disk.values.toMap()
        val staged = Export.stage(sequenceOf(
            "onboarding_legacy_defaults" to true,
            "onboarding_profile" to "thorutil",
            "app_volume_enabled" to true,
            ProfileOption.HIDE_CURSOR.key to false,
            "density_presets" to "[]",
        ), setOf(Export.Section.MOUSE, Export.Section.DENSITY))
        assertEquals(setOf(Export.Section.MOUSE, Export.Section.DENSITY), staged.affectedSections)
        assertEquals(before, disk.values)
        assertEquals(2, staged.apply(disk.prefs))
        assertEquals(ProfileState.PENDING, ProfileStore.state(disk.prefs))
        assertFalse(ProfileStore.legacyDefaults(disk.prefs))
        assertFalse(ProfileStore.legacyToggle(disk.prefs, "app_volume_enabled"))
        ProfileStore.update(disk.prefs, ProfileAction.APPLY_THORUTIL)
        assertFalse(ProfileStore.profileToggle(disk.prefs, ProfileOption.HIDE_CURSOR))
        assertEquals("[]", disk.values["density_presets"])
    }

    @Test fun profileResetAndReviewKeepImportedSettingsAndPresets() {
        val disk = TestPrefs()
        ProfileStore.initialize(disk.prefs, 100, 100)
        val imported = mapOf(
            ProfileOption.REVERSE_PORTRAIT.key to true,
            ProfileOption.HIDE_CURSOR.key to false,
            "dsp_speaker_source" to "GraphicEQ: 100 -4; 200 0;",
            "dsp_personal_source" to "Preamp: -4 dB",
            "dsp_wide" to false,
            "density_presets" to "[{\"name\":\"custom\"}]",
        )
        disk.values.putAll(imported)
        ProfileStore.update(disk.prefs, ProfileAction.APPLY_THORUTIL)
        val beforeReview = disk.values.toMap()
        ProfileStore.update(disk.prefs, ProfileAction.NOT_NOW)
        assertEquals(beforeReview, disk.values)
        ProfileStore.update(disk.prefs, ProfileAction.RESET)
        assertEquals(ProfileState.UNSELECTED, ProfileStore.state(disk.prefs))
        assertFalse(ProfileStore.profileToggle(disk.prefs, ProfileOption.ROTATE_DPAD))
        assertTrue(ProfileStore.profileToggle(disk.prefs, ProfileOption.REVERSE_PORTRAIT))
        imported.forEach { (k, v) -> assertEquals(v, disk.values[k]) }
        val dsp = DspStore.read(disk.prefs)
        assertEquals(imported["dsp_speaker_source"], dsp.speaker.graphic)
        assertEquals(imported["dsp_personal_source"], dsp.personal)
        assertFalse(dsp.speaker.wide)
        assertFalse(dsp.requested)
    }

    @Test fun dspSeedIsReadOnlyAndPersonalAndSpeakerAreIndependent() {
        val disk = TestPrefs()
        ProfileStore.initialize(disk.prefs, 100, 100)
        val before = disk.values.toMap()
        val dsp = DspStore.read(disk.prefs)
        assertEquals(SpeakerBundle.seed, dsp.speaker)
        assertEquals(8, dsp.speaker.makeup)
        assertEquals(4, dsp.speaker.bass)
        assertEquals(0, dsp.speaker.quietBassLift)
        assertTrue(dsp.speaker.wide)
        assertNull(dsp.personal)
        assertFalse(dsp.requested)
        assertEquals(before, disk.values)
        disk.values["dsp_speaker_enabled"] = true
        val enabled = DspStore.read(disk.prefs)
        assertTrue(enabled.requested)
        assertFalse(enabled.personalEnabled)
    }

    @Test fun profileTransitionsNeverRewriteExplicitPreferences() {
        val random = Random(19)
        repeat(64) {
            val explicit = ProfileOption.entries.filter { random.nextBoolean() }
                .associate { it.key to random.nextBoolean() }
            val disk = TestPrefs(explicit)
            ProfileStore.initialize(disk.prefs, 100, 200)
            repeat(16) {
                val action = ProfileAction.entries.random(random)
                ProfileStore.update(disk.prefs, action)
                val profile = ProfileStore.state(disk.prefs).selection
                for (option in ProfileOption.entries) {
                    val want = explicit[option.key] ?: (profile == Profile.THORUTIL)
                    assertEquals(want, ProfileStore.profileToggle(disk.prefs, option))
                    assertEquals(explicit[option.key], disk.values[option.key])
                }
            }
        }
    }

    private class TestPrefs(initial: Map<String, Any> = emptyMap()) {
        val values = initial.toMutableMap()
        val prefs = proxy<SharedPreferences> { _, name, args ->
            when (name) {
                "contains" -> args[0] in values
                "getAll" -> values.toMap()
                "getBoolean", "getString", "getInt" -> values[args[0]] ?: args[1]
                "edit" -> edit()
                else -> error("Unexpected preferences call: $name")
            }
        }

        private fun edit(): SharedPreferences.Editor {
            val changes = mutableMapOf<String, Any>()
            return proxy<SharedPreferences.Editor> { self, name, args ->
                when (name) {
                    "putBoolean", "putString" -> self.also { changes[args[0] as String] = args[1]!! }
                    "apply" -> values.putAll(changes)
                    "commit" -> true.also { values.putAll(changes) }
                    else -> error("Unexpected editor call: $name")
                }
            }
        }
    }
}

private inline fun <reified T> proxy(crossinline call: (Any, String, Array<out Any?>) -> Any?): T =
    T::class.java.cast(Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
        call(self, method.name, args ?: emptyArray())
    })!!
