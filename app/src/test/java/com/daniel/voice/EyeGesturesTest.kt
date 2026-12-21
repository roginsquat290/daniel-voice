package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class EyeGesturesTest {

    private class Rec {
        val out = mutableListOf<EyeGestures.Gesture>()
        val g = EyeGestures { out.add(it) }
        var t = 0L

        fun open(ms: Long) = hold(0.95f, 0.95f, ms)
        fun closed(ms: Long) = hold(0.05f, 0.05f, ms)
        var step = 33L
        fun hold(l: Float, r: Float, ms: Long) = holdN(l, r, ms)
        fun lost(ms: Long) = holdN(null, null, ms)
        fun holdN(l: Float?, r: Float?, ms: Long) {
            val end = t + ms
            while (t < end) {
                g.feed(l, r, t); t += step
            }
        }
    }

    private fun List<EyeGestures.Gesture>.without(x: EyeGestures.Gesture) = filter { it != x }

    @Test
    fun naturalBlinkIsOnlyABlink() {
        val r = Rec()
        r.open(1000); r.closed(150); r.open(3000)
        assertEquals(listOf(EyeGestures.Gesture.BLINK), r.out)
    }

    @Test
    fun fiveQuickBlinksOpenKeyboard() {
        val r = Rec()
        r.open(500)
        repeat(5) { r.closed(150); r.open(400) }
        r.open(500)
        assertEquals(listOf(EyeGestures.Gesture.FIVE_BLINKS), r.out.without(EyeGestures.Gesture.BLINK))
    }

    @Test
    fun spreadOutBlinksDoNotTrigger() {
        val r = Rec()
        repeat(6) { r.open(2500); r.closed(150) }
        r.open(500)
        assertEquals(emptyList<EyeGestures.Gesture>(), r.out.without(EyeGestures.Gesture.BLINK))
    }

    @Test
    fun longBlinkConfirmedAfterDelay() {
        val r = Rec()
        r.open(500); r.closed(1000); r.open(3000)
        assertEquals(listOf(EyeGestures.Gesture.LONG_BLINK), r.out)
    }

    @Test
    fun twoLongBlinks() {
        val r = Rec()
        r.open(500); r.closed(1000); r.open(600); r.closed(1000); r.open(3000)
        assertEquals(listOf(EyeGestures.Gesture.DOUBLE_LONG_BLINK), r.out)
    }

    @Test
    fun winks() {
        val r = Rec()
        r.open(500); r.hold(0.9f, 0.05f, 400); r.open(800); r.hold(0.05f, 0.9f, 400); r.open(800)
        assertEquals(listOf(EyeGestures.Gesture.WINK_RIGHT, EyeGestures.Gesture.WINK_LEFT), r.out)
    }

    @Test
    fun veryShortAsymmetryIsNotAWink() {
        val r = Rec()
        r.open(500); r.hold(0.9f, 0.05f, 100); r.open(800)
        assertEquals(emptyList<EyeGestures.Gesture>(), r.out)
    }

    @Test
    fun fiveBlinksWithLowOpenProbability() {
        // Lunettes / faible lumière : les yeux ouverts ne dépassent pas 0,55, fermés vers 0,2
        val r = Rec()
        r.hold(0.55f, 0.5f, 1500)
        repeat(5) { r.hold(0.2f, 0.18f, 160); r.hold(0.55f, 0.5f, 400) }
        r.hold(0.55f, 0.5f, 500)
        assertEquals(listOf(EyeGestures.Gesture.FIVE_BLINKS), r.out.without(EyeGestures.Gesture.BLINK))
    }

    @Test
    fun fiveBlinksAtLowFrameRateWithFaceLostDuringBlink() {
        // ~8 images/s, et le détecteur perd le visage pendant certains clignements
        val r = Rec()
        r.step = 125
        r.open(1000)
        repeat(5) { i ->
            if (i % 2 == 0) { r.closed(125); r.lost(125) } else r.closed(250)
            r.open(375)
        }
        r.open(500)
        assertEquals(listOf(EyeGestures.Gesture.FIVE_BLINKS), r.out.without(EyeGestures.Gesture.BLINK))
    }

    @Test
    fun blinkCounterCountsUp() {
        val r = Rec()
        r.open(800)
        r.closed(150); r.open(400)
        r.closed(150); r.open(400)
        r.closed(150); r.open(300)
        assertEquals(3, r.g.blinkCount)
        r.open(6000)
        assertEquals(0, r.g.blinkCount)
    }

    @Test
    fun longFaceLossDoesNotCreateABlink() {
        val r = Rec()
        r.open(1000); r.closed(100); r.lost(2000); r.open(2500)
        assertEquals(emptyList<EyeGestures.Gesture>(), r.out)
    }
}
