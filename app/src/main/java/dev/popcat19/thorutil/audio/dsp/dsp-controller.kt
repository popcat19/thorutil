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
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Purpose: Own the global effect only while the active media route needs processing.
internal class DspController(private val ctx: Context) {
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("thorutil-dsp").apply { start() }
    private val handler = Handler(thread.looper)
    private var effect: DspEffect? = null
    private var applied: DspTuning? = null
    private var appliedRoute: DspRoute? = null
    private var lastSources: Pair<String?, String?>? = null
    private var failed = false
    private var watching = false
    private val checks = Executors.newSingleThreadExecutor()
    private var nextOwnershipCheck = 0L
    @Volatile private var closed = false
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    private val modeChanged = AudioManager.OnModeChangedListener { refresh() }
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
                    audio.addOnModeChangedListener({ handler.post(it) }, modeChanged)
                    handler.post(tick)
                }
                refresh()
            } else stop()
        }
    }

    private fun refresh() {
        if (closed || !watching || failed) return
        try {
            val config = DspStore.read(ctx)
            if (!config.requested) { stop(); return }
            val route = currentRoute()
            val withBass = route == DspRoute.SPEAKER && config.speakerEnabled && config.speaker.bass > 0
            val next = config.tuning(
                route,
                if (withBass) audio.getStreamVolume(AudioManager.STREAM_MUSIC) else 0,
                if (withBass) audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) else 0,
            )
            if (!next.enabled) {
                release()
                mutableStatus.value = if (route == DspRoute.UNKNOWN) "Bypassed: unsupported or ambiguous route"
                    else "${route.label} · 100% · DSP bypassed"
                return
            }
            val sources = config.personal.takeIf { next.personal } to config.speaker.graphic.takeIf { next.speaker }
            if (route != appliedRoute || sources != lastSources) {
                release()
                attach(sources.first?.let(DspPreset::apo), sources.second?.let(DspPreset::graphic))
                lastSources = sources
            }
            val current = checkNotNull(effect)
            check(current.hasControl) { "DSP control lost" }
            val previous = applied
            if (previous != null) check(current.enabled) { "DSP enable state changed" }
            if (next != previous) {
                if (previous != null && next.isParameterOnlyChange(previous)) {
                    if (!stillCurrent(config, route)) return
                    current.updateParameters(next)
                } else {
                    // Attachment and program loading can outlive an Undo, route change or shutdown.
                    current.prepare(next)
                    verifyOwnership(current.id)
                    if (!stillCurrent(config, route)) return
                    current.enable()
                    nextOwnershipCheck = android.os.SystemClock.elapsedRealtime() + 5000
                }
                applied = next
                appliedRoute = route
            }
            if (android.os.SystemClock.elapsedRealtime() >= nextOwnershipCheck) checkInBackground(current)
            val layers = listOfNotNull(
                "${next.level}%".takeIf { next.level > 100 },
                "personal EQ".takeIf { next.personal }, "speaker EQ".takeIf { next.speaker },
                "bass up to +${next.bassLimit} dB".takeIf { next.bassLimit > 0 },
                "StereoWide 2×".takeIf { next.wide },
            )
            mutableStatus.value = "Active: ${route.label} · ${layers.joinToString(" + ")} · ${next.postgain.asDb()} before limiter"
        } catch (e: Exception) {
            fail(e)
        }
    }

    private fun stillCurrent(config: DspConfig, route: DspRoute): Boolean {
        if (!closed && currentRoute() == route && DspStore.read(ctx) == config) return true
        release()
        mutableStatus.value = "Bypassed: settings or route changing"
        return false
    }

    // Root checks can block for seconds. Keep device and call callbacks free to drop session 0.
    private fun checkInBackground(current: DspEffect) {
        nextOwnershipCheck = Long.MAX_VALUE
        val id = current.id
        checks.execute {
            val result = runCatching { verifyOwnership(id) }
            handler.post {
                if (closed || effect !== current) return@post
                result.onFailure(::fail)
                nextOwnershipCheck = android.os.SystemClock.elapsedRealtime() + 5000
            }
        }
    }

    private fun fail(e: Throwable) {
        release()
        failed = true
        mutableStatus.value = "DSP stopped: ${e.cause?.message ?: e.message ?: "unavailable"}"
    }

    private fun attach(personal: String?, speaker: String?) {
        check(AudioEffect.queryEffects().any { it.uuid.toString() == DspEffect.UUID_STRING }) { "JamesDSP backend not installed" }
        val check = Priv.shRoot("if pidof james.dsp >/dev/null; then echo JDSP_CONTROLLER_RUNNING; fi; dumpsys media.audio_flinger")
        check(check.code == 0 && check.out.contains("JamesDSP v4.01")) { "Cannot verify DSP ownership (root required)" }
        check(!check.out.contains("JDSP_CONTROLLER_RUNNING")) { CONTROLLER_CONFLICT }
        check(!check.out.contains("name: JamesDSP v4.01")) { "Another JamesDSP effect is attached (${controllerNames(check.out)}); stop its controller first" }
        val controller = DspEffect()
        effect = controller
        verifyOwnership(controller.id)
        controller.configure(personal, speaker)
    }

    private fun verifyOwnership(id: Int) {
        val ownership = Priv.shRoot("dumpsys media.audio_flinger")
        check(ownership.code == 0 && ownsEffect(ownership.out, id, Process.myPid())) { "DSP ownership conflict (${controllerNames(ownership.out)})" }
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
        if (watching) {
            audio.unregisterAudioDeviceCallback(devices)
            audio.removeOnModeChangedListener(modeChanged)
        }
        watching = false
        handler.removeCallbacks(tick)
        release()
        mutableStatus.value = "Off"
    }

    fun close() {
        closed = true
        handler.post { stop(); checks.shutdown(); thread.quitSafely() }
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

internal enum class DspRoute(val label: String) {
    SPEAKER("Speakers"), WIRED("Wired"), USB("USB"), BLUETOOTH("Bluetooth"), HDMI("HDMI"), UNKNOWN("Unknown");

    val levelKey = "dsp_level_" + name.lowercase()

    companion object {
        val outputs = entries.filterNot { it == UNKNOWN }
    }
}

internal fun routePolicy(routes: List<Int>, outputs: List<Int>, normalMode: Boolean): DspRoute {
    if (!normalMode || routes.size != 1 || routes.single() !in outputs) return DspRoute.UNKNOWN
    return when (routes.single()) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> if (outputs.any { it !in setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_TELEPHONY) }) DspRoute.UNKNOWN else DspRoute.SPEAKER
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> DspRoute.WIRED
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> DspRoute.USB
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> DspRoute.BLUETOOTH
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> DspRoute.HDMI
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
