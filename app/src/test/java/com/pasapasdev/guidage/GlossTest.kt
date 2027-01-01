package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comprendre une demande en anglais : les mots, leur ordre, l'appli et la personne nommées. Un petit livre suffit pour le montrer. */
class GlossTest {

    private val gloss = Gloss(Book("""
        [mots]
        - = a | the | my | please | some
        > = to
        >@ = with
        @ = on | in
        ? = how do i | how to
        ! = tomorrow
        envoyer = send*
        photo = photo* | picture*
        message = message | messages
        appeler > = ring up
        appeler = call
        activer = turn … on | turn on
        desactiver = turn … off
        son = sound | volume
        application = app
        telephone = phone
        numero = phone number
    """.trimIndent().lineSequence()))

    private val apps = listOf(InstalledApp("WhatsApp", "com.whatsapp"), InstalledApp("Photos", "com.google.android.apps.photos"), InstalledApp("Phone", "com.google.android.dialer"))

    private fun words(s: String) = gloss.said(s, apps).words

    @Test
    fun theOrderAndTheSmallWordsDoNotMatter() {
        assertEquals("envoyer photo", gloss.key("send a photo"))
        assertEquals("« send some pictures » est la même demande", gloss.key("send a photo"), gloss.key("please send some pictures"))
        assertEquals(setOf("son", "activer"), words("turn on the sound"))
    }

    /** « turn the sound on » : l'expression entoure ce dont elle parle. */
    @Test
    fun anExpressionMayBeCutInTwo() {
        assertEquals(setOf("activer", "son"), words("turn the sound on"))
        assertEquals("au bout de la phrase plutôt qu'au plus près", setOf("desactiver", "son"), words("turn the sound on my phone off") - "telephone")
        val late = gloss.read("turn the sound, call off")
        assertTrue("une virgule arrête la recherche", late.none { it.says("desactiver") })
        assertEquals("chaque mot garde sa place dans la phrase", "sound", "turn the sound on".let { s -> gloss.read(s).first { it.says("son") }.let { s.substring(it.start, it.end) } })
    }

    @Test
    fun thePersonIsNamed() {
        fun who(s: String) = gloss.who(gloss.said(s, apps))
        assertEquals("Marie", who("send a photo to Marie"))
        assertEquals("marie", who("send a photo to marie"))
        assertEquals("une clé peut amener la personne elle-même", "marie", who("ring up marie"))
        assertEquals("sans « à », il faut une majuscule", "Marie", who("call Marie"))
        assertNull(who("call marie"))
        assertNull("ce n'est pas un nom", who("send a photo to the blue thing over there"))
        assertEquals("", who("send a photo"))
    }

    @Test
    fun theAppIsNamed() {
        fun said(s: String) = gloss.said(s, apps)
        assertEquals("WhatsApp", said("send a photo on WhatsApp").app?.label)
        assertEquals("une marque se reconnaît partout", "WhatsApp", said("send a whatsapp message").app?.label)
        assertEquals(setOf("envoyer", "message"), said("send a whatsapp message").words)
        assertTrue("une autre appli, qui n'est pas là", said("send a photo on Telegram").refused)
        assertEquals("un nom ordinaire n'est une appli qu'à sa place", "Photos", said("send a picture in Photos").app?.label)
        assertEquals("Photos", said("send a picture with the app Photos").app?.label)
        assertNull(said("send photos to Marie").app)
        assertNull("« phone number » ne parle pas de l'appli Phone", said("send my phone number").app)
    }

    @Test
    fun whatItCannotDoIsRefused() {
        assertTrue(gloss.said("send a photo tomorrow", apps).refused)
        assertTrue(gloss.said("how do I send a photo", apps).how)
        assertFalse(gloss.said("send a photo", apps).how)
    }

    @Test
    fun aBookIsReadLineByLine() {
        val b = Book("# une remarque\n[textes]\nBonjour {0}.\n= Hello {0}.\nDeux\\nlignes\n= Two\\nlines\n[boutons]\nEnvoyer = Send | Submit\nEnvoyer = Go\n".lineSequence())
        assertEquals("Hello {0}.", b.text("Bonjour {0}."))
        assertEquals("Two\nlines", b.text("Deux\nlignes"))
        assertEquals("sans traduction, le français reste", "Au revoir.", b.text("Au revoir."))
        assertEquals("une clé s'écrit sur plusieurs lignes", listOf("Send", "Submit", "Go"), b.button("Envoyer"))
    }
}
