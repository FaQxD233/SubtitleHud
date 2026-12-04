package com.faqxd.subhud

import org.junit.Assert.assertEquals
import org.junit.Test

class SliderStepsTest {

    // The background opacity slider: 0..100 % in steps of 5.
    private fun opacity(percent: Int) = snapToStep(percent, 0, 100, 5)

    // The text size slider: 12..40 sp in steps of 2.
    private fun textSize(sp: Int) = snapToStep(sp, 12, 40, 2)

    @Test
    fun aValueOnAStepStays() {
        assertEquals(60, opacity(60))
        assertEquals(0, opacity(0))
        assertEquals(100, opacity(100))
        assertEquals(20, textSize(20))
    }

    @Test
    fun aValueBetweenStepsGoesToTheNearest() {
        assertEquals(65, opacity(63))
        assertEquals(60, opacity(62))
        assertEquals(22, textSize(21))
        assertEquals(14, textSize(13))
    }

    @Test
    fun aValueOutsideTheRangeComesIn() {
        assertEquals(0, opacity(-10))
        assertEquals(100, opacity(120))
        assertEquals(12, textSize(8))
        assertEquals(40, textSize(48))
    }
}
