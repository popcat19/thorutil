package dev.popcat19.thorutil.launcher

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.popcat19.thorutil.Priv
import kotlin.math.pow
import kotlin.math.sqrt

// Combines Android's weekly usage stats (via privileged dumpsys) with local launch frecency
// so the Home "Frequent" row and fuzzy search tie-breaking work immediately without requiring
// manual Usage Access permission.
object LauncherUsage {
    private const val SYS_CACHE_MS = 30_000L
    private const val HALF_LIFE_MS = 7.0 * 24.0 * 3600.0 * 1000.0
    private const val RECENT_BOOST_MS = 24.0 * 3600.0 * 1000.0

    private val PKG_RE = Regex("""package=([^\s]+)""")
    private val LAUNCH_RE = Regex("""appLaunchCount=(\d+)""")
    private val TIME_RE = Regex("""totalTimeUsed="([^"]+)"""")

    @Volatile
    private var cachedSys: Map<String, Double> = emptyMap()

    @Volatile
    private var cachedSysAt = 0L

    fun record(ctx: Context, pkg: String) {
        LauncherStore.recordLaunch(ctx, pkg)
    }

    fun homePackages(ctx: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val out = HashSet<String>()
        out.add(ctx.packageName)
        runCatching {
            for (ri in ctx.packageManager.queryIntentActivities(intent, 0)) {
                ri.activityInfo?.packageName?.let { out.add(it) }
            }
        }
        return out
    }

    fun scores(ctx: Context, refreshSystem: Boolean = true): Map<String, Double> {
        val out = HashMap<String, Double>()
        val sys = if (refreshSystem) systemWeeklyScores() else cachedSys
        for ((pkg, score) in sys) {
            out[pkg] = score
        }
        val now = System.currentTimeMillis()
        for ((pkg, pair) in LauncherStore.localUsage(ctx)) {
            val (count, lastAt) = pair
            val localScore = scoreLocal(count, lastAt, now)
            if (localScore > 0.05) {
                out[pkg] = (out[pkg] ?: 0.0) + localScore
            }
        }
        return out
    }

    internal fun scoreLocal(count: Int, lastAt: Long, now: Long): Double {
        if (count <= 0 && lastAt <= 0L) return 0.0
        val age = (now - lastAt).coerceAtLeast(0L).toDouble()
        val decay = 0.5.pow(age / HALF_LIFE_MS)
        val recent = if (age < RECENT_BOOST_MS) 4.0 * (1.0 - age / RECENT_BOOST_MS) else 0.0
        return count * 3.0 * decay + recent
    }

    fun topFrequent(
        ctx: Context,
        apps: List<LauncherApp>,
        scores: Map<String, Double>,
        exclude: Set<String>,
        limit: Int = 8,
    ): List<LauncherApp> {
        val homes = homePackages(ctx)
        return apps.asSequence()
            .filter { it.pkg !in exclude && it.pkg !in homes }
            .mapNotNull { a ->
                val s = scores[a.pkg] ?: 0.0
                if (s > 0.05) a to s else null
            }
            .sortedWith(compareByDescending<Pair<LauncherApp, Double>> { it.second }.thenBy { it.first.label.lowercase() })
            .take(limit)
            .map { it.first }
            .toList()
    }

    internal fun parseWeeklyDump(dump: String): Map<String, Double> {
        val parsed = HashMap<String, Double>()
        for (line in dump.lines()) {
            val pkg = PKG_RE.find(line)?.groupValues?.get(1) ?: continue
            val launches = LAUNCH_RE.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val mins = parseMinutes(TIME_RE.find(line)?.groupValues?.get(1))
            if (launches <= 0 && mins <= 0.0) continue
            parsed[pkg] = launches * 2.0 + sqrt(mins) * 3.0
        }
        return parsed
    }

    private fun systemWeeklyScores(): Map<String, Double> {
        val now = SystemClock.elapsedRealtime()
        if (now - cachedSysAt < SYS_CACHE_MS && cachedSys.isNotEmpty()) return cachedSys
        val cmd = "dumpsys usagestats --daily 2>/dev/null | awk '/In-memory weekly stats/{f=1;next} /In-memory monthly stats/{exit} f && /package=/{print}'"
        val r = Priv.sh(cmd)
        if (r.code != 0 || r.out.isBlank()) return cachedSys
        val parsed = parseWeeklyDump(r.out)
        cachedSys = parsed
        cachedSysAt = now
        return parsed
    }

    internal fun parseMinutes(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        val parts = raw.split(':')
        return when (parts.size) {
            2 -> (parts[0].toDoubleOrNull() ?: 0.0) + (parts[1].toDoubleOrNull() ?: 0.0) / 60.0
            3 -> (parts[0].toDoubleOrNull() ?: 0.0) * 60.0 +
                (parts[1].toDoubleOrNull() ?: 0.0) +
                (parts[2].toDoubleOrNull() ?: 0.0) / 60.0
            else -> 0.0
        }
    }
}
