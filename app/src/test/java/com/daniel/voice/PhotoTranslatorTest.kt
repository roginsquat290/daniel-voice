package com.daniel.voice

import org.junit.Assert.assertEquals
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
}
