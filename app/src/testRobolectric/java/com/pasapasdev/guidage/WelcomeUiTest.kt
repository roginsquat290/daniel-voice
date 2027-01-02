package com.pasapasdev.guidage

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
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
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.CopyOnWriteArrayList

/** La mise en route d'une personne qui n'a jamais ouvert Guidâge : les premiers pas, le réglage de l'écran, et sa première question à la voix. */
@RunWith(RobolectricTestRunner::class)
class WelcomeUiTest : Screens() {

    private val said = CopyOnWriteArrayList<String>()

    @Before fun setUp() { prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis(); Say.heard = { said.add(it) } }
    @After fun tearDown() { Say.heard = null; service(null); IncludedAi.address = BuildConfig.RELAY_URL }

    private fun service(s: ControlService?) {
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", s)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (s == null) "" else ComponentName(app, ControlService::class.java).flattenToString())
    }
    private fun turnOn() = service(Robolectric.buildService(ControlService::class.java).get())
    private fun Activity.back() { controller<Activity>().let { it.pause().stop(); it.restart().resume() }; idle() }
    private val WelcomeActivity.heading get() = tagged<TextView>("pas1:titre")!!.text.toString()

    /** Un téléphone neuf : les premiers pas s'ouvrent tout seuls, une seule fois. Après une mise à jour, jamais. */
    @Test
    fun theFirstLaunchStartsWithTheFirstSteps() {
        prefs.lastVersionCode = 0; prefs.welcomed = false
        launch(MainActivity::class.java)
        assertEquals(WelcomeActivity::class.java.name, started().single().component!!.className)
        launch(MainActivity::class.java); assertTrue(started().isEmpty())
        prefs.lastVersionCode = 31; prefs.welcomed = false
        launch(MainActivity::class.java); assertTrue("une mise à jour", started().isEmpty())
    }

    /** Grandes lettres, voix, écran, IA, c'est prêt : chaque choix est gardé, et rien n'est lu avant que la personne le demande. */
    @Test
    fun oneThingPerScreen() {
        prefs.welcomed = false
        val a = launch(WelcomeActivity::class.java)
        assertEquals("Bonjour !", a.heading); assertTrue(prefs.welcomed)
        val normal = a.tagged<TextView>("pas1:normales")!!.textSize; val large = a.tagged<TextView>("pas1:grandes")!!.textSize
        assertEquals("chaque choix est écrit à sa taille", Letters.BIG, large / normal, 0.01f)
        a.touch("pas1:grandes"); assertTrue(prefs.bigLetters)
        // L'écran s'est recréé avec les grandes lettres, à l'étape suivante
        val b = controller<WelcomeActivity>().get() as WelcomeActivity
        assertEquals("Veux-tu que je lise à voix haute ?", b.heading)
        assertEquals(Letters.BIG, b.resources.configuration.fontScale, 0.01f)
        assertTrue("silence tant que la voix n'est pas choisie : $said", said.isEmpty())
        b.touch("pas1:voix_oui"); assertTrue(prefs.speakReplies)
        assertEquals("Me laisser voir ton écran", b.heading); assertTrue(said.last().startsWith("Me laisser voir ton écran"))
        b.touch("pas1:ecran"); assertEquals(ScreenSetupActivity::class.java.name, started().single().component!!.className)
        b.back(); assertEquals("pas encore fait : on reste là", "Me laisser voir ton écran", b.heading)
        turnOn(); b.back(); assertEquals("Répondre à toutes tes questions", b.heading)
        b.touch("pas1:ia"); assertEquals(AiSetupActivity::class.java.name, started().single().component!!.className)
        prefs.apiKey = "cle"; b.back(); assertEquals("C'est prêt !", b.heading)
        b.touch("pas1:commencer"); assertEquals(MainActivity::class.java.name, started().single().component!!.className); assertTrue(b.isFinishing)
    }

