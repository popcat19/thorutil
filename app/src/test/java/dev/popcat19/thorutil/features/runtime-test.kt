package dev.popcat19.thorutil.features

import android.content.Context
import org.junit.Assert.*
import org.junit.Test

// Purpose: Verify lifecycle gates, provider replacement and native worker recovery without hardware.
class RuntimeTest {
    @Test fun gatedEventsUseLiveHostState() {
        val events = mutableListOf<FeatureEvent>()
        val host = LifecycleHost(listOf(Lifecycle<Boolean>(
            needed = { it }, boot = { it }, privileged = { !it },
        ) { _, event -> events += event }))
        assertFalse(host.needed(false))
        assertTrue(host.needed(true))
        for (active in listOf(false, true)) {
            host.send(active, FeatureEvent.Boot)
            host.send(active, FeatureEvent.PrivilegeReady)
            host.send(active, FeatureEvent.Screen(active))
        }
        assertEquals(listOf(FeatureEvent.PrivilegeReady, FeatureEvent.Screen(false),
            FeatureEvent.Boot, FeatureEvent.Screen(true)), events)
    }

    @Test fun replacementsKeepOrderAndRejectMissingOrContestedTargets() {
        fun module(id: String, target: String? = null) = Feature<Unit, String>(id, replaces = target) { id }
        val original = listOf(module("one"), module("two"))
        val swap = module("local", "one")
        val resolved = composeFeatures(original, listOf(module("extra"), swap))
        assertEquals(listOf("local", "two", "extra"), FeatureCatalog(resolved).bind(Unit, emptySet()))
        assertThrows(IllegalArgumentException::class.java) { composeFeatures(original, listOf(swap, swap)) }
        assertThrows(IllegalArgumentException::class.java) { composeFeatures(original, listOf(module("x", "unknown"))) }
    }

    @Test fun shellReplacementIsLazyAndUsesTheSuppliedHost() {
        var binds = 0
        val host = object : FeatureHost {
            override fun background(work: () -> Unit) = work()
            override fun syncKeeper(context: Context) = error("unexpected service request")
        }
        val fake = ThorFeature("local.pointer", replaces = "input.pointer") { services ->
            Contribution(pointer = {
                services.background { binds++ }
                object : PointerPort {
                    override val active = true
                    override val routesToTop = false
                    override fun ignoresBottomTouch(timestamp: Long) = false
                    override fun toggleFromShortcut(context: Context, absolute: Boolean) = Unit
                    override fun gamepadKey(code: Int, pressed: Boolean, sharedKeys: Boolean) = pressed
                }
            })
        }
        val app = Assembly(composeFeatures(builtInModules + shellModules, listOf(fake)), host)
        assertEquals(0, binds)
        assertTrue(app.pointer.gamepadKey(1, true))
        assertFalse(app.pointer.gamepadKey(1, false))
        assertEquals(1, binds)
    }

    @Test fun watchdogBatchesProbesAndHonorsStopsAndUpgrades() {
        val actions = mutableListOf<String>()
        fun worker(id: String, stopped: Boolean = false, resume: Boolean = false) = ManagedDaemon<Boolean>(
            id, requested = { it }, stopped = { stopped }, running = { false },
            start = { actions.add("start $id") }, restart = { actions.add("restart $id") },
            pid = { id }, resumeOnBinder = resume,
            screenOff = { actions.add("screen $id $it") }, shutdown = { actions.add("shutdown $id") },
        )
        val live = worker("live")
        val missing = worker("missing")
        val stopped = worker("stopped", true)
        val mouse = worker("mouse", true, true)
        val all = listOf(live, missing, stopped, mouse)
        val host = DaemonHost(all)
        assertThrows(IllegalArgumentException::class.java) { DaemonHost(all + live) }
        assertEquals(all, host.missing(true, boot = true))
        assertEquals(listOf(live, missing, mouse), host.missing(true, boot = false))
        host.watch(false, false, { error("disabled") }) { _, _ -> fail() }
        host.watch(true, false, { active ->
            assertEquals(listOf(live, missing), active)
            actions.add("probe")
            setOf("live")
        }) { _, ok -> assertTrue(ok) }
        host.watch(true, true, { error("upgrade") }) { _, ok -> assertTrue(ok) }
        assertEquals(listOf("probe", "start missing", "restart live", "restart missing"), actions)
        actions.clear()
        host.screen(false, true) { fail() }
        host.screen(true, false) { it() }
        host.shutdown(true)
        assertEquals(all.map { "screen " + it.id + " false" } + all.map { "shutdown " + it.id }, actions)
    }
}
