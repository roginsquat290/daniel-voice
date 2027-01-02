package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le lien d'un proche, et le message « Guidâge : … » : ce qui est compris, et ce qui est écarté. */
class HelpLinkTest {

    private val key = "AQ." + "a1B2c3D4e5".repeat(4)

    @Test
    fun aLinkIsReadAsItWasWritten() {
        val l = HelpLink("Zoé & Léo", letters = true, voice = true, remote = true, ai = true, key = key, ask = "envoyer une photo à Mamie, sur WhatsApp")
        assertEquals(l, HelpLink.of(l.url())); assertEquals(l, HelpLink.of("guidage://aide?" + l.query()))
        assertTrue("tout est après le « # » : rien n'arrive au serveur", l.url().startsWith(HelpLink.PAGE + "#"))
        assertFalse("un lien passe dans un SMS sans être coupé", l.url().any { it.isWhitespace() || it == '«' || it == '(' })
    }

    /** Le lien tel que la page web l'écrit (docs/aide/aide.js). */
    @Test
    fun thePageWritesTheSameLink() {
        val url = HelpLink.PAGE + "#de=Zo%C3%A9%20%26%20L%C3%A9o&lettres=1&aide=1&pas=envoyer%20une%20photo%20%C3%A0%20Mamie%20%28WhatsApp%29"
        assertEquals(HelpLink("Zoé & Léo", letters = true, remote = true, ask = "envoyer une photo à Mamie (WhatsApp)"), HelpLink.of(url))
        assertEquals(url, HelpLink.inside("Voici Guidâge : $url Bisous")); assertNull(HelpLink.inside("https://exemple.fr/#de=Claire&lettres=1")); assertNull(HelpLink.inside(HelpLink.PAGE))
    }

    /** Un proche choisit l'anglais : la page s'ouvre en anglais, et Guidâge aussi. */
    @Test
    fun theLinkOpensThePageInTheRightLanguage() {
        val l = HelpLink("Claire", tongue = "en", letters = true)
        assertEquals(HelpLink.PAGE + "en/#de=Claire&langue=en&lettres=1", l.url()); assertEquals(l, HelpLink.of(l.url()))
        assertEquals(l.url(), HelpLink.inside("This is Guidâge: ${l.url()} See you soon")); assertNull(HelpLink.inside(HelpLink.PAGE + "en/"))
    }

    @Test
    fun whatIsWrongIsDropped() {
        assertNull(HelpLink.of("")); assertNull(HelpLink.of("guidage://aide")); assertNull(HelpLink.of("guidage://aide?de=Claire"))
        assertEquals("", HelpLink.of("guidage://aide?lettres=1&cle=%3Cscript%3E")!!.key)
        assertEquals(40, HelpLink.of("guidage://aide?lettres=1&de=" + "a".repeat(500))!!.from.length)
        assertEquals("a b", HelpLink.of("guidage://aide?lettres=1&de=a%0A%0A%09b")!!.from)
        assertFalse(HelpLink.of("guidage://aide?lettres=0&voix=1")!!.letters)
        assertNull("un caractère illisible", HelpLink.of("guidage://aide?pas=%ZZ"))
        assertTrue("l'IA seule suffit", HelpLink.of("guidage://aide?ia=1")!!.ai); assertNull(HelpLink.of("guidage://aide?ia=oui"))
    }

    @Test
    fun aMessageForGuidage() {
        for (m in listOf("Guidâge : envoyer une photo sur WhatsApp", "guidage: Envoyer une photo sur WhatsApp.", "Guidâge, comment envoyer une photo sur WhatsApp ?", "Guidâge comment envoyer une photo sur WhatsApp",
            "Guidâge : envoyer une photo sur WhatsApp https://exemple.fr/x", "Guidâge : envoyer une photo sur WhatsApp\nBisous")) assertEquals(m, "envoyer une photo sur whatsapp", Helper.goal(m)?.lowercase())
        for (m in listOf("Coucou Mamie", "Tu as vu Guidâge ?", "J'ai installé Guidâge : c'est bien", "Guidâge", "Guidâge :", "Guidâge : ?", "", "\n")) assertNull(m, Helper.goal(m))
        assertEquals("envoyer une photo", Helper.goal(Helper.message("envoyer une photo"))); assertEquals("Paul", Helper.sender("Paul (2 messages)"))
    }

    /** Ce que demandent les escrocs n'est jamais montré à distance. Le reste ne doit pas être bloqué à tort. */
    @Test
    fun whatACrookWouldAsk() {
        for (g in listOf("installer AnyDesk", "télécharger TeamViewer QuickSupport", "partager mon écran", "faire un virement à Paul", "payer avec PayPal", "acheter des cartes cadeaux Steam", "envoyer le code reçu par SMS",
            "donner mon mot de passe", "autoriser les sources inconnues", "désactiver Play Protect", "prise de contrôle à distance", "envoyer de l'argent sur Lydia", "installer un apk",
            "donner le code que tu as reçu", "dicter le code que tu viens de recevoir", "lire le code qui vient d'arriver par SMS", "envoyer 200 euros à Paul", "aller sur impots-gouv.info", "ouvrir bit.ly/abc", "chercher sur internet www.gains-faciles.com")) assertTrue(g, Helper.risky(g))
        for (g in listOf("envoyer une photo sur WhatsApp", "faire une capture d'écran", "agrandir les lettres", "appeler Paul en vidéo", "scanner un QR code", "scanner le QR code que j'ai reçu", "partager ma position", "ajouter un contact", "couper le son", "écouter la radio",
            "bloquer un numéro", "supprimer une application", "mettre à jour WhatsApp", "aller sur le site de la mairie", "aller sur www.service-public.gouv.fr", "chercher une recette sur internet")) assertFalse(g, Helper.risky(g))
        for (g in listOf("install AnyDesk", "download TeamViewer QuickSupport", "share my screen", "make a bank transfer to Paul", "pay with PayPal", "buy Steam gift cards", "send the code I got by text", "send the verification code",
            "tell me the code you just got", "read the code from the text message", "send 200 dollars to Paul",
            "give my password", "allow unknown sources", "install an unknown app", "turn off Play Protect", "turn on remote control", "send money on Venmo", "install an APK", "buy Google Play cards", "go to irs-refund.com")) assertTrue(g, Helper.risky(g))
        for (g in listOf("send a photo on WhatsApp", "take a screenshot", "make the letters bigger", "make a video call to Paul", "scan a QR code", "scan the QR code I got", "share my location", "add a contact", "mute the sound", "listen to the radio",
            "block a number", "delete an app", "update WhatsApp")) assertFalse(g, Helper.risky(g))
    }
}
