package com.daniel.voice

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** « Vérifier un message » : partagé, sélectionné, collé, ou écrit à Daniel. Sans aucune autorisation ni service démarré. */
@RunWith(RobolectricTestRunner::class)
class ScamCheckUiTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<out Activity>>()
    private val fake = "Votre colis est retenu. Payez 1,99 euro sur www.suivi-paquet.com/fr"

    @After fun tearDown() { screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }; Replies.dismiss() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun open(i: Intent): Activity =
        Robolectric.buildActivity(ScamActivity::class.java, i.setClass(app, ScamActivity::class.java)).also { screens.add(it) }.setup().get().also { idle() }
    private fun <T : View> Activity.tagged(tag: String): T? = window.decorView.findViewWithTag(tag)
    private fun Activity.text(tag: String) = tagged<TextView>(tag)?.takeIf { it.isShown }?.text?.toString()

    @Test
    fun aSharedMessageIsCheckedAtOnce() {
        val a = open(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fake))
        assertEquals("Prudence, vérifie avant d'agir", a.text("verif:titre"))
        assertTrue(a.text("verif:raisons")!!, a.text("verif:raisons")!!.contains("Il demande de payer en passant par un lien"))
        assertTrue(a.text("verif:conseil")!!.startsWith("N'ouvre pas le lien et ne rappelle pas ce numéro."))
        a.tagged<View>("verif:signaler")!!.performClick(); idle()
        val i = shadowOf(app).nextStartedActivity
        assertEquals("smsto:33700", i.dataString); assertEquals("transféré tel quel", fake, i.getStringExtra("sms_body"))
    }

    @Test
    fun selectedTextAndSecondMessageAreChecked() {
        val a = open(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, "Coucou maman, mon téléphone est cassé, c'est mon nouveau numéro"))
        assertEquals("Attention, ça ressemble fort à une arnaque", a.text("verif:titre"))
        assertTrue(a.text("verif:conseil")!!.startsWith("Appelle ton proche sur le numéro que tu connais"))
        (a as ScamActivity).let { screens.last().newIntent(Intent(app, ScamActivity::class.java).putExtra(Intent.EXTRA_TEXT, "On mange à midi ?")); idle() }
        assertEquals("Je n'ai rien reconnu de suspect", a.text("verif:titre"))
        assertTrue(a.text("verif:conseil")!!.startsWith("Ça ne prouve pas que le message est sûr"))
        assertNull("rien à signaler", a.text("verif:signaler"))
    }

    @Test
    fun pasteFillsAndChecks() {
        val a = open(Intent())
        assertFalse(a.tagged<View>("verif_resultat")!!.isShown)
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", fake))
        a.tagged<View>("verif:coller")!!.performClick(); idle()
        assertEquals(fake, a.tagged<EditText>("verif:champ")!!.text.toString())
        assertEquals("Prudence, vérifie avant d'agir", a.text("verif:titre"))
        a.tagged<View>("verif:aide")!!.performClick()
        assertEquals("tel:0805805817", shadowOf(app).nextStartedActivity.dataString)
    }

    /** Une image piégée qui désigne un fichier de Daniel, ou un chemin de fichier, n'est pas ouverte. */
    @Test
    fun onlyImagesGivenByOtherAppsAreRead() {
        listOf("file:///data/data/com.daniel.voice/shared_prefs/daniel.xml", "content://${app.packageName}.files/x.jpg").forEach { u ->
            val a = open(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, Uri.parse(u)))
            assertFalse(u, a.tagged<View>("verif_resultat")!!.isShown)
        }
    }

    /** Coller un SMS louche dans « Écrire à Daniel » le fait vérifier. Il n'est jamais pris pour une demande. */
    @Test
    fun aMessagePastedInTheHomeFieldIsCheckedNotObeyed() {
        listOf(
            fake to fake,
            "C'est une arnaque ? Bonjour, votre livreur est passé. Reprogrammez : https://colis-suivi.top/a" to "Bonjour, votre livreur est passé. Reprogrammez : https://colis-suivi.top/a",
        ).forEach { (typed, message) ->
            VoiceService.typed(app, typed); idle()
            val i = shadowOf(app).nextStartedActivity
            assertNotNull(typed, i)
            assertEquals(ScamActivity::class.java.name, i.component!!.className)
            assertEquals(message, i.getStringExtra(Intent.EXTRA_TEXT))
            assertNull("rien d'autre ne s'ouvre", shadowOf(app).nextStartedActivity)
        }
    }

    @Test
    fun withoutScreenAccessDanielOffersToPaste() {
        VoiceService.typed(app, "est-ce que c'est une arnaque ?"); idle()
        assertEquals(ScamActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        VoiceService.typed(app, "je me suis fait arnaquer"); idle()
        assertTrue(shadowOf(app).nextStartedActivity.getBooleanExtra("victime", false))
    }
}
