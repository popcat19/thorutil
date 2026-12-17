package dev.popcat19.thorutil

import android.content.Context

// Controls the native thor-mouse daemon. The binary ships as libthormouse.so so the
// package manager extracts it executable into nativeLibraryDir.
object Daemon {
    const val STATE = "/data/local/tmp/thorutil-mouse.state"
    private const val LOG = "/data/local/tmp/thorutil-mouse.log"
    private const val SUSPEND = "/data/local/tmp/thorutil-mouse.suspend"
    private const val CMD = "/data/local/tmp/thorutil-mouse.cmd"
    private const val TAP = "/data/local/tmp/thorutil-mouse.tap"
    private const val ROTATION = "/data/local/tmp/thorutil-rotation"
    private const val TOUCH = "/data/local/tmp/thorutil-touch"

    internal val proc = NativeDaemon(
        libName = "libthormouse.so",
        statePath = STATE,
        logPath = LOG,
        suspendPath = SUSPEND,
        pidField = 2,
        wakeSignal = "-USR2",
    )

    data class State(val running: Boolean, val active: Boolean)

    fun binary(ctx: Context) = proc.binary(ctx)

    fun state(): State {
        val line = proc.readStateLine() ?: return State(false, false)
        return State(true, line.trim().startsWith("1 "))
    }

    internal fun trackpadConflict(shared: Boolean) = mouseTrackpadConflict(proc.readStateLine(), shared)

    internal fun refreshIdleForTrackpad(ctx: Context) = synchronized(proc.lock) {
        val state = proc.readStateLine() ?: return@synchronized
        val fields = state.trim().split(' ')
        if (fields.firstOrNull() == "0" && fields.getOrNull(2) == "0" &&
            mouseTrackpadConflict(state, shared = true) == MouseTrackpadConflict.LEGACY_DAEMON
        ) restart(ctx)
    }

    internal fun trackpadProcessArgs(command: String, shared: Boolean): List<String> {
        val guard = "umask 000; exec 9>>/data/local/tmp/thorutil-trackpad.lock; flock -nx 9 9>&9 || exit 1; "
        val exclusive = if (shared) "" else
            "exec 8>>/data/local/tmp/thorutil-pointer.lock; flock -nx 8 8>&8 || exit 1; "
        val inherited = if (shared) "9>&9" else "9>&9 8>&8"
        return listOf("su", "-c", "$guard${exclusive}exec $command $inherited")
    }

    // Set by a manual stop so the keeper watchdog leaves the daemon down until the next start.
    @Volatile
    var stopped = false
        private set

    @Volatile
    internal var manuallyStarted = false
        private set

    fun startManually(ctx: Context): Boolean {
        if (!start(ctx)) return false
        if (!Prefs.legacyDefaults(ctx)) {
            manuallyStarted = true
            KeeperService.sync(ctx.applicationContext)
        }
        return true
    }

    fun stopManually(ctx: Context) {
        stop()
        if (manuallyStarted) {
            manuallyStarted = false
            KeeperService.sync(ctx.applicationContext)
        }
    }

    fun start(ctx: Context): Boolean = start(ctx, active = false)

    private fun start(ctx: Context, active: Boolean): Boolean = synchronized(proc.lock) {
        stopped = false
        val activate = if (active) " -a" else ""
        val faceButtons = if (Prefs.mousePassFaceButtons(ctx)) " -b" else ""
        val dpadArrows = if (Prefs.mouseDpadArrows(ctx)) " -q" else ""
        val dpad = if (Prefs.mouseRotateDpad(ctx)) " -r" else ""
        val touch = if (Prefs.mouseIgnoreTouchFocus(ctx)) " -t" else ""
        val idle = if (Prefs.mouseIdleHide(ctx)) " -i ${Prefs.mouseIdleHideSec(ctx)}" else ""
        val args = "-d ${Prefs.deadzone(ctx)} -p ${Prefs.pointerSpeed(ctx)} -s ${Prefs.scrollSpeed(ctx)}$dpad$touch$idle$faceButtons$dpadArrows$activate"
        // Remove stale root-owned touch file before launch so shell-run daemon can overwrite it.
        proc.launch(ctx, args = args, preCmd = "rm -f $TOUCH")
    }

    fun stop(): Boolean = synchronized(proc.lock) {
        stopped = true
        proc.kill()
    }

    fun toggle(): Boolean = proc.signal("-USR1")

    fun toggleMouseEmulation(ctx: Context): Boolean = synchronized(proc.lock) {
        if (proc.readStateLine() == null) start(ctx, active = true) else proc.signal("-USR1")
    }

    // Fast path: ask the running daemon to pulse its persistent AYN uinput node (<10 ms);
    // falls back to spawning `-k` when the daemon is stopped.
    fun tap(ctx: Context): Boolean {
        if (Priv.sh("touch $TAP && chmod 666 $TAP").code == 0 && proc.signal("-USR2")) return true
        return Priv.sh("${binary(ctx)} -k").code == 0
    }

    // Sets focus.current in the daemon; the pointer follows only while mouse mode is on.
    fun pointer(bottom: Boolean): Boolean {
        if (Priv.sh("echo ${if (bottom) "bottom" else "top"} > $CMD; chmod 666 $CMD").code != 0) return false
        return proc.signal("-USR2")
    }

    // Display rotations (Surface.ROTATION_*) so stick motion follows the held orientation.
    // Written even when the daemon is down; it reads the file at start.
    fun rotation(top: Int, bottom: Int): Boolean {
        val w = Priv.sh("echo $top $bottom > $ROTATION; chmod 666 $ROTATION")
        if (w.code != 0) return false
        proc.signal("-USR2")
        return true
    }

    enum class SuspendReason { KEYGUARD, RECENTS }

    private val suspendLock = Any()
    private val suspendReasons = HashSet<SuspendReason>()

    // Returns true only when the suspend state actually changed.
    fun setSuspended(reason: SuspendReason, on: Boolean): Boolean = synchronized(suspendLock) {
        if (on) suspendReasons.add(reason) else suspendReasons.remove(reason)
        proc.setSuspendFileIfChanged(suspendReasons.isNotEmpty())
    }

    fun setSuspended(on: Boolean): Boolean = setSuspended(SuspendReason.KEYGUARD, on)

    internal fun applyButtonMapping(ctx: Context) = synchronized(proc.lock) {
        val state = proc.readStateLine() ?: return@synchronized
        val fields = state.trim().split(' ')
        restart(ctx, active = fields.firstOrNull() == "1" || fields.getOrNull(2) == "1")
    }

    fun restart(ctx: Context): Boolean = restart(ctx, active = false)

    private fun restart(ctx: Context, active: Boolean): Boolean = synchronized(proc.lock) {
        proc.kill()
        proc.waitStopped()
        start(ctx, active)
    }
}

internal enum class MouseTrackpadConflict { LEGACY_DAEMON, ACTIVE_OR_RESUMING }

internal fun mouseTrackpadConflict(status: String?, shared: Boolean = false): MouseTrackpadConflict? {
    if (status == null) return null
    val fields = status.trim().lineSequence().first().split(' ')
    if (fields.getOrNull(3) != "1" || fields.getOrNull(2) !in listOf("0", "1")) {
        return MouseTrackpadConflict.LEGACY_DAEMON
    }
    return MouseTrackpadConflict.ACTIVE_OR_RESUMING.takeIf { !shared && (fields[0] == "1" || fields[2] == "1") }
}
