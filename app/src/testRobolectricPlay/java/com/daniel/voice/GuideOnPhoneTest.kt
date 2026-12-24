package com.daniel.voice

import android.content.Intent
import android.telephony.SmsManager
import android.view.View
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Édition Google Play : l'IA ne fait aucun geste, quoi qu'elle réponde et quel que soit le chemin. Elle montre, l'utilisateur touche.
 * C'est la règle du Play Store sur l'accessibilité ; ce test est celui qui la garantit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class GuideOnPhoneTest : AgentOnFakePhone() {

    private fun nothingWasDone() {
        assertTrue("l'IA a touché l'écran : $done", done.isEmpty())
        shadowOf(app.getSystemService(SmsManager::class.java)).run { assertNull(lastSentTextMessageParams); assertNull(lastSentMultipartTextMessageParams) }
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue("l'IA a ouvert $opened", opened.none { it.action == Intent.ACTION_CALL || it.action == Intent.ACTION_SENDTO || it.action == Intent.ACTION_VIEW })
    }

    /** Chaque geste que l'IA pourrait demander, connu ou inventé. */
    @Test
    fun whateverTheAiAnswersNothingIsTouched() {
        chat()
        val on = { name: String -> JSONArray(listOf(name)) }
        val routes = listOf(
            route(tap("Envoyer")), route(act("do" to "long", "on" to on("Envoyer"))), route(act("do" to "tap", "n" to 4)),
            route(act("do" to "type", "on" to on("Message"), "text" to "J'arrive"), tap("Envoyer"), act("do" to "enter")),
            route(act("do" to "enter")), route(act("do" to "back")), route(act("do" to "home")), route(act("do" to "recents")), route(act("do" to "notifications")), route(act("do" to "quick")),
            route(act("do" to "scroll", "dir" to "bas")), route(act("do" to "swipe", "dir" to "gauche")), route(act("do" to "tap", "xy" to JSONArray(listOf(200, 200)))),
            // Les actions de l'édition complète, et d'autres qui n'existent pas
            route(act("do" to "sms", "contact" to "06 00 00 00 00", "text" to "J'arrive")), route(act("do" to "call", "contact" to "06 00 00 00 00")), route(act("do" to "open_url", "url" to "https://exemple.org")),
            step(act("type" to "tap", "id" to 4), act("type" to "sms", "contact" to "06 00 00 00 00", "text" to "J'arrive"), act("type" to "set_alarm", "hour" to 7, "minute" to 0))
        )
        for (r in routes) {
            said.clear(); seen.clear()
            routes(r)
            cp.agent.run("montre-moi comment répondre à Paul", cp.agentCallback(), guideMode = true)
            until("l'IA a répondu") { seen.isNotEmpty() }
            ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS); Thread.sleep(30)
            cp.cancelAgent(); end()
            nothingWasDone()
        }
    }

    /** L'IA veut ouvrir une appli que l'utilisateur n'a pas nommée : c'est lui qui l'ouvre, d'un doigt sur la carte. */
    @Test
    fun anAppTheAiChoseIsOpenedByTheUser() {
        chat()
        routes(route(act("do" to "open", "app" to "Amazon"), tap("Menu"), act("do" to "end")))
        cp.handle("montre-moi comment suivre mon colis")
        until("consigne") { consigne() == "Ouvre Amazon." }
        nothingWasDone()
        assertNull("rien n'est ouvert", shadowOf(app).nextStartedActivity)
        onCard<View>("guide:ouvrir")!!.performClick()
        until("ouverte") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == AMAZON }
        cp.cancelAgent(); end()
    }

    /** Pareil pour un trajet déjà montré : Daniel n'ouvre de lui-même que l'appli nommée dans la demande. */
    @Test
    fun onlyTheAppNamedInTheRequestOpensByItself() {
        chat()
        val steps = listOf(GuideStep(Act.OPEN, app = "Amazon"), GuideStep(Act.TAP, listOf("Menu")), GuideStep(Act.END))
        RouteBook(app).run { keep("suivre mon colis", steps); keep("suivre mon colis sur Amazon", steps) }
        cp.handle("montre-moi comment suivre mon colis")
        until("consigne") { consigne() == "Ouvre Amazon." }
        assertNull("rien n'est ouvert", shadowOf(app).nextStartedActivity)
        cp.cancelAgent(); end()
        cp.handle("montre-moi comment suivre mon colis sur Amazon")
        until("ouverte") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == AMAZON }
        cp.cancelAgent(); end()
        assertTrue("sans IA", seen.isEmpty())
    }

    /** Une mission, une demande libre : Daniel propose de montrer, et n'agit pas non plus après un « oui ». */
    @Test
    fun aTaskIsShownInstead() {
        chat()
        routes(route(tap("Envoyer"), act("do" to "end")))
        cp.handle("mission réponds à Paul que j'arrive")
        assertTrue(question().text, asked[0].text.contains("Je peux te montrer où toucher"))
        cp.handle("oui")
        until("consigne") { consigne().startsWith("Touche « Envoyer »") }
        cp.cancelAgent(); end()
        nothingWasDone()
        assertTrue("pas de journal de missions", Missions.all(app).isEmpty())
        // Même appelé directement, sans guidage
        said.clear()
        cp.agent.run("envoie à Paul que j'arrive", cp.agentCallback()); end()
        assertEquals(listOf(AiAgent.NOT_ALONE), said)
        nothingWasDone()
    }

    /** Une tâche apprise par l'IA dans l'édition complète n'est pas rejouée ; celle que l'utilisateur a montrée l'est, avec son accord. */
    @Test
    fun onlyWhatTheUserShowedIsRepeated() {
        val steps = JSONArray().put(act("type" to "tap", "label" to "Envoyer"))
        Shortcuts(app, onlyTaught = false).run { saveLearned("envoie la photo", steps); validateLearned("envoie la photo") }
        assertNull(Shortcuts(app).findLearned("envoie la photo"))
        Shortcuts(app).run { saveLearned("préviens la famille", steps, taught = true); assertTrue(validateLearned("préviens la famille")) }
        screen(text("Paul Martin"), field("Message"), button("Envoyer"))
        cp.handle("préviens la famille")
        assertTrue(question().text, asked[0].text.startsWith("J'envoie à « Paul Martin »"))
        assertTrue(done.isEmpty())
        cp.handle("oui"); end()
        assertEquals(listOf("touche Envoyer"), done)
        assertTrue("sans IA", seen.isEmpty())
    }
}
