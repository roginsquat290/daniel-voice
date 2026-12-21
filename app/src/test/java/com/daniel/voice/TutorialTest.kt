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
}
