package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.view.accessibility.AccessibilityEvent
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Édition Google Play : rien n'est lu à l'écran avant un accord donné dans Guidoigt, et une réponse de l'IA se signale. */
@RunWith(RobolectricTestRunner::class)
class ConsentUiTest : Screens() {

    /** Activé directement dans les réglages d'Android : le service ne lit rien tant que l'accord n'est pas donné ici. */
    @Test
    fun screenAccessWaitsForConsent() {
        prefs.accessConsent = false
        Automations.add(app, Automations.parse("quand paul m ecrit, previens moi")!!)
        val said = mutableListOf<String>(); Say.heard = { said += it }
        val service = Robolectric.buildService(ControlService::class.java).create().get()
        ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        assertNull(ControlService.instance)
        assertEquals(ConsentActivity::class.java.name, started().last().component!!.className)
        val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED).apply { packageName = "com.whatsapp"; text.add("Paul : coucou") }
        service.onAccessibilityEvent(e); idle()
        assertEquals(emptyList<String>(), said); assertNull(ControlService.instance)
        val refused = launch(ConsentActivity::class.java); refused.touch("accord:non")
        assertFalse(prefs.accessConsent); assertTrue(refused.isFinishing)
        launch(ConsentActivity::class.java).touch("accord:oui")
        assertTrue(prefs.accessConsent)
        service.onAccessibilityEvent(e); idle()
        assertNotNull(ControlService.instance); assertEquals(listOf("Paul t'a écrit."), said)
        service.onDestroy(); Say.heard = null
    }

    @Test
    fun consentComesBeforeTheAndroidSetting() {
        prefs.accessConsent = false; prefs.lastUpdateCheck = System.currentTimeMillis()
        val a = launch(MainActivity::class.java); started(); a.touch("accueil:activer")
        assertEquals(ConsentActivity::class.java.name, started().single().component!!.className)
    }

    @Test
    fun consentCanBeWithdrawn() {
        prefs.accessConsent = true
        launch(SettingsActivity::class.java).touch("param:retirer")
        assertFalse(prefs.accessConsent)
    }

    /** La réponse de l'IA se signale juste en dessous, étapes comprises. Celle de Guidoigt n'a pas ce lien. */
    @Test
    fun anAiAnswerCanBeReported() {
        val question = AnswerActivity.intent(app, "comment faire une capture d'écran")
        assertNull(launch(AnswerActivity::class.java, question).tagged<View>("question:signaler"))
        prefs.apiKey = "cle-d-essai"
        AnswerAi.wire = { _, _, _, write -> write("Appuie sur Marche et Volume moins.\n1. Appuie.\n2. Relâche.") }
        try {
            val a = launch(AnswerActivity::class.java, question)
            repeat(200) { if (a.tagged<View>("question:signaler") == null) { Thread.sleep(5); idle(20) } }
            started(); a.touch("question:signaler")
            val i = started().single()
            assertEquals(AiReportActivity::class.java.name, i.component!!.className)
            val r = launch(AiReportActivity::class.java, i)
            assertEquals("Appuie sur Marche et Volume moins.\n\nAppuie.\n\nRelâche.", r.tagged<EditText>("signaler:texte")!!.text.toString())
            assertEquals("entry.1=Guidoigt+2.0%0ARaison+%3A+Fausse%0A%0AA+%26+B", AiReportActivity.body("entry.1", "Fausse", "A & B", "2.0"))
        } finally { AnswerAi.wire = null; prefs.apiKey = "" }
    }
}
