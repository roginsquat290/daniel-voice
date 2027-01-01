package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhrasesTest {

    @Test
    fun theGoalIsWhatRemains() {
        for (q in listOf("comment envoyer une photo ?", "Comment est-ce que envoyer une photo", "montre-moi comment envoyer une photo", "explique-moi comment envoyer une photo.", "comment on fait pour envoyer une photo ?", "envoyer une photo"))
            assertTrue(q, Phrases.goal(q)!!.endsWith("envoyer une photo"))
        assertEquals("envoyer une photo", Phrases.goal("  comment   envoyer une photo\u00A0?"))
        assertNull(Phrases.goal("  ")); assertNull(Phrases.goal("Comment ?"))
        assertEquals("commenter une photo", Phrases.goal("commenter une photo"))
    }

    /** « Guidâge, … » appelle l'appli ; « guidage » tout court est aussi un mot ordinaire. La dictée l'écrit sans accent ni virgule. */
    @Test
    fun theNameOfTheAppIsNotPartOfTheRequest() {
        for (q in listOf("Guidâge, comment envoyer une photo ?", "guidage comment envoyer une photo", "Guidage, montre-moi comment envoyer une photo", "Guidâge envoyer une photo", "Guid'âge : envoyer une photo", "guide âge, comment envoyer une photo"))
            assertEquals(q, "envoyer une photo", Phrases.goal(q))
        for (q in listOf("guidage vocal de Maps", "guidage GPS", "guider un proche", "couper le guidage")) assertEquals(q, q, Phrases.goal(q))
        assertEquals(Phrases.key("écrire à Marie"), Phrases.key("Guidâge, écrire à Marie")); assertTrue("guidage" in Phrases.key("couper le guidage"))
        assertEquals("Écrire à Marie", Phrases.cleanPhrase("Guidâge, euh, écrire à Marie.")); assertEquals("Guidage GPS", Phrases.cleanPhrase("guidage GPS"))
        assertNull(Phrases.goal("Guidâge"))
    }

    @Test
    fun aHowToQuestionIsRecognised() {
        assertEquals("bloquer un numéro", Phrases.howTo("Comment bloquer un numéro ?"))
        assertNull(Phrases.howTo("pourquoi mon téléphone chauffe ?"))
    }

    @Test
    fun theSameRequestHasTheSameKey() = assertEquals(Phrases.key("écrire à Marie"), Phrases.key("Ecrire a Marie s'il te plaît !"))

    @Test
    fun vagueRequestsAreNotKept() {
        for (g in listOf("météo", "fais ça", "envoie-le", "ouvre le")) assertFalse(g, Phrases.isClearGoal(g))
        assertTrue(Phrases.isClearGoal("envoyer un message à Paul"))
    }
}
