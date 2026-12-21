package com.daniel.voice

import com.daniel.voice.FaceCaption.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceCaptionTest {

    private val long = "Je vois un coin de pièce un peu encombré devant un rideau blanc. Il y a des cartons empilés à gauche, " +
        "une chaise, puis un meuble chargé de sacs, de vêtements et d'objets divers."

    @Test
    fun progressFollowsSpeechAndReachesEndOnlyWhenSpeechEnds() {
        val tl = FaceCaption.Timeline()
        tl.set(long, 0, 1f)
        tl.onSpeechStart(100)
        val est = FaceCaption.estimateSpeechMs(long, 1f)
        val mid = tl.progress(100 + FaceCaption.SPEECH_LATENCY_MS + est / 2)
        assertTrue(mid in 0.4f..0.6f)
        assertTrue(tl.progress(100 + est * 5) < 1f)
        tl.onSpeechEnd(100 + est)
        assertEquals(1f, tl.progress(100 + est), 0f)
    }

    @Test
    fun staysVisibleAfterSpeechThenFades() {
        val tl = FaceCaption.Timeline()
        tl.set(long, 0, 1f)
        tl.onSpeechStart(0)
        tl.onSpeechEnd(10_000)
        assertEquals(1f, tl.alpha(10_000 + 3_000), 0f)
        val h = tl.hideAt()
        assertTrue(h >= 10_000 + 4_000)
        assertTrue(tl.alpha(h + FaceCaption.FADE_MS / 2) in 0.1f..0.9f)
        assertEquals(0f, tl.alpha(h + FaceCaption.FADE_MS), 0f)
    }

    @Test
    fun touchPausesAutoScrollAndKeepsTextVisible() {
        val tl = FaceCaption.Timeline()
        tl.set("Bonjour.", 0, 1f)
        tl.onSpeechStart(0); tl.onSpeechEnd(1000)
        tl.onUserTouch(20_000)
        assertTrue(tl.autoPaused(21_000))
        assertFalse(tl.autoPaused(20_000 + FaceCaption.MANUAL_PAUSE_MS))
        assertEquals(1f, tl.alpha(24_000), 0f)
    }

    @Test
    fun oldTextIsNotRevivedBySpeechLongAfter() {
        val tl = FaceCaption.Timeline()
        tl.set("Je t'écoute", 0, 1f)
        tl.onSpeechStart(60_000)
        assertFalse(tl.speaking)
    }

    @Test
    fun autoOffsetNeverPassesTheEnd() {
        assertEquals(0f, FaceCaption.autoOffset(10f, 500f, 200f), 0f)
        assertEquals(300f, FaceCaption.autoOffset(480f, 500f, 200f), 0f)
        assertEquals(0f, FaceCaption.autoOffset(100f, 150f, 200f), 0f)
    }

    private fun assertNoOverlap(l: FaceCaption.Layout, w: Float, hintH: Float) {
        val box = l.box!!
        val hint = Box(0f, l.hintTop, w, l.hintTop + hintH)
        val status = Box(0f, l.statusTop, w, l.hintTop)
        assertFalse("tête / texte", l.head.intersects(box))
        assertFalse("texte / consigne", box.intersects(hint))
        assertFalse("texte / état", box.intersects(status))
        assertFalse("tête / consigne", l.head.intersects(hint))
        assertTrue("au moins 3 lignes", box.h >= 3 * 23f * 2.6f)
        assertTrue(box.t >= 0f && box.l >= 0f && box.r <= w)
    }

    @Test
    fun layoutNeverOverlapsInPortraitAndLandscape() {
        val dp = 2.6f
        val lineH = 23f * dp
        // portrait (zone du visage = écran moins la grille de raccourcis) puis paysage
        for ((w, h) in listOf(1080f to 1500f, 720f to 1000f, 1440f to 2200f, 2000f to 900f, 1500f to 700f)) {
            for (status in listOf(0f, 20f * dp)) for (panel in listOf(44f * dp, 260f * dp)) {
                val hintH = 2 * 13.5f * dp * 1.3f
                val l = FaceCaption.layout(w, h, dp, panel, hintH, status, true, lineH)
                assertNoOverlap(l, w, hintH)
            }
        }
    }

    @Test
    fun hintMentionsWinksAndWakeWord() {
        assertEquals("Fais 3 clins d'œil droits ou dis « Daniel ».", FaceCaption.hintText(true))
        assertTrue(FaceCaption.hintText(false).startsWith("Fais 3 clins d'œil droits"))
    }
}
