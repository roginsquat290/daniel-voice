package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les bulles d'aide : leur ordre, leur place, et ce qu'elles disent. */
class ToursTest {

    private class Notes : Tour.Memory {
        val seen = HashSet<String>()
        override fun seen(tour: String) = tour in seen
        override fun setSeen(tour: String, seen: Boolean) { if (seen) this.seen.add(tour) else this.seen.remove(tour) }
    }

    private val tour = Tour("essai", Tour.Step("a", "Un"), Tour.Step("absent", "Deux"), Tour.Step("c", "Trois"), Tour.Step(null, "Quatre"))

    @Test
    fun whatIsNotOnScreenIsSkipped() {
        val notes = Notes()
        val run = Tour.Run(tour, notes) { it != "absent" }
        assertEquals(listOf("Un", "Trois", "Quatre"), run.steps.map { it.text })
        assertEquals("Trois", run.next()?.text); assertEquals("Quatre", run.next()?.text); assertTrue(run.last)
        assertFalse(notes.seen("essai"))
        assertNull(run.next()); assertTrue(run.over); assertTrue(notes.seen("essai"))
    }

    /** Rien n'a pu être montré : la visite reviendra. */
    @Test
    fun anEmptyVisitIsNotRemembered() {
        val notes = Notes()
        val run = Tour.Run(Tour("vide", Tour.Step("x", "X")), notes) { false }
        assertTrue(run.over); assertNull(run.current); assertFalse(notes.seen("vide"))
    }

    @Test
    fun theBubbleGoesUnderThenAbove() {
        Tour.place(100f, 200f, 300, 0, 1000, 16).let { assertEquals(216, it.y); assertEquals(Tour.Tip.UP, it.tip) }
        Tour.place(700f, 900f, 300, 0, 1000, 16).let { assertEquals(384, it.y); assertEquals(Tour.Tip.DOWN, it.tip) }
        // Une carte trop haute : au milieu, sans pointe
        Tour.place(50f, 950f, 300, 0, 1000, 16).let { assertEquals(350, it.y); assertEquals(Tour.Tip.NONE, it.tip) }
        assertEquals("toujours dans l'écran", 0, Tour.inside(-50, 300, 0, 1000)); assertEquals(700, Tour.inside(900, 300, 0, 1000))
        assertEquals("plus haute que la place : ses boutons restent à portée", 70, Tour.inside(0, 80, 100, 150))
    }

    /** Des phrases courtes, qui disent quoi faire, et que tout le monde comprend. */
    @Test
    fun theWordsAreSimple() {
        val all = Tour.ALL + Tour.WHOLE
        assertEquals(Tour.ALL.size, Tour.ALL.map { it.key }.toSet().size)
        for (t in all) for (s in t.steps) {
            assertTrue("${t.key} : ${s.text.length} signes « ${s.text} »", s.text.length <= Tour.MOST)
            assertTrue(s.text, s.text.last() in ".?!")
            assertFalse("vouvoiement : ${s.text}", Regex("\\b(vous|votre|vos)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s.text))
            assertFalse("mot compliqué : ${s.text}", Regex("\\b(cliqu|interface|fonctionnalité|paramétr|activer l'accessibilité|overlay|tutoriel)", RegexOption.IGNORE_CASE).containsMatchIn(s.text))
        }
        for (t in Tour.ALL) assertTrue("${t.key} : trop long", t.steps.size <= 6)
    }
}
