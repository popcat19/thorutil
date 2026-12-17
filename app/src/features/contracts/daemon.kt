package dev.popcat19.thorutil.features

// Purpose: Apply boot, binder and watchdog restart rules to registered native workers.
internal class ManagedDaemon<H>(
    val id: String,
    val requested: (H) -> Boolean,
    val stopped: () -> Boolean,
    val running: () -> Boolean,
    val start: (H) -> Boolean,
    val restart: (H) -> Boolean,
    val pid: () -> String,
    val resumeOnBinder: Boolean = false,
    val screenOff: ((Boolean) -> Unit)? = null,
    val shutdown: ((H) -> Unit)? = null,
)

internal class DaemonHost<H>(private val workers: List<ManagedDaemon<H>>) {
    init { require(workers.distinctBy { it.id }.size == workers.size) { "Duplicate daemon ID" } }

    fun requested(host: H) = workers.any { it.requested(host) }

    fun missing(host: H, boot: Boolean): List<ManagedDaemon<H>> = workers.filter {
        it.requested(host) && (boot || it.resumeOnBinder || !it.stopped()) && !it.running()
    }

    fun watch(host: H, upgraded: Boolean, probe: (List<ManagedDaemon<H>>) -> Set<String>, report: (String, Boolean) -> Unit) {
        val active = workers.filter { it.requested(host) && !it.stopped() }
        if (active.isEmpty()) return
        val live = if (upgraded) emptySet() else probe(active)
        for (worker in active) {
            if (worker.id !in live) report(worker.id, if (upgraded) worker.restart(host) else worker.start(host))
        }
    }

    fun screen(host: H, off: Boolean, post: (() -> Unit) -> Unit) {
        for (worker in workers) {
            val update = worker.screenOff ?: continue
            if (worker.requested(host)) post { update(off) }
        }
    }

    fun shutdown(host: H) = workers.forEach { it.shutdown?.invoke(host) }
}
