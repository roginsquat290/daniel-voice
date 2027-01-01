package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUtilTest {
    @Test
    fun normalise() {
        assertEquals("ouvre l'ecran d'accueil", TextUtil.norm("Ouvre  l’écran d'Accueil !"))
    }

    @Test
    fun matching() {
        assertEquals(100, TextUtil.matchScore("paramètres", "Paramètres"))
        assertTrue(TextUtil.matchScore("whatsapp", "WhatsApp Business") >= 80)
        assertTrue(TextUtil.matchScore("youtub", "YouTube") >= 55)
        assertEquals(0, TextUtil.matchScore("chrome", "Calculatrice"))
    }

}
