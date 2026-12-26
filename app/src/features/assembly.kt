package dev.popcat19.thorutil.features

import android.content.Context

// Purpose: Assemble trusted source modules once, independently of activities and services.
internal class Contribution(
    val settings: List<SettingsFeature> = emptyList(),
    val lifecycle: Lifecycle<Context>? = null,
    val daemon: ManagedDaemon<Context>? = null,
    val home: (() -> HomePort)? = null,
    val recents: (() -> RecentsPort)? = null,
    val pointer: (() -> PointerPort)? = null,
)

internal interface FeatureHost {
    fun background(work: () -> Unit)
    fun syncKeeper(context: Context)
}

private object AndroidHost : FeatureHost {
    override fun background(work: () -> Unit) = dev.popcat19.thorutil.Bg.post { work() }
    override fun syncKeeper(context: Context) = dev.popcat19.thorutil.KeeperService.sync(context)
}

internal typealias ThorFeature = Feature<FeatureHost, Contribution>

internal class Assembly(modules: List<ThorFeature>, val host: FeatureHost) {
    private val parts = FeatureCatalog(modules).bind(host, setOf("settings", "keeper", "background"))
    val settings = SettingsRegistry(parts.flatMap { it.settings })
    val lifecycle = LifecycleHost(parts.mapNotNull { it.lifecycle })
    val daemons = DaemonHost(parts.mapNotNull { it.daemon })
    val home by lazy(parts.mapNotNull { it.home }.single())
    val recents by lazy(parts.mapNotNull { it.recents }.single())
    val pointer by lazy(parts.mapNotNull { it.pointer }.single())
}

internal val builtInSettings = systemFeatures + displayFeatures + soundFeatures + controlsFeatures + performanceFeatures + appsFeatures
internal val builtInModules = builtInSettings.map { feature ->
    ThorFeature(feature.card.name) { Contribution(settings = listOf(feature)) }
}
internal val assembly: Assembly by lazy {
    val builtIns = builtInModules + runtimeModules + nativeModules + shellModules
    Assembly(composeFeatures(builtIns, externalFeatures), AndroidHost)
}
internal val settingsRegistry get() = assembly.settings
