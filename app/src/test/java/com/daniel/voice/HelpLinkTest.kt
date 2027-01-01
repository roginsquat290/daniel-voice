package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le lien d'un proche, et le message « Guidoigt : … » : ce qui est compris, et ce qui est écarté. */
class HelpLinkTest {

    private val key = "AQ." + "a1B2c3D4e5".repeat(4)

    @Test
    fun aLinkIsReadAsItWasWritten() {
        val l = HelpLink("Zoé & Léo", letters = true, voice = true, remote = true, ai = true, key = key, ask = "envoyer une photo à Mamie, sur WhatsApp")
        assertEquals(l, HelpLink.of(l.url())); assertEquals(l, HelpLink.of("guidoigt://aide?" + l.query()))
        assertTrue("tout est après le « # » : rien n'arrive au serveur", l.url().startsWith(HelpLink.PAGE + "#"))
        assertFalse("un lien passe dans un SMS sans être coupé", l.url().any { it.isWhitespace() || it == '«' || it == '(' })
    }

    /** Le lien tel que la page web l'écrit (docs/aide/aide.js). */
    @Test
    fun thePageWritesTheSameLink() {
        val url = HelpLink.PAGE + "#de=Zo%C3%A9%20%26%20L%C3%A9o&lettres=1&aide=1&pas=envoyer%20une%20photo%20%C3%A0%20Mamie%20%28WhatsApp%29"
        assertEquals(HelpLink("Zoé & Léo", letters = true, remote = true, ask = "envoyer une photo à Mamie (WhatsApp)"), HelpLink.of(url))
        assertEquals(url, HelpLink.inside("Voici Guidoigt : $url Bisous")); assertNull(HelpLink.inside("https://exemple.fr/#de=Claire&lettres=1")); assertNull(HelpLink.inside(HelpLink.PAGE))
    }

    @Test
    fun whatIsWrongIsDropped() {
        assertNull(HelpLink.of("")); assertNull(HelpLink.of("guidoigt://aide")); assertNull(HelpLink.of("guidoigt://aide?de=Claire"))
        assertEquals("", HelpLink.of("guidoigt://aide?lettres=1&cle=%3Cscript%3E")!!.key)
        assertEquals(40, HelpLink.of("guidoigt://aide?lettres=1&de=" + "a".repeat(500))!!.from.length)
        assertEquals("a b", HelpLink.of("guidoigt://aide?lettres=1&de=a%0A%0A%09b")!!.from)
        assertFalse(HelpLink.of("guidoigt://aide?lettres=0&voix=1")!!.letters)
        assertNull("un caractère illisible", HelpLink.of("guidoigt://aide?pas=%ZZ"))
        assertTrue("l'IA seule suffit", HelpLink.of("guidoigt://aide?ia=1")!!.ai); assertNull(HelpLink.of("guidoigt://aide?ia=oui"))
    }

    @Test
    fun aMessageForGuidoigt() {
        for (m in listOf("Guidoigt : envoyer une photo sur WhatsApp", "guidoigt: Envoyer une photo sur WhatsApp.", "Guidoigt, comment envoyer une photo sur WhatsApp ?", "Guidoigt comment envoyer une photo sur WhatsApp",
            "Guidoigt : envoyer une photo sur WhatsApp https://exemple.fr/x", "Guidoigt : envoyer une photo sur WhatsApp\nBisous")) assertEquals(m, "envoyer une photo sur whatsapp", Helper.goal(m)?.lowercase())
        for (m in listOf("Coucou Mamie", "Tu as vu Guidoigt ?", "J'ai installé Guidoigt : c'est bien", "Guidoigt", "Guidoigt :", "Guidoigt : ?", "", "\n")) assertNull(m, Helper.goal(m))
        assertEquals("envoyer une photo", Helper.goal(Helper.message("envoyer une photo"))); assertEquals("Paul", Helper.sender("Paul (2 messages)"))
    }

    /** Ce que demandent les escrocs n'est jamais montré à distance. Le reste ne doit pas être bloqué à tort. */
    @Test
    fun whatACrookWouldAsk() {
        for (g in listOf("installer AnyDesk", "télécharger TeamViewer QuickSupport", "partager mon écran", "faire un virement à Paul", "payer avec PayPal", "acheter des cartes cadeaux Steam", "envoyer le code reçu par SMS",
            "donner mon mot de passe", "autoriser les sources inconnues", "désactiver Play Protect", "prise de contrôle à distance", "envoyer de l'argent sur Lydia", "installer un apk")) assertTrue(g, Helper.risky(g))
        for (g in listOf("envoyer une photo sur WhatsApp", "faire une capture d'écran", "agrandir les lettres", "appeler Paul en vidéo", "scanner un QR code", "partager ma position", "ajouter un contact", "couper le son", "écouter la radio",
            "bloquer un numéro", "supprimer une application", "mettre à jour WhatsApp")) assertFalse(g, Helper.risky(g))
    }
}
