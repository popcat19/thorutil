package dev.popcat19.thorutil.recents

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.Log
import dev.popcat19.thorutil.PipFix
import dev.popcat19.thorutil.Prefs
import dev.popcat19.thorutil.Priv
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.feedback.Feedback
import dev.popcat19.thorutil.feedback.FeedbackType
import dev.popcat19.thorutil.launcher.LauncherUsage
import java.util.concurrent.ConcurrentHashMap

data class RecentsTask(
    val rootId: Int,
    val taskId: Int,
    val display: Int,
    val pkg: String,
    val component: String,
    val visible: Boolean,
    val pinned: Boolean = false,
    val label: String,
    val icon: Drawable?,
)

object RecentsTasks {
    private const val TAG = "ThorUtil/Recents"

    private val HEAD = Regex("""^RootTask id=(\d+) .*displayId=(\d+)""")
    private val CHILD = Regex("""^\s+taskId=(\d+): (\S+/\S+) """)
    private val ACT_STANDARD = Regex("""\bmActivityType=standard\b""")

    internal fun isHomeComponent(comp: String): Boolean =
        comp.endsWith("/dev.popcat19.thorutil.launcher.LauncherActivity") ||
            comp.endsWith("/.launcher.LauncherActivity") ||
            comp.endsWith("/dev.popcat19.thorutil.launcher.LauncherSecondaryActivity") ||
            comp.endsWith("/.launcher.LauncherSecondaryActivity") ||
            comp.endsWith("/com.android.launcher3.secondarydisplay.SecondaryDisplayLauncher") ||
            comp.endsWith("/.secondarydisplay.SecondaryDisplayLauncher")

    private data class AppMeta(val label: String, val icon: Drawable?)

    private val metaCache = ConcurrentHashMap<String, AppMeta>()

    data class ClearResult(
        val cleared: Int,
        val skippedLocked: Int,
        val skippedScreenLocked: Int,
    )

    private fun screenTitle(display: Int) = if (display == AynActions.BOTTOM) "Bottom" else "Top"

    fun appLabel(ctx: Context, pkg: String): String = meta(ctx, pkg).label

    fun appIcon(ctx: Context, pkg: String): Drawable? = meta(ctx, pkg).icon

