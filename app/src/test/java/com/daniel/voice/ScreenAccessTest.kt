package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Les accès au doigt envoient à Daniel des phrases qu'il comprend vraiment. */
class ScreenAccessTest {

    @Test
    fun typedCommandDropsLeadingNameAndBlanks() {
        assertEquals("ouvre YouTube", ScreenAccess.typed("  Daniel, ouvre   YouTube "))
        assertEquals("mets un réveil à 7 heures", ScreenAccess.typed("ok Daniel mets un réveil à 7 heures"))
        assertEquals("oui", ScreenAccess.typed("oui"))
        assertNull(ScreenAccess.typed("   "))
        assertNull(ScreenAccess.typed("Daniel"))
        // « Danielle » n'est pas le nom de l'assistant : on ne coupe pas au milieu d'un mot
        assertEquals("appelle Danielle", ScreenAccess.typed("appelle Danielle"))
    }

    @Test
    fun howToBuildsTheSpokenPhrase() {
        assertEquals("montre-moi comment envoyer une photo sur WhatsApp", ScreenAccess.howTo("envoyer une photo sur WhatsApp"))
        assertEquals("montre-moi comment bloquer un numéro", ScreenAccess.howTo("comment bloquer un numéro ?"))
        assertEquals("montre-moi comment bloquer un numéro", ScreenAccess.howTo("Montre-moi comment bloquer un numéro"))
        assertEquals("montre-moi comment agrandir le texte", ScreenAccess.howTo("comment je fais pour agrandir le texte"))
        assertNull(ScreenAccess.howTo("comment"))
        assertNull(ScreenAccess.howTo(""))
        assertEquals("montre-moi comment commenter une photo", ScreenAccess.howTo("commenter une photo"))
    }

    @Test
    fun everyTroubleshootingButtonIsUnderstood() {
        ScreenAccess.TROUBLES.forEach { t ->
            assertNotNull("non reconnu : ${t.phrase}", Troubleshoot.detect(TextUtil.norm(t.phrase)))
        }
        assertEquals(ScreenAccess.TROUBLES.size, ScreenAccess.TROUBLES.map { it.tag }.toSet().size)
    }
}
