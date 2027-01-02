package com.pasapasdev.guidage

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** La demande de trajet : ce que l'IA reçoit, et ce que ses réponses désignent à l'écran. */
@RunWith(RobolectricTestRunner::class)
class GuideAiTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val asked = mutableListOf<String>()

    @Before
    fun phone() {
        FakeApps(app).run { install("WhatsApp", WHATSAPP) }
        Prefs(app).apply { apiKey = "cle-de-test"; aiEnabled = true; aiUseScreenshots = false }
    }

    private val chat = GuideScreen(WHATSAPP, listOf(
        Spot("Paul", Zone(150, 90, 500, 190), pkg = WHATSAPP), Spot("Appel vidéo", Zone(700, 90, 800, 190), clickable = true, pkg = WHATSAPP),
        Spot("", Zone(820, 2200, 920, 2300), clickable = true, pkg = WHATSAPP), Spot("Envoyer", Zone(950, 2200, 1050, 2300), clickable = true, pkg = WHATSAPP)
    ), 1080, 2400)

    private fun ask(answer: String, screen: GuideScreen? = chat, goal: String = "envoyer une photo"): List<GuideStep> {
        val ai = GuideAi(app, Prefs(app), brain = { asked.add(it); answer })
        val route = ai.ask(GuidePlanner.Request(goal, screen))!!
        val until = System.currentTimeMillis() + 5000
        while (!route.closed && System.currentTimeMillis() < until) Thread.sleep(5)
        return route.steps()
    }

    @Test
    fun itsNumbersPointAtRealElements() {
        // « 3 » est l'icône sans nom de la liste envoyée
        assertEquals(chat.spots[2], ask("""{"route":[{"do":"tap","n":3,"say":"Touche le trombone."}]}""").single().spot)
        assertTrue(asked.last(), asked.last().contains("3 bouton sans nom bas droite"))
        assertEquals("nom et numéro d'accord", chat.spots[3], ask("""{"route":[{"do":"tap","n":4,"on":["Envoyer"]}]}""").single().spot)
        assertNull("le numéro contredit le nom : le nom gagne", ask("""{"route":[{"do":"tap","n":2,"on":["Galerie"]}]}""").single().spot)
        assertNull("numéro inventé", ask("""{"route":[{"do":"tap","n":44,"on":["Galerie"]}]}""").single().spot)
        // Un point sur l'image : seulement pour le premier geste, et sur un vrai bouton
        val two = ask("""{"route":[{"do":"tap","xy":[805,937],"say":"Touche l'icône."},{"do":"tap","xy":[805,937]}]}""")
        assertEquals(chat.spots[2], two[0].spot)
        assertNull(two[1].spot)
        assertNull("un point dans le vide", ask("""{"route":[{"do":"tap","xy":[10,500]}]}""").single().spot)
    }

    /** Un long courrier, et tout en bas ce qui ne doit pas partir : l'image de l'écran reste sur le téléphone. */
    @Test
    fun theWholeScreenIsReadBeforeItsPictureLeaves() {
        val ai = GuideAi(app, Prefs(app), brain = { "" })
        val letter = Spot("Bonjour Paul, il fait beau et nous allons à la mer. ".repeat(200), Zone(0, 300, 1080, 1500), pkg = WHATSAPP)
        assertTrue(letter.label.length > 9000)
        assertTrue(ai.harmless(GuideScreen(WHATSAPP, chat.spots + letter, 1080, 2400)))
        assertFalse(ai.harmless(GuideScreen(WHATSAPP, chat.spots + letter + Spot("Mon mot de passe est lavande", Zone(0, 1500, 1080, 1600), pkg = WHATSAPP), 1080, 2400)))
    }

    @Test
    fun whatTheAiIsTold() {
        val ai = GuideAi(app, Prefs(app), brain = { "" })
        val whatsApp = InstalledApps.of(app).all().first { it.pkg == WHATSAPP }
        val home = GuideScreen("com.android.launcher3", listOf(Spot("Chrome", Zone(0, 0, 100, 100), clickable = true)), 1080, 2400)
        ai.first("créer un groupe sur WhatsApp", home, whatsApp).run { assertNull("l'écran d'accueil ne sert plus", screen); assertTrue(situation, situation.contains("WhatsApp vient de s'ouvrir")) }
        assertNotNull("déjà dans l'appli : elle voit l'écran", ai.first("créer un groupe sur WhatsApp", chat, whatsApp).screen)
        ai.first("activer le mode avion", GuideScreen(app.packageName, emptyList(), 1080, 2400), null).run { assertNull(screen); assertTrue(situation, situation.contains("commence par open")) }
        ask("", screen = home, goal = "créer un groupe")
        assertTrue(asked.last(), listOf("Demande : « créer un groupe »", "Android", "Applications installées : ", "WhatsApp", "Donne tout le trajet").all { it in asked.last() })
    }

    /** Banque, santé, mot de passe : seule une IA du téléphone pourrait aider, et il n'y en a pas ici. */
    @Test
    fun privateMattersStayOnThePhone() {
        val ai = GuideAi(app, Prefs(app))
        assertNull(ai.ask(GuidePlanner.Request("faire un virement bancaire", null)))
        assertFalse("la suite non plus", ai.canSee(chat))
        val form = GuideScreen(WHATSAPP, chat.spots + Spot("Mot de passe", Zone(0, 600, 1080, 700), editable = true, password = true), 1080, 2400)
        assertFalse(GuideAi(app, Prefs(app)).canSee(form))
        assertTrue(GuideAi(app, Prefs(app)).canSee(chat))
        // Les menus des Paramètres ne montrent rien de secret
        val menu = GuideScreen("com.android.settings", listOf(Spot("Mots de passe et sécurité", Zone(0, 200, 1080, 340), clickable = true), Spot("Batterie", Zone(0, 400, 1080, 540), clickable = true)), 1080, 2400)
        assertTrue(GuideAi(app, Prefs(app)).canSee(menu))
    }

    @Test
    fun anUnreadableAnswerIsNotARoute() {
        assertTrue(ask("Désolé, je ne sais pas.").isEmpty())
        val ai = GuideAi(app, Prefs(app), brain = { throw IllegalStateException("pas de connexion internet") })
        val route = ai.ask(GuidePlanner.Request("envoyer une photo", null))!!
        val until = System.currentTimeMillis() + 5000
        while (!route.closed && System.currentTimeMillis() < until) Thread.sleep(5)
        assertEquals("pas de connexion internet", route.error)
    }

    private companion object { const val WHATSAPP = "com.whatsapp" }
}
