package com.daniel.voice

import com.daniel.voice.CopyText.Block
import org.junit.Assert.assertEquals
import org.junit.Test

class CopyTextTest {

    private fun b(t: String, l: Float, top: Float, r: Float, bottom: Float) = Block(t, l, top, r, bottom)

    @Test
    fun readingOrder_topToBottom_thenLeftToRight() {
        val title = b("Titre", 10f, 10f, 300f, 50f)
        val right = b("Droite", 400f, 105f, 600f, 150f)
        val left = b("Gauche", 10f, 100f, 200f, 150f)
        val foot = b("Bas", 10f, 300f, 200f, 340f)
        val order = CopyText.readingOrder(listOf(foot, right, title, left)).map { it.text }
        assertEquals(listOf("Titre", "Gauche", "Droite", "Bas"), order)
    }

    @Test
    fun join_allOrSelected() {
        val blocks = listOf(b("Un", 0f, 0f, 10f, 10f), b("Deux", 0f, 20f, 10f, 30f), b("Trois", 0f, 40f, 10f, 50f))
        assertEquals("Un\n\nDeux\n\nTrois", CopyText.join(blocks))
        assertEquals("Un\n\nTrois", CopyText.join(blocks, setOf(2, 0)))
        assertEquals("", CopyText.join(blocks, emptySet()))
    }

    @Test
    fun hit_prefersSmallestBlock_andUsesSlop() {
        val big = b("Page", 0f, 0f, 1000f, 1000f)
        val small = b("Mot", 100f, 100f, 200f, 140f)
        val blocks = listOf(big, small)
        assertEquals(1, CopyText.hit(blocks, 150f, 120f, 0f))
        assertEquals(0, CopyText.hit(blocks, 500f, 500f, 0f))
        assertEquals(-1, CopyText.hit(listOf(small), 205f, 120f, 0f))
        assertEquals(0, CopyText.hit(listOf(small), 205f, 120f, 10f))
    }
}
