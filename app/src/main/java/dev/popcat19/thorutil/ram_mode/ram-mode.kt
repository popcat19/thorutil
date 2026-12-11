package dev.popcat19.thorutil.ram_mode

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import dev.popcat19.thorutil.Prefs
import java.io.File
import java.io.IOException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object RamMode {
    private const val enabledKey = "ram_mode_droiddeck"
    private const val appKey = "ram_mode_app"
    private const val journalName = "ram-mode-original-blocks"
    private const val pollMs = 5_000L
    private const val retryMs = 60_000L
    private const val exitGraceMs = 15_000L

    private val executor = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "thorutil-ram-mode") }.apply {
        removeOnCancelPolicy = true
    }
    private val mutableStatus = MutableStateFlow<String?>(null)
    val status = mutableStatus.asStateFlow()
    private var inactiveSince: Long? = null
    private var nextAttempt = 0L
    private var appWasActive = false
    private var lastWatchedApp: String? = null
    private var pending: ScheduledFuture<*>? = null
    private var generation = 0L

    fun enabled(ctx: Context) = Prefs.prefs(ctx).getBoolean(enabledKey, false)

    fun selectedApp(ctx: Context): String? = Prefs.prefs(ctx).getString(appKey, null)
        ?.takeIf(::validRamPackage) ?: DROIDDECK.takeIf { appLabel(ctx, it) != null }

    fun appLabel(ctx: Context, app: String): String? = try {
        val info = ctx.packageManager.getApplicationInfo(app, PackageManager.ApplicationInfoFlags.of(0))
        ctx.packageManager.getApplicationLabel(info).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun selectApp(ctx: Context, app: String) {
        require(validRamPackage(app))
        Prefs.prefs(ctx).edit().putString(appKey, app).apply()
        sync(ctx)
    }

    fun needed(ctx: Context) = enabled(ctx) || journalFile(ctx).exists()

    private fun journalFile(ctx: Context) =
        File(ctx.createDeviceProtectedStorageContext().filesDir, journalName)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        Prefs.prefs(ctx).edit().putBoolean(enabledKey, enabled).apply()
    }

    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        schedule(app, 0) { nextAttempt = 0L }
    }

    fun wake(ctx: Context) {
        if (needed(ctx)) sync(ctx)
    }

    @Synchronized
    private fun schedule(ctx: Context, delay: Long, before: () -> Unit = {}) {
        pending?.cancel(false)
        val request = ++generation
        pending = executor.schedule({
            before()
            try {
                tick(ctx)
            } catch (e: Exception) {
                Log.w("ThorUtil/RamMode", "Could not inspect or restore RAM mode", e)
                mutableStatus.value = "RAM mode check failed. Any saved restoration record is retained."
            } finally {
                scheduleNext(ctx, request)
            }
        }, delay, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    private fun scheduleNext(ctx: Context, request: Long) {
        if (generation != request) return
        pending = null
        if (needed(ctx)) schedule(ctx, pollMs)
    }

    private fun awake(ctx: Context) = ctx.getSystemService(PowerManager::class.java).isInteractive &&
        !ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun tick(ctx: Context) {
        if (!needed(ctx)) {
            inactiveSince = null
            appWasActive = false
            lastWatchedApp = null
            mutableStatus.value = null
            return
        }
        if (!RamKernel.supported) {
            mutableStatus.value = "RAM mode requires the supported AYN Thor Max firmware and memory layout."
            return
        }
        if (!awake(ctx)) {
            nextAttempt = 0L
            return
        }
        val file = journalFile(ctx)
        val lock = File(file.parentFile, "ram-mode.lock")
        val selected = selectedApp(ctx)
        val record = AtomicFile(file)
        val journal = if (file.exists()) {
            RamJournal.decode(record.readFully().decodeToString()) ?: run {
                mutableStatus.value = "The RAM restoration record is invalid. No blocks were changed."
                return
            }
        } else null
        val app = journal?.app ?: selected
        if (app == null) {
            mutableStatus.value = "Choose an app to use RAM mode."
            return
        }
        lock.createNewFile()
        val label = appLabel(ctx, app) ?: app
        val observed = RamKernel.inspect(lock, app) ?: run {
            mutableStatus.value = "Could not read the Thor Max memory layout or app activity. Requires root."
            return
        }
        var original = journal?.original.orEmpty()
        fun persist(blocks: Map<Int, RamZone>): Boolean {
            try {
                if (blocks.isEmpty()) {
                    record.delete()
                    if (file.exists()) throw IOException("RAM restoration record still exists")
                } else {
                    val data = RamJournal(observed.boot, app, blocks).encode().encodeToByteArray()
                    val output = record.startWrite()
                    try {
                        output.write(data)
                        output.fd.sync()
                        record.finishWrite(output)
                    } catch (e: IOException) {
                        record.failWrite(output)
                        throw e
                    }
                    if (!record.readFully().contentEquals(data)) throw IOException("RAM restoration record did not update")
                }
            } catch (e: IOException) {
                Log.w("ThorUtil/RamMode", "Could not save RAM restoration record", e)
                mutableStatus.value = "Could not save the RAM restoration record."
                return false
            }
            original = blocks
            return true
        }
        if (journal != null && journal.boot != observed.boot) {
            if (persist(emptyMap())) mutableStatus.value = "RAM layout reset on reboot."
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (app != lastWatchedApp || observed.active != appWasActive) {
            appWasActive = observed.active
            lastWatchedApp = app
            inactiveSince = null
            nextAttempt = 0L
        }
        inactiveSince = if (observed.active) null else inactiveSince ?: now
        val applying = enabled(ctx) && app == selected && observed.active
        if (now < nextAttempt) return
        if (!applying && original.isEmpty()) {
            mutableStatus.value = if (!enabled(ctx)) "RAM restored."
            else if (appLabel(ctx, app) == null) "The selected app is no longer installed."
            else "Waiting for $label."
            return
        }
        if (!applying && (observed.active || now - (inactiveSince ?: now) < exitGraceMs)) {
            mutableStatus.value = if (observed.active) "Restoration will start when $label exits."
            else "Waiting to restore RAM after $label exits."
            return
        }
        mutableStatus.value = if (applying) "Preparing GPU-usable RAM for $label…" else "Restoring RAM blocks…"
        for ((id, block) in observed.blocks) {
            if (!awake(ctx) || applying && (!enabled(ctx) || app != selectedApp(ctx))) break
            val zone = block.zone ?: continue
            if (applying) {
                if (!mayMoveToNormal(block)) continue
                if (id !in original && !persist(original + (id to zone))) return
                RamKernel.transition(lock, app, observed.boot, id, zone, RamZone.NORMAL, restoring = false)
            } else {
                val before = original[id] ?: continue
                if (alreadyRestored(before, zone)) continue
                if (zone == RamZone.NORMAL && !block.removable) continue
                RamKernel.transition(lock, app, observed.boot, id, zone, before, restoring = true)
            }
        }
        nextAttempt = SystemClock.elapsedRealtime() + retryMs
        val after = RamKernel.inspect(lock, app)
        if (after == null || after.boot != observed.boot) {
            mutableStatus.value = "RAM operation could not be verified. The restoration record was kept."
            return
        }
        val normal = original.count { (id, _) -> after.blocks[id]?.zone == RamZone.NORMAL }
        if (applying) {
            val possible = original.size + after.blocks.count { (id, block) -> id !in original && mayMoveToNormal(block) }
            mutableStatus.value = when {
                normal == 0 && possible == 0 -> "No eligible RAM blocks for $label."
                normal < possible -> "${normal * 128} MiB added to Normal RAM for $label. Some blocks could not move."
                else -> "${normal * 128} MiB added to Normal RAM for $label."
            }
        } else {
            val remaining = original.filter { (id, before) -> !alreadyRestored(before, after.blocks[id]?.zone) }
            if (!persist(remaining)) return
            mutableStatus.value = if (remaining.isEmpty()) "RAM restored."
            else "Partial restoration. ${remaining.size} blocks remain. Retrying while $label is closed."
        }
    }
}
