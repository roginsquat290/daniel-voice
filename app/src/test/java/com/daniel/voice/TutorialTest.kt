package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialTest {

    private class MemStore : Tutorial.SeenStore {
        val seen = HashSet<String>()
        override fun isTourSeen(key: String) = key in seen
        override fun setTourSeen(key: String, seen: Boolean) { if (seen) this.seen.add(key) else this.seen.remove(key) }
        override fun resetTours() = seen.clear()
    }

    private val tour = Tutorial.Tour(
        "essai", listOf(
            Tutorial.Step("a", "Un"), Tutorial.Step("absent", "Deux"), Tutorial.Step("c", "Trois"), Tutorial.Step(null, "Quatre"),
        )
    )
    private val present = { tag: String -> tag != "absent" }

    @Test
    fun stepsSkipMissingViewsAndCount() {
        val store = MemStore()
        val run = Tutorial.Run(tour, store, present)
        assertEquals(listOf("Un", "Trois", "Quatre"), run.steps.map { it.text })
        assertEquals("1 sur 3", run.counter())
        assertEquals("Trois", run.next()?.text)
        assertEquals("2 sur 3", run.counter())
        assertEquals("Quatre", run.next()?.text)
        assertTrue(run.isLast)
        assertFalse(store.isTourSeen("essai"))
        assertNull(run.next())
        assertTrue(run.finished)
        assertTrue(store.isTourSeen("essai"))
        assertNull(run.next())
    }

    @Test
    fun skipMarksSeenAndAutoStartOnlyOnce() {
        val store = MemStore()
        assertTrue(Tutorial.shouldAutoStart(tour, store))
        val run = Tutorial.Run(tour, store, present)
        run.finish()
        assertNull(run.current)
        assertFalse(Tutorial.shouldAutoStart(tour, store))
        store.resetTours()
        assertTrue(Tutorial.shouldAutoStart(tour, store))
    }

    @Test
    fun nothingToShowEndsAtOnce() {
        val store = MemStore()
        val run = Tutorial.Run(Tutorial.Tour("vide", listOf(Tutorial.Step("x", "X"))), store) { false }
        assertTrue(run.finished)
        assertNull(run.current)
        // Rien n'a été montré : la visite n'est pas marquée vue et reviendra quand l'écran sera prêt
        assertFalse(store.isTourSeen("vide"))
        assertTrue(Tutorial.shouldAutoStart(Tutorial.Tour("vide", listOf(Tutorial.Step("x", "X"))), store))
        assertFalse(Tutorial.shouldAutoStart(Tutorial.Tour("rien", emptyList()), store))
    }

    @Test
    fun toursFollowTheWritingRules() {
        val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}]")
        assertEquals(Tours.ALL.size, Tours.ALL.map { it.key }.toSet().size)
        Tours.ALL.forEach { t ->
            assertTrue(t.key, t.steps.size in 3..5)
            assertEquals(t, Tours.byKey(t.key))
            t.steps.forEach { s ->
                assertTrue("${t.key} : trop long (${s.text.length}) « ${s.text} »", s.text.length <= Tutorial.MAX_CHARS)
                assertFalse(s.text, emoji.containsMatchIn(s.text))
                assertFalse("« daniel » sans majuscule : ${s.text}", Regex("\\bdaniel\\b").containsMatchIn(s.text))
                assertFalse("vouvoiement : ${s.text}", Regex("\\b(vous|votre|vos)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s.text))
            }
        }
    }

    @Test
    fun arrowFollowsTheFinalBubblePosition() {
        // Place dessous : flèche vers le haut
        assertEquals(Tutorial.Placement(230, Tutorial.Arrow.UP), Tutorial.placeBubble(100f, 200f, 300, 50, 1000, 30))
        // Place dessus seulement : flèche vers le bas
        assertEquals(Tutorial.Placement(370, Tutorial.Arrow.DOWN), Tutorial.placeBubble(800f, 900f, 400, 50, 1000, 30))
        // Ni dessus ni dessous : bulle au milieu, qui recouvre l'élément, donc aucune flèche
        assertEquals(Tutorial.Arrow.NONE, Tutorial.placeBubble(300f, 700f, 500, 50, 1000, 30).arrow)
        // Bulle trop haute pour l'écran : avant bornage elle serait en y = -75, au-dessus de l'élément (flèche vers
        // le bas) ; une fois bornée en y = 0 elle le recouvre, donc aucune flèche
        val p = Tutorial.placeBubble(1130f, 1150f, 1200, 50, 1000, 10)
        assertEquals(0, p.y)
        assertEquals(Tutorial.Arrow.NONE, p.arrow)
        // Bulle plus haute que l'écran : bornée à 0
        assertEquals(0, Tutorial.placeBubble(100f, 200f, 2000, 50, 1000, 30).y)
    }
}
