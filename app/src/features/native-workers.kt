package dev.popcat19.thorutil.features

import android.content.Context
import dev.popcat19.thorutil.Daemon
import dev.popcat19.thorutil.FanDaemon
import dev.popcat19.thorutil.PerfDaemon
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv

// Purpose: Bind native worker controls and batch their PID checks in one privileged call.
internal val nativeModules = listOf(
    ManagedDaemon<Context>(
        "mouse", Prefs::daemonOnBoot, { Daemon.stopped }, { Daemon.state().running },
        { Daemon.start(it) }, { Daemon.restart(it) }, resumeOnBinder = true,
        pid = { Daemon.proc.pidExpr() },
    ),
    ManagedDaemon<Context>(
        "fan", Prefs::fanManaged, { FanDaemon.stopped }, { FanDaemon.state().running },
        { FanDaemon.start(it) }, { FanDaemon.restart(it) },
        screenOff = { FanDaemon.setScreenOff(it) }, shutdown = { FanDaemon.onShutdown(it) },
        pid = { FanDaemon.proc.pidExpr() },
    ),
    ManagedDaemon<Context>(
        "perf", Prefs::perfAdaptive, { PerfDaemon.stopped }, { PerfDaemon.state().running },
        { PerfDaemon.start(it) }, { PerfDaemon.restart(it) },
        screenOff = { PerfDaemon.setScreenOff(it) }, shutdown = { PerfDaemon.onShutdown(it) },
        pid = { PerfDaemon.proc.pidExpr() },
    ),
).map { worker -> ThorFeature("native." + worker.id) { Contribution(daemon = worker) } }

internal fun probeDaemons(workers: List<ManagedDaemon<Context>>): Set<String> {
    val script = workers.mapIndexed { index, worker ->
        "pid=${worker.pid()}; [ -n \"\$pid\" ] && [ -d \"/proc/\$pid\" ] && echo $index; "
    }.joinToString("") + "true"
    return Priv.sh(script).out.lineSequence().mapNotNull { line ->
        line.trim().toIntOrNull()?.let { workers.getOrNull(it)?.id }
    }.toSet()
}
