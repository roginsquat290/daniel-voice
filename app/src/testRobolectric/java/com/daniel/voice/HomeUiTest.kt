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
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** L'accueil : les trois fonctions et rien d'autre, et ce qui se passe quand on écrit une demande. */
@RunWith(RobolectricTestRunner::class)
class HomeUiTest : Screens() {

    @Before fun setUp() { prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis() }

    @Test
    fun onlyTheThreeFeatures() {
        val a = launch(MainActivity::class.java)
        val t = a.texts()
        assertTrue("$t", listOf("Guidoigt", "Pas à pas", "Tours de main", "Réflexes", "Réponses aux questions fréquentes").all { it in t })
        val page = (a.tagged<View>("accueil:pas")!!.parent as ViewGroup)
        assertEquals(listOf("accueil:reglage", "accueil:pas", "accueil:tours", "accueil:reflexes", "accueil:aider"), (0 until page.childCount).mapNotNull { page.getChildAt(it).tag as? String })
        a.touch("accueil:parametres"); assertEquals(SettingsActivity::class.java.name, started().single().component!!.className)
        a.touch("accueil:reponses"); started().single().let { assertEquals(AnswerActivity::class.java.name, it.component!!.className); assertNull(it.getStringExtra(Intent.EXTRA_TEXT)) }
        a.touch("accueil:mes_tours"); assertEquals(KnacksActivity::class.java.name, started().single().component!!.className)
        a.touch("accueil:mes_reflexes"); assertEquals(AutomationsActivity::class.java.name, started().single().component!!.className)
        a.touch("accueil:aider"); assertEquals(HelpActivity::class.java.name, started().single().component!!.className)
    }

    /** Le contrôle de l'écran n'est pas activé : ce qui peut se lire ou s'ouvrir marche quand même. */
    @Test
    fun withoutScreenControl() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        val a = launch(MainActivity::class.java)
        fun go(text: String): Intent? { started(); a.write("pas", text); return started().firstOrNull() }
        assertEquals("un réglage s'ouvre", "android.settings.TETHER_SETTINGS", go("partager ma connexion")!!.action)
        assertEquals("une réponse se lit", "Comment faire une capture d'écran ?", go("Comment faire une capture d'écran ?")!!.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("les étapes se lisent", "comment envoyer une photo sur WhatsApp", go("envoyer une photo sur WhatsApp")!!.getStringExtra(Intent.EXTRA_TEXT))
        assertNull(go("créer un sondage dans mon groupe"))
        assertTrue(dialog()!!.message().contains("lire l'écran")); dialog()!!.yes()
        assertEquals(ScreenSetupActivity::class.java.name, started().single().component!!.className)
        assertEquals("la demande reste écrite", "créer un sondage dans mon groupe", a.tagged<EditText>("pas:champ")!!.text.toString())
    }

    /** Il manquait l'écran, puis l'IA : une fois chaque chose réglée, la demande repart toute seule. Sans le faire, personne n'est dérangé. */
    @Test
    fun theRequestGoesOnByItself() {
        fun screen(on: Boolean) = ReflectionHelpers.setStaticField(ControlService::class.java, "instance", if (on) Robolectric.buildService(ControlService::class.java).get() else null)
        try {
            val a = launch(MainActivity::class.java)
            fun back() { controller<MainActivity>().pause().stop(); controller<MainActivity>().restart().resume(); idle() }
            a.write("pas", "créer un sondage dans mon groupe"); dialog()!!.yes(); back(); assertNull("rien n'est fait, rien n'est redemandé", dialog())
            a.write("pas", "créer un sondage dans mon groupe"); dialog()!!.yes(); screen(true); back()
            assertTrue("l'écran est réglé, il manque l'IA", dialog()!!.message().contains("Gemini")); started(); dialog()!!.yes()
            assertEquals(AiSetupActivity::class.java.name, started().single().component!!.className)
            Hand.brain = { """{"route":[{"do":"end","say":"Voilà."}]}""" }; prefs.apiKey = "cle"
            assertFalse(Hand.busy); back(); assertNull(dialog()); assertTrue("la demande repart", Hand.busy)
        } finally { Hand.stop(); Hand.brain = null; prefs.apiKey = ""; screen(false) }
    }

