package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTranslatorTest {

    @Test
    fun linesBecomeSentences() {
        assertEquals("Fresh grilled salmon with lemon", PhotoTranslator.joinLines(listOf("Fresh grilled", "salmon with lemon")))
        assertEquals("an example of text", PhotoTranslator.joinLines(listOf("an exam-", "ple of text")))
        assertEquals("東京駅", PhotoTranslator.joinLines(listOf("東京", "駅")))
    }

    @Test
    fun readingOrderTopToBottomThenLeftToRight() {
        val blocks = listOf(
            PhotoTranslator.Block(listOf("Desserts"), left = 20, top = 400, height = 30),
            PhotoTranslator.Block(listOf("12 EUR"), left = 600, top = 105, height = 30),
            PhotoTranslator.Block(listOf("Menu"), left = 20, top = 10, height = 30),
            PhotoTranslator.Block(listOf("Salmon"), left = 20, top = 100, height = 30),
        )
        assertEquals("Menu\n\nSalmon\n\n12 EUR\n\nDesserts", PhotoTranslator.paragraphs(blocks))
    }

    @Test
    fun languageWording() {
        assertEquals("de l'anglais", PhotoTranslator.fromLanguage("anglais"))
        assertEquals("du chinois", PhotoTranslator.fromLanguage("chinois"))
        assertEquals("de l'espagnol", PhotoTranslator.fromLanguage("espagnol"))
    }

    @Test
    fun hyphenKeptForRealCompounds() {
        assertEquals("un porte-monnaie neuf", PhotoTranslator.joinLines(listOf("un porte-", "monnaie neuf")))
        assertEquals("Jean-Pierre arrive", PhotoTranslator.joinLines(listOf("Jean-", "Pierre arrive")))
        assertEquals("est-ce vrai", PhotoTranslator.joinLines(listOf("est-", "ce vrai")))
        assertEquals("gluten-free bread", PhotoTranslator.joinLines(listOf("gluten-", "free bread")))
        assertEquals("une information", PhotoTranslator.joinLines(listOf("une infor-", "mation")))
    }

    @Test
    fun rowsFollowRealVerticalPosition() {
        // Tolérance 15 : 29 et 31 sont sur la même ligne même s'ils tombent de part et d'autre d'un seuil fixe
        val blocks = listOf(
            PhotoTranslator.Block(listOf("Prix"), left = 600, top = 29, height = 30),
            PhotoTranslator.Block(listOf("Plat"), left = 20, top = 31, height = 30),
            PhotoTranslator.Block(listOf("Fin"), left = 20, top = 200, height = 30),
        )
        assertEquals("Plat\n\nPrix\n\nFin", PhotoTranslator.paragraphs(blocks))
    }

    @Test
    fun longTextIsTranslatedInFullByChunks() {
        val para = "Phrase numero un. ".repeat(60).trim() // environ 1000 caractères
        val text = List(8) { para }.joinToString("\n\n") // environ 8000 caractères
        val parts = PhotoTranslator.chunks(text, 3500)
        assertTrue(parts.size >= 3)
        assertTrue(parts.all { it.length <= 3500 })
        assertEquals(text.replace("\n\n", " "), parts.joinToString(" ") { it.replace("\n\n", " ") })
        // Un paragraphe plus long que la limite est coupé à une fin de phrase
        val huge = PhotoTranslator.chunks("Une phrase assez longue. ".repeat(300).trim(), 3500)
        assertTrue(huge.size >= 3 && huge.all { it.length <= 3500 && it.endsWith(".") })
        assertEquals(listOf("court"), PhotoTranslator.chunks("court"))
    }

    @Test
    fun ocrStopsAsSoonAsOnePassIsEnough() {
        var calls = 0
        val passes = listOf<() -> String?>(
            { calls++; "ab" }, { calls++; "texte bien lisible" }, { calls++; "autre" }, { calls++; "encore" }
        )
        val best = PhotoTranslator.bestPass(passes, { it?.length ?: 0 }, enough = 12)
        assertEquals("texte bien lisible", best)
        assertEquals(2, calls)
    }
}
