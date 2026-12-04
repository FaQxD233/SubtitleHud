package com.faqxd.subhud.player

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSubtitleTest {

    private fun entry(n: Int) = RecentSubtitle("content://files/$n", "file $n")

    private fun keys(entries: List<RecentSubtitle>) = entries.map { it.key }

    @Test
    fun aNewFileGoesFirst() {
        val update = RecentSubtitle.added(listOf(entry(1), entry(2)), entry(3), max = 20)
        assertEquals(keys(listOf(entry(3), entry(1), entry(2))), keys(update.kept))
        assertEquals(emptyList<String>(), update.dropped)
    }

    @Test
    fun aFileOpenedAgainMovesFirstOnce() {
        val update = RecentSubtitle.added(listOf(entry(1), entry(2), entry(3)), entry(2), max = 20)
        assertEquals(keys(listOf(entry(2), entry(1), entry(3))), keys(update.kept))
        assertEquals(emptyList<String>(), update.dropped)
    }

    @Test
    fun aFileOpenedAgainTakesItsNewTitle() {
        val renamed = RecentSubtitle("content://files/2", "renamed")
        val update = RecentSubtitle.added(listOf(entry(1), entry(2)), renamed, max = 20)
        assertEquals(listOf(renamed, entry(1)), update.kept)
    }

    @Test
    fun theOldestFallOffAFullList() {
        val update = RecentSubtitle.added(listOf(entry(1), entry(2), entry(3)), entry(4), max = 3)
        assertEquals(keys(listOf(entry(4), entry(1), entry(2))), keys(update.kept))
        assertEquals(listOf("content://files/3"), update.dropped)
    }

    @Test
    fun reopeningInAFullListDropsNothing() {
        val update = RecentSubtitle.added(listOf(entry(1), entry(2), entry(3)), entry(3), max = 3)
        assertEquals(keys(listOf(entry(3), entry(1), entry(2))), keys(update.kept))
        assertEquals(emptyList<String>(), update.dropped)
    }

    @Test
    fun theFirstFileMakesTheList() {
        val update = RecentSubtitle.added(emptyList(), entry(1), max = 20)
        assertEquals(listOf(entry(1)), update.kept)
        assertEquals(emptyList<String>(), update.dropped)
    }
}
