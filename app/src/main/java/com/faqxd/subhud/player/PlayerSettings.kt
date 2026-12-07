package com.faqxd.subhud.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The subtitle player's settings, in the prefs file `subhud_settings`
 * (docs/plan-split-from-livebuddy.md, 3.4); [SubtitlePositions] keeps its
 * entries there too. Each is saved by its own function, never by writing
 * a whole snapshot back: a floating window holds a snapshot that may lag
 * behind changes made meanwhile.
 *
 *  - bgOpacity — 0..1 alpha of the subtitle's box, the controls' card and
 *    the folded dot, set on the launch page.
 *  - subtitleFontSize — text size of the subtitle, in sp.
 *  - The subtitle is placed by its bottom edge (px above the screen
 *    bottom), kept for portrait and landscape apart; the control window
 *    by its top-left corner; MIN_VALUE = unset.
 */
data class PlayerSettings(
    val bgOpacity: Float = DEFAULT_BG_OPACITY,
    val subtitleFontSize: Int = DEFAULT_SUBTITLE_FONT_SIZE,
    val subtitleBottomPortrait: Int = Int.MIN_VALUE,
    val subtitleBottomLandscape: Int = Int.MIN_VALUE,
    val playerControlsX: Int = Int.MIN_VALUE,
    val playerControlsY: Int = Int.MIN_VALUE,
) {
    companion object {
        const val DEFAULT_BG_OPACITY = 0.6f
        /** Range and default of [subtitleFontSize], in sp. */
        const val MIN_SUBTITLE_FONT_SIZE = 12
        const val MAX_SUBTITLE_FONT_SIZE = 40
        const val DEFAULT_SUBTITLE_FONT_SIZE = 20
        private const val PREFS_NAME = "subhud_settings"
        private const val KEY_BG_OPACITY = "bg_opacity"
        private const val KEY_SUBTITLE_FONT_SIZE = "subtitle_font_size"
        private const val KEY_PLAYER_HINT_SHOWN = "player_hint_shown"
        private const val KEY_PLAYER_FOLLOW_VIDEO = "player_follow_video"
        private const val KEY_PLAYER_SEEKABLE_APPS = "player_seekable_apps"
        private const val KEY_PLAYER_ALIGNED_APPS = "player_aligned_apps"
        // Followed by the package name.
        private const val KEY_PLAYER_DRAG_SAMPLES = "player_drag_samples_"

        /** Key prefix of the subtitle's position in portrait (its y counts up from the bottom). */
        const val WINDOW_SUBTITLE = "subtitle_text"
        /** Key prefix of the subtitle's position in landscape. */
        const val WINDOW_SUBTITLE_LANDSCAPE = "subtitle_text_landscape"
        /** Key prefix of the control window's position. */
        const val WINDOW_PLAYER_CONTROLS = "player_controls"

        /** Backing preferences file; also for change listeners. */
        fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        fun load(context: Context): PlayerSettings {
            val prefs = prefs(context)
            return PlayerSettings(
                bgOpacity = prefs.getFloat(KEY_BG_OPACITY, DEFAULT_BG_OPACITY),
                subtitleFontSize = prefs.getInt(KEY_SUBTITLE_FONT_SIZE, DEFAULT_SUBTITLE_FONT_SIZE)
                    .coerceIn(MIN_SUBTITLE_FONT_SIZE, MAX_SUBTITLE_FONT_SIZE),
                subtitleBottomPortrait = prefs.getInt("${WINDOW_SUBTITLE}_y", Int.MIN_VALUE),
                subtitleBottomLandscape = prefs.getInt("${WINDOW_SUBTITLE_LANDSCAPE}_y", Int.MIN_VALUE),
                playerControlsX = prefs.getInt("${WINDOW_PLAYER_CONTROLS}_x", Int.MIN_VALUE),
                playerControlsY = prefs.getInt("${WINDOW_PLAYER_CONTROLS}_y", Int.MIN_VALUE),
            )
        }

        /** Persist the background opacity only (0..1). */
        fun saveBgOpacity(context: Context, opacity: Float) {
            prefs(context).edit { putFloat(KEY_BG_OPACITY, opacity.coerceIn(0f, 1f)) }
        }

        /** Persist the subtitle's text size only. */
        fun saveSubtitleFontSize(context: Context, size: Int) {
            prefs(context).edit {
                putInt(KEY_SUBTITLE_FONT_SIZE, size.coerceIn(MIN_SUBTITLE_FONT_SIZE, MAX_SUBTITLE_FONT_SIZE))
            }
        }

        /** True the first time it is asked: whether the player's usage hint is still to be shown. */
        fun takePlayerHint(context: Context): Boolean {
            val prefs = prefs(context)
            if (prefs.getBoolean(KEY_PLAYER_HINT_SHOWN, false)) return false
            prefs.edit { putBoolean(KEY_PLAYER_HINT_SHOWN, true) }
            return true
        }

        /** Whether the subtitle player follows the video app: on until the user turns it off. */
        fun followVideo(context: Context): Boolean = prefs(context).getBoolean(KEY_PLAYER_FOLLOW_VIDEO, true)

        fun saveFollowVideo(context: Context, follow: Boolean) {
            prefs(context).edit { putBoolean(KEY_PLAYER_FOLLOW_VIDEO, follow) }
        }

        /**
         * Packages of the video apps whose media sessions offered seeking:
         * there, a session without it shows an ad (see [VideoFollower]).
         */
        fun seekableApps(context: Context): Set<String> =
            prefs(context).getStringSet(KEY_PLAYER_SEEKABLE_APPS, null)?.toSet() ?: emptySet()

        fun saveSeekableApps(context: Context, apps: Set<String>) {
            // A copy: a set handed to the preferences must not change afterwards.
            prefs(context).edit { putStringSet(KEY_PLAYER_SEEKABLE_APPS, apps.toHashSet()) }
        }

        /**
         * Packages of the apps the user aligned the subtitles with while
         * following them: following one, the subtitles don't move to an app
         * that isn't among them (see [FollowChoice]).
         */
        fun alignedApps(context: Context): Set<String> =
            prefs(context).getStringSet(KEY_PLAYER_ALIGNED_APPS, null)?.toSet() ?: emptySet()

        fun saveAlignedApps(context: Context, apps: Set<String>) {
            // A copy: a set handed to the preferences must not change afterwards.
            prefs(context).edit { putStringSet(KEY_PLAYER_ALIGNED_APPS, apps.toHashSet()) }
        }

        /**
         * How long [app]'s videos took to load after drags, as
         * [com.faqxd.subhud.subtitle.DragSamples] wrote it; null before the first.
         */
        fun dragSamples(context: Context, app: String): String? =
            prefs(context).getString(KEY_PLAYER_DRAG_SAMPLES + app, null)

        fun saveDragSamples(context: Context, app: String, samples: String) {
            prefs(context).edit { putString(KEY_PLAYER_DRAG_SAMPLES + app, samples) }
        }

        /**
         * Persist only the position keys of the floating [window] (see
         * [WINDOW_SUBTITLE]), so a window's snapshot can't undo other
         * changes made meanwhile.
         */
        fun saveWindowGeometry(context: Context, window: String, x: Int, y: Int) {
            prefs(context).edit {
                putInt("${window}_x", x)
                putInt("${window}_y", y)
            }
        }
    }
}
