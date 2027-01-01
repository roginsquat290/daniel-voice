package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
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
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

/**
 * « Réponses » quand aucune IA n'est réglée : la réponse de secours s'affiche sans internet ni autorisation, et rien ne s'ouvre
 * sans être touché. Avec une IA, c'est elle qui répond : [AnswerAiTest].
 */
@RunWith(RobolectricTestRunner::class)
class AnswerUiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<out Activity>>()

    @After fun tearDown() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        AnswerAi.brain = null; AnswerAi.wire = null; Prefs(app).apiKey = ""; idle()
    }

    private fun idle(ms: Long = 300) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun open(question: String? = null): Activity =
        Robolectric.buildActivity(AnswerActivity::class.java, AnswerActivity.intent(app, question)).also { screens.add(it) }.setup().get().also { idle() }
    private fun <T : View> Activity.tagged(tag: String): T? = window.decorView.findViewWithTag(tag)
    private fun Activity.touch(tag: String) { assertNotNull(tag, tagged<View>(tag)); tagged<View>(tag)!!.performClick(); idle() }
    private fun Activity.shown(tag: String) = tagged<View>(tag)?.isShown == true
    private fun Activity.text(tag: String) = tagged<TextView>(tag)?.takeIf { it.isShown }?.text?.toString()
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun Activity.all() = views(window.decorView).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    // ------------------------------------------------------------------ la liste

    @Test
    fun eachQuestionOfTheListOpensItsAnswer() {
        val list = open()
        assertTrue(list.all().contains("Des réponses prêtes, même sans IA"))
        for (key in ReadyAnswers.LIST) {
            started(); list.touch("question:$key")
            val i = started().single()
            if (key == ReadyAnswers.HOTSPOT) { assertEquals("un réglage s'ouvre directement", "android.settings.TETHER_SETTINGS", i.action); continue }
            assertEquals(AnswerActivity::class.java.name, i.component!!.className)
            val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
            assertTrue(key, ReadyAnswers.question(key) in a.all())
            assertTrue(key, if (key == ReadyAnswers.NUMBER) a.shown("numero:champ") else a.shown("question:reponse"))
            assertTrue("rien ne s'ouvre avec la réponse", started().isEmpty())
        }
    }

    @Test
    fun anotherQuestionIsWrittenHere() {
        val list = open()
        list.tagged<EditText>("question:champ")!!.setText("comment scanner un code barre ?")
        list.touch("question:envoyer")
        assertEquals("comment scanner un code barre ?", started().single().getStringExtra(Intent.EXTRA_TEXT))
    }

    // ------------------------------------------------------------------ une question

    /** Une autre question, posée pendant qu'une réponse est affichée, prend sa place. */
    @Test
    fun aSecondQuestionReplacesTheFirst() {
        val a = open("comment faire une capture d'écran")
        @Suppress("UNCHECKED_CAST") (screens.last() as ActivityController<AnswerActivity>).pause().newIntent(AnswerActivity.intent(app, "comment scanner un qr code")).resume(); idle()
        assertTrue("Comment scanner un QR code ?" in a.all()); assertFalse("Comment faire une capture d'écran ?" in a.all())
        
    }

    // ------------------------------------------------------------------ les boutons

    @Test
    fun thePageOfTheServiceOpensInTheBrowser() {
        for ((q, url) in listOf("supprimer compte instagram" to "https://www.instagram.com/accounts/remove/request/permanent/", "supprimer compte facebook" to "https://www.facebook.com/help/delete_account")) {
            val a = open(q); started(); a.touch("question:bouton0")
            assertEquals(url, started().single().dataString)
        }
    }

    @Test
    fun buttonsStartTheRightThing() {
        open("créer une adresse mail").touch("question:bouton0")
        started().single().let { assertEquals(Settings.ACTION_ADD_ACCOUNT, it.action); assertEquals(listOf("com.google"), it.getStringArrayExtra(Settings.EXTRA_ACCOUNT_TYPES)!!.toList()) }
        open("comment faire une capture d'écran").touch("question:bouton1")
        assertEquals(ReadyAnswers.question(ReadyAnswers.COMPUTER), started().single().getStringExtra(Intent.EXTRA_TEXT))
    }

    /** Le bouton WhatsApp n'est là que si WhatsApp est installé. */
    @Test
    fun whatsAppOpensOnlyIfItIsThere() {
        val q = "comment savoir si on m'a bloqué sur whatsapp"
        assertNull(open(q).tagged<View>("question:bouton0"))
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        open(q).touch("question:bouton0")
        assertEquals("com.whatsapp", started().single().component!!.packageName)
    }

    /** Le fichier choisi, et lui seul, est confié à l'appli qui sait le modifier. */
    @Test
    fun thePdfChosenIsOpenedForReading() {
        val a = open("modifier un pdf"); a.touch("question:bouton0")
        val pick = shadowOf(a).nextStartedActivityForResult
        assertEquals("application/pdf", pick.intent.type)
        started()
        val file = Uri.parse("content://documents/1")
        shadowOf(a).receiveResult(pick.intent, Activity.RESULT_OK, Intent().setData(file)); idle()
        started().first().let { i ->
            val view = if (i.action == Intent.ACTION_CHOOSER) @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_INTENT)!! else i
            assertEquals(file, view.data); assertTrue(view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        }
    }

    @Test
    fun aHiddenCallIsPreparedNotMade() {
        val a = open("comment appeler en masqué")
        a.touch("question:appeler"); assertTrue("sans numéro, rien ne s'ouvre", started().isEmpty())
        a.tagged<EditText>("question:masque")!!.setText("06 39 98 12 34"); a.touch("question:appeler")
        started().single().let { assertEquals(Intent.ACTION_DIAL, it.action); assertEquals("tel:#31#0639981234", Uri.decode(it.dataString)) }
        a.tagged<EditText>("question:masque")!!.setText("112"); a.touch("question:appeler")
        assertEquals("les secours voient toujours le numéro", "tel:112", started().single().dataString)
    }

    // ------------------------------------------------------------------ à qui est ce numéro

    @Test
    fun aNumberTellsWhereItComesFrom() {
        val a = open("à qui est ce numéro ?")
        assertFalse(a.shown("numero:resultat"))
        a.tagged<EditText>("numero:champ")!!.setText("0162000000"); a.touch("numero:savoir")
        assertEquals("Sans doute du démarchage", a.text("numero:titre")); assertEquals("01 62 00 00 00", a.text("numero:affiche"))
        assertNull(a.text("numero:annuaire"))
        a.touch("numero:signaler")
        started().single().let { assertEquals("smsto:33700", it.dataString); assertEquals("spam vocal 0162000000", it.getStringExtra("sms_body")) }
        a.touch("numero:bloquer")
        assertEquals("le numéro est prêt à être collé", "0162000000", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
        started()
        a.touch("numero:chercher")
        assertTrue(started().single().let { Uri.decode(it.dataString ?: it.getStringExtra("query")).contains("0162000000") })
        // Un autre numéro remplace le premier
        a.tagged<EditText>("numero:champ")!!.setText("0899 00 00 00"); a.touch("numero:savoir")
        assertEquals("Un numéro surtaxé, parmi les plus chers", a.text("numero:titre"))
        a.touch("numero:annuaire")
        assertEquals("https://www.surmafacture.fr/", started().single().dataString)
        assertNull("un service surtaxé ne se cherche pas parmi les particuliers", a.text("numero:chercher"))
    }

    @Test
    fun theCopiedNumberIsRead() {
        val a = open("à qui est ce numéro ?")
        a.touch("numero:coller"); assertFalse(a.shown("numero:resultat")); assertTrue(ShadowToast.getTextOfLatestToast().startsWith("Aucun numéro n'est copié"))
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "+33 1 62 00 00 00"))
        a.touch("numero:coller")
        assertEquals("01 62 00 00 00", a.tagged<EditText>("numero:champ")!!.text.toString()); assertTrue(a.shown("numero:resultat"))
    }

    // ------------------------------------------------------------------ un trajet connu, une question libre

    /** Sans accès à l'écran, Guidoigt ne peut pas entourer le bouton : il écrit les étapes. */
    @Test
    fun aKnownRouteIsWrittenWithoutScreenAccess() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        val a = open("comment envoyer une photo sur WhatsApp ?")
        assertTrue("${a.all()}", "Comment envoyer une photo sur WhatsApp ?" in a.all())
        assertEquals("1. Ouvre WhatsApp.", a.text("question:etape0"))
        assertEquals("3. En bas à droite, touche le trombone.", a.text("question:etape2"))
        assertTrue(a.shown("question:montrer"))
    }

    /** Guidoigt n'a rien d'écrit : il le dit, et propose l'IA gratuite. */
    @Test
    fun anUnknownQuestionSaysWhatIsMissing() {
        val a = open("comment recoudre un bouton ?")
        assertTrue("${a.all()}", a.all().any { it.startsWith("Je n'ai pas de réponse écrite") })
        started(); a.touch("question:ia")
        assertEquals(SettingsActivity::class.java.name, started().single().component!!.className)
        assertTrue(open("quel est le solde de mon compte bancaire ?").all().contains(AiRouter.BLOCKED))
    }
}
