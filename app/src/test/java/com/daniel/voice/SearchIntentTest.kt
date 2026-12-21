package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchIntentTest {

    private fun kind(n: String) = SearchIntent.classify(n)?.kind

    @Test
    fun explicitWebSearch() {
        assertEquals(SearchIntent.Kind.WEB, kind("recherche sur internet les horaires de la piscine"))
        assertEquals("les horaires de la piscine", SearchIntent.classify("recherche sur internet les horaires de la piscine")!!.query)
        assertEquals(SearchIntent.Kind.WEB, kind("cherche recette de crepes"))
        assertEquals(SearchIntent.Kind.WEB, kind("cherche les parametres du wifi sur google"))
        assertEquals(SearchIntent.Kind.WEB, kind("google victor hugo"))
    }

    @Test
    fun phoneThingsAreNotSentToTheWeb() {
        assertEquals(SearchIntent.Kind.PHONE, kind("cherche le dns prive dans les parametres"))
        assertEquals(SearchIntent.Kind.PHONE, kind("cherche les photos de mon chien"))
        assertEquals(SearchIntent.Kind.PHONE, kind("recherche le message de paul"))
        assertEquals(SearchIntent.Kind.PHONE, kind("cherche dans mes telechargements"))
        assertEquals(SearchIntent.Kind.PHONE, kind("c est quoi cette notification"))
    }

    @Test
    fun questionsAndCamera() {
        assertEquals(SearchIntent.Kind.QUESTION, kind("qui est victor hugo"))
        assertEquals(SearchIntent.Kind.QUESTION, kind("c est quoi la photosynthese"))
        assertEquals(SearchIntent.Kind.CAMERA, kind("c est quoi ca"))
        assertEquals(SearchIntent.Kind.CAMERA, kind("qu est ce que ce truc"))
        assertNull(kind("ouvre whatsapp"))
        assertNull(kind("monte le son"))
    }
}
