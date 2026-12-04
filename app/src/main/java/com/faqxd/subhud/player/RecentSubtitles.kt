package com.faqxd.subhud.player

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * The subtitle files opened before, most recent first, for the launch
 * page (docs/plan-launch-page.md, 3.3): at most [MAX_KEPT]. Only files
 * the app may keep reading are listed; the launch page holds that
 * permission for each and gives it back for the ones that fall off.
 * Where each stopped is [SubtitlePositions]'s, under the same key. Main
 * thread only.
 */
object RecentSubtitles {

    private const val PREF_KEY = "recent_subtitles"
    const val MAX_KEPT = 20

    /** The recent files, most recent first. */
    fun list(context: Context): List<RecentSubtitle> {
        val raw = PlayerSettings.prefs(context).getString(PREF_KEY, null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i ->
                val entry = json.optJSONObject(i) ?: return@mapNotNull null
                val key = entry.optString("key")
                if (key.isEmpty()) null else RecentSubtitle(key, entry.optString("title"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** [key], titled [title], was opened: list it first. Returns the keys that fell off the list. */
    fun add(context: Context, key: String, title: String): List<String> {
        val update = RecentSubtitle.added(list(context), RecentSubtitle(key, title), MAX_KEPT)
        save(context, update.kept)
        return update.dropped
    }

    fun remove(context: Context, key: String) {
        save(context, list(context).filter { it.key != key })
    }

    private fun save(context: Context, entries: List<RecentSubtitle>) {
        val json = JSONArray()
        for (entry in entries) json.put(JSONObject().put("key", entry.key).put("title", entry.title))
        PlayerSettings.prefs(context).edit { putString(PREF_KEY, json.toString()) }
    }
}