    @Test
    fun everythingCanWait() {
        val a = launch(WelcomeActivity::class.java)
        assertFalse("à la première étape, le retour ferme la page", a.followsBack)
        a.touch("pas1:normales"); assertFalse(prefs.bigLetters); assertTrue(a.followsBack)
        a.touch("pas1:voix_non"); assertFalse(prefs.speakReplies)
        a.touch("pas1:plus_tard"); a.touch("pas1:plus_tard"); assertEquals("C'est prêt !", a.heading)
        @Suppress("DEPRECATION") a.onBackPressed(); idle(); assertEquals("le retour revient d'une étape", "Répondre à toutes tes questions", a.heading)
        repeat(2) { @Suppress("DEPRECATION") a.onBackPressed(); idle() }; assertEquals("Veux-tu que je lise à voix haute ?", a.heading); assertTrue(a.followsBack)
        @Suppress("DEPRECATION") a.onBackPressed(); idle(); assertEquals("Bonjour !", a.heading); assertFalse(a.followsBack)
        @Suppress("DEPRECATION") a.onBackPressed(); idle(); assertTrue(a.isFinishing)
        // Après le lien d'un proche, le retour ne redemande ni les lettres ni la voix
        val b = launch(WelcomeActivity::class.java, WelcomeActivity.screen(app)); assertFalse(b.followsBack)
        b.touch("pas1:ecouter"); assertTrue("même sans la voix, « Écouter » lit la page", said.last().startsWith("Me laisser voir ton écran"))
    }

    /** L'IA incluse, dès les premiers pas : ce qu'elle reçoit est écrit et lu, puis un seul « oui ». */
    @Test
    fun theAiIsOneYesAway() {
        IncludedAi.address = "https://relais.test"; prefs.speakReplies = true
        val a = launch(WelcomeActivity::class.java, WelcomeActivity.screen(app)); a.touch("pas1:plus_tard")
        assertEquals("Répondre à toutes tes questions", a.heading)
        for (t in IncludedAi.PRIVACY + IncludedAi.needs) { assertTrue(t, a.texts().any { t in it }); assertTrue("lu aussi : $t", t in said.last()) }
        assertFalse(AiRouter.ready(app)); a.touch("pas1:ia"); assertTrue(AiRouter.ready(app)); assertEquals("C'est prêt !", a.heading)
    }

    // ------------------------------------------------------------------ le contrôle de l'écran

    private val ScreenSetupActivity.bubble get() = tagged<TextView>("essai:bulle")!!.text.toString()

    /** S'entraîner sur le dessin, faire le vrai réglage, et revenir sans chercher son chemin. */
    @Test
    fun theSettingIsRehearsedThenDone() {
        val a = launch(ScreenSetupActivity::class.java)
        assertEquals("1 sur 3. Touche « Guidâge ».", a.bubble)
        a.touch("essai:toucher"); assertEquals("2 sur 3. Touche l'interrupteur.", a.bubble); assertEquals(a.bubble, said.last())
        a.touch("essai:toucher"); assertEquals("3 sur 3. Touche « Autoriser ».", a.bubble)
        a.touch("essai:toucher"); assertTrue(a.bubble.startsWith("Bravo"))
        assertNull("rien d'autre à toucher", a.tagged<View>("essai:toucher"))
        a.touch("reglage:ouvrir"); assertTrue(started().first().action!!.contains("ACCESSIBILITY"))
        assertTrue(said.last().startsWith("Touche « Guidâge »"))
        // Le service démarre : il ramène la personne sur cette page
        val s = Robolectric.buildService(ControlService::class.java).create().get()
        ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(s); idle(1000)
        started().last().let { assertEquals(ScreenSetupActivity::class.java.name, it.component!!.className); assertTrue(it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0) }
        a.back(); assertEquals("Bravo, c'est activé !", a.tagged<TextView>("reglage:titre")!!.text.toString())
        a.touch("reglage:continuer"); assertTrue(a.isFinishing)
        // Une autre fois, Guidâge redémarre tout seul : personne n'est dérangé
        ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(s); idle(1000)
        assertTrue(started().isEmpty())
    }

    /** Revenu sans l'avoir fait : on recommence, sans reproche. */
    @Test
    fun comingBackWithoutTheSetting() {
        val a = launch(ScreenSetupActivity::class.java)
        a.touch("reglage:ouvrir"); started(); a.back()
        assertEquals("Ce n'est pas encore activé", a.tagged<TextView>("reglage:titre")!!.text.toString())
        assertTrue(a.texts().any { it.startsWith("À la main : Paramètres") })
        assertEquals("1 sur 3. Touche « Guidâge ».", a.bubble)
    }

