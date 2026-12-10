package dev.popcat19.thorutil.audio

import android.content.Context
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.diag.DiagDomain
import dev.popcat19.thorutil.diag.DiagLog
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackType
import dev.popcat19.thorutil.recents.RecentsTasks
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

data class AppAudioSnapshot(
    val pkg: String,
    val label: String,
    val entry: AppVolumeEntry,
    val playing: Boolean,
    val hasActivePlayer: Boolean,
)

// Tracks live audio players via IAudioService playback callbacks and enforces saved per-app volumes
// through IPlayer.setVolume(float) over Shizuku Binder IPC.
object AppVolumeController {
    private const val TAG = "ThorUtil/AppVol"
    private const val APP_UID_MOD = 100_000
    private const val FIRST_APP_UID = 10_000

    private data class TrackedPlayer(
        val piid: Int,
        val uid: Int,
        val pkg: String,
        val state: Int,
        val iPlayer: IBinder?,
        val startedAt: Long,
        var appliedGain: Float? = null,
    )

    private val lock = Any()
    private val players = LinkedHashMap<Int, TrackedPlayer>()
    private val uidPkgCache = ConcurrentHashMap<Int, String>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    @Volatile
    private var dispatcher: IBinder? = null

    @Volatile
    private var registered = false

    @Volatile
    private var lastMultiSound: Boolean? = null

    @Volatile
    private var lastFocusedPkg: String? = null

    @Volatile
    private var lastFocusedDisplay: Int = AynActions.TOP

