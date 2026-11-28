package dev.popcat19.thorutil.recents

import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import dev.popcat19.thorutil.ayn.AynActions
import dev.popcat19.thorutil.launcher.LauncherApp
import dev.popcat19.thorutil.launcher.LauncherApps

sealed interface RecentsItem {
    val pkg: String
    val label: String
    val icon: Drawable?
    val matchIndices: IntArray

    data class TaskItem(
        val task: RecentsTask,
        override val matchIndices: IntArray = IntArray(0),
    ) : RecentsItem {
        override val pkg: String get() = task.pkg
        override val label: String get() = task.label
        override val icon: Drawable? get() = task.icon
    }

    data class AppItem(
        val app: LauncherApp,
        override val matchIndices: IntArray = IntArray(0),
    ) : RecentsItem {
        override val pkg: String get() = app.pkg
        override val label: String get() = app.label
        override val icon: Drawable get() = app.icon
    }
}

object RecentsSearch {
    private const val MAX_APP_RESULTS = 40
    private const val HIGHLIGHT_COLOR = 0xFF60A5FA.toInt()

    fun tasksForTab(allTasks: List<RecentsTask>, tab: RecentsTab): List<RecentsTask> = when (tab) {
        RecentsTab.TOP -> allTasks.filter { it.display == AynActions.TOP }
        RecentsTab.BOTTOM -> allTasks.filter { it.display == AynActions.BOTTOM }
        RecentsTab.ALL -> allTasks
    }

    // Empty query: running tasks for the active tab.
    // Non-empty query: matching running tasks (active tab first, then other screen),
    // followed by matching installed apps not already represented as a running task.
    fun buildItems(
        allTasks: List<RecentsTask>,
        installedApps: List<LauncherApp>,
        usageScores: Map<String, Double>,
        activeTab: RecentsTab,
        query: String,
    ): List<RecentsItem> {
        val q = query.trim()
        if (q.isEmpty()) {
            return tasksForTab(allTasks, activeTab).map { RecentsItem.TaskItem(it) }
        }

        val tabDisplay = when (activeTab) {
            RecentsTab.TOP -> AynActions.TOP
            RecentsTab.BOTTOM -> AynActions.BOTTOM
            RecentsTab.ALL -> null
        }

        data class ScoredTask(val task: RecentsTask, val onActiveTab: Boolean, val score: Int, val indices: IntArray)
        val matchedTasks = ArrayList<ScoredTask>()
        val matchedTaskPkgs = HashSet<String>()

        for (task in allTasks) {
            val m = LauncherApps.matchApp(task.label, task.pkg, q) ?: continue
            val onTab = tabDisplay == null || task.display == tabDisplay
            matchedTasks.add(ScoredTask(task, onTab, m.score, m.indices))
            matchedTaskPkgs.add(task.pkg)
        }
        matchedTasks.sortWith(
            compareByDescending<ScoredTask> { it.onActiveTab }
                .thenByDescending { it.score }
                .thenByDescending { usageScores[it.task.pkg] ?: 0.0 }
                .thenBy { it.task.label.lowercase() },
        )

        data class ScoredApp(val app: LauncherApp, val score: Int, val indices: IntArray)
        val matchedApps = ArrayList<ScoredApp>()
        for (app in installedApps) {
            if (app.pkg in matchedTaskPkgs) continue
            val m = LauncherApps.matchApp(app.label, app.pkg, q) ?: continue
            matchedApps.add(ScoredApp(app, m.score, m.indices))
        }
        matchedApps.sortWith(
            compareByDescending<ScoredApp> { it.score }
                .thenByDescending { usageScores[it.app.pkg] ?: 0.0 }
                .thenBy { it.app.label.lowercase() },
        )

        val out = ArrayList<RecentsItem>(matchedTasks.size + minOf(matchedApps.size, MAX_APP_RESULTS))
        for (t in matchedTasks) out.add(RecentsItem.TaskItem(t.task, t.indices))
        for (a in matchedApps.take(MAX_APP_RESULTS)) out.add(RecentsItem.AppItem(a.app, a.indices))
        return out
    }

    fun highlightLabel(label: String, indices: IntArray, highlightColor: Int = HIGHLIGHT_COLOR): CharSequence {
        if (indices.isEmpty() || label.isEmpty()) return label
        val span = SpannableString(label)
        var i = 0
        while (i < indices.size) {
            val start = indices[i]
            if (start !in label.indices) {
                i++
                continue
            }
            var end = start + 1
            while (i + 1 < indices.size && indices[i + 1] == end && end < label.length) {
                end++
                i++
            }
            span.setSpan(ForegroundColorSpan(highlightColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            i++
        }
        return span
    }
}
