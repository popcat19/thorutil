package dev.popcat19.thorutil.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import dev.popcat19.thorutil.Bg
import dev.popcat19.thorutil.Priv

data class LauncherApp(
    val pkg: String,
    val label: String,
    val component: ComponentName,
    val icon: Drawable,
)

data class FuzzyMatch(val score: Int, val indices: IntArray)

object LauncherApps {
    fun load(ctx: Context): List<LauncherApp> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = HashSet<String>()
        val out = ArrayList<LauncherApp>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val ai = ri.activityInfo ?: continue
            val comp = ComponentName(ai.packageName, ai.name)
            if (!seen.add(comp.flattenToShortString())) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(ai.packageName)
            out.add(LauncherApp(ai.packageName, label, comp, ri.loadIcon(pm)))
        }
        return out.sortedBy { it.label.lowercase() }
    }

    // Subsequence match with matched char indices for highlight spans.
    // Prefix and contiguous word/substring hits score highest. Null = no match.
    fun match(label: String, query: String): FuzzyMatch? {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return FuzzyMatch(0, IntArray(0))
        val l = label.lowercase()
        val sub = l.indexOf(q)
        if (sub >= 0) {
            val idx = IntArray(q.length) { sub + it }
            val s = if (sub == 0) {
                2000 - l.length
            } else {
                val wordStart = l[sub - 1] == ' ' || l[sub - 1] == '-' || l[sub - 1] == '_' || l[sub - 1] == '.'
                (if (wordStart) 950 else 750) - sub
            }
            return FuzzyMatch(s, idx)
        }
        val idx = IntArray(q.length)
        var s = 0
        var from = 0
        var prev = -2
        for (k in q.indices) {
            val i = l.indexOf(q[k], from)
            if (i < 0) return null
            idx[k] = i
            s += if (i == prev + 1) 8 else 1
            if (i == 0 || l[i - 1] == ' ' || l[i - 1] == '-' || l[i - 1] == '_' || l[i - 1] == '.') s += 6
            prev = i
            from = i + 1
        }
        return FuzzyMatch(s, idx)
    }

    // Matches label first, falling back to package name (lower score, no label highlights).
    fun matchApp(label: String, pkg: String, query: String): FuzzyMatch? {
        match(label, query)?.let { return it }
        val q = query.lowercase().trim()
        if (q.isEmpty()) return FuzzyMatch(0, IntArray(0))
        val pm = match(pkg, q) ?: return null
        return FuzzyMatch((pm.score / 4) - 200, IntArray(0))
    }

    fun score(label: String, query: String): Int? = match(label, query)?.score

    fun filter(
        apps: List<LauncherApp>,
        query: String,
        usageScores: Map<String, Double> = emptyMap(),
    ): List<LauncherApp> {
        if (query.isBlank()) return apps
        return apps.mapNotNull { a -> matchApp(a.label, a.pkg, query)?.let { a to it.score } }
            .sortedWith(
                compareByDescending<Pair<LauncherApp, Int>> { it.second }
                    .thenByDescending { usageScores[it.first.pkg] ?: 0.0 }
                    .thenBy { it.first.label.lowercase() },
            )
            .map { it.first }
    }

    fun launch(app: LauncherApp, display: Int, ctx: Context? = null) {
        if (ctx != null) LauncherUsage.record(ctx, app.pkg)
        val comp = app.component.flattenToShortString().filter { it.isLetterOrDigit() || it in "._/$" }
        Bg.post { Priv.sh("am start --display $display -f 0x10200000 -n '$comp'") }
    }
}
