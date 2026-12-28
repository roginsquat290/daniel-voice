package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Tout au doigt et à l'écrit, sans micro : la demande se fait, la réponse s'affiche, et on y répond en touchant l'écran. */
@RunWith(RobolectricTestRunner::class)
class TypedCommandsUiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }   // bulles d'aide déjà vues : elles prendraient le focus
        Missions.clear(app)
        Replies.dismiss()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
    }

    private val screens = mutableListOf<ActivityController<out Activity>>()

    @After fun tearDown() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        Questions.current?.let { Questions.close(it.id) }
        Replies.dismiss()
        idle()
    }

    private fun idle(ms: Long = 300) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun open(): ActivityController<MainActivity> = Robolectric.buildActivity(MainActivity::class.java).also { screens.add(it); it.setup(); idle() }
    private fun home() = open().get()
    private fun <T : View> Activity.tagged(tag: String): T? = window.decorView.findViewWithTag(tag)
    private fun Activity.write(text: String, row: String = "accueil_ecrire") {
        tagged<EditText>("$row:champ")!!.setText(text)
        tagged<View>("$row:envoyer")!!.performClick(); idle()
    }
    private fun Activity.reply() = tagged<TextView>("reponse:texte")?.text?.toString()
    private fun Activity.touch(tag: String) { assertNotNull(tag, tagged<View>(tag)); tagged<View>(tag)!!.performClick(); idle() }
    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    @Test
    fun aWrittenRequestIsDoneWithoutTheMicrophone() {
        val a = home()
        a.write("quelle heure est-il")
        assertTrue("${a.reply()}", a.reply()!!.startsWith("Il est"))
        assertEquals("le champ est vidé", "", a.tagged<EditText>("accueil_ecrire:champ")!!.text.toString())
        assertNull("rien n'est mis à l'écoute", shadowOf(app).nextStartedService)
        assertNull("Android ne demande pas le micro", shadowOf(a).lastRequestedPermission)
        assertEquals("elle est dans l'historique", "quelle heure est-il", synchronized(VoiceService.history) { VoiceService.history.first() })
        a.touch("reponse:fermer")
        assertNull(a.reply())
    }

    @Test
    fun yesAndNoAreButtons() {
        assumeTrue("l'édition play ouvre l'appli de messages", Edition.DIRECT_SMS)
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        val a = home(); started()
        a.write("envoie un SMS au 06 00 00 00 00 disant j'arrive")
        assertEquals("J'envoie ce SMS à 06 00 00 00 00 : « J'arrive ». C'est d'accord ?", a.reply())
        a.touch("reponse:non")
        assertTrue("rien n'est parti", started().isEmpty())
        assertEquals("D'accord, je n'envoie rien.", a.reply())
        a.write("envoie un SMS au 06 00 00 00 00 disant j'arrive")
        a.touch("reponse:oui")
        // Le téléphone d'essai n'a pas de carte SIM : le message s'ouvre alors tout écrit, au lieu d'être perdu
        val i = started().single()
        assertEquals("smsto:0600000000", i.dataString); assertEquals("J'arrive", i.getStringExtra("sms_body"))
        assertEquals(AiAgent.SMS_READY_SAID, a.reply())
    }

    @Test
    fun anOpenQuestionIsAnsweredInWriting() {
        val a = home()
        a.write("envoie un SMS au 06 00 00 00 00")
        assertEquals("Que dois-je écrire à 06 00 00 00 00 ?", a.reply())
        assertNull("une question ouverte n'a pas de oui ou non", a.tagged("reponse:oui"))
        a.write("", row = "reponse")
        assertEquals("rien d'écrit : la question reste", "Que dois-je écrire à 06 00 00 00 00 ?", a.reply())
        a.write("je suis en bas", row = "reponse")
        if (Edition.DIRECT_SMS) assertTrue(a.reply()!!, a.reply()!!.startsWith("Ton message est prêt") || a.reply()!!.contains("Je suis en bas"))
        else assertEquals(AiAgent.SMS_READY_SAID, a.reply())
    }

    /** « Il n'y a plus de son » : la réponse se lit, et le dépannage se suit en touchant « Oui » et « Non ». */
    @Test
    fun troubleshootingIsReadAndTouched() {
        val a = home()
        a.write("il n'y a plus de son")
        assertNotNull(a.reply())
        // La question suivante remplace la précédente
        val first = a.reply()
        if (a.tagged<View>("reponse:oui") != null) { a.touch("reponse:non"); assertTrue(a.reply() != first) }
    }

    @Test
    fun theAnswerIsStillThereWhenComingBack() {
        val c = open()
        c.get().write("quelle heure est-il")
        val said = c.get().reply()
        c.pause().stop()
        c.restart().start().resume(); idle()
        assertEquals(said, c.get().reply())
    }

    // ------------------------------------------------------------------ contacts et urgences

    class FakeContacts : ContentProvider() {
        override fun onCreate() = true
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor = MatrixCursor(p).apply {
            // Qui a ce numéro ? Seulement lui
            val wanted = if (u.path.orEmpty().startsWith("/phone_lookup")) u.lastPathSegment else null
            fun add(name: String, number: String, type: Int) = if (wanted != null && wanted != number) Unit else addRow(p!!.map {
                when (it) { ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME -> name; ContactsContract.CommonDataKinds.Phone.NUMBER -> number; ContactsContract.CommonDataKinds.Phone.TYPE -> type; else -> 0 }
            })
            add("Paul Martin", "0100000001", ContactsContract.CommonDataKinds.Phone.TYPE_HOME)
            add("Paul Martin", "0600000001", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
            add("Paul Durand", "0600000002", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
            add("Marie", "0600000003", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
        }
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private fun contacts() {
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
    }

    @Test
    fun twoPeopleWithTheSameNameAreNotMixedUp() {
        contacts()
        val a = home(); started()
        a.write("appelle Paul")
        assertEquals("Tu as plusieurs Paul : Paul Martin, Paul Durand. Lequel ?", a.reply())
        idle(2000); assertTrue("personne n'est appelé avant la réponse", started().isEmpty())
        a.touch("reponse:choix1"); idle(1500)
        assertEquals("tel:0600000002", started().single { it.action == Intent.ACTION_CALL }.dataString)
        a.write("appelle Paul Martin"); idle(1500)
        assertEquals("le mobile avant le fixe", "tel:0600000001", started().single { it.action == Intent.ACTION_CALL }.dataString)
        a.write("appelle Marie")
        assertEquals("J'appelle Marie.", a.reply())
    }

    @Test
    fun aMissingPermissionIsAskedWhenItIsNeeded() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        val a = home(); started()
        a.write("appelle Marie")
        assertTrue(a.reply()!!, a.reply()!!.contains("il me faut l'accès à tes contacts"))
        val i = started().single()
        assertEquals(PermissionActivity::class.java.name, i.component?.className)
        val p = Robolectric.buildActivity(PermissionActivity::class.java, i).setup().get()
        assertEquals(listOf(Manifest.permission.READ_CONTACTS), shadowOf(p).lastRequestedPermission.requestedPermissions.toList())
        contacts()
        p.onRequestPermissionsResult(1, arrayOf(Manifest.permission.READ_CONTACTS), intArrayOf(PackageManager.PERMISSION_GRANTED)); idle(1500)
        assertTrue("l'écran transparent se referme", p.isFinishing)
        assertEquals("la demande reprend toute seule", "tel:0600000003", started().single { it.action == Intent.ACTION_CALL }.dataString)
    }

    @Test
    fun emergencyNumbersNeedNoContactAndNoPermission() {
        val a = home(); started()
        for ((p, n) in listOf("appelle les pompiers" to "18", "appelle le SAMU" to "15", "appelle la police" to "17", "appelle les secours" to "112", "appelle le 15" to "15", "appelle le 112" to "112")) {
            a.write(p)
            val i = started().single()
            assertEquals("$p : l'utilisateur touche lui-même le bouton vert", Intent.ACTION_DIAL, i.action)
            assertEquals(p, "tel:$n", i.dataString)
            assertTrue(a.reply()!!, a.reply()!!.contains(" $n,"))
        }
        a.write("appelle le 114")
        assertEquals("smsto:114", started().single().dataString)
    }

    // ------------------------------------------------------------------ confier une tâche

    /** Avant d'écrire la tâche : quelle IA s'en occupe, et si les écrans partent en ligne. */
    @Test
    fun theHubSaysWhoWillSeeTheScreens() {
        fun hub() = Robolectric.buildActivity(TasksHubActivity::class.java).also { screens.add(it) }.setup().get()
        hub().let { a ->
            assertTrue("sans IA, on le sait avant d'écrire", a.tagged<View>("taches_ia")!!.isShown); assertFalse(a.tagged<View>("taches_ia_qui")!!.isShown)
            a.tagged<View>("taches_ia")!!.performClick()
            assertTrue(started().single().getBooleanExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, false))
        }
        Prefs(app).apiKey = "cle-d-essai"
        hub().let { a ->
            assertFalse(a.tagged<View>("taches_ia")!!.isShown)
            val line = a.tagged<TextView>("taches_ia_qui")!!.text.toString()
            assertTrue(line, line.startsWith("Gemini, en ligne, voit les écrans traversés.") && line.contains("rien n'est envoyé"))
        }
        Prefs(app).protectSensitive = false
        val line = hub().tagged<TextView>("taches_ia_qui")!!.text.toString()
        assertFalse("la protection est coupée : ne pas la promettre", line.contains("sensible"))
        Prefs(app).protectSensitive = true
    }

    /** La mission s'écrit dans « Confier une tâche ». S'il manque une IA ou l'accessibilité, Daniel y mène et le texte n'est pas perdu. */
    @Test
    fun aMissionIsWrittenInTheHub() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        val goal = "retrouve mes factures du mois"
        val a = Robolectric.buildActivity(TasksHubActivity::class.java).also { screens.add(it) }.setup().get()
        val field = a.tagged<EditText>("taches_missions:champ")!!
        a.write("factures", row = "taches_missions")
        assertNull("un seul mot : rien ne part", ShadowAlertDialog.getLatestDialog())

        a.write(goal, row = "taches_missions")
        val d = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertEquals("Il me faut une IA pour ça", shadowOf(d).title.toString())
        assertEquals("le texte reste", goal, field.text.toString())
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle()
        started().single().let {
            assertEquals(SettingsActivity::class.java.name, it.component!!.className)
            assertTrue("directement sur le guide de la clé", it.getBooleanExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, false))
        }

        Prefs(app).apiKey = "cle-d-essai"
        a.write(goal, row = "taches_missions")
        assertEquals("sans accessibilité, le texte reste", goal, field.text.toString())
        assertTrue("et le réglage s'ouvre", started().isNotEmpty())

        val me = ComponentName(app, ControlService::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, me)
        a.write(goal, row = "taches_missions")
        assertEquals("la mission est partie", "", field.text.toString())
        assertEquals("mission : $goal", synchronized(VoiceService.history) { VoiceService.history.first() })
        assertTrue("le journal s'ouvre pour la suivre", started().any { it.component?.className == MissionsActivity::class.java.name })
    }

    // ------------------------------------------------------------------ journal

    @Test
    fun newMissionFieldKeepsFocusWhileAMissionRuns() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        Missions.save(app, Missions.Mission(System.currentTimeMillis(), "trier mes photos de vacances", true, System.currentTimeMillis()))
        val a = Robolectric.buildActivity(MissionsActivity::class.java, Intent(app, MissionsActivity::class.java)).also { screens.add(it) }.setup().get()
        val field = a.window.decorView.findViewWithTag<EditText>("missions_nouvelle:champ")
        field.requestFocus()
        field.setText("retrouve mes factures")
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
        // Le journal s'est rafraîchi deux fois, mais le champ est le même, toujours à l'écran, avec le focus
        assertSame(field, a.window.decorView.findViewWithTag<EditText>("missions_nouvelle:champ"))
        assertTrue(field.isAttachedToWindow)
        assertTrue(field.hasFocus())
        assertEquals("retrouve mes factures", field.text.toString())
    }
}
