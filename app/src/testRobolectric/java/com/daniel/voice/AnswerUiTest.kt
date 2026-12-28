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
 * « Questions fréquentes » quand aucune IA n'est réglée : la réponse de secours s'affiche sans internet ni autorisation, et rien ne s'ouvre
 * sans être touché. Avec une IA, c'est elle qui répond : [AnswerAiTest].
 */
@RunWith(RobolectricTestRunner::class)
class AnswerUiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<out Activity>>()

    @Before fun setUp() { Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }; Replies.dismiss(); shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS) }

    @After fun tearDown() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        Questions.current?.let { Questions.close(it.id) }
        AiText.brain = null; AnswerAi.wire = null; Prefs(app).apiKey = ""
        Replies.dismiss(); idle()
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
    /** Dit ou écrit à Daniel ; ce qui s'ouvre. */
    private fun ask(text: String): Intent? { started(); VoiceService.typed(app, text); idle(1500); return started().firstOrNull() }
    private fun reply() = Replies.current?.text.orEmpty()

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
        assertEquals("comment scanner un code barre", started().single().getStringExtra(Intent.EXTRA_TEXT)!!.trimEnd(' ', '?'))
    }

    // ------------------------------------------------------------------ une question dite ou écrite

    @Test
    fun theAnswerIsShownAndSaidAtOnce() {
        val i = ask("Comment faire une capture d'écran ?")!!
        assertEquals(AnswerActivity::class.java.name, i.component!!.className)
        assertEquals("Appuie en même temps sur le bouton Marche et sur Volume moins.", reply())
        val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(a.all().contains("Comment faire une capture d'écran ?"))
        assertFalse("ce que l'écran dit déjà n'est pas répété en bas", a.shown("reponse"))
        // Une autre réponse, elle, s'affiche
        Replies.say("Il est midi."); idle()
        assertTrue(a.shown("reponse"))
    }

    @Test
    fun aQuestionIsAnsweredWithoutAnyPermissionOrAi() {
        for ((q, start) in listOf(
            "comment scanner un qr code" to "Ouvre l'appareil photo", "comment appeler en masqué" to "Compose dièse, 31, dièse", "comment savoir si on m'a bloqué sur WhatsApp" to "WhatsApp ne le dit jamais",
            "comment supprimer un compte instagram" to "Ouvre la page de suppression d'Instagram", "comment modifier un pdf" to "Ouvre-le avec Google Drive", "à qui est ce numéro ?" to "Écris le numéro ici",
            "à qui est le 01 62 00 00 00" to "Sans doute du démarchage."
        )) {
            assertEquals(q, AnswerActivity::class.java.name, ask(q)?.component?.className)
            assertTrue("$q : ${reply()}", reply().startsWith(start))
        }
        assertEquals("android.settings.TETHER_SETTINGS", ask("comment partager ma connexion internet ?")!!.action)
        assertTrue(reply(), reply().startsWith("Voici le partage de connexion."))
        assertEquals(AnswerActivity::class.java.name, ask("questions fréquentes")!!.component!!.className)
    }

    /** « Fais une capture d'écran » demande de la faire. Sans accès à l'écran, Daniel dit pourquoi il ne peut pas, et comment la faire. */
    @Test
    fun anOrderDanielCannotDoIsExplained() {
        assertEquals(AnswerActivity::class.java.name, ask("fais une capture d'écran")!!.component!!.className)
        assertTrue(reply(), reply().startsWith("Pour la faire à ta place, il me faut le contrôle de l'écran.") && reply().contains("Volume moins"))
        assertEquals(ViewerActivity::class.java.name, ask("scanne ce QR code")!!.component!!.className)
    }

    /** Ce que Daniel ne sait pas : il propose de chercher, et rien ne part avant le « oui ». */
    @Test
    fun theWebIsOnlySearchedAfterAYes() {
        assertNull(ask("comment recoudre un bouton"))
        assertEquals("Je n'ai pas cette réponse. Je la cherche sur Internet ?", reply())
        VoiceService.typed(app, "oui"); idle()
        assertTrue(started().single().let { (it.dataString ?: it.getStringExtra("query")).orEmpty().contains("recoudre") })
        assertNull(ask("comment recoudre un bouton")); VoiceService.typed(app, "non"); idle()
        assertTrue(started().isEmpty())
        assertNull(ask("blablabla zorglub")); assertTrue(reply(), reply().startsWith("Je n'ai pas compris"))
    }

    /** Avec une IA, « comment… ? » reçoit sa réponse, dans les deux éditions : Daniel ne se met pas à faire les gestes. */
    @Test
    fun anAiAnswersTheOtherQuestions() {
        val asked = mutableListOf<Pair<String, String>>()
        Prefs(app).apiKey = "cle-d-essai"
        AiText.brain = { system, prompt -> asked.add(system to prompt); "Passe le fil dans un trou, puis dans l'autre." }
        assertNull(ask("comment recoudre un bouton ?"))
        repeat(100) { if (!reply().startsWith("Passe")) { Thread.sleep(20); idle() } }
        assertEquals("Passe le fil dans un trou, puis dans l'autre.", reply())
        assertTrue("une réponse d'IA peut être signalée", Replies.current!!.ai)
        assertEquals("comment recoudre un bouton", asked.single().second)
        assertTrue("sans accès à l'écran, l'IA dit les étapes", asked.single().first.contains("dis les étapes dans l'ordre"))
        assertTrue(started().isEmpty())
        // Une question dont Daniel a une réponse de secours va aussi à l'IA
        ask("comment faire une capture d'écran ?")
        repeat(100) { if (asked.size < 2) { Thread.sleep(20); idle() } }
        assertTrue(asked[1].second.startsWith("comment faire une capture d'écran"))
    }

    @Test
    fun theCallListOpensInThePhoneApp() {
        for (q in listOf("qui m'a appelé ?", "mes appels manqués", "montre-moi mes derniers appels", "est-ce que j'ai un appel en absence ?")) {
            assertEquals(q, "vnd.android.cursor.dir/calls", ask(q)?.type)
            assertTrue(reply(), reply().startsWith("Voici tes derniers appels."))
        }
        // Internet ne sait rien de ce que contient le téléphone
        assertNull(ask("quels sont mes derniers messages")); assertTrue(reply(), reply().startsWith("Je n'ai pas compris"))
    }

    @Test
    fun aGreetingGetsAShortAnswer() {
        for (q in listOf("comment vas-tu ?", "ça va ?", "comment ça va")) { assertNull(ask(q)); assertTrue(reply(), reply().startsWith("Très bien, merci.")) }
        assertNull(ask("comment tu t'appelles ?")); assertTrue(reply(), reply().startsWith("Je m'appelle Daniel."))
    }

    /** Une autre question, posée pendant qu'une réponse est affichée, prend sa place. */
    @Test
    fun aSecondQuestionReplacesTheFirst() {
        val a = open("comment faire une capture d'écran")
        @Suppress("UNCHECKED_CAST") (screens.last() as ActivityController<AnswerActivity>).pause().newIntent(AnswerActivity.intent(app, "comment scanner un qr code")).resume(); idle()
        assertTrue("Comment scanner un QR code ?" in a.all()); assertFalse("Comment faire une capture d'écran ?" in a.all())
        a.touch("question:bouton0"); assertEquals("qr", started().single().getStringExtra(ViewerActivity.EXTRA_MODE))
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
        open("comment scanner un qr code").touch("question:bouton0")
        assertEquals("qr", started().single().getStringExtra(ViewerActivity.EXTRA_MODE))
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

    /** Son nom dans les contacts, seulement si l'accès est déjà donné : cette page ne le demande pas. */
    @Test
    fun aKnownNumberShowsItsName() {
        assertEquals("Un téléphone portable français", open("à qui est le 06 00 00 00 03").text("numero:titre"))
        Robolectric.setupContentProvider(TypedCommandsUiTest.FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val a = open("à qui est le 06 00 00 00 03")
        assertEquals("C'est Marie", a.text("numero:titre")); assertNull(a.text("numero:signaler"))
        a.touch("numero:appeler"); assertEquals("tel:0600000003", started().single().dataString)
    }

    @Test
    fun aNumberSharedFromAnotherAppIsNotCheckedAsAMessage() {
        Robolectric.buildActivity(ScamActivity::class.java, Intent(app, ScamActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "01 62 00 00 00")).also { screens.add(it) }.setup()
        assertEquals(AnswerActivity::class.java.name, started().single().component!!.className)
    }

    // ------------------------------------------------------------------ appeler en masqué, à la voix

    @Test
    fun aHiddenCallToAContact() {
        Robolectric.setupContentProvider(TypedCommandsUiTest.FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        for (p in listOf("appelle Marie en masqué", "appelle Marie en numéro masqué", "appelle Marie sans montrer mon numéro")) {
            val i = ask(p)!!
            assertEquals(p, "tel:#31#0600000003", Uri.decode(i.dataString)); assertEquals("J'appelle Marie, sans montrer ton numéro.", reply())
        }
        assertEquals("tel:0600000003", ask("appelle Marie")!!.dataString)
        for (p in listOf("appelle les pompiers en masqué", "appelle le 18 en masqué")) assertEquals(p, "tel:18", ask(p)!!.dataString)
        assertEquals("tel:#31#0639981234", Uri.decode(ask("appelle le 06 39 98 12 34 en masqué")!!.dataString))
    }

    // ------------------------------------------------------------------ un trajet connu, écrit

    /** Sans accès à l'écran, Daniel ne peut pas entourer le bouton : il écrit les étapes. */
    @Test
    fun aKnownRouteIsWrittenWithoutScreenAccess() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        for (q in listOf("comment envoyer une photo sur WhatsApp ?", "montre-moi comment envoyer une photo sur WhatsApp")) {
            val i = ask(q)!!
            assertEquals(q, AnswerActivity::class.java.name, i.component!!.className); assertEquals("Voici les étapes.", reply())
            val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
            assertTrue("${a.all()}", "Comment envoyer une photo sur WhatsApp ?" in a.all())
            assertEquals("1. Ouvre WhatsApp.", a.text("question:etape0"))
            assertEquals("3. En bas à droite, touche le trombone.", a.text("question:etape2"))
            started(); a.touch("question:montrer")
        }
    }
}
