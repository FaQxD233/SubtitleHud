package com.faqxd.subhud.player

/**
 * A subtitle file opened before, on the launch page's recent list: [key]
 * names it as [SubtitlePositions] does (its URI), [title] is its file name
 * without the extension. Plain Kotlin, for unit tests.
 */
data class RecentSubtitle(val key: String, val title: String) {

    /** The recent list after a file was opened: [kept], and the keys of the files that fell off it. */
    data class Update(val kept: List<RecentSubtitle>, val dropped: List<String>)

    companion object {
        /** [entries] with [opened] first (and not further down), at most [max] of them. */
        fun added(entries: List<RecentSubtitle>, opened: RecentSubtitle, max: Int): Update {
            val all = listOf(opened) + entries.filter { it.key != opened.key }
            return Update(all.take(max), all.drop(max).map { it.key })
        }
    }
}
