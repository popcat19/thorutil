package dev.popcat19.thorutil.features

// Purpose: Fan out application and keeper events without retaining platform components.
internal sealed interface FeatureEvent {
    data object AppStarted : FeatureEvent
    data object BinderLost : FeatureEvent
    data object PrivilegeReady : FeatureEvent
    data object Boot : FeatureEvent
    data object PackageReplaced : FeatureEvent
    data class Start(val interactive: Boolean) : FeatureEvent
    data class Screen(val on: Boolean) : FeatureEvent
    data class Tick(val count: Int, val interactive: () -> Boolean) : FeatureEvent
    data object Retry : FeatureEvent
    data object Shutdown : FeatureEvent
    data object Stop : FeatureEvent
}

internal class Lifecycle<H>(
    val needed: (H) -> Boolean = { false },
    val boot: (H) -> Boolean = { false },
    val privileged: (H) -> Boolean = { false },
    val onEvent: (H, FeatureEvent) -> Unit,
)

internal class LifecycleHost<H>(private val features: List<Lifecycle<H>>) {
    fun needed(host: H) = features.any { it.needed(host) }
    fun boot(host: H) = features.any { it.boot(host) }
    fun privileged(host: H) = features.any { it.privileged(host) }
    fun send(host: H, event: FeatureEvent) {
        for (feature in features) {
            if (event == FeatureEvent.Boot && !feature.boot(host)) continue
            if (event == FeatureEvent.PrivilegeReady && !feature.privileged(host)) continue
            feature.onEvent(host, event)
        }
    }
}
