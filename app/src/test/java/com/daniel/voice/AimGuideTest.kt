package com.daniel.voice

import com.daniel.voice.AimGuide.Companion.BACK
import com.daniel.voice.AimGuide.Companion.CLOSER
import com.daniel.voice.AimGuide.Companion.DOWN
import com.daniel.voice.AimGuide.Companion.LEFT
import com.daniel.voice.AimGuide.Companion.LIFT
import com.daniel.voice.AimGuide.Companion.MOVE
import com.daniel.voice.AimGuide.Companion.RIGHT
import com.daniel.voice.AimGuide.Companion.UP
import com.daniel.voice.AimGuide.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cadrage guidé : ce que Daniel dit selon la place du texte dans l'aperçu, et quand il prend la photo. */
class AimGuideTest {

    /** Une page de [n] lignes entre ces bords. */
    private fun page(left: Float = .1f, top: Float = .1f, right: Float = .9f, bottom: Float = .9f, n: Int = 30, height: Float = .012f): List<Line> =
        List(n) { i -> (top + (bottom - top - height) * i / maxOf(1, n - 1)).let { y -> Line(left, y, right, y + height) } }

    private fun letter(l: List<Line>) = AimGuide(0, wholePage = true).hint(l)
    private fun sign(l: List<Line>) = AimGuide(0, wholePage = false).hint(l)

    @Test
    fun aWholeLetterIsWellFramed() {
        assertNull(letter(page()))
        assertNull("un mot de la table, au bord, ne compte pas", letter(page() + Line(0f, .5f, .04f, .51f)))
    }

    @Test
    fun eachMissingSideHasItsOwnAdvice() {
        assertEquals(LEFT, letter(page(left = 0f, right = .8f)))
        assertEquals(RIGHT, letter(page(left = .2f, right = 1f)))
        assertEquals(UP, letter(page(top = .002f, bottom = .7f)))
        assertEquals(DOWN, letter(page(top = .3f, bottom = .998f)))
        assertEquals("des deux côtés : il faut du recul", BACK, letter(page(left = 0f, right = 1f)))
        assertEquals(BACK, letter(page(top = 0f, bottom = 1f)))
        assertEquals(BACK, letter(page(left = 0f, top = 0f)))
        assertEquals(CLOSER, letter(page(left = .4f, top = .4f, right = .6f, bottom = .6f, height = .004f)))
        assertEquals(LIFT, letter(emptyList()))
    }

    @Test
    fun aSignOnlyNeedsItsSides() {
        assertNull("le bas d'une affiche peut dépasser", sign(page(top = 0f, bottom = 1f)))
        assertNull("un seul mot suffit", sign(listOf(Line(.3f, .4f, .7f, .5f))))
        assertEquals(RIGHT, sign(listOf(Line(.3f, .4f, 1f, .5f))))
        assertEquals(MOVE, sign(emptyList()))
    }

    @Test
    fun thePhotoWaitsForASteadyHand() {
        val g = AimGuide(0, wholePage = true)
        assertFalse("trop tôt : le téléphone se lève encore", g.next(page(), 400).shoot)
        assertFalse(g.next(page(), 800).shoot)
        assertFalse("il a bougé", g.next(page(left = .2f, right = .97f), 1500).shoot)
        assertTrue("deux aperçus pareils", g.next(page(left = .21f, right = .97f), 2100).shoot)
    }

    @Test
    fun adviceIsSpacedAndNeverSaidOnABlur() {
        val g = AimGuide(0, wholePage = true)
        val cut = page(left = 0f, right = .8f)
        val said = mutableListOf<Pair<Long, String>>()
        fun see(l: List<Line>, t: Long) { val s = g.next(l, t); assertFalse(s.shoot); s.say?.let { said.add(t to it) } }
        for (t in 500L..3000L step 500) see(cut, t)
        assertTrue("le temps d'écouter la consigne", said.isEmpty())
        see(cut, 3500); see(cut, 4000); see(cut, 5500)
        assertEquals(listOf(3500L to LEFT), said)
        see(page(left = .2f, right = 1f), 6900)
        assertEquals("un seul aperçu ne suffit pas à changer d'avis", 1, said.size)
        see(page(left = .2f, right = 1f), 7400)
        assertEquals(7400L to RIGHT, said.last())
    }

    @Test
    fun afterFifteenSecondsThePhotoIsTakenAnyway() {
        val g = AimGuide(1000, wholePage = true)
        assertFalse(g.next(emptyList(), 15_900).shoot)
        assertTrue(g.next(emptyList(), 16_000).shoot)
        assertTrue(AimGuide(0, wholePage = false, maxMs = 8_000).next(emptyList(), 8_000).shoot)
    }

    @Test
    fun withoutTextThePhotoWaitsUntilThePhoneStops() {
        val a = IntArray(256) { it }; val b = IntArray(256) { it + 3 }; val c = IntArray(256) { 255 - it }
        assertTrue(AimGuide.still(a, b)); assertFalse(AimGuide.still(a, c))
        assertFalse("pas encore d'image", AimGuide.still(IntArray(0), IntArray(0)))
        val g = AimGuide(0, wholePage = false)
        assertFalse(g.nextScene(a, 500).shoot); assertFalse("trop tôt", g.nextScene(b, 1000).shoot)
        assertFalse("il bouge encore", g.nextScene(c, 1600).shoot); assertTrue(g.nextScene(c, 2100).shoot)
        assertTrue("jamais plus de cinq secondes", AimGuide(0, false).nextScene(IntArray(0), 5000).shoot)
    }

    @Test
    fun theAdviceIsPlainFrench() = listOf(LIFT, MOVE, BACK, LEFT, RIGHT, UP, DOWN, CLOSER).forEach {
        assertTrue(it, it.endsWith(".") && it.length < 90 && !it.contains("—"))
    }
}
