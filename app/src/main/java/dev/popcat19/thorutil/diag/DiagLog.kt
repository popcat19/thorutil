package dev.popcat19.thorutil.diag

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import dev.popcat19.thorutil.PinMode
import dev.popcat19.thorutil.Prefs
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class DiagDomain(val key: String, val label: String) {
    IME("ime", "IME & keyboard"),
    INPUT("input", "Input & controls"),
    LAYOUT("layout", "Visual & layout"),
    STATE("state", "State & snapshots"),
}

// Pure JSONL formatter + bounded file-rotation helper kept Android-free for unit tests.
internal object DiagCodec {
    fun escapeJson(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(Locale.US, ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun formatValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> if (value) "true" else "false"
        is Int, is Long, is Short, is Byte -> value.toString()
        is Float -> if (value.isFinite()) "%.3f".format(Locale.US, value) else "\"$value\""
        is Double -> if (value.isFinite()) "%.3f".format(Locale.US, value) else "\"$value\""
        else -> "\"${escapeJson(value.toString())}\""
    }

    fun formatLine(
        seq: Long,
        wallMs: Long,
        uptimeMs: Long,
        surface: String,
        domain: DiagDomain,
        event: String,
        fields: Map<String, Any?>,
    ): String {
        val sb = StringBuilder(160)
        sb.append("{\"seq\":").append(seq)
        sb.append(",\"ts\":").append(wallMs)
        sb.append(",\"up\":").append(uptimeMs)
        sb.append(",\"surface\":\"").append(escapeJson(surface)).append('"')
        sb.append(",\"domain\":\"").append(domain.key).append('"')
        sb.append(",\"event\":\"").append(escapeJson(event)).append('"')
        if (fields.isNotEmpty()) {
            sb.append(",\"d\":{")
            var first = true
            for ((k, v) in fields) {
                if (!first) sb.append(',')
                first = false
                sb.append('"').append(escapeJson(k)).append("\":").append(formatValue(v))
            }
            sb.append('}')
        }
        sb.append('}')
        return sb.toString()
    }

    fun compactLogcat(surface: String, domain: DiagDomain, event: String, fields: Map<String, Any?>): String {
        if (fields.isEmpty()) return "[$surface/${domain.key}] $event"
        val kv = fields.entries.joinToString(" ") { (k, v) -> "$k=${v ?: "null"}" }
        return "[$surface/${domain.key}] $event $kv"
    }

    fun appendWithRotation(active: File, prev: File, line: String, maxBytes: Long): Long {
        active.parentFile?.mkdirs()
        if (active.exists() && active.length() + line.length + 1L > maxBytes) {
            if (prev.exists()) prev.delete()
            if (!active.renameTo(prev)) {
                active.delete()
            }
        }
        FileOutputStream(active, true).use { fos ->
            fos.write(line.toByteArray(Charsets.UTF_8))
            fos.write('\n'.code)
        }
        return (if (prev.exists()) prev.length() else 0L) + (if (active.exists()) active.length() else 0L)
    }

    fun readCombined(active: File, prev: File): String {
        val sb = StringBuilder()
        if (prev.exists()) sb.append(prev.readText(Charsets.UTF_8))
        if (active.exists()) sb.append(active.readText(Charsets.UTF_8))
        return sb.toString()
    }
}

data class DiagStats(
    val enabled: Boolean,
    val eventCount: Long,
    val bytes: Long,
    val path: String,
)

// Opt-in structured debug telemetry logger for IME summoning, component/input interactions,
// and visual/layout state transitions. Strictly zero-work when disabled.
object DiagLog {
    const val TAG = "ThorDiag"
    private const val DIR_NAME = "diag"
    private const val ACTIVE_FILE = "thorutil-diag.jsonl"
    private const val PREV_FILE = "thorutil-diag.prev.jsonl"
    private const val MAX_FILE_BYTES = 512L * 1024L

