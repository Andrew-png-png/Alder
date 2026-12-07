package dev.alder

import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * IMDb's public title suggestions, the same feed Stremio's TV search uses for its completions
 * (sg.media-imdb.com/suggests/<first letter>/<query>.json). One fast request, titles only, no add-on involved.
 */
object QuickSearch {
    fun url(query: String): String {
        val q = query.trim()
        val first = q.firstOrNull()?.lowercaseChar() ?: 'a'
        return "https://sg.media-imdb.com/suggests/$first/" + URLEncoder.encode(q, "UTF-8").replace("+", "%20") + ".json"
    }

    /** The JSON inside IMDb's JSONP-like answer (imdb$query({...})), as film and show titles. */
    fun parse(answer: String): List<Meta> {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        val json = runCatching { JSONObject(answer.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        val items = json.optJSONArray("d") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            if (!id.startsWith("tt")) return@mapNotNull null
            // Stremio's own mapping: only films and shows, never games or people.
            val type = when (item.optString("q").lowercase(Locale.ROOT)) {
                "tv series", "tv mini-series" -> "series"
                "feature", "tv special" -> "movie"
                else -> return@mapNotNull null
            }
            val poster = item.optJSONArray("i")?.optString(0)?.takeIf { it.startsWith("http") }
            Meta(JSONObject().apply {
                put("id", id)
                put("type", type)
                put("name", item.optString("l"))
                item.opt("y")?.let { put("releaseInfo", it.toString()) }
                poster?.let { put("poster", it) }
            })
        }
    }
}
