package com.faqxd.subhud.player

import com.faqxd.subhud.subtitle.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.Charset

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

    /**
     * A subtitle file as it was read: its [bytes], kept so that it can be
     * read in another charset without opening it again (its read
     * permission may be gone), the charset [recognized] in them, and the
     * one the user [picked] instead, if any ([SubtitleEncodings]). Kept in
     * process only, never put into an Intent: up to 5 MB.
     */
    class Source(val bytes: ByteArray, val recognized: Charset, val picked: Charset?) {
        /** The charset the cues were read in. */
        val charset: Charset
            get() = picked ?: recognized
    }

    /** The file [cues] were read from. */
    var source: Source = Source(ByteArray(0), Charsets.UTF_8, null)
        private set

    /** Loaded while the overlay permission was missing: to be played once it is granted. */
    var awaitingOverlayPermission = false

    fun load(title: String, cues: List<SubtitleCue>, key: String, source: Source) {
        this.title = title
        this.cues = cues
        this.key = key
        this.source = source
        awaitingOverlayPermission = false
    }

    /**
     * The same subtitle file, [key], read again into [cues], as [source]
     * says (another charset picked); the player picks them up when told to
     * ([SubtitlePlayerService.reload]). False if another file was loaded
     * meanwhile: then nothing changes.
     */
    fun reload(key: String, cues: List<SubtitleCue>, source: Source): Boolean {
        if (key != this.key) return false
        this.cues = cues
        this.source = source
        return true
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
