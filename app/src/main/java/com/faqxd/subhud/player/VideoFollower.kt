package com.faqxd.subhud.player

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import com.faqxd.subhud.subtitle.DragSamples
import com.faqxd.subhud.subtitle.DragWait
import com.faqxd.subhud.subtitle.VideoTime

/**
 * Which video app the subtitle player follows, and how its video stands
 * (docs/plan-mediasession-sync.md, 4.2 and 4.4).
 *
 * [FollowChoice] picks the session (docs/plan-encoding-open-with-app-lock.md,
 * 4): following an app the user aligned the subtitles with ([markAligned]),
 * it stays with it while another app plays, which [elsewhereApp] offers
 * instead; following another app, it moves on to one that plays. One the
 * user picked ([cycle], [followElsewhere]) it keeps to whatever plays.
 *
 * The subtitles wait ([Video.hold]) through an ad, a session without
 * seeking whose app has offered seeking before, and through another
 * video, a title other than the first one its app played for these
 * subtitles. After a drag they wait as long as the app's videos took to
 * load after drags before ([DragWait], docs/plan-player-sync-ui.md, 3.1).
 *
 * [onChange] runs whenever any of it may have changed, [onNote] says what
 * the drag waits and alignments did, for the media sessions readout.
 * Main thread only.
 */
