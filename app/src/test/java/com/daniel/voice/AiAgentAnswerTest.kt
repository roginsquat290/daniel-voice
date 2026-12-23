package com.daniel.voice

import com.daniel.voice.AiAgent.Companion.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Réponses aux questions de l'IA (ask_user) et gestes montrés en guidage. */
class AiAgentAnswerTest {

    @Test
    fun onlyAClearYesIsAnAgreement() {
        listOf("oui", "Oui !", "ouais", "OK", "d'accord", "vas-y", "Oui, envoie-le", "bien sûr", "c'est bon").forEach {
            assertEquals(it, Answer.YES, AiAgent.classifyAnswer(it))
        }
        listOf("non", "Non merci", "surtout pas", "je ne sais pas", "pas maintenant", "annule", "stop").forEach {
            assertEquals(it, Answer.NO, AiAgent.classifyAnswer(it))
        }
        listOf("oui mais attends", "ok non", "oui sauf à Paul", "peut-être", "Paul Martin", "", null).forEach {
            assertEquals(it.toString(), Answer.OTHER, AiAgent.classifyAnswer(it))
        }
    }

    @Test
    fun resultSaysRefusalUnlessClearYes() {
        assertTrue(AiAgent.askResult("oui").contains("accord"))
        assertFalse(AiAgent.askResult("oui").contains("refus"))
        listOf("non", "oui mais attends", "peut-être", "", null).forEach {
            assertTrue(it.toString(), AiAgent.askResult(it).contains("refus") && AiAgent.askResult(it).contains("ne fais pas cette action"))
        }
        assertTrue(AiAgent.SYSTEM_PROMPT.contains("dernière action de l'étape"))
    }

    @Test
    fun guideShowsGesturesAndLetsDanielTypeOrWait() {
        listOf("tap", "tap_xy", "long_press", "scroll", "swipe", "back", "home", "open_app", "enter").forEach {
            assertTrue(it, AiAgent.guideShows(it, aiActs = true)); assertTrue(it, AiAgent.guideShows(it, aiActs = false))
        }
        listOf("type", "clear", "wait", "sms", "call", "read_screen").forEach { assertFalse(it, AiAgent.guideShows(it, aiActs = true)) }
        // Édition Google Play : Daniel n'écrit pas non plus, il montre où écrire
        listOf("type", "clear", "recents", "notifications", "quick_settings").forEach { assertTrue(it, AiAgent.guideShows(it, aiActs = false)) }
        listOf("wait", "sms", "call", "open_url", "read_screen").forEach { assertFalse(it, AiAgent.guideShows(it, aiActs = false)) }
    }
}
