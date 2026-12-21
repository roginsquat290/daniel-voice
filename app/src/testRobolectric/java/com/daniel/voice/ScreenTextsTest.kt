package com.daniel.voice

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** Guide et champs d'écriture : rien de vide, rien de coupé, et chaque exemple à toucher est compris. */
@RunWith(RobolectricTestRunner::class)
class ScreenTextsTest {

    private fun all(v: View): List<View> =
        listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    @Test
    fun guideHasABackButtonAndNoEmptyText() {
        val a = Robolectric.buildActivity(GuideActivity::class.java).setup().get()
        val views = all(a.window.decorView.findViewById(android.R.id.content))
        val texts = views.filterIsInstance<TextView>().filter { it !is EditText && it.visibility == View.VISIBLE }
        assertTrue("texte vide dans le guide", texts.none { it.text.isBlank() })
        assertNotNull(views.firstOrNull { it.contentDescription == "Retour" })
        views.first { it.contentDescription == "Retour" }.performClick()
        assertTrue(a.isFinishing)
    }

    @Test
    fun everySectionHasAnIntroduction() {
        Features.sections.forEach { assertTrue(it.title, it.intro.isNotBlank()) }
    }

    @Test
    fun writingFieldsWrapAndKeepTheSendKey() {
        val a = Robolectric.buildActivity(TasksHubActivity::class.java).setup().get()
        val field = a.window.decorView.findViewWithTag<EditText>("taches_automatisations:champ")
        assertEquals("Ex. : quand je branche mon casque, mets de la musique", field.hint.toString())
        assertEquals(3, field.maxLines)
        assertFalse(field.isHorizontallyScrollable)
        assertEquals(EditorInfo.IME_ACTION_SEND, field.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertEquals(0, field.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    }

    @Test
    fun everyGuideExampleIsUnderstood() {
        val app: Application = ApplicationProvider.getApplicationContext()
        val said = mutableListOf<String>()
        val cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() {}
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) {}
        })
        // Valables seulement pendant une action en cours, ou avec une application installée sur le téléphone
        val contextual = setOf("stop", "annule", "c'est fini", "ouvre WhatsApp", "notifications de WhatsApp", "autorisations de Maps")
        val missed = mutableListOf<String>()
        Features.sections.flatMap { it.items }.flatMap { it.examples }
            .map { it.removePrefix("!").trim() }
            .filter { it !in contextual && !it.contains('…') }
            .forEach { phrase ->
                said.clear()
                cp.handle(phrase) { missed.add(phrase) }
                ShadowLooper.idleMainLooper()
                if (said.any { it.startsWith("Erreur") }) missed.add("$phrase (${said.first()})")
            }
        assertEquals(emptyList<String>(), missed)
    }
}
