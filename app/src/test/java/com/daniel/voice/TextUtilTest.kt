package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUtilTest {
    @Test
    fun normalise() {
        assertEquals("ouvre l'ecran d'accueil", TextUtil.norm("Ouvre  l’écran d'Accueil !"))
    }

    @Test
    fun numbers() {
        assertEquals(12, TextUtil.parseNumber("12"))
        assertEquals(17, TextUtil.parseNumber("dix-sept"))
        assertEquals(23, TextUtil.parseNumber("vingt et trois"))
    }

    @Test
    fun matching() {
        assertEquals(100, TextUtil.matchScore("paramètres", "Paramètres"))
        assertTrue(TextUtil.matchScore("whatsapp", "WhatsApp Business") >= 80)
        assertTrue(TextUtil.matchScore("youtub", "YouTube") >= 55)
        assertEquals(0, TextUtil.matchScore("chrome", "Calculatrice"))
    }

    @Test
    fun wordsToDigits() {
        assertEquals("appuie sur 12", TextUtil.wordsToDigits("appuie sur douze"))
        assertEquals("reveil a 7 heures 30", TextUtil.wordsToDigits("reveil a sept heures trente"))
        assertEquals("envoie un sms a paul", TextUtil.wordsToDigits("envoie un sms a paul"))
        assertEquals("minuteur de 10 minutes", TextUtil.wordsToDigits("minuteur de dix minutes"))
        assertEquals("5", TextUtil.wordsToDigits("cinq"))
    }
}