    private val enabledFlag = AtomicBoolean(false)
    private val seqGen = AtomicLong(0L)
    private val sessionEvents = AtomicLong(0L)
    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "thorutil-diag").apply { isDaemon = true }
    }

    @Volatile
    private var diagDir: File? = null

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        diagDir = File(app.filesDir, DIR_NAME)
        val on = Prefs.diagTelemetry(app)
        enabledFlag.set(on)
        if (on) {
            log("app", DiagDomain.STATE, "init", mapOf("sdk" to Build.VERSION.SDK_INT, "model" to Build.MODEL))
        }
    }

    fun isEnabled(): Boolean = enabledFlag.get()

    fun setEnabled(ctx: Context, enabled: Boolean) {
        val app = ctx.applicationContext
        if (diagDir == null) diagDir = File(app.filesDir, DIR_NAME)
        Prefs.setDiagTelemetry(app, enabled)
        val prev = enabledFlag.getAndSet(enabled)
        if (enabled && !prev) {
            log("settings", DiagDomain.STATE, "diag_enabled", snapshotDeviceMap(app))
        } else if (!enabled && prev) {
            emitForced("settings", DiagDomain.STATE, "diag_disabled", emptyMap())
        }
    }

    fun log(surface: String, domain: DiagDomain, event: String, fields: Map<String, Any?> = emptyMap()) {
        if (!enabledFlag.get()) return
        emitForced(surface, domain, event, fields)
    }

    fun logSnapshot(ctx: Context, surface: String, reason: String, extra: Map<String, Any?> = emptyMap()) {
        if (!enabledFlag.get()) return
        val map = LinkedHashMap<String, Any?>(snapshotDeviceMap(ctx.applicationContext))
        map["reason"] = reason
        map.putAll(extra)
        emitForced(surface, DiagDomain.STATE, "snapshot", map)
    }

    fun stats(ctx: Context): DiagStats {
        val dir = ensureDir(ctx)
        val active = File(dir, ACTIVE_FILE)
        val prev = File(dir, PREV_FILE)
        val bytes = (if (active.exists()) active.length() else 0L) + (if (prev.exists()) prev.length() else 0L)
        return DiagStats(
            enabled = enabledFlag.get(),
            eventCount = sessionEvents.get(),
            bytes = bytes,
            path = active.absolutePath,
        )
    }

    fun exportJsonl(ctx: Context): String {
        val dir = ensureDir(ctx)
        val active = File(dir, ACTIVE_FILE)
        val prev = File(dir, PREV_FILE)
        // Drain pending writes so exported capture includes the latest events.
        val future = writer.submit<String> { DiagCodec.readCombined(active, prev) }
        return runCatching { future.get() }.getOrDefault("")
    }

    fun clear(ctx: Context): Boolean {
        val dir = ensureDir(ctx)
        val active = File(dir, ACTIVE_FILE)
        val prev = File(dir, PREV_FILE)
        sessionEvents.set(0L)
        val future = writer.submit<Boolean> {
            val a = !active.exists() || active.delete()
            val b = !prev.exists() || prev.delete()
            a && b
        }
        return runCatching { future.get() }.getOrDefault(false)
    }

    fun suggestedFilename(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return "thorutil-diag-$stamp.jsonl"
    }

    private fun ensureDir(ctx: Context): File =
        diagDir ?: File(ctx.applicationContext.filesDir, DIR_NAME).also { diagDir = it }

    private fun snapshotDeviceMap(app: Context): Map<String, Any?> {
        val dm = app.resources.displayMetrics
        return linkedMapOf(
            "model" to Build.MODEL,
            "sdk" to Build.VERSION.SDK_INT,
            "w" to dm.widthPixels,
            "h" to dm.heightPixels,
            "dpi" to dm.densityDpi,
            "pin" to PinMode.current(app).label,
            "pinManaged" to Prefs.pinManaged(app),
            "imeRebind" to Prefs.imeRebindFix(app),
            "expShell" to Prefs.experimentalShell(app),
            "homeOn" to Prefs.launcherHome(app),
            "recentsOn" to Prefs.recentsOverlay(app),
            "imeDismiss" to Prefs.launcherImeDismiss(app),
        )
    }

    private fun emitForced(surface: String, domain: DiagDomain, event: String, fields: Map<String, Any?>) {
        val seq = seqGen.incrementAndGet()
        val wall = System.currentTimeMillis()
        val up = SystemClock.uptimeMillis()
        sessionEvents.incrementAndGet()
        Log.d(TAG, DiagCodec.compactLogcat(surface, domain, event, fields))
        val dir = diagDir ?: return
        val line = DiagCodec.formatLine(seq, wall, up, surface, domain, event, fields)
        writer.execute {
            runCatching {
                DiagCodec.appendWithRotation(
                    active = File(dir, ACTIVE_FILE),
                    prev = File(dir, PREV_FILE),
                    line = line,
                    maxBytes = MAX_FILE_BYTES,
                )
            }
        }
    }
}
