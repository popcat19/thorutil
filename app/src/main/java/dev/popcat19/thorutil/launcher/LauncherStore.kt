package dev.popcat19.thorutil.launcher

import android.content.Context
import dev.popcat19.thorutil.Prefs
import org.json.JSONArray
import org.json.JSONObject

// Favorites (ordered package list) and user tags (package -> tag set) for the home screen.
object LauncherStore {
    fun favorites(ctx: Context): List<String> =
        Prefs.launcherFavorites(ctx).split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun saveFavorites(ctx: Context, pkgs: List<String>) =
        Prefs.setLauncherFavorites(ctx, pkgs.distinct().joinToString("\n"))

    fun isFavorite(ctx: Context, pkg: String) = pkg in favorites(ctx)

    fun toggleFavorite(ctx: Context, pkg: String) {
        val cur = favorites(ctx).toMutableList()
        if (!cur.remove(pkg)) cur.add(pkg)
        saveFavorites(ctx, cur)
    }

    fun moveFavorite(ctx: Context, pkg: String, delta: Int) {
        val cur = favorites(ctx).toMutableList()
        val i = cur.indexOf(pkg)
        if (i < 0) return
        val j = (i + delta).coerceIn(0, cur.lastIndex)
        if (i == j) return
        cur.removeAt(i)
        cur.add(j, pkg)
        saveFavorites(ctx, cur)
    }

    fun tags(ctx: Context): Map<String, Set<String>> {
        val raw = Prefs.launcherTags(ctx)
        if (raw.isBlank()) return emptyMap()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Set<String>>()
        for (pkg in o.keys()) {
            val arr = o.optJSONArray(pkg) ?: continue
            val set = (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }.toSet()
            if (set.isNotEmpty()) out[pkg] = set
        }
        return out
    }

    fun setTags(ctx: Context, pkg: String, tags: Set<String>) {
        val all = tags(ctx).toMutableMap()
        val clean = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSortedSet()
        if (clean.isEmpty()) all.remove(pkg) else all[pkg] = clean
        val o = JSONObject()
        for ((k, v) in all) o.put(k, JSONArray(v.toList()))
        Prefs.setLauncherTags(ctx, o.toString())
    }

    // Keeps up to 48 entries; exponential half-life decay + recency boost.
    @Synchronized
    fun recordLaunch(ctx: Context, pkg: String) {
        if (pkg.isBlank()) return
        val now = System.currentTimeMillis()
        val o = runCatching { JSONObject(Prefs.launcherUsage(ctx)) }.getOrElse { JSONObject() }
        val prev = o.optJSONObject(pkg)
        val prevCount = prev?.optInt("c", 0) ?: 0
        o.put(pkg, JSONObject().put("c", prevCount + 1).put("t", now))
        if (o.length() > 48) {
            val entries = ArrayList<Pair<String, Long>>(o.length())
            for (k in o.keys()) entries.add(k to (o.optJSONObject(k)?.optLong("t", 0L) ?: 0L))
            entries.sortByDescending { it.second }
            val trimmed = JSONObject()
            for ((k, _) in entries.take(48)) o.optJSONObject(k)?.let { trimmed.put(k, it) }
            Prefs.setLauncherUsage(ctx, trimmed.toString())
        } else {
            Prefs.setLauncherUsage(ctx, o.toString())
        }
    }

    fun localUsage(ctx: Context): Map<String, Pair<Int, Long>> {
        val raw = Prefs.launcherUsage(ctx)
        if (raw.isBlank() || raw == "{}") return emptyMap()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Pair<Int, Long>>(o.length())
        for (k in o.keys()) {
            val e = o.optJSONObject(k) ?: continue
            val c = e.optInt("c", 0)
            val t = e.optLong("t", 0L)
            if (c > 0 || t > 0L) out[k] = c to t
        }
        return out
    }

    fun allTags(tags: Map<String, Set<String>>): List<String> = tags.values.flatten().toSortedSet().toList()
}
