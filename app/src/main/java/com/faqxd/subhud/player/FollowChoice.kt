package com.faqxd.subhud.player

/**
 * Which media session the subtitles follow
 * (docs/plan-encoding-open-with-app-lock.md, 4), told by the apps the
 * user aligned the subtitles with ([choose]'s `aligned`): following one
 * of those, they never move to an app the user never aligned with, so a
 * voice message or a song that plays while the video is paused doesn't
 * take them along; following another app, they move to an aligned one as
 * soon as it plays. Plain Kotlin over [Session]s, for unit tests.
 */
object FollowChoice {

    /** A session in the system's list: [id] tells it apart, [app] is its package, and whether it is [playing]. */
    data class Session<T>(val id: T, val app: String, val playing: Boolean)

    /**
     * The session to follow ([followed], null only with none listed), and
     * [elsewhere], another app's session that plays while the followed one
     * doesn't, which the user may switch to (the chip offers it).
     */
    data class Choice<T>(val followed: Session<T>?, val elsewhere: Session<T>?)

    /**
     * Choose among [sessions] (in the system's order), given the session
     * followed until now ([current], of [currentApp]; it may be gone), the
     * one the user [picked] on the chip while the player runs, and the
     * [aligned] apps:
     *  1. the session picked, while it is listed;
     *  2. following an app aligned with: on with it while it plays, else
     *     another of its sessions that plays (a new episode may bring a new
     *     session), else another aligned app's that plays, else on with it
     *     paused, whatever other apps play;
     *  3. following another app: an aligned app's session as soon as one
     *     plays, else on with it while it plays, else another of its
     *     sessions that plays, else any that plays, else on with it;
     *  4. the session followed is gone (or there was none): one that plays
     *     of the same app, of an aligned app, of any app; else one of the
     *     same app, of an aligned app; else the first listed.
     */
    fun <T> choose(
        sessions: List<Session<T>>,
        current: T?,
        currentApp: String?,
        picked: T?,
        aligned: Set<String>,
    ): Choice<T> {
        val followed = follow(sessions, current, currentApp, picked, aligned)
        val elsewhere = followed?.takeIf { !it.playing }?.let { paused ->
            sessions.firstOrNull { it.playing && it.app != paused.app }
        }
        return Choice(followed, elsewhere)
    }

    private fun <T> follow(
        sessions: List<Session<T>>,
        current: T?,
        currentApp: String?,
        picked: T?,
        aligned: Set<String>,
    ): Session<T>? {
        if (picked != null) sessions.firstOrNull { it.id == picked }?.let { return it }
        val kept = if (current != null) sessions.firstOrNull { it.id == current } else null
        val app = kept?.app ?: currentApp
        val sameAppPlaying = if (app != null) sessions.firstOrNull { it.app == app && it.playing } else null
        val alignedPlaying = sessions.firstOrNull { it.app in aligned && it.playing }
        val anyPlaying = sessions.firstOrNull { it.playing }
        return when {
            kept == null -> sameAppPlaying ?: alignedPlaying ?: anyPlaying
                ?: sessions.firstOrNull { it.app == app }
                ?: sessions.firstOrNull { it.app in aligned }
                ?: sessions.firstOrNull()
            kept.app in aligned -> if (kept.playing) kept else sameAppPlaying ?: alignedPlaying ?: kept
            else -> alignedPlaying ?: (if (kept.playing) kept else null) ?: sameAppPlaying ?: anyPlaying ?: kept
        }
    }
}
