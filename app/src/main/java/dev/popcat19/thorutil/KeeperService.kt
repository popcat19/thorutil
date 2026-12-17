package dev.popcat19.thorutil

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import dev.popcat19.thorutil.amoled.ProfileController
import dev.popcat19.thorutil.amoled.ProfileStore
import dev.popcat19.thorutil.audio.AppVolumeController
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackType
import dev.popcat19.thorutil.ram_mode.RamMode
import dev.popcat19.thorutil.recents.RecentsOverlay

// Long-lived helper. Pin: BetterDSA and the stock dual-screen assistant reset ime_fixed
// around screen off/on and at boot, so re-apply it (and rebind stale WMS IME targets).
// Lock: release the pad from mouse mode while the keyguard is up so the gamepad can enter a PIN.
// Rotation: hosts the orientation overlay and rotate hint. Volume: mirror media volume to bottom.
// Fan / Perf / AutoLaunch: keep native daemons and keep-alive background apps healthy.
class KeeperService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var observer: ContentObserver? = null
    private var secondResumeObserver: ContentObserver? = null
    private var fanObserver: ContentObserver? = null
    private var hint: RotationHint? = null
    private var dsp: dev.popcat19.thorutil.audio.dsp.DspController? = null
    private val restore = Runnable { enforce("debounce") }
    private val enforceEarly = Runnable { enforce("screen-early") }
    private val enforceMid = Runnable { enforce("screen-mid") }
    private val enforceLate = Runnable { enforce("screen-late") }
    private val imeRebind = Runnable { rebindIme("trigger") }
    private val imeRebindSettle = Runnable { rebindIme("settle") }
    private val bottomHomeCheck = Runnable { AynActions.ensureBottomHomeIfQuickstep(this) }
    private val fanModeChange = Runnable { FanDaemon.onModeChanged(this) }
    private var lastRot = ""
    private var watchTick = 0
    private var bootRetriesScheduled = false
    @Volatile
    private var lastRebindAt = 0L

    // Stick and D-pad motion in mouse mode follow each screen's rotation.
    private val displays = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) = syncRotation()
    }

    private fun syncRotation(forceMouseSync: Boolean = false) {
        val dm = getSystemService(DisplayManager::class.java)
        val top = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return
        val bottom = dm.getDisplay(Rotation.BOTTOM_DISPLAY)?.rotation ?: return
        val key = "$top $bottom"
        val changed = key != lastRot
        if (!changed && !forceMouseSync) return
        val hadPrev = lastRot.isNotEmpty()
        lastRot = key
        handler.post {
            if (mouseSupportNeeded(this)) Daemon.rotation(top, bottom)
        }
        if (!changed) return
        if (hadPrev && Prefs.imeRebindFix(this)) {
            scheduleImeRebind(600, 1500)
        }
        if (hadPrev) RecentsOverlay.onDisplayChanged()
        PipFix.nudge(300)
    }

    private fun scheduleImeRebind(firstMs: Long, secondMs: Long) {
        handler.removeCallbacks(imeRebind)
        handler.removeCallbacks(imeRebindSettle)
        handler.postDelayed(imeRebind, firstMs)
        handler.postDelayed(imeRebindSettle, secondMs)
    }

    private fun scheduleScreenEnforce() {
        handler.removeCallbacks(enforceEarly)
        handler.removeCallbacks(enforceMid)
        handler.removeCallbacks(enforceLate)
        handler.postDelayed(enforceEarly, 400)
        handler.postDelayed(enforceMid, 1500)
        handler.postDelayed(enforceLate, 4000)
    }

    private fun rebindIme(why: String) {
        if (!Prefs.imeRebindFix(this)) return
        val now = System.currentTimeMillis()
        if (now - lastRebindAt < 400) return
        if (PinMode.current(this) == PinMode.OFF) return
        lastRebindAt = now
        val ok = PinMode.rebindIme(this)
        Log.i(TAG, "ime rebind ($why) -> $ok")
    }

    private val volumeSync = Runnable { VolumeLink.sync(this) }

    private val daemonWatch = object : Runnable {
        override fun run() {
            if (!needed(this@KeeperService)) {
                stopSelf()
                return
            }
            val nativeDir = applicationInfo.nativeLibraryDir
            val dirChanged = Prefs.lastNativeDir(this@KeeperService) != nativeDir
            val wantNative = Prefs.daemonOnBoot(this@KeeperService) || Prefs.fanManaged(this@KeeperService) ||
                Prefs.perfAdaptive(this@KeeperService)
            val upgraded = wantNative && dirChanged && Priv.backend() != Priv.Backend.NONE
            if (upgraded) {
                Prefs.setLastNativeDir(this@KeeperService, nativeDir)
                if (Prefs.daemonOnBoot(this@KeeperService) && !Daemon.stopped) {
                    Log.i(TAG, "upgrade: restart mouse -> ${Daemon.restart(this@KeeperService)}")
                }
                if (Prefs.fanManaged(this@KeeperService) && !FanDaemon.stopped) {
                    Log.i(TAG, "upgrade: restart fan -> ${FanDaemon.restart(this@KeeperService)}")
                }
                if (Prefs.perfAdaptive(this@KeeperService) && !PerfDaemon.stopped) {
                    Log.i(TAG, "upgrade: restart perf -> ${PerfDaemon.restart(this@KeeperService)}")
                }
            } else {
                val wantMouse = Prefs.daemonOnBoot(this@KeeperService) && !Daemon.stopped
                val wantFan = Prefs.fanManaged(this@KeeperService) && !FanDaemon.stopped
                val wantPerf = Prefs.perfAdaptive(this@KeeperService) && !PerfDaemon.stopped
                if (wantMouse || wantFan || wantPerf) {
                    // Single shell call checks all 3 daemons so root-fallback avoids spamming su.
                    val check = Priv.sh(
                        "m=\$(cut -d' ' -f2 ${Daemon.STATE} 2>/dev/null); [ -n \"\$m\" ] && [ -d \"/proc/\$m\" ] && echo M; " +
                            "f=\$(cut -d' ' -f1 ${FanDaemon.STATE} 2>/dev/null); [ -n \"\$f\" ] && [ -d \"/proc/\$f\" ] && echo F; " +
                            "p=\$(cut -d' ' -f1 ${PerfDaemon.STATE} 2>/dev/null); [ -n \"\$p\" ] && [ -d \"/proc/\$p\" ] && echo P; true"
                    ).out.lines().map { it.trim() }.toSet()
                    if (wantMouse && "M" !in check) {
                        Log.i(TAG, "daemon watchdog: start -> ${Daemon.start(this@KeeperService)}")
                    }
                    if (wantFan && "F" !in check) {
                        Log.i(TAG, "fan watchdog: start -> ${FanDaemon.start(this@KeeperService)}")
                    }
                    if (wantPerf && "P" !in check) {
                        Log.i(TAG, "perf watchdog: start -> ${PerfDaemon.start(this@KeeperService)}")
                    }
                }
            }
            if (++watchTick % 2 == 0 && AutoLaunch.hasKeepAlive(this@KeeperService)) {
                val interactive = getSystemService(PowerManager::class.java).isInteractive
                AutoLaunch.watchdogTick(this@KeeperService, interactive)
            }
            if (Prefs.appVolumeEnabled(this@KeeperService) || Prefs.multiSound(this@KeeperService)) {
                AppVolumeController.sync(this@KeeperService)
            }
            handler.postDelayed(this, 30_000)
        }
    }

    private val volumeRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == VolumeLink.ACTION &&
                i.getIntExtra(VolumeLink.EXTRA_STREAM, -1) != android.media.AudioManager.STREAM_MUSIC) return
            handler.removeCallbacks(volumeSync)
            handler.postDelayed(volumeSync, 80)
        }
    }

    private val screenRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val action = i.action ?: ""
            if (action == Intent.ACTION_SHUTDOWN) {
                ProfileController.screen(false)
                handler.post {
                    FanDaemon.onShutdown(this@KeeperService)
                    PerfDaemon.onShutdown(this@KeeperService)
                }
                return
            }
            val off = action == Intent.ACTION_SCREEN_OFF
            ProfileController.screen(!off)
            if (!off) RamMode.wake(this@KeeperService)
            val keyguardLocked = isKeyguardLockedForAction(action)
            Rotation.apply(this@KeeperService, Prefs.rotation(this@KeeperService), keyguardLocked)
            handler.post { syncLock(action, keyguardLocked) }
            if (Prefs.fanManaged(this@KeeperService)) handler.post { FanDaemon.setScreenOff(off) }
            if (Prefs.perfAdaptive(this@KeeperService)) handler.post { PerfDaemon.setScreenOff(off) }
            if (off) hint?.stop() else syncHint()
            if (off) RecentsOverlay.dismiss()
            PipFix.sync(this@KeeperService, handler, !off)
            // The assistants write their reset shortly after these broadcasts; deduplicate bursts.
            scheduleScreenEnforce()
            if (!off && Prefs.imeRebindFix(this@KeeperService)) {
                scheduleImeRebind(600, 2000)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("pin-keeper").apply { start() }
        handler = Handler(thread.looper)
        startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

        getSystemService(DisplayManager::class.java).registerDisplayListener(displays, handler)

        observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(restore)
                handler.postDelayed(restore, 250)
            }
        }.also {
            contentResolver.registerContentObserver(Settings.System.getUriFor(PinMode.IME_FIXED), false, it)
            contentResolver.registerContentObserver(Settings.System.getUriFor(PinMode.IME_SHOW_ON_SECOND), false, it)
        }
        secondResumeObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                PipFix.nudge(300)
                if (Prefs.launcherHome(this@KeeperService)) {
                    handler.removeCallbacks(bottomHomeCheck)
                    handler.postDelayed(bottomHomeCheck, 150)
                }
                if (!Prefs.imeRebindFix(this@KeeperService)) return
                handler.removeCallbacks(imeRebind)
                handler.postDelayed(imeRebind, 500)
            }
        }.also {
            contentResolver.registerContentObserver(Settings.System.getUriFor(PinMode.SECOND_RESUME), false, it)
        }
        fanObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(fanModeChange)
                handler.postDelayed(fanModeChange, 150)
            }
        }.also {
            contentResolver.registerContentObserver(Settings.System.getUriFor(FanDaemon.MODE_KEY), false, it)
        }
        registerReceiver(screenRx, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SHUTDOWN)
        })
        registerReceiver(volumeRx, IntentFilter().apply {
            addAction(VolumeLink.ACTION)
            addAction(android.media.AudioManager.ACTION_HEADSET_PLUG)
            addAction(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!needed(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        ProfileController.sync(this, getSystemService(PowerManager::class.java).isInteractive)
        if (RamMode.needed(this)) RamMode.sync(this)
        val keyguardLocked = isKeyguardLockedForAction("start")
        syncRotation(forceMouseSync = true)
        handler.post { enforce("start"); syncLock("start", keyguardLocked); AynActions.ensureBottomHomeIfQuickstep(this) }
        val rot = Prefs.rotation(this)
        Rotation.apply(this, rot, keyguardLocked)
        handler.post { Rotation.syncForceLandscape(this, rot) }
        syncHint()
        PipFix.sync(this, handler, getSystemService(PowerManager::class.java).isInteractive)
        handler.post { VolumeLink.sync(this, force = !bootRetriesScheduled) }
        handler.post { AppVolumeController.sync(this, force = !bootRetriesScheduled) }
        if (dev.popcat19.thorutil.audio.dsp.DspStore.requested(this)) {
            val controller = dsp ?: dev.popcat19.thorutil.audio.dsp.DspController(applicationContext).also { dsp = it }
            controller.sync()
        } else {
            dsp?.close()
            dsp = null
        }
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification())
        // Boot: Shizuku can come up after us, so retry a few times once per service lifetime.
        if (!bootRetriesScheduled) {
            bootRetriesScheduled = true
            for (delay in longArrayOf(5000, 15000, 30000)) {
                handler.postDelayed({
                    enforce("boot")
                    AynActions.ensureBottomHomeIfQuickstep(this)
                    AppVolumeController.sync(this)
                }, delay)
            }
            val interactive = getSystemService(PowerManager::class.java).isInteractive
            if (Prefs.fanManaged(this)) handler.post { FanDaemon.setScreenOff(!interactive) }
            if (Prefs.perfAdaptive(this)) handler.post { PerfDaemon.setScreenOff(!interactive) }
            handler.removeCallbacks(daemonWatch)
            handler.post(daemonWatch)
        }
        return START_STICKY
    }

    private fun enforce(why: String) {
        if (!Prefs.pinManaged(this)) return
        val want = Prefs.pinMode(this)
        val have = PinMode.current(this)
        if (want == have) return
        val ok = PinMode.apply(want)
        Log.i(TAG, "$why: $have -> $want ${if (ok) "ok" else "failed (${Priv.backend()})"}")
    }

    // Main thread.
    private fun syncHint() {
        if (!Prefs.rotationHint(this)) {
            hint?.stop()
            hint = null
            return
        }
        val h = hint ?: RotationHint(this) { mode ->
            Prefs.setRotation(this, mode)
            sync(applicationContext)
            Feedback.show(this, FeedbackType.ROTATION, "Rotation: ${mode.label}", mode == RotationMode.AUTO)
        }.also { hint = it }
        h.start()
    }

    private fun isKeyguardLockedForAction(why: String): Boolean {
        if (why == Intent.ACTION_USER_PRESENT) return false
        if (why == Intent.ACTION_SCREEN_OFF) return true
        return getSystemService(KeyguardManager::class.java).isKeyguardLocked
    }

    private fun syncLock(why: String, keyguardLocked: Boolean) {
        if (!mouseSupportNeeded(this)) return
        val locked = Prefs.lockSuspend(this) && keyguardLocked
        if (Daemon.setSuspended(Daemon.SuspendReason.KEYGUARD, locked)) {
            Log.i(TAG, "$why: mouse ${if (locked) "suspended" else "resumed"}")
        }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Keeper", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_keyboard)
            .setContentTitle(
                listOfNotNull(
                    if (Prefs.pinManaged(this)) "IME pin: ${Prefs.pinMode(this).label}" else null,
                    if (Prefs.lockSuspend(this)) "Mouse off on lockscreen" else null,
                    Prefs.rotation(this).takeIf { it != RotationMode.AUTO }?.let { "Top: ${it.label}" },
                    if (Prefs.perfAdaptive(this)) "Adaptive perf" else null,
                    if (RamMode.needed(this)) "RAM mode" else null,
                ).joinToString(" · ").ifEmpty { "ThorUtil Keeper" }
            )
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ProfileController.close()
        dsp?.close()
        dsp = null
        PipFix.stop()
        Rotation.remove()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displays)
        hint?.stop()
        observer?.let { contentResolver.unregisterContentObserver(it) }
        secondResumeObserver?.let { contentResolver.unregisterContentObserver(it) }
        fanObserver?.let { contentResolver.unregisterContentObserver(it) }
        unregisterReceiver(screenRx)
        unregisterReceiver(volumeRx)
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ThorUtil/Keeper"
        private const val CHANNEL = "pin_keeper"
        private const val NOTIF_ID = 1

        private fun mouseSupportNeeded(ctx: Context) = Prefs.daemonOnBoot(ctx) || Daemon.manuallyStarted ||
            Prefs.lockSuspend(ctx) || Prefs.legacyDefaults(ctx)

        private fun needed(ctx: Context) = Prefs.pinManaged(ctx) || Prefs.imeRebindFix(ctx) ||
            Prefs.lockSuspend(ctx) || Daemon.manuallyStarted || Prefs.rotation(ctx) != RotationMode.AUTO ||
            Prefs.rotationHint(ctx) || Prefs.rotationLockscreenLandscape(ctx) ||
            Prefs.pipFixMode(ctx) != PipFixMode.OFF ||
            Prefs.volumeLink(ctx) || Prefs.appVolumeEnabled(ctx) || Prefs.multiSound(ctx) ||
            Prefs.daemonOnBoot(ctx) || ProfileStore.requested(ctx) ||
            Prefs.fanManaged(ctx) || Prefs.perfAdaptive(ctx) || Prefs.launcherHome(ctx) ||
            AutoLaunch.hasKeepAlive(ctx) || dev.popcat19.thorutil.audio.dsp.DspStore.requested(ctx) || RamMode.needed(ctx)

        fun sync(ctx: Context) {
            val i = Intent(ctx, KeeperService::class.java)
            val app = ctx.applicationContext
            if (Prefs.rotation(app) == RotationMode.AUTO && Prefs.savedForceLandscape(app) > 0) {
                Bg.post { Rotation.syncForceLandscape(app, RotationMode.AUTO) }
            }
            if (needed(ctx)) ctx.startForegroundService(i) else ctx.stopService(i)
        }
    }
}
