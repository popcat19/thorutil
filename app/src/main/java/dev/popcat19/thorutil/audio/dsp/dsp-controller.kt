package dev.popcat19.thorutil.audio.dsp

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.HandlerThread
import android.os.Build
import android.os.Process
import dev.popcat19.thorutil.Priv
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class DspController(private val ctx: Context) {
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("thorutil-dsp").apply { start() }
    private val handler = Handler(thread.looper)
    private var effect: DspEffect? = null
    private var applied: DspTuning? = null
    private var appliedRoute: DspRoute? = null
    private var appliedBassSetting = 0
    private val transition = DspTransition(audio)
    private var lastSources: Pair<String?, String?>? = null
    private var failed = false
    private var watching = false
    private var nextOwnershipCheck = 0L
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            if (watching) handler.postDelayed(this, 500)
        }
    }

    fun sync() {
        handler.post {
            failed = false
            if (DspStore.requested(ctx) && Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33) {
                if (!watching) {
                    watching = true
                    audio.registerAudioDeviceCallback(devices, handler)
                    handler.post(tick)
                }
                refresh()
            } else stop()
        }
    }

    private fun refresh() {
        if (!watching || failed) return
        try {
            if (!DspStore.requested(ctx)) { stop(); return }
            val sources = DspStore.Layer.entries.map { layer ->
                if (DspStore.enabled(ctx, layer)) checkNotNull(DspStore.source(ctx, layer)) { "Import a preset first" } else null
            }.let { it[0] to it[1] }
            val route = currentRoute()
            val bassSetting = DspStore.bass(ctx)
            val next = tuning(sources, route, bassSetting)
            val now = android.os.SystemClock.elapsedRealtime()
            val previous = applied
            if (sources == lastSources && route == appliedRoute && bassSetting == appliedBassSetting && previous != null && next.isBassOnlyChange(previous)) {
                val current = checkNotNull(effect)
                check(current.hasControl && current.enabled == next.enabled) { "DSP control or enable state changed" }
                if (now >= nextOwnershipCheck) {
                    verifyOwnership(current)
                    nextOwnershipCheck = now + 5000
                }
                current.updateBass(next)
                applied = next
            } else if (sources != lastSources || next != applied || route != appliedRoute || bassSetting != appliedBassSetting) {
                val personal = sources.first?.let(DspPreset::apo)
                val speaker = sources.second?.let(DspPreset::graphic)
                transition.run {
                    try {
                        if (sources != lastSources) {
                            release()
                            attach(personal, speaker)
                            lastSources = sources
                        }
                        val current = checkNotNull(effect)
                        verifyOwnership(current)
                        if (currentRoute() != route) {
                            current.apply(DspTuning(false, false, 0, 0, false))
                            applied = null
                            mutableStatus.value = "Bypassed: route changing"
                        } else {
                            current.apply(next)
                            applied = next
                            appliedRoute = route
                            appliedBassSetting = bassSetting
                            nextOwnershipCheck = now + 5000
                        }
                    } catch (e: Exception) {
                        release()
                        throw e
                    }
                }
                if (applied == null) return
            } else {
                val current = checkNotNull(effect)
                check(current.hasControl) {
                    val ownership = Priv.shRoot("dumpsys media.audio_flinger")
                    "DSP control lost (${controllerNames(ownership.out)})"
                }
                check(current.enabled == next.enabled) { "DSP enable state changed" }
                if (now >= nextOwnershipCheck) {
                    verifyOwnership(current)
                    nextOwnershipCheck = now + 5000
                }
            }
            val layers = listOfNotNull(
                "personal EQ".takeIf { next.personal }, "speaker EQ".takeIf { next.speaker },
                "bass +${next.bass} dB".takeIf { next.bass > 0 }, "StereoWide 2×".takeIf { next.wide },
            )
            mutableStatus.value = if (next.enabled) "Active: ${layers.joinToString(" + ")} · gain ${next.postgain} dB"
                else "Bypassed: unsupported or external route"
        } catch (e: Exception) {
            if (effect != null) runCatching { transition.run { release() } }
            failed = true
            mutableStatus.value = "DSP stopped: ${e.cause?.message ?: e.message ?: "unavailable"}"
        }
    }

    private fun tuning(sources: Pair<String?, String?>, route: DspRoute, bassSetting: Int): DspTuning {
        val speaker = route == DspRoute.SPEAKER
        return DspTuning(
            sources.first != null && route != DspRoute.UNKNOWN,
            sources.second != null && speaker,
            DspStore.makeup(ctx),
            if (speaker) taperedBass(bassSetting, audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) else 0,
            speaker && DspStore.wide(ctx),
            speaker && bassSetting > 0,
        )
    }

    private fun attach(personal: String?, speaker: String?) {
        check(AudioEffect.queryEffects().any { it.uuid.toString() == DspEffect.UUID_STRING }) { "JamesDSP backend not installed" }
        val check = Priv.shRoot("if pidof james.dsp >/dev/null; then echo JDSP_CONTROLLER_RUNNING; fi; dumpsys media.audio_flinger")
        check(check.code == 0 && check.out.contains("JamesDSP v4.01")) { "Cannot verify DSP ownership (root required)" }
        check(!check.out.contains("JDSP_CONTROLLER_RUNNING")) { CONTROLLER_CONFLICT }
        check(!check.out.contains("name: JamesDSP v4.01")) { "Another JamesDSP effect is attached (${controllerNames(check.out)}); stop its controller first" }
        val controller = DspEffect()
        effect = controller
        verifyOwnership(controller)
        controller.configure(personal, speaker)
    }

    private fun verifyOwnership(current: DspEffect) {
        val ownership = Priv.shRoot("dumpsys media.audio_flinger")
        check(ownership.code == 0 && ownsEffect(ownership.out, current.id, Process.myPid())) { "DSP ownership conflict (${controllerNames(ownership.out)})" }
    }

    private fun currentRoute() = routePolicy(
        audio.getAudioDevicesForAttributes(media).map { it.type },
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type },
        audio.mode == AudioManager.MODE_NORMAL,
    )

    private fun controllerNames(dump: String): String {
        val pids = jamesDspClientPids(dump).filterNot { it == Process.myPid() }
        return pids.joinToString(", ") { pid ->
            val result = Priv.shRoot("ps -p $pid -o NAME")
            val name = if (result.code == 0) result.out.trim().lines().lastOrNull()?.takeIf { it != "NAME" } else null
            if (name.isNullOrBlank()) "PID $pid" else "$name (PID $pid)"
        }.ifEmpty { "unknown process" }
    }

    private fun release() {
        runCatching { effect?.close() }
        effect = null
        applied = null
        appliedRoute = null
        lastSources = null
    }

    private fun stop() {
        if (watching) audio.unregisterAudioDeviceCallback(devices)
        watching = false
        handler.removeCallbacks(tick)
        if (effect != null) {
            try { transition.run { release() } } catch (e: Exception) {
                release()
                mutableStatus.value = "DSP stopped: ${e.message}"
                return
            }
        }
        mutableStatus.value = "Off"
    }

    fun close() {
        handler.post { stop(); thread.quitSafely() }
    }

    companion object {
        private const val CONTROLLER_CONFLICT = "JamesDSP controller (james.dsp) is running; stop it first"
        private val mutableStatus = MutableStateFlow("Off")
        val status = mutableStatus.asStateFlow()

        fun canStopJamesDsp(status: String) = status == "DSP stopped: $CONTROLLER_CONFLICT" ||
            (status.startsWith("DSP stopped:") && status.contains("james.dsp (PID "))

        fun stopJamesDsp(shell: (String) -> Priv.Result = Priv::shRoot): Boolean {
            val result = shell("am force-stop --user current james.dsp && ! pidof james.dsp >/dev/null")
            return result.code == 0
        }
    }
}

