package com.faqxd.subhud.player

import com.faqxd.subhud.player.FollowChoice.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowChoiceTest {

    private val bilibili = "tv.danmaku.bili"
    private val youtube = "com.google.android.youtube"
    private val wechat = "com.tencent.mm"
    private val music = "com.netease.cloudmusic"

    private fun session(id: Int, app: String, playing: Boolean) = Session(id, app, playing)

    private fun choose(
        sessions: List<Session<Int>>,
        current: Int? = null,
        currentApp: String? = null,
        picked: Int? = null,
        aligned: Set<String> = emptySet(),
    ) = FollowChoice.choose(
        sessions, current, currentApp ?: sessions.firstOrNull { it.id == current }?.app, picked, aligned,
    )

    @Test
    fun followingAnAlignedAppAnotherAppPlayingIsOfferedNotFollowed() {
        // B 站 paused, a voice message plays.
        val sessions = listOf(session(2, wechat, playing = true), session(1, bilibili, playing = false))
        val choice = choose(sessions, current = 1, aligned = setOf(bilibili))
        assertEquals(1, choice.followed?.id)
        assertEquals(2, choice.elsewhere?.id)
    }

    @Test
    fun followingAnAppNotAlignedWithAnAlignedOnePlayingTakesOver() {
        // Music played when the subtitles opened; the video starts while it still plays.
        val sessions = listOf(session(1, music, playing = true), session(2, bilibili, playing = true))
        val choice = choose(sessions, current = 1, aligned = setOf(bilibili))
        assertEquals(2, choice.followed?.id)
        assertNull(choice.elsewhere)
    }

    @Test
    fun withNoAppAlignedWithAPausedOneGivesWayToOneThatPlays() {
        val sessions = listOf(session(2, wechat, playing = true), session(1, bilibili, playing = false))
        assertEquals(2, choose(sessions, current = 1).followed?.id)
        // While it plays, it stays.
        val both = listOf(session(2, wechat, playing = true), session(1, bilibili, playing = true))
        assertEquals(1, choose(both, current = 1).followed?.id)
    }

    @Test
    fun alignedAppsGiveWayToEachOther() {
        val sessions = listOf(session(2, youtube, playing = true), session(1, bilibili, playing = false))
        assertEquals(2, choose(sessions, current = 1, aligned = setOf(bilibili, youtube)).followed?.id)
    }

    @Test
    fun theSessionPickedOnTheChipIsKeptWhilePaused() {
        val sessions = listOf(session(2, bilibili, playing = true), session(1, wechat, playing = false))
        val choice = choose(sessions, current = 1, picked = 1, aligned = setOf(bilibili))
        assertEquals(1, choice.followed?.id)
        assertEquals(2, choice.elsewhere?.id)
        // Once it is gone, the choice goes on as usual.
        assertEquals(2, choose(listOf(session(2, bilibili, playing = true)), current = 1, currentApp = wechat, picked = 1).followed?.id)
    }

    @Test
    fun ofOneAppsSessionsThePlayingOneThenTheOneFollowed() {
        // A new episode brings a new session; the old one lingers paused.
        val sessions = listOf(
            session(3, wechat, playing = true),
            session(1, bilibili, playing = false),
            session(2, bilibili, playing = true),
        )
        assertEquals(2, choose(sessions, current = 1, aligned = setOf(bilibili)).followed?.id)
        // Both playing: the one followed.
        val both = listOf(session(2, bilibili, playing = true), session(1, bilibili, playing = true))
        assertEquals(1, choose(both, current = 1, aligned = setOf(bilibili)).followed?.id)
    }

    @Test
    fun theFollowedSessionGoneItsAppComesFirstThenAlignedThenPlaying() {
        val replaced = listOf(session(3, wechat, playing = true), session(2, bilibili, playing = true))
        assertEquals(2, choose(replaced, current = 1, currentApp = bilibili).followed?.id)
        val none = listOf(session(3, music, playing = false), session(2, bilibili, playing = false))
        assertEquals(2, choose(none, current = 1, currentApp = youtube, aligned = setOf(bilibili)).followed?.id)
        val playing = listOf(session(3, music, playing = false), session(2, wechat, playing = true))
        assertEquals(2, choose(playing, current = 1, currentApp = bilibili, aligned = setOf(bilibili)).followed?.id)
        assertEquals(3, choose(none, current = null).followed?.id)
        assertNull(choose(emptyList()).followed)
    }

    @Test
    fun nothingElseIsOfferedWhileTheFollowedOnePlays() {
        val sessions = listOf(session(2, wechat, playing = true), session(1, bilibili, playing = true))
        assertNull(choose(sessions, current = 1, aligned = setOf(bilibili)).elsewhere)
        // Nor another session of the same app.
        val sameApp = listOf(session(1, bilibili, playing = false), session(2, bilibili, playing = false))
        assertNull(choose(sameApp, current = 1, aligned = setOf(bilibili)).elsewhere)
    }
}
