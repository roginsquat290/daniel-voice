package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiKeyTest {
    private val key = "AIza" + "SyA1b2C3d4E5f6G7h8I9j0K_lMnOpQr-sTu"
    /** Forme des clés créées par Google AI Studio depuis le 28 mai 2026. */
    private val newKey = "AQ." + "Ab1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV_wX-yZ1aB2cD3eF4gH5iJ"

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
    fun theNewKeysOfGoogleAreAccepted() {
        assertTrue(GeminiKey.looksValid(newKey))
        assertEquals(newKey, GeminiKey.extract("  $newKey\n"))
        assertEquals("un point de fin de phrase ne fait pas partie de la clé", newKey, GeminiKey.extract("Voici ma clé : $newKey."))
        assertEquals(newKey, GeminiKey.fromPaste("« $newKey »"))
        // Google ne garantit aucun début : une clé d'une forme inconnue se colle, mais n'est jamais proposée toute seule
        val other = "ZZ9" + "a1B2c3D4e5F6g7H8i9J0k1L2m3N4o5P6"
        assertEquals(other, GeminiKey.fromPaste(other)); assertNull(GeminiKey.extract(other))
        // Ni une phrase, ni la clé d'une autre IA
        assertNull(GeminiKey.fromPaste("Rendez-vous demain à 10 heures devant la mairie, n'oublie pas les papiers"))
        val claude = "sk-ant-" + "api03-abcdefghijklmnopqrstuvwxyz0123456789"
        assertNull(GeminiKey.fromPaste(claude)); assertTrue(GeminiKey.notAKey(claude).startsWith("C'est une clé Claude"))
    }

    @Test
    fun interpretResponses() {
        assertTrue(GeminiKey.interpret(200, "{}").ok)
        assertTrue(GeminiKey.interpret(-1, "").message.startsWith("Pas d'internet"))
        GeminiKey.interpret(429, "").let { assertTrue("la clé marche, seule la limite du jour est atteinte", it.ok); assertTrue(it.message.startsWith("La clé marche")) }
        assertTrue(GeminiKey.interpret(400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}").message.startsWith("Google refuse cette clé"))
        // Ancienne clé ou clé coupée : Google répond 401 ou 403
        assertTrue(GeminiKey.interpret(401, "ACCESS_TOKEN_TYPE_UNSUPPORTED").message.contains("juin 2026"))
        assertTrue(GeminiKey.refused(401, "")); assertTrue(GeminiKey.refused(400, "API key not valid. Please pass a valid API key.")); assertFalse(GeminiKey.refused(400, "thinking level")); assertFalse(GeminiKey.refused(429, ""))
        assertTrue(GeminiKey.interpret(400, "User location is not supported for the API use.").message.contains("pays"))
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