internal enum class DspRoute { SPEAKER, EXTERNAL, UNKNOWN }

internal fun routePolicy(routes: List<Int>, outputs: List<Int>, normalMode: Boolean): DspRoute {
    if (!normalMode || routes.size != 1 || routes.single() !in outputs) return DspRoute.UNKNOWN
    return when (routes.single()) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> if (outputs.any { it !in setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_TELEPHONY) }) DspRoute.UNKNOWN else DspRoute.SPEAKER
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_BLE_HEADSET -> DspRoute.EXTERNAL
        else -> DspRoute.UNKNOWN
    }
}

internal fun jamesDspClientPids(dump: String): List<Int> {
    val lines = dump.lineSequence().map(String::trim).toList()
    return lines.indices.filter { lines[it] == "- name: JamesDSP v4.01" }.flatMap { start ->
        val block = lines.drop(start + 1).takeWhile { !it.startsWith("Effect ID ") && it != "Status Engine:" }
        val header = block.indexOfFirst { it.startsWith("Pid Priority Ctrl") }
        if (header < 0) emptyList() else block.drop(header + 1).mapNotNull { it.split(Regex("\\s+"), limit = 2).first().toIntOrNull() }
    }.distinct()
}

internal fun ownsEffect(dump: String, id: Int, pid: Int): Boolean {
    val lines = dump.lineSequence().map(String::trim).toList()
    val start = lines.indexOf("Effect ID $id:")
    if (start < 0) return false
    val block = lines.drop(start + 1).takeWhile { !it.startsWith("Effect ID ") }
    if ("- name: JamesDSP v4.01" !in block || "1 Clients:" !in block) return false
    val header = block.indexOfFirst { it.startsWith("Pid Priority Ctrl") }
    val row = block.getOrNull(header + 1)?.split(Regex("\\s+")) ?: return false
    return header >= 0 && row.getOrNull(0) == pid.toString() && row.getOrNull(2) == "yes"
}
