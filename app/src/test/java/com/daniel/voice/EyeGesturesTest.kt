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

    // ---------------------------------------------------------------- 3 clins d'œil droit (activer l'écoute)

    private fun Rec.rightWink() { hold(0.92f, 0.05f, 350); open(450) }
    private fun Rec.leftWink() { hold(0.05f, 0.92f, 350); open(450) }
    private fun List<EyeGestures.Gesture>.countOf(x: EyeGestures.Gesture) = count { it == x }

    @Test
    fun threeRightWinksActivateListening() {
        val r = Rec()
        r.open(800)
        repeat(3) { r.rightWink() }
        r.open(500)
        assertEquals(1, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
        assertEquals(3, r.out.countOf(EyeGestures.Gesture.WINK_RIGHT))
        assertEquals(0, r.g.rightWinkCount)
    }

    @Test
    fun rightWinkCounterCountsUpThenExpires() {
        val r = Rec()
        r.open(800)
        r.rightWink(); r.rightWink()
        assertEquals(2, r.g.rightWinkCount)
        r.open(4000)
        assertEquals(0, r.g.rightWinkCount)
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
    }

    @Test
    fun slowRightWinksDoNotTrigger() {
        val r = Rec()
        r.open(800)
        repeat(4) { r.rightWink(); r.open(1500) }
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
    }

    @Test
    fun bothEyesBlinkingDoesNotTriggerListening() {
        val r = Rec()
        r.open(800)
        repeat(6) { r.closed(350); r.open(450) }
        r.open(500)
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.WINK_RIGHT))
    }

    @Test
    fun leftWinksDoNotTriggerListening() {
        val r = Rec()
        r.open(800)
        repeat(4) { r.leftWink() }
        r.open(500)
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
        assertEquals(4, r.out.countOf(EyeGestures.Gesture.WINK_LEFT))
    }

    @Test
    fun blinkOrLeftWinkInTheMiddleResetsTheSeries() {
        val r = Rec()
        r.open(800)
        r.rightWink(); r.rightWink(); r.closed(150); r.open(400); r.rightWink()
        r.open(800)
        r.rightWink(); r.leftWink(); r.rightWink(); r.rightWink()
        r.open(500)
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
    }

    @Test
    fun rightEyeClosedLongIsNotAWink() {
        // Œil droit fermé 2 s (main devant l'œil, frottement) : ni clin d'œil ni écoute
        val r = Rec()
        r.open(800)
        repeat(3) { r.hold(0.92f, 0.05f, 2000); r.open(300) }
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.WINK_RIGHT))
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
    }

    @Test
    fun fiveBlinksStillWorkAfterRightWinks() {
        val r = Rec()
        r.open(800)
        r.rightWink(); r.rightWink()
        repeat(5) { r.closed(150); r.open(400) }
        r.open(500)
        assertEquals(1, r.out.countOf(EyeGestures.Gesture.FIVE_BLINKS))
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.THREE_RIGHT_WINKS))
    }

    // ---------------------------------------------------------------- clignement appuyé (valider une touche)

    @Test
    fun firmBlinkIsReportedButNaturalBlinkIsNot() {
        val r = Rec()
        r.open(1000); r.closed(150); r.open(1500)
        assertEquals(0, r.out.countOf(EyeGestures.Gesture.FIRM_BLINK))
        r.closed(500); r.open(1500)
        assertEquals(1, r.out.countOf(EyeGestures.Gesture.FIRM_BLINK))
        r.closed(1000); r.open(3000)
        assertEquals(1, r.out.countOf(EyeGestures.Gesture.FIRM_BLINK))
        assertEquals(1, r.out.countOf(EyeGestures.Gesture.LONG_BLINK))
    }

    // ---------------------------------------------------------------- filtre du pointeur

    @Test
    fun oneEuroFilterDampsJitterAndFollowsBigMoves() {
        val f = OneEuroFilter(minCutoff = 0.8f, beta = 3f)
        var t = 0L
        var maxDev = 0f
        // Tremblement de +-0,03 autour de 0,5 : la sortie doit rester bien plus calme
        repeat(60) { i ->
            val v = f.filter(0.5f + if (i % 2 == 0) 0.03f else -0.03f, t); t += 33
            if (i > 10) maxDev = maxOf(maxDev, kotlin.math.abs(v - 0.5f))
        }
        assert(maxDev < 0.015f) { "tremblement mal filtré : $maxDev" }
        // Grand déplacement vers 0,9 : rejoint en moins de 0,4 s
        var v = 0f
        repeat(12) { v = f.filter(0.9f, t); t += 33 }
        assert(v > 0.85f) { "trop de retard : $v" }
    }
}