    @Test
    fun theExamplesWorkWithoutAi() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        for (e in MainActivity.EXAMPLES) {
            assertTrue(e, Phrases.goal(e) != null && Hand.way(app, e, Phrases.goal(e)!!).let { it is Hand.Way.Read || it is Hand.Way.Steps || it is Hand.Way.Setting })
        }
    }

    @Test
    fun theSettingCardSaysWhatToDo() {
        val a = launch(MainActivity::class.java)
        assertTrue("Un seul réglage pour commencer" in a.texts())
        a.touch("accueil:activer"); assertEquals(ScreenSetupActivity::class.java.name, started().single().component!!.className)
        android.provider.Settings.Secure.putString(app.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "com.daniel.voice/com.daniel.voice.ControlService")
        controller<MainActivity>().pause().resume(); idle()
        assertTrue("Android a mis Guidoigt en pause" in a.texts())
    }

    // ------------------------------------------------------------------ réflexes

    @Test
    fun aReflexIsCreatedOrRefusedWithExamples() {
        val a = launch(MainActivity::class.java)
        a.write("reflexe", "Quand la batterie est pleine, préviens-moi")
        assertEquals(Automations.Kind.BATTERY_FULL, Automations.all(app).single().kind)
        assertEquals("", a.tagged<EditText>("reflexe:champ")!!.text.toString())
        assertTrue("Mes réflexes (1)" in a.texts())
        assertTrue("il manque le contrôle de l'écran", dialog()!!.message().startsWith("Ton réflexe est enregistré.")); dialog()!!.no()
        a.write("reflexe", "Bonjour tout le monde")
        assertTrue(Automations.EXAMPLES.all { it in dialog()!!.message() }); dialog()!!.dismiss()
        a.write("reflexe", "Quand Paul m'écrit, réponds-lui que j'arrive")
        assertTrue(dialog()!!.message(), "réponds lui que j arrive".let { TextUtil.norm(it) } in dialog()!!.message()); dialog()!!.dismiss()
        assertEquals("rien d'incompris n'est enregistré", 1, Automations.all(app).size)
        assertEquals("le texte reste", "Quand Paul m'écrit, réponds-lui que j'arrive", a.tagged<EditText>("reflexe:champ")!!.text.toString())
        a.write("reflexe", "Tous les jours à 22 h, active Ne pas déranger")
        assertTrue(dialog()!!.message().contains("Android demande ton accord")); started(); dialog()!!.yes()
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, started().single().action)
    }

    @Test
    fun theListPausesAndForgets() {
        Automations.EXAMPLES.forEach { e -> Automations.add(app, Automations.parse(TextUtil.norm(e))!!) }
        // Une action d'avant la 2.0, que Guidoigt ne sait plus faire
        Automations.add(app, Automations.parse("quand je branche le telephone, scanne un document")!!)
        val a = launch(AutomationsActivity::class.java)
        assertTrue(a.texts().any { it.startsWith("Je ne sais pas, ou plus, faire cette action") })
        assertNotNull(a.tagged<View>("reflexes:arret"))
        val first = Automations.all(app).first()
        a.touch("reflexe:actif${first.id}"); assertFalse(Automations.all(app).first().enabled)
        a.all().filterIsInstance<TextView>().first { it.text == "Supprimer" }.performClick(); idle(); dialog()!!.yes()
        assertEquals(Automations.EXAMPLES.size, Automations.all(app).size)
        // Un exemple touché remplit le champ
        a.touch("reflexe:exemple0"); assertEquals(Automations.EXAMPLES[0], a.tagged<EditText>("reflexe:champ")!!.text.toString())
    }

    // ------------------------------------------------------------------ tous les écrans

    private val pages = listOf(MainActivity::class.java, SettingsActivity::class.java, AnswerActivity::class.java, KnacksActivity::class.java, AutomationsActivity::class.java, ConsentActivity::class.java, AiReportActivity::class.java,
        WelcomeActivity::class.java, ScreenSetupActivity::class.java, AiSetupActivity::class.java, RelativeActivity::class.java, HelpActivity::class.java)

    @Test
    fun everyScreenOpensTurnsAndCloses() {
        for (p in pages) {
            launch(p); val c = controller<Activity>()
            c.pause().resume(); c.recreate(); idle()
            assertFalse(p.simpleName, c.get().isFinishing)
        }
    }

    /** Une appli ouverte en grand texte, sur un petit téléphone : aucun bouton n'est plus petit qu'un doigt, tout a un nom et rien n'est coupé. */
    @Test @Config(qualifiers = "fr-rFR-w320dp-h568dp-xhdpi", fontScale = 1.6f)
    fun everythingCanBeTouchedAndNamed() = touchable()

    /** Les grandes lettres de Guidoigt, sans rien changer dans Android. */
    @Test @Config(qualifiers = "fr-rFR-w320dp-h568dp-xhdpi")
    fun everythingCanBeTouchedInLargeLetters() { prefs.bigLetters = true; touchable() }

    private fun touchable() {
        FakeApps(app).dictation()
        Knacks(app).keep("écrire à Marie", org.json.JSONArray().put(org.json.JSONObject().put("type", "tap").put("label", "Marie")))
        for (p in pages) {
            val a = launch(p); val d = a.resources.displayMetrics.density
            for (v in a.all().filter { it.isShown && it.isClickable && it !is EditText }) {
                val name = (v as? TextView)?.text?.toString()?.ifBlank { null } ?: v.contentDescription?.toString()
                assertTrue("${p.simpleName} : un bouton sans nom (${v.tag})", !name.isNullOrBlank())
                assertTrue("${p.simpleName} : « $name » fait ${v.height / d} dp", v.height >= 40 * d)
            }
            a.all().filterIsInstance<TextView>().filter { it.isShown }.forEach {
                assertTrue("${p.simpleName} : texte vide (${it.tag})", it.text.isNotBlank() || it is EditText)
                if (it !is EditText) assertTrue("${p.simpleName} : « ${it.text} » est coupé", it.layout.height <= it.height - it.paddingTop - it.paddingBottom + 1)
            }
        }
    }

    /** Une version d'avant la 2.0 : la place prise est rendue, la clé et les règles restent. */
    @Test
    fun theOldVersionIsTidiedUp() {
        val models = java.io.File(app.getExternalFilesDir(null), "models").apply { mkdirs() }; java.io.File(models, "gros.bin").writeText("x")
        val mine = java.io.File(app.getExternalFilesDir(null), "Documents").apply { mkdirs() }.let { java.io.File(it, "scan.pdf") }.apply { writeText("x") }
        app.getSharedPreferences("missions", 0).edit().putString("a", "b").commit()
        prefs.lastVersionCode = 30; prefs.apiKey = "cle"
        FirstRun.tidy(app)
        repeat(100) { if (models.exists() || app.getSharedPreferences("missions", 0).all.isNotEmpty()) Thread.sleep(20) }
        assertFalse(models.exists()); assertTrue("un fichier de l'utilisateur", mine.exists())
        assertEquals("cle", prefs.apiKey); assertEquals(BuildConfig.VERSION_CODE, prefs.lastVersionCode)
    }
}
