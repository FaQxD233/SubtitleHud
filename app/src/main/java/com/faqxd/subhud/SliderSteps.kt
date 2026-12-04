package com.faqxd.subhud

import kotlin.math.roundToInt

/**
 * [value] as a slider from [from] to [to] in steps of [step] can take it:
 * the nearest step, within the range. A Material slider refuses a value
 * between steps (a background opacity of 63% saved before it had steps,
 * say). Plain Kotlin, for unit tests.
 */
fun snapToStep(value: Int, from: Int, to: Int, step: Int): Int {
    val steps = ((value - from).toDouble() / step).roundToInt()
    return (from + steps * step).coerceIn(from, to)
}