    private fun meta(ctx: Context, pkg: String): AppMeta = metaCache.getOrPut(pkg) {
        val pm = ctx.packageManager
        runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            AppMeta(
                label = pm.getApplicationLabel(ai).toString().ifBlank { pkg },
                icon = runCatching { pm.getApplicationIcon(ai) }.getOrNull(),
            )
        }.getOrElse {
            AppMeta(label = pkg, icon = null)
        }
    }

    internal data class RawTask(
        val rootId: Int,
        val taskId: Int,
        val display: Int,
        val pkg: String,
        val component: String,
        val visible: Boolean,
        val pinned: Boolean = false,
    )

    internal fun parseStackList(out: String): List<RawTask> {
        val res = ArrayList<RawTask>()
        var root = -1
        var display = -1
        var standard = false
        var pinned = false
        for (line in out.lines()) {
            HEAD.find(line)?.let { m ->
                root = m.groupValues[1].toInt()
                display = m.groupValues[2].toInt()
                standard = false
                pinned = false
                return@let
            }
            if (line.contains("mActivityType=")) {
                standard = ACT_STANDARD.containsMatchIn(line)
                pinned = line.contains("mWindowingMode=pinned")
                continue
            }
            if (!standard || root < 0) continue
            if (display != AynActions.TOP && display != AynActions.BOTTOM) continue
            val m = CHILD.find(line) ?: continue
            // Tasks being torn down by `stack remove` keep a zombie line for ~300-400ms with no
            // `topActivity=`. Skip them so Recents and Home drop closed tasks immediately.
            if (!line.contains("topActivity=")) continue
            if (res.any { it.rootId == root }) continue
            val taskId = m.groupValues[1].toInt()
            val comp = m.groupValues[2].filter { it.isLetterOrDigit() || it in "._/$" }
            if ('/' !in comp || isHomeComponent(comp)) continue
            res.add(
                RawTask(
                    rootId = root,
                    taskId = taskId,
                    display = display,
                    pkg = comp.substringBefore('/'),
                    component = comp,
                    visible = line.contains("visible=true"),
                    pinned = pinned,
                )
            )
        }
        return res
    }

    internal fun calibrationLabel(component: String): String? = when (component) {
        "dev.popcat19.thorutil/dev.popcat19.thorutil.amoled.PatternActivity",
        "dev.popcat19.thorutil/.amoled.PatternActivity" -> "Gray pattern"
        "dev.popcat19.thorutil/dev.popcat19.thorutil.amoled.CalibrationActivity",
        "dev.popcat19.thorutil/.amoled.CalibrationActivity" -> "AMOLED controls"
        else -> null
    }

    fun query(ctx: Context): List<RecentsTask> = parseStackList(Priv.sh("am stack list").out).map { raw ->
        val info = meta(ctx, raw.pkg)
        RecentsTask(
            rootId = raw.rootId,
            taskId = raw.taskId,
            display = raw.display,
            pkg = raw.pkg,
            component = raw.component,
            visible = raw.visible,
            pinned = raw.pinned,
            label = calibrationLabel(raw.component) ?: info.label,
            icon = info.icon,
        )
    }

    fun open(ctx: Context, task: RecentsTask): Boolean {
        val locked = AynActions.lockedDisplay()
        if (locked != null && task.display == locked) {
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "${screenTitle(locked)} locked", false, locked)
            return false
        }
        Log.i(TAG, "open task=${task.taskId} root=${task.rootId} display=${task.display} pinned=${task.pinned} (${task.pkg})")
        LauncherUsage.record(ctx, task.pkg)
        if (task.pinned) {
            // Expand PiP back to fullscreen on its current screen (same flags as PipFix.expand).
            val r = Priv.sh("cmd activity start-activity --display ${task.display} --windowingMode 1 -f 0x30020000 -n '${task.component}'")
            if (r.code != 0 || r.out.contains("Error:")) {
                Priv.sh("cmd activity start-activity --display ${task.display} -f 0x10200000 -n '${task.component}'")
            }
        } else {
            val r = Priv.sh("cmd activity task focus ${task.taskId}")
            if (r.code != 0 || r.out.contains("Failed") || r.out.contains("Error:")) {
                Priv.sh("am start --display ${task.display} -f 0x10200000 -n '${task.component}'")
            }
        }
        PipFix.nudge()
        return true
    }

    fun close(ctx: Context, task: RecentsTask): Boolean {
        val locked = AynActions.lockedDisplay()
        if (locked != null && task.display == locked) {
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "${screenTitle(locked)} locked", false, locked)
            return false
        }
        if (task.pkg in Prefs.recentsLockedPackages(ctx)) {
            Feedback.show(ctx, FeedbackType.RECENTS, "Locked: ${task.label}", false, task.display)
            return false
        }
        Log.i(TAG, "close root=${task.rootId} (${task.pkg})")
        val r = Priv.sh("cmd activity stack remove ${task.rootId}")
        PipFix.nudge()
        return r.code == 0
    }

    fun move(ctx: Context, task: RecentsTask): Int? {
        val target = if (task.display == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        val locked = AynActions.lockedDisplay()
        if (locked != null && (target == locked || task.display == locked)) {
            Feedback.show(ctx, FeedbackType.SCREEN_LOCK, "${screenTitle(locked)} locked", false, locked)
            return null
        }
        Log.i(TAG, "move root=${task.rootId} (${task.pkg}) ${task.display} -> $target")
        val r = Priv.sh("cmd activity display move-stack ${task.rootId} $target")
        if (r.code != 0 || r.out.contains("Error:")) return null
        PipFix.nudge()
        val label = if (target == AynActions.BOTTOM) "Moved to bottom" else "Moved to top"
        Feedback.show(ctx, FeedbackType.WINDOWS, label, target == AynActions.TOP, target)
        return target
    }

    fun openAppInfo(ctx: Context, task: RecentsTask, display: Int) =
        openAppInfoPkg(ctx, task.pkg, display)

    fun openAppInfoPkg(ctx: Context, pkg: String, display: Int) {
        val locked = AynActions.lockedDisplay()
        val target = if (locked != null && display == locked) {
            if (locked == AynActions.BOTTOM) AynActions.TOP else AynActions.BOTTOM
        } else {
            display
        }
        val safePkg = pkg.filter { it.isLetterOrDigit() || it in "._" }
        if (safePkg.isEmpty()) return
        Log.i(TAG, "app info pkg=$safePkg display=$target")
        Priv.sh("am start --display $target -a android.settings.APPLICATION_DETAILS_SETTINGS -d 'package:$safePkg' -f 0x10000000")
    }

    fun clearAll(ctx: Context, tasks: List<RecentsTask>): ClearResult {
        val lockedPkgs = Prefs.recentsLockedPackages(ctx)
        val lockedDisplay = AynActions.lockedDisplay()
        val targets = ArrayList<RecentsTask>()
        var skippedLocked = 0
        var skippedScreen = 0
        for (t in tasks) {
            when {
                lockedDisplay != null && t.display == lockedDisplay -> skippedScreen++
                t.pkg in lockedPkgs -> skippedLocked++
                else -> targets.add(t)
            }
        }
        if (targets.isNotEmpty()) {
            val cmd = targets.joinToString("; ") { "cmd activity stack remove ${it.rootId}" }
            Log.i(TAG, "clearAll count=${targets.size} (skippedLocked=$skippedLocked, skippedScreen=$skippedScreen)")
            Priv.sh(cmd)
            PipFix.nudge()
        }
        return ClearResult(targets.size, skippedLocked, skippedScreen)
    }
}
