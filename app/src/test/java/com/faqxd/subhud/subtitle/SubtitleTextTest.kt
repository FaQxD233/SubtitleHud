package com.faqxd.subhud.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SubtitleTextTest {

    /** [text] written in [charset] reads back unchanged. */
    private fun assertReadsBack(text: String, charset: String) =
        assertEquals(text, SubtitleText.decode(text.toByteArray(Charset.forName(charset))))

    private fun cue(text: String) = "1\n00:00:01,000 --> 00:00:03,000\n$text\n\n"

    @Test
    fun simplifiedChineseInGbk() =
        assertReadsBack(cue("你在说什么？\n我不知道他们为什么还没来。"), "GBK")

    @Test
    fun traditionalChineseInBig5() =
        assertReadsBack(cue("你在說什麼？\n我不知道他們為什麼還沒來。"), "Big5")

    @Test
    fun japaneseInShiftJis() =
        assertReadsBack(cue("何を言ってるの？\nわからないよ、ごめんね。"), "Shift_JIS")

    @Test
    fun westernTextInWindows1252() = assertReadsBack(
        cue("Don’t worry — it’s fine…\nWe can still make it if we leave right now.") +
            cue("Ça va très bien, merci !\nThen let us go and see what happens next."),
        "windows-1252",
    )

    @Test
    fun englishWithChinesePunctuationInGbkStaysGbk() =
        assertReadsBack(cue("Hello！ How are you？"), "GBK")

    @Test
    fun detectNamesTheCharsetDecodeReadsIn() {
        val text = cue("你在说什么？\n我不知道他们为什么还没来。")
        assertEquals("GB18030", SubtitleText.detect(text.toByteArray(Charset.forName("GBK"))).name())
        assertEquals("Big5", SubtitleText.detect(cue("你在說什麼？\n我不知道他們為什麼還沒來。").toByteArray(Charset.forName("Big5"))).name())
        assertEquals(Charsets.UTF_8, SubtitleText.detect(text.toByteArray(Charsets.UTF_8)))
        assertEquals(Charsets.UTF_16LE, SubtitleText.detect(("﻿" + text).toByteArray(Charsets.UTF_16LE)))
        assertEquals(Charsets.UTF_8, SubtitleText.detect(ByteArray(0)))
    }

    @Test
    fun decodeInAGivenCharsetDropsOnlyAByteOrderMarkItReads() {
        val bytes = ("﻿" + cue("Hi")).toByteArray(Charsets.UTF_8)
        assertEquals(cue("Hi"), SubtitleText.decode(bytes, Charsets.UTF_8))
        // Read as Windows-1252 the mark is three letters, not a mark: they stay.
        assertTrue(SubtitleText.decode(bytes, Charset.forName("windows-1252")).startsWith("ï»¿"))
    }

    @Test
    fun koreanAndCyrillicReadWhenPickedByHand() {
        // EUC-KR has only the 2,350 most common syllables: these are among them.
        val korean = cue("안녕하세요?\n정말 감사합니다.")
        val russian = cue("Что ты сказал?\nЯ не знаю, почему они ещё не пришли.")
        val eucKr = Charset.forName("EUC-KR")
        val cp1251 = Charset.forName("windows-1251")
        assertEquals(korean, SubtitleText.decode(korean.toByteArray(eucKr), eucKr))
        assertEquals(russian, SubtitleText.decode(russian.toByteArray(cp1251), cp1251))
        assertTrue(eucKr in SubtitleText.MANUAL_CHARSETS)
        assertTrue(cp1251 in SubtitleText.MANUAL_CHARSETS)
    }

    @Test
    fun charsetsHaveShortNames() {
        assertEquals("Shift-JIS", SubtitleText.displayName(Charset.forName("windows-31j")))
        assertEquals("Windows-1251", SubtitleText.displayName(Charset.forName("windows-1251")))
        assertEquals("UTF-16LE", SubtitleText.displayName(Charsets.UTF_16LE))
        assertEquals("GB18030", SubtitleText.displayName(Charset.forName("GB18030")))
    }

    @Test
    fun utf8WithAStrayByteStaysUtf8() {
        val text = cue("你好，世界！这是一个测试。").repeat(50)
        val bytes = text.toByteArray(Charsets.UTF_8)
        // A byte UTF-8 never has, between two ASCII characters of the timing line.
        val damaged = bytes.copyOfRange(0, 9) + byteArrayOf(0xFF.toByte()) + bytes.copyOfRange(9, bytes.size)
        assertEquals(text, SubtitleText.decode(damaged).filter { it.code != 0xFFFD })
    }
}
