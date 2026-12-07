package com.faqxd.subhud.player

import android.content.Context
import androidx.core.content.edit
import com.faqxd.subhud.subtitle.SubtitleText
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.Charset

/**
 * The charset the user picked for a subtitle file whose own one was
 * recognized wrong (docs/plan-encoding-open-with-app-lock.md, 2), by
 * [SubtitlePlayback.key], so that reopening it reads it that way again:
 * the [MAX_KEPT] most recently picked. A file without an entry is read in
 * the charset recognized. Thread-safe, as the preferences are.
 */
object SubtitleEncodings {

    private const val PREF_KEY = "subtitle_encodings"
    private const val MAX_KEPT = 50

    /** The charset picked for [key]; null for the one recognized (none picked, or the device lacks it). */
    fun get(context: Context, key: String): Charset? =
        entries(context).firstOrNull { it.first == key }?.second?.let { SubtitleText.charsetNamed(it) }

    /** Read [key] as [charset] from now on; null to recognize its charset again. */
    fun put(context: Context, key: String, charset: Charset?) {
        val kept = entries(context).filterTo(ArrayList()) { it.first != key }
        if (charset != null) kept.add(0, key to charset.name())
        val json = JSONArray()
        for ((k, name) in kept.take(MAX_KEPT)) json.put(JSONObject().put("key", k).put("charset", name))
        PlayerSettings.prefs(context).edit { putString(PREF_KEY, json.toString()) }
    }

    /** The picked charsets' names by key, most recent first. */
    private fun entries(context: Context): List<Pair<String, String>> {
        val raw = PlayerSettings.prefs(context).getString(PREF_KEY, null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i ->
                val entry = json.optJSONObject(i) ?: return@mapNotNull null
                val key = entry.optString("key")
                val name = entry.optString("charset")
                if (key.isEmpty() || name.isEmpty()) null else key to name
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
