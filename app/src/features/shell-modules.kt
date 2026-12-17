package dev.popcat19.thorutil.features

import android.content.Context
import dev.popcat19.thorutil.launcher.LauncherActivity
import dev.popcat19.thorutil.launcher.LauncherSwitch
import dev.popcat19.thorutil.recents.RecentsOverlay
import dev.popcat19.thorutil.recents.RecentsTask
import dev.popcat19.thorutil.trackpad.TrackpadSession

// Purpose: Bind shell providers lazily so headless app startup does not create views.
private object Home : HomePort {
    override fun consumeBack(display: Int) = LauncherActivity.consumeBack(display)
    override fun refreshTasksIfLive(tasks: List<RecentsTask>) = LauncherActivity.refreshTasksIfLive(tasks)
    override fun refreshThemeIfLive() = LauncherActivity.refreshThemeIfLive()
    override fun sync(ctx: Context) = LauncherSwitch.sync(ctx)
    override fun set(ctx: Context, on: Boolean) = LauncherSwitch.set(ctx, on)
}

internal val shellModules = listOf(
    ThorFeature("shell.home") { Contribution(home = { Home }) },
    ThorFeature("shell.recents") { Contribution(recents = { RecentsOverlay }) },
    ThorFeature("input.pointer") { Contribution(pointer = { TrackpadSession }) },
)
