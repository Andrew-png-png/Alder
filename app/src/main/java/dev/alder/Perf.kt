package dev.alder

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last page-switch timings, kept on this TV so it can be measured without adb: Settings › About › Performance.
 * Nothing is sent anywhere; a readout here is what lets a slow page be named by its own numbers.
 */
internal object Perf {
    private const val PREFS = "perf"
    private const val RECENT = "recent"
    private const val LIMIT = 12
    private var store: SharedPreferences? = null

    internal fun init(prefs: SharedPreferences?) {
        store = prefs
    }

    private fun prefs(context: Context): SharedPreferences =
        store ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun note(context: Context, page: String, kind: String, ms: Long) = note(prefs(context), page, kind, ms)

    internal fun note(prefs: SharedPreferences, page: String, kind: String, ms: Long) {
        val array = JSONArray(prefs.getString(RECENT, "[]"))
        array.put(JSONObject().put("page", page).put("kind", kind).put("ms", ms))
        val kept = JSONArray()
        for (i in maxOf(0, array.length() - LIMIT) until array.length()) kept.put(array.get(i))
        prefs.edit().putString(RECENT, kept.toString()).apply()
    }

    /** The latest sample, for the setting row's value. */
    fun summary(context: Context): String = summary(read(prefs(context)))

    internal fun summary(entries: List<Entry>): String =
        entries.lastOrNull()?.let { "${it.page} · ${it.kind} ${it.ms} ms" } ?: ""

    /** Newest first: what a screenshot of the dialog needs to show. */
    fun details(context: Context): String {
        return details(read(prefs(context)), context.getString(R.string.performance_empty))
    }

    internal fun details(entries: List<Entry>, empty: String): String {
        if (entries.isEmpty()) return empty
        return entries.asReversed().joinToString("\n") { "${it.page} · ${it.kind}: ${it.ms} ms" }
    }

    internal data class Entry(val page: String, val kind: String, val ms: Long)

    internal fun read(prefs: SharedPreferences): List<Entry> {
        val array = JSONArray(prefs.getString(RECENT, "[]"))
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            Entry(item.optString("page"), item.optString("kind"), item.optLong("ms"))
        }
    }
}
