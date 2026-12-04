package com.faqxd.subhud.player

import com.faqxd.subhud.subtitle.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the subtitle player plays next, and what it plays now. Screens
 * load the next one here in process, then start [SubtitlePlayerService]:
 * a long subtitle file is too big for an Intent. The service tells how
 * playback goes through [status], for the launch page. Main thread only.
 */
object SubtitlePlayback {

    var title: String = ""
        private set

    /** Cue text is HTML (see [com.faqxd.subhud.subtitle.SubtitleText.clean]). */
    var cues: List<SubtitleCue> = emptyList()
        private set

    /** Names the subtitle across runs, so playback can continue where it stopped (see [SubtitlePositions]). */
    var key: String = ""
        private set

    /** Loaded while the overlay permission was missing: to be played once it is granted. */
    var awaitingOverlayPermission = false

    fun load(title: String, cues: List<SubtitleCue>, key: String) {
        this.title = title
        this.cues = cues
        this.key = key
        awaitingOverlayPermission = false
    }

    /**
     * How playback of [title] goes: [playing] or not, and following the
     * video app as the controls' chip says it ([follow], its dot in [tone]).
     */
    data class Status(
        val title: String,
        val playing: Boolean,
        val follow: String,
        val tone: SubtitlePlayerOverlay.Tone,
    )

    private val playerStatus = MutableStateFlow<Status?>(null)

    /** How playback goes while the player runs; null while it doesn't. */
    val status: StateFlow<Status?> = playerStatus.asStateFlow()

    /** The player's [status] changed, or with null, it stopped. */
    fun publish(status: Status?) {
        playerStatus.value = status
    }
}
