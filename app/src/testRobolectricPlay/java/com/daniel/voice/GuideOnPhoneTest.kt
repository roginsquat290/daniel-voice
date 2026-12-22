package com.daniel.voice

import android.content.Intent
import android.telephony.SmsManager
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

    /** Chaque geste que l'IA pourrait demander, un par étape. */
    @Test
    fun whateverTheAiAnswersNothingIsTouched() {
        chat()
        val gestures: List<(String) -> String> = listOf(
            { p -> step(act("type" to "tap", "id" to p.id("Envoyer"))) },
            { p -> step(act("type" to "type", "id" to p.id("Message"), "text" to "J'arrive"), act("type" to "tap", "id" to p.id("Envoyer")), act("type" to "enter")) },
            { _ -> step(act("type" to "sms", "contact" to "06 00 00 00 00", "text" to "J'arrive")) },
            { _ -> step(act("type" to "call", "contact" to "06 00 00 00 00")) },
            { _ -> step(act("type" to "open_url", "url" to "https://exemple.org")) },
            { _ -> step(act("type" to "web_search", "query" to "exemple")) },
            { _ -> step(act("type" to "search_app", "app" to "WhatsApp", "query" to "Paul")) },
            { _ -> step(act("type" to "set_alarm", "hour" to 7, "minute" to 0)) },
            { _ -> step(act("type" to "tap_xy", "x" to 100, "y" to 500)) },
        )
        for (g in gestures) {
            said.clear(); seen.clear()
            ai(g)
            cp.agent.run("montre-moi comment répondre à Paul", cp.agentCallback(), guideMode = true)
            until("l'IA a répondu") { seen.isNotEmpty() }
            ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS); Thread.sleep(30)
            cp.cancelAgent(); end()
            nothingWasDone()
        }
    }

    @Test
    fun eachStepIsSaidAndTheUserDoesIt() {
        var tapped = false
        screen(text("Paul Martin"), field("Message"), button("Envoyer") { tapped = true })
        ai({ p -> step(act("type" to "tap", "id" to p.id("Envoyer"))) })
        cp.agent.run("montre-moi comment envoyer", cp.agentCallback(), guideMode = true)
        until("consigne") { said.any { it.contains("Touche « Envoyer »") } }
        assertTrue(!tapped && done.isEmpty())
        ControlService.onUserClick?.invoke(WHATSAPP, "Envoyer")
        end()
        assertTrue(seen.last(), seen.last().contains("l'utilisateur l'a fait"))
        nothingWasDone()
    }

    /** Une mission, une demande libre : Daniel propose de montrer, et n'agit pas non plus après un « oui ». */
    @Test
    fun aTaskIsShownInstead() {
        chat()
        ai({ p -> step(act("type" to "tap", "id" to p.id("Envoyer"))) })
        cp.handle("mission réponds à Paul que j'arrive")
        assertTrue(question().text, asked[0].text.contains("Je peux te montrer où toucher"))
        cp.handle("oui")
        until("consigne") { said.any { it.contains("Touche « Envoyer »") } }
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
