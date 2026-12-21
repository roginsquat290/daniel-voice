package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiKeyTest {
    private val key = "AIza" + "SyA1b2C3d4E5f6G7h8I9j0K_lMnOpQr-sTu"

    @Test
    fun formatAndExtraction() {
        assertEquals(39, key.length)
        assertTrue(GeminiKey.looksValid(key))
        assertEquals(key, GeminiKey.extract("  $key\n"))
        assertEquals(key, GeminiKey.extract("\"$key\""))
        assertEquals(key, GeminiKey.extract("Ta clé : $key merci"))
        assertNull(GeminiKey.extract("bonjour"))
        assertNull(GeminiKey.extract("sk-ant-1234567890abcdef1234567890abcdef"))
        assertFalse(GeminiKey.looksValid("AIza123"))
        assertFalse(GeminiKey.masked(key).contains(key.substring(8, 30)))
    }

    @Test
    fun interpretResponses() {
        assertTrue(GeminiKey.interpret(200, "{}").ok)
        assertTrue(GeminiKey.interpret(-1, "").message.startsWith("Pas d'internet"))
        assertTrue(GeminiKey.interpret(429, "").message.startsWith("Quota"))
        assertTrue(GeminiKey.interpret(400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}").message.startsWith("Clé invalide"))
        assertFalse(GeminiKey.interpret(403, "PERMISSION_DENIED").ok)
        assertFalse(GeminiKey.interpret(503, "").ok)
    }

    @Test
    fun guideHasSixStepsWithoutEmoji() {
        assertEquals(6, GeminiKey.STEPS.size)
        val all = GeminiKey.STEPS.joinToString() + GeminiKey.PRIVACY
        assertFalse(all.any { Character.isSurrogate(it) })
    }
}