    /** Android refuse à une appli venue d'un fichier : la page montre comment le lui permettre, puis y retourne. */
    @Test
    fun whenAndroidRefuses() {
        val a = launch(ScreenSetupActivity::class.java)
        if (Edition.PLAY) { assertNull("le Play Store n'a pas ce refus", a.tagged<View>("reglage:grise")); return }
        a.touch("reglage:grise"); assertEquals("1 sur 3. Ce message n'est pas grave : Android demande une étape de plus. Touche « OK ».", a.bubble)
        a.touch("essai:toucher"); assertEquals("2 sur 3. Touche les trois points, en haut à droite.", a.bubble)
        a.touch("essai:toucher"); assertEquals("3 sur 3. Touche « Autoriser les paramètres restreints ».", a.bubble)
        a.touch("reglage:infos"); assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started().first().action)
        a.back(); assertEquals("On y retourne", a.tagged<TextView>("reglage:titre")!!.text.toString())
        a.touch("reglage:ouvrir"); assertTrue(started().first().action!!.contains("ACCESSIBILITY"))
    }

    /** Samsung et Xiaomi rangent Guidâge dans une liste de plus. */
    @Test
    fun theDrawingFollowsTheBrand() {
        assertEquals(3, Rehearsal.access("Google").size)
        assertEquals("Touche « Applications installées ».", Rehearsal.access("samsung").first().say)
        assertEquals("Touche « Applications téléchargées ».", Rehearsal.access("Xiaomi").first().say)
        for (b in listOf("Google", "samsung", "Xiaomi")) for (s in Rehearsal.access(b) + Rehearsal.unlock()) assertEquals("une seule chose à toucher", 1, s.lines.count { it.hit })
    }

    /** Xiaomi affiche « Danger », une case et un compte à rebours : le dessin y prépare, et la page rassure. */
    @Test
    fun theDangerPageIsRehearsed() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")
        val a = launch(ScreenSetupActivity::class.java)
        fun box() = views(a.window.decorView).filterIsInstance<CheckBox>().single()
        repeat(3) { a.touch("essai:toucher") }
        assertTrue(a.bubble, a.bubble.startsWith("4 sur 5. Pas de panique") && a.bubble.endsWith("Touche la petite case."))
        assertTrue("Danger" in a.texts()); assertFalse(box().isChecked)
        a.touch("essai:toucher"); assertEquals("5 sur 5. Attends la fin du compte à rebours, puis touche « OK ».", a.bubble); assertTrue(box().isChecked)
        box().performClick(); idle(); assertTrue("la case reste cochée", box().isChecked); assertEquals(a.bubble, said.last())
        a.touch("essai:toucher"); assertTrue(a.bubble.startsWith("Bravo"))
        assertTrue(a.texts().any { it.startsWith("C'est normal. Ton téléphone prévient") }); assertTrue(a.texts().any { it.startsWith("Une seule règle") })
        a.touch("reglage:ouvrir"); assertEquals("Touche « Applications téléchargées », « Guidâge », puis l'interrupteur. Coche la petite case, attends, puis touche « OK ».", said.last())
    }

    // ------------------------------------------------------------------ à la voix

    /** Le grand bouton ouvre la dictée du téléphone ; ce qu'elle entend part comme si la personne l'avait écrit. */
    @Test
    fun aSpokenQuestionWorksLikeAWrittenOne() {
        FakeApps(app).run { install("WhatsApp", "com.whatsapp"); dictation() }
        val a = launch(MainActivity::class.java)
        fun speak(tag: String, text: String?) {
            started(); a.touch(tag)
            val asked = shadowOf(a).nextStartedActivityForResult
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, asked.intent.action); assertEquals("fr-FR", asked.intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)); started()
            shadowOf(a).receiveResult(asked.intent, if (text == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, text?.let { Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(it)) }); idle()
        }
        speak("pas:micro", "envoyer une photo sur WhatsApp")
        assertEquals("comment envoyer une photo sur WhatsApp", started().single().getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("ce qui a été entendu reste écrit", "envoyer une photo sur WhatsApp", a.tagged<EditText>("pas:champ")!!.text.toString())
        speak("pas:micro", null); assertTrue("rien n'a été dit", started().isEmpty())
        speak("reflexe:micro", "quand la batterie est pleine préviens-moi")
        started().last().let { assertEquals(ReflexActivity::class.java.name, it.component!!.className); assertTrue("la phrase dite est à relire", it.extras!!.keySet().any { k -> it.getStringExtra(k) == "quand la batterie est pleine préviens-moi" }) }
    }

    /** Un téléphone sans dictée : pas de bouton qui ne mène à rien. */
    @Test
    fun withoutDictationOneWrites() {
        val a = launch(MainActivity::class.java)
        assertNull(a.tagged<View>("pas:micro")); assertNull(a.tagged<View>("reflexe:micro")); assertNotNull(a.tagged<View>("pas:champ"))
    }
}