class VideoFollower(
    private val context: Context,
    handler: Handler,
    private val onNote: (String) -> Unit,
    private val onChange: () -> Unit,
) {

    /** Why the subtitles wait although a video is followed. */
    enum class Hold { AD, OTHER_VIDEO }

    /** The followed session as it stands: its app, its last report, and whether the subtitles wait. */
    class Video(
        /** The app's name, or its package name where the app isn't visible to this one. */
        val app: String,
        private val state: PlaybackState?,
        val hold: Hold?,
        /** Its last report was a drag: where the subtitles wait for the video to load, and how long. */
        private val dragHold: DragWait.Hold? = null,
    ) {
        val playing: Boolean = state != null && VideoTime.isPlaying(state.state, state.playbackSpeed)

        /** The speed it reports; 0 or below while paused or rewinding. */
        val speed: Float = state?.playbackSpeed ?: 0f

        /** Whether it says where the video is: without that it can't be followed. */
        val positionKnown: Boolean = state != null && state.position >= 0

        /** Whether its app takes play and pause. */
        val canPlayPause: Boolean = state != null &&
            (state.actions and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE)) != 0L

        /** The video's position at [now] (elapsedRealtime): after a drag, where it waits and then on from there. */
        fun positionAt(now: Long): Long = when {
            dragHold != null -> dragHold.positionAt(now)
            state == null -> 0L
            else -> VideoTime.positionAt(state.position, state.lastPositionUpdateTime, state.playbackSpeed, playing, now)
        }

        /** Until when (elapsedRealtime) the subtitles wait after a drag, if they still do at [now]. */
        fun waitsUntil(now: Long): Long? = dragHold?.untilMs?.takeIf { it > now }
    }

    private val watcher = MediaSessionWatcher(context, handler, Events())
    private var current: MediaController? = null
    // Picked by the user on the chip: kept while it is listed, whatever plays.
    private var picked: MediaSession.Token? = null
    // Another app's session that plays while the followed one doesn't (FollowChoice).
    private var elsewhere: MediaController? = null
    // Packages the user aligned the subtitles with (kept across runs): following one, the subtitles stay with it.
    private val alignedApps = PlayerSettings.alignedApps(context).toHashSet()
    // By package: the title of the video the subtitles are for.
    private val titles = HashMap<String, String>()
    // Packages whose sessions offered seeking (kept across runs); there, a session without it shows an ad.
    private val seekableApps = PlayerSettings.seekableApps(context).toHashSet()
    // By session: what its reports tell of drags.
    private val drags = HashMap<MediaSession.Token, DragWait>()
    // By session: where the subtitles wait, while its last report is a drag with a wait.
    private val dragHolds = HashMap<MediaSession.Token, DragWait.Hold>()
    // By package: how long its videos took to load after drags (kept across runs).
    private val dragSamples = HashMap<String, DragSamples>()

    /** Whether notification access was there when last asked ([refresh]). */
    var hasAccess = false
        private set

    /** The video followed now; null while there is none (no access, no session). */
    var video: Video? = null
        private set

    /** How many sessions [cycle] goes through. */
    val sessionCount: Int
        get() = watcher.sessions.size

    /**
     * The app of another session that plays while the followed one
     * doesn't, which [followElsewhere] switches to; null while there is
     * none. Its name, or its package name where it isn't visible.
     */
    val elsewhereApp: String?
        get() = elsewhere?.packageName?.let { watcher.label(it) ?: it }

    /** Start following, or catch up, e.g. once access was granted. False without access. */
    fun refresh(): Boolean {
        hasAccess = watcher.refresh()
        evaluate()
        return hasAccess
    }

    /** Stop following, for good. */
    fun stop() {
        watcher.stop()
        current = null
        picked = null
        elsewhere = null
        video = null
        drags.clear()
        dragHolds.clear()
    }

    fun play() {
        current?.transportControls?.play()
    }

    fun pause() {
        current?.transportControls?.pause()
    }

    /** Follow the next session in the list instead, and keep to it. */
    fun cycle() {
        val sessions = watcher.sessions
        if (sessions.size < 2) return
        val index = sessions.indexOfFirst { it.sessionToken == current?.sessionToken }
        val next = sessions[(index + 1) % sessions.size]
        current = next
        picked = next.sessionToken
        evaluate()
    }

    /** Follow the session of [elsewhereApp] instead, and keep to it. */
    fun followElsewhere() {
        val other = elsewhere ?: return
        current = other
        picked = other.sessionToken
        evaluate()
    }

    /**
     * The user aligned the subtitles with the video followed: its app is
     * one they stay with from now on, also in later runs
     * (docs/plan-encoding-open-with-app-lock.md, 4).
     */
    fun markAligned() {
        val app = current?.packageName ?: return
        if (!alignedApps.add(app)) return
        PlayerSettings.saveAlignedApps(context, alignedApps)
        onNote("$app aligned with: the subtitles stay with it")
        evaluate()
    }

    /** The followed app shows another video: the subtitles are for that one now. */
    fun acceptVideo() {
        val session = current ?: return
        title(session)?.let { titles[session.packageName] = it }
        evaluate()
    }

    /** New subtitles: the next video each app plays is theirs. */
    fun forgetVideos() {
        titles.clear()
        evaluate()
    }

    /** Choose the session to follow ([FollowChoice]) and size up its video, then tell [onChange]. */
    private fun evaluate() {
        val sessions = watcher.sessions
        if (sessions.none { it.sessionToken == picked }) picked = null
        val choice = FollowChoice.choose(
            sessions.map { FollowChoice.Session(it.sessionToken, it.packageName, isPlaying(it)) },
            current?.sessionToken,
            // Still known when its session is gone: another session of its app may take over.
            current?.packageName,
            picked,
            alignedApps,
        )
        current = sessions.firstOrNull { it.sessionToken == choice.followed?.id }
        elsewhere = sessions.firstOrNull { it.sessionToken == choice.elsewhere?.id }
        video = current?.let { describe(it) }
        onChange()
    }

    private fun describe(session: MediaController): Video {
        val app = session.packageName
        val state = session.playbackState
        learnSeeking(app, state)
        val showsAd = state != null && state.state != PlaybackState.STATE_NONE &&
            (state.actions and PlaybackState.ACTION_SEEK_TO) == 0L && app in seekableApps
        val playing = state != null && VideoTime.isPlaying(state.state, state.playbackSpeed)
        val hold = if (showsAd) Hold.AD else otherVideo(app, title(session), playing)
        return Video(watcher.label(app) ?: app, state, hold, dragHolds[session.sessionToken])
    }

    /**
     * Tell [state], which [session] just reported, to its [DragWait]:
     * after a drag the subtitles wait (until its next report), and the
     * report after a drag may teach the app's wait.
     */
    private fun onReport(session: MediaController, state: PlaybackState) {
        val app = session.packageName
        val token = session.sessionToken
        val result = dragsOf(session).onReport(reportOf(session, state))
        val hold = result.hold
        if (hold != null) dragHolds[token] = hold else dragHolds.remove(token)
        result.sampleMs?.let { sample ->
            val samples = samplesOf(app)
            PlayerSettings.saveDragSamples(context, app, samples.encode())
            onNote("$app lag after the drag $sample ms, kept; samples $samples")
        }
        result.skipped?.let { onNote("$app after the drag: no sample, ${it.reason}") }
        result.dragWaitMs?.let { wait ->
            onNote("$app drag: wait $wait ms" + if (wait == 0L) " (too few samples)" else "")
        }
    }

    /** [session]'s [DragWait], measuring its first report against where it stands now. */
    private fun dragsOf(session: MediaController): DragWait =
        drags.getOrPut(session.sessionToken) {
            DragWait(samplesOf(session.packageName)).also { tracker ->
                session.playbackState?.let { tracker.onReport(reportOf(session, it)) }
            }
        }

    private fun samplesOf(app: String): DragSamples =
        dragSamples.getOrPut(app) { DragSamples.decode(PlayerSettings.dragSamples(context, app)) }

    private fun reportOf(session: MediaController, state: PlaybackState) = DragWait.Report(
        state = state.state,
        positionMs = state.position,
        speed = state.playbackSpeed,
        updateTimeMs = state.lastPositionUpdateTime,
        title = title(session),
    )

    /**
     * Whether [title] is another video than the one [app] played first for
     * these subtitles; the first one it plays ([playing]) becomes theirs.
     * No title (not loaded yet) is no change, and neither is any title
     * before one played: a video left paused from before, say the last
     * episode, isn't the subtitles' yet.
     */
    private fun otherVideo(app: String, title: String?, playing: Boolean): Hold? {
        if (title == null) return null
        val expected = titles[app]
        if (expected == null) {
            if (playing) titles[app] = title
            return null
        }
        return if (title == expected) null else Hold.OTHER_VIDEO
    }

    /** Remember that [app] offers seeking, if [state] does. */
    private fun learnSeeking(app: String, state: PlaybackState?) {
        if (state == null || (state.actions and PlaybackState.ACTION_SEEK_TO) == 0L) return
        if (seekableApps.add(app)) PlayerSettings.saveSeekableApps(context, seekableApps)
    }

    private fun title(session: MediaController): String? =
        session.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }

    private fun isPlaying(session: MediaController): Boolean =
        session.playbackState?.let { VideoTime.isPlaying(it.state, it.playbackSpeed) } ?: false

    private inner class Events : MediaSessionWatcher.Listener {
        override fun onSessionAdded(session: MediaController) {
            learnSeeking(session.packageName, session.playbackState)
            // Its next report counts from where it stands now.
            dragsOf(session)
        }

        override fun onSessionRemoved(session: MediaController) {
            drags.remove(session.sessionToken)
            dragHolds.remove(session.sessionToken)
        }

        override fun onSessionsChanged() = evaluate()

        override fun onStateChanged(session: MediaController, state: PlaybackState?) {
            learnSeeking(session.packageName, state)
            if (state != null) onReport(session, state)
            evaluate()
        }

        override fun onMetadataChanged(session: MediaController, metadata: MediaMetadata?) {
            if (session.sessionToken == current?.sessionToken) evaluate()
        }

        override fun onSessionDestroyed(session: MediaController) {
            // The list catches up a moment later; stop following it now.
            if (session.sessionToken == current?.sessionToken) refresh()
        }
    }
}
