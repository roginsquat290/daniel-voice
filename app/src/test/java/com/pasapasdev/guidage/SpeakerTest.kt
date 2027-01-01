package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTest {

    @Test
    fun googleVoicesGender() {
        assertEquals(Speaker.MALE, Speaker.genderOf("fr-fr-x-frb-local", emptySet()))
        assertEquals(Speaker.MALE, Speaker.genderOf("fr-fr-x-frd-network", emptySet()))
        assertEquals(Speaker.FEMALE, Speaker.genderOf("fr-fr-x-fra-local", emptySet()))
        assertEquals(Speaker.FEMALE, Speaker.genderOf("fr-fr-x-frc-local", emptySet()))
        assertEquals(Speaker.FEMALE, Speaker.genderOf("fr-fr-x-vlf-local", emptySet()))
        assertEquals(Speaker.MALE, Speaker.genderOf("fr-ca-x-cab-local", emptySet()))
    }

    @Test
    fun otherEnginesGender() {
        assertEquals(Speaker.MALE, Speaker.genderOf("fr-FR-SMTm00", emptySet()))
        assertEquals(Speaker.FEMALE, Speaker.genderOf("fr-FR-SMTf00", emptySet()))
        assertEquals(Speaker.MALE, Speaker.genderOf("voice_x", setOf("gender=male")))
        assertEquals(Speaker.FEMALE, Speaker.genderOf("voice_x", setOf("female")))
        assertEquals(Speaker.UNKNOWN, Speaker.genderOf("fr-FR-language", emptySet()))
    }

    @Test
    fun shortTextIsOneChunk() {
        assertEquals(listOf("Il est 10 heures."), Speaker.chunks("Il est 10 heures."))
    }

    @Test
    fun longTextStartsWithAShortChunk() {
        val t = "Voici ce que je vois sur la photo, une table en bois avec plusieurs livres empilés et une tasse de café encore fumante. " +
            "À droite, il y a une fenêtre. Le temps semble ensoleillé et calme dehors, avec quelques nuages."
        val c = Speaker.chunks(t)
        assertTrue(c.size >= 3)
        assertTrue(c[0].length <= 120)
        assertEquals(t.replace(Regex("\\s+"), ""), c.joinToString("").replace(Regex("\\s+"), ""))
    }
}