    @Volatile
    private var lastFocusedAt: Long = 0L

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        for (l in listeners) {
            runCatching { l() }
        }
    }

    fun isShizukuAvailable(): Boolean = AppVolumeBinder.canUseShizuku()

    fun onShizukuDead() {
        synchronized(lock) {
            registered = false
            dispatcher = null
            players.clear()
        }
        AppVolumeBinder.invalidate()
        notifyListeners()
    }

    // Worker thread.
    fun sync(ctx: Context, force: Boolean = false) {
        val app = ctx.applicationContext
        val wantMulti = Prefs.multiSound(app)
        if ((wantMulti || lastMultiSound != null || Prefs.legacyDefaults(app)) &&
            (force || lastMultiSound != wantMulti)
        ) {
            if (AppVolumeBinder.setMultiAudioFocus(wantMulti)) {
                lastMultiSound = wantMulti
                Log.i(TAG, "multi-sound -> $wantMulti")
            }
        }

        val enabled = Prefs.appVolumeEnabled(app)
        if (!enabled) {
            disableAndRestore(app)
            return
        }

        if (!AppVolumeBinder.canUseShizuku()) return

        var needRegister = false
        var disp: IBinder? = null
        synchronized(lock) {
            if (!registered || dispatcher == null) {
                disp = AppVolumeBinder.createDispatcher { list, _ ->
                    Bg.post { handlePlaybackUpdate(app, list) }
                }
                dispatcher = disp
                needRegister = true
            }
        }
        if (needRegister && disp != null) {
            val ok = AppVolumeBinder.registerPlaybackCallback(disp!!)
            synchronized(lock) { registered = ok }
            Log.i(TAG, "registerPlaybackCallback -> $ok")
            DiagLog.log("audio", DiagDomain.STATE, "register_callback", mapOf("ok" to ok))
        }
        refreshActive(app)
    }

    // Worker thread.
    fun refreshActive(ctx: Context): Boolean {
        val app = ctx.applicationContext
        if (!AppVolumeBinder.canUseShizuku()) return false
        val list = AppVolumeBinder.getActivePlaybacks() ?: return false
        handlePlaybackUpdate(app, list)
        return true
    }

    private fun disableAndRestore(app: Context) {
        val toRestore: List<IBinder>
        val disp: IBinder?
        synchronized(lock) {
            disp = if (registered) dispatcher else null
            registered = false
            dispatcher = null
            toRestore = players.values.mapNotNull { tp ->
                if (tp.appliedGain != null && tp.appliedGain != 1f) tp.iPlayer else null
            }
            players.clear()
        }
        if (disp != null) AppVolumeBinder.unregisterPlaybackCallback(disp)
        for (binder in toRestore) {
            AppVolumeBinder.setPlayerVolume(binder, 1f)
        }
        notifyListeners()
    }

    private fun resolvePkg(ctx: Context, uid: Int): String? {
        if (uid % APP_UID_MOD < FIRST_APP_UID) return null
        uidPkgCache[uid]?.let { return it }
        val pkg = runCatching { ctx.packageManager.getPackagesForUid(uid)?.firstOrNull() }.getOrNull()
        if (!pkg.isNullOrBlank()) {
            uidPkgCache[uid] = pkg
            return pkg
        }
        return null
    }

    private fun handlePlaybackUpdate(ctx: Context, list: List<PlayerEntry>) {
        val enabled = Prefs.appVolumeEnabled(ctx)
        val overrides = AppVolumeStore.all(ctx)
        val now = SystemClock.uptimeMillis()
        val applyOps = ArrayList<Pair<IBinder, Float>>()
        val changed: Boolean

        synchronized(lock) {
            val prevSummary = players.values.map { Triple(it.piid, it.pkg, it.state) }
            val nextMap = LinkedHashMap<Int, TrackedPlayer>(list.size)
            for (pe in list) {
                if (pe.isReleased) continue
                val pkg = resolvePkg(ctx, pe.clientUid) ?: continue
                val prev = players[pe.piid]
                val startedAt = when {
                    pe.isStarted && prev?.state != PlayerEntry.STATE_STARTED -> now
                    prev != null -> prev.startedAt
                    else -> now
                }
                val binder = pe.iPlayer ?: prev?.iPlayer
                val tp = TrackedPlayer(
                    piid = pe.piid,
                    uid = pe.clientUid,
                    pkg = pkg,
                    state = pe.state,
                    iPlayer = binder,
                    startedAt = startedAt,
                    appliedGain = prev?.appliedGain,
                )
                nextMap[pe.piid] = tp

                if (enabled && binder != null) {
                    val entry = overrides[pkg]
                    val targetGain = if (entry != null) {
                        AppVolumeCodec.percentToGain(entry.effectivePercent)
                    } else {
                        1f
                    }
                    val newlyStarted = pe.isStarted && prev?.state != PlayerEntry.STATE_STARTED
                    val shouldApply = when {
                        entry != null && (prev == null || newlyStarted || tp.appliedGain != targetGain) -> true
                        entry == null && tp.appliedGain != null && tp.appliedGain != 1f -> true
                        else -> false
                    }
                    if (shouldApply) {
                        applyOps.add(binder to targetGain)
                        tp.appliedGain = if (entry == null) null else targetGain
                    }
                }
            }
            players.clear()
            players.putAll(nextMap)
            val nextSummary = players.values.map { Triple(it.piid, it.pkg, it.state) }
            changed = prevSummary != nextSummary
        }

        for ((binder, gain) in applyOps) {
            AppVolumeBinder.setPlayerVolume(binder, gain)
        }
        if (changed) notifyListeners()
    }

    private fun applyForPackage(ctx: Context, pkg: String, entry: AppVolumeEntry) {
        if (!Prefs.appVolumeEnabled(ctx)) return
        val gain = AppVolumeCodec.percentToGain(entry.effectivePercent)
        var targets: List<IBinder>
        synchronized(lock) {
            targets = players.values.filter { it.pkg == pkg && it.iPlayer != null }.mapNotNull { tp ->
                tp.appliedGain = if (entry.isDefault) null else gain
                tp.iPlayer
            }
        }
        if (targets.isEmpty() && AppVolumeBinder.canUseShizuku()) {
            // Pull a fresh snapshot in case playback started before callback registration.
            refreshActive(ctx)
            synchronized(lock) {
                targets = players.values.filter { it.pkg == pkg && it.iPlayer != null }.mapNotNull { tp ->
                    tp.appliedGain = if (entry.isDefault) null else gain
                    tp.iPlayer
                }
            }
        }
        for (binder in targets) {
            AppVolumeBinder.setPlayerVolume(binder, gain)
        }
    }

    fun playingPackages(): Set<String> = synchronized(lock) {
        players.values.filter { it.state == PlayerEntry.STATE_STARTED }.mapTo(LinkedHashSet()) { it.pkg }
    }

    fun activePlayerPackages(): Set<String> = synchronized(lock) {
        players.values.mapTo(LinkedHashSet()) { it.pkg }
    }

    fun entryFor(ctx: Context, pkg: String): AppVolumeEntry = AppVolumeStore.get(ctx, pkg)

    fun setPercent(ctx: Context, pkg: String, percent: Int): AppVolumeEntry {
        val app = ctx.applicationContext
        val cur = AppVolumeStore.get(app, pkg)
        val next = AppVolumeStore.put(app, pkg, AppVolumeCodec.setPercent(cur, percent))
        if (!Prefs.appVolumeEnabled(app) && !next.isDefault) {
            Prefs.setAppVolumeEnabled(app, true)
            Bg.post { sync(app, force = true) }
        } else {
            Bg.post { applyForPackage(app, pkg, next) }
        }
        notifyListeners()
        return next
    }

    fun toggleMute(ctx: Context, pkg: String): AppVolumeEntry {
        val app = ctx.applicationContext
        val cur = AppVolumeStore.get(app, pkg)
        val next = AppVolumeStore.put(app, pkg, AppVolumeCodec.toggleMute(cur))
        if (!Prefs.appVolumeEnabled(app) && !next.isDefault) {
            Prefs.setAppVolumeEnabled(app, true)
            Bg.post { sync(app, force = true) }
        } else {
            Bg.post { applyForPackage(app, pkg, next) }
        }
        notifyListeners()
        return next
    }

    fun stepPackage(
        ctx: Context,
        pkg: String,
        deltaSteps: Int,
        stepSize: Int = AppVolumeCodec.HW_STEP,
    ): AppVolumeEntry {
        val app = ctx.applicationContext
        val cur = AppVolumeStore.get(app, pkg)
        val next = AppVolumeStore.put(app, pkg, AppVolumeCodec.stepPercent(cur, deltaSteps, stepSize))
        if (!Prefs.appVolumeEnabled(app) && !next.isDefault) {
            Prefs.setAppVolumeEnabled(app, true)
            Bg.post { sync(app, force = true) }
        } else {
            Bg.post { applyForPackage(app, pkg, next) }
        }
        notifyListeners()
        return next
    }

    fun resetPackage(ctx: Context, pkg: String) {
        val app = ctx.applicationContext
        AppVolumeStore.reset(app, pkg)
        Bg.post { applyForPackage(app, pkg, AppVolumeEntry(AppVolumeCodec.DEFAULT_PERCENT, muted = false)) }
        notifyListeners()
    }

    fun resetAll(ctx: Context) {
        val app = ctx.applicationContext
        AppVolumeStore.resetAll(app)
        val toRestore: List<IBinder>
        synchronized(lock) {
            toRestore = players.values.mapNotNull { tp ->
                if (tp.appliedGain != null && tp.appliedGain != 1f) {
                    tp.appliedGain = null
                    tp.iPlayer
                } else {
                    null
                }
            }
        }
        Bg.post {
            for (binder in toRestore) AppVolumeBinder.setPlayerVolume(binder, 1f)
        }
        notifyListeners()
    }

    fun setMultiSound(ctx: Context, enabled: Boolean): Boolean {
        val app = ctx.applicationContext
        Prefs.setMultiSound(app, enabled)
        val ok = AppVolumeBinder.setMultiAudioFocus(enabled)
        if (ok) lastMultiSound = enabled
        Log.i(TAG, "setMultiSound($enabled) -> $ok")
        return ok
    }

    fun snapshots(ctx: Context): List<AppAudioSnapshot> {
        val app = ctx.applicationContext
        val overrides = AppVolumeStore.all(app)
        val playingSet: Set<String>
        val activeSet: Set<String>
        synchronized(lock) {
            playingSet = players.values.filter { it.state == PlayerEntry.STATE_STARTED }.mapTo(LinkedHashSet()) { it.pkg }
            activeSet = players.values.mapTo(LinkedHashSet()) { it.pkg }
        }
        val pkgs = LinkedHashSet<String>().apply {
            addAll(playingSet)
            addAll(activeSet)
            addAll(overrides.keys)
        }
        return pkgs.map { pkg ->
            val entry = overrides[pkg] ?: AppVolumeEntry(AppVolumeCodec.DEFAULT_PERCENT, muted = false)
            AppAudioSnapshot(
                pkg = pkg,
                label = RecentsTasks.appLabel(app, pkg),
                entry = entry,
                playing = pkg in playingSet,
                hasActivePlayer = pkg in activeSet,
            )
        }.sortedWith(
            compareByDescending<AppAudioSnapshot> { it.playing }
                .thenByDescending { it.hasActivePlayer }
                .thenBy { it.label.lowercase() },
        )
    }

    // Resolves the app to target for Back + Vol Up/Down.
    // Caches briefly across held-key repeat ticks so sweeping volume does not re-query `am stack list`.
    private fun resolveFocusedTarget(ctx: Context, allowCache: Boolean): Pair<String, Int>? {
        val now = SystemClock.uptimeMillis()
        if (allowCache && lastFocusedPkg != null && now - lastFocusedAt < 1_500L) {
            return lastFocusedPkg!! to lastFocusedDisplay
        }
        val targetDisp = AynActions.targetDisplay(ctx)
        val otherDisp = if (targetDisp == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        val tasks = AynActions.tasks()

        val targetVisible = tasks.firstOrNull { it.display == targetDisp && it.visible }
        val otherVisible = tasks.firstOrNull { it.display == otherDisp && it.visible }
        val mostRecentPlaying = synchronized(lock) {
            players.values
                .filter { it.state == PlayerEntry.STATE_STARTED }
                .maxByOrNull { it.startedAt }
                ?.pkg
        }

        val resolved: Pair<String, Int>? = when {
            targetVisible != null -> targetVisible.component.substringBefore('/') to targetDisp
            otherVisible != null && otherVisible.component.substringBefore('/') == mostRecentPlaying ->
                otherVisible.component.substringBefore('/') to otherDisp
            mostRecentPlaying != null -> mostRecentPlaying to targetDisp
            otherVisible != null -> otherVisible.component.substringBefore('/') to otherDisp
            else -> null
        }

        if (resolved != null) {
            lastFocusedPkg = resolved.first
            lastFocusedDisplay = resolved.second
            lastFocusedAt = now
        }
        return resolved
    }

    // Worker thread (called by AynKeyService on Back + Vol Up/Down).
    fun stepFocusedApp(ctx: Context, deltaSteps: Int, fromRepeat: Boolean = false) {
        val app = ctx.applicationContext
        val target = resolveFocusedTarget(app, allowCache = fromRepeat)
        if (target == null) {
            Feedback.show(app, FeedbackType.APP_VOLUME, "No active app", false, AynActions.padDisplay(app, allowCache = true))
            return
        }
        val (pkg, display) = target
        val entry = stepPackage(app, pkg, deltaSteps, AppVolumeCodec.HW_STEP)
        val label = RecentsTasks.appLabel(app, pkg)
        val text = if (entry.muted) "$label: Muted" else "$label: ${entry.effectivePercent}%"
        Feedback.show(app, FeedbackType.APP_VOLUME, text, deltaSteps > 0, display)
        DiagLog.log(
            "audio",
            DiagDomain.INPUT,
            "back_vol_step",
            mapOf("pkg" to pkg, "disp" to display, "delta" to deltaSteps, "pct" to entry.effectivePercent, "muted" to entry.muted),
        )
    }
}
