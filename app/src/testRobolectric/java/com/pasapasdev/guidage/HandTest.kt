package com.pasapasdev.guidage

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers

/** « Pas à pas » : ce qu'on fait d'une demande, avant de montrer le premier geste. */
@RunWith(RobolectricTestRunner::class)
class HandTest : Screens() {

    private fun way(text: String) = Hand.way(app, text, Phrases.goal(text)!!).javaClass.simpleName
    private fun instance(s: ControlService?) = ReflectionHelpers.setStaticField(ControlService::class.java, "instance", s)
    private fun screenControl() { instance(Robolectric.buildService(ControlService::class.java).get()) }

    @Before fun apps() { FakeApps(app).install("WhatsApp", "com.whatsapp") }
    @After fun off() { instance(null) }

    @Test
    fun withoutScreenControl() {
        assertEquals("Setting", way("partager ma connexion internet"))
        assertEquals("Read", way("faire une capture d'écran"))
        assertEquals("Steps", way("envoyer une photo sur WhatsApp"))
        assertEquals("NeedsScreen", way("créer un sondage dans mon groupe"))
    }

    @Test
    fun withScreenControl() {
        screenControl()
        assertEquals("connu d'avance, sans IA", "Show", way("envoyer une photo sur WhatsApp"))
        assertEquals("Setting", way("partager ma connexion internet"))
        assertEquals("NeedsAi", way("créer un sondage dans mon groupe"))
    }

    /** Une réponse prête qui se montre dans l'appli : plus besoin de la lire. Supprimer un compte se lit toujours d'abord. */
    @Test
    fun aReadyAnswerIsShownWhenItCanBe() {
        FakeApps(app).run { install("Photos", "com.google.android.apps.photos"); install("Instagram", "com.instagram.android") }
        val shown = listOf("savoir si on m'a bloqué sur WhatsApp", "retrouver mes captures d'écran")
        for (q in shown) assertEquals(q, "Read", way(q))
        screenControl()
        for (q in shown) assertEquals(q, "Show", way(q))
        assertEquals("Read", way("supprimer mon compte Instagram")); assertEquals("Read", way("faire une capture d'écran"))
    }

    /** Avec une clé Gemini, l'IA cherche ce qui n'est pas connu, mais jamais pour la banque. */
    @Test
    fun theAiIsNeverAskedAboutTheBank() {
        screenControl(); prefs.apiKey = "cle-de-test"
        assertEquals("Show", way("créer un sondage dans mon groupe"))
        assertEquals("Private", way("faire un virement dans ma banque"))
    }
}
