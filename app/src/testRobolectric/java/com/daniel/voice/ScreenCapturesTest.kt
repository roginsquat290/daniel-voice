package com.daniel.voice

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.Settings
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.FileOutputStream

/**
 * Captures des vrais écrans, avec des données inventées, pour la documentation et la fiche Google Play (docs/images/source/generer.mjs).
 * Ignoré par la suite normale. Pour produire les images :
 *   ./gradlew -Probolectric=true -Pcaptures=true -PcapturesDir=/chemin :app:testCompletDebugUnitTest --tests '*ScreenCapturesTest'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xxhdpi")
class ScreenCapturesTest : Screens() {

    private val outDir: File by lazy { File(System.getProperty("guidoigt.captures.dir") ?: "build/captures").apply { mkdirs() } }

    @Before
    fun setUp() {
        val p = System.getProperty("guidoigt.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis(); prefs.apiKey = "cle-d-essai"
        FakeApps(app).run { install("WhatsApp", "com.whatsapp"); dictation() }
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, ComponentName(app, ControlService::class.java).flattenToString())
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", Robolectric.buildService(ControlService::class.java).get())
    }

    @After fun rest() { ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null); AnswerAi.wire = null }

    private fun save(v: View, name: String, background: Int = AppScreen.PAPER) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(background); v.draw(this) }
        File(outDir, "$name.png").let { f -> FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; assertTrue("$name vide", f.length() > 1000) }
    }

    private fun <A : Activity> shot(name: String, cls: Class<A>, height: Int = 891, intent: Intent = Intent(app, cls), ready: (A) -> Boolean = { true }, before: (A) -> Unit = {}) {
        RuntimeEnvironment.setQualifiers("+h${height}dp")
        val a = launch(cls, intent)
        repeat(200) { if (!ready(a)) { Thread.sleep(10); idle(20) } }
        before(a); idle(1500)
        // Une bulle a fait défiler la page jusqu'à ce qu'elle montre
        a.all().filterIsInstance<ScrollView>().forEach { it.isVerticalScrollBarEnabled = false; if (Bubbles.current(a) == null) it.scrollTo(0, 0) }
        save(a.window.decorView, name)
    }

    private fun knacks() {
        fun tap(vararg l: String) = JSONArray(l.map { JSONObject().put("type", "tap").put("label", it) })
        Knacks(app).keep("Écrire à Marie", tap("Marie", "Message", "Bonne nuit", "Envoyer"))
        Knacks(app).keep("Voir mes photos de vacances", tap("Albums", "Vacances"))
        Knacks(app).keep("Lancer ma radio", tap("Radios", "Mes favoris", "Écouter"))
    }

    private fun reflexes() = listOf("Quand Paul m'écrit, lis-moi son message", "Tous les jours à 22 h, mets le silencieux", "Quand la batterie est pleine, préviens-moi")
        .forEach { Automations.add(app, Automations.parse(TextUtil.norm(it))!!) }

    @Test fun accueil() { knacks(); reflexes(); shot("accueil", MainActivity::class.java, 1240) }

    @Test @Config(fontScale = 1.5f) fun accueilGrandTexte() = shot("accueil-grand-texte", MainActivity::class.java, 1900)

    /** Un téléphone où rien n'est encore réglé. */
    private fun fresh() {
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        prefs.apiKey = ""
    }

    @Test fun premierLancement() { fresh(); shot("premier-lancement", MainActivity::class.java, 1240) }

    @Test fun premiersPas() {
        for (s in WelcomeActivity.Step.entries) { fresh(); shot("pas-${s.ordinal + 1}", WelcomeActivity::class.java, 891, WelcomeActivity.intent(app).putExtra("etape", s.ordinal)) }
    }

    @Test @Config(qualifiers = "fr-rFR-w360dp-h720dp-xxhdpi") fun premiersPasGrandesLettres() {
        for (s in WelcomeActivity.Step.entries) { fresh(); prefs.bigLetters = true; shot("grand-pas-${s.ordinal + 1}", WelcomeActivity::class.java, 720, WelcomeActivity.intent(app).putExtra("etape", s.ordinal)) }
    }

    @Test fun reglageEcran() {
        fresh()
        shot("reglage", ScreenSetupActivity::class.java, 980)
        shot("reglage-2", ScreenSetupActivity::class.java, 980) { it.touch("essai:toucher") }
        shot("reglage-3", ScreenSetupActivity::class.java, 980) { a -> repeat(2) { a.touch("essai:toucher") } }
        shot("reglage-4", ScreenSetupActivity::class.java, 980) { a -> repeat(3) { a.touch("essai:toucher") } }
        if (!Edition.PLAY) shot("reglage-refuse", ScreenSetupActivity::class.java, 980) { it.touch("reglage:grise") }
    }

    /** L'IA incluse, dans les versions qui la proposent. */
    @Test fun iaIncluse() {
        IncludedAi.address = "https://relais.test"
        fun step(name: String, height: Int) = shot(name, WelcomeActivity::class.java, height, WelcomeActivity.intent(app).putExtra("etape", WelcomeActivity.Step.AI.ordinal))
        try {
            fresh(); shot("ia-incluse", AiSetupActivity::class.java, 980); shot("ia-incluse-prete", AiSetupActivity::class.java, 720) { it.touch("ia:incluse") }; prefs.includedAi = false
            fresh(); step("pas-ia", 1100)
            fresh(); prefs.lentKey = "Claire" to "cle"; step("pas-cle-pretee", 1240); prefs.lentKey = null
            fresh(); shot("lien-ia", RelativeActivity::class.java, 1100, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("guidoigt://aide?" + HelpLink("Claire", letters = true, voice = true, remote = true, ai = true, ask = "envoyer une photo sur WhatsApp").query())))
            fresh(); prefs.bigLetters = true; step("pas-ia-grand", 1500)
        } finally { IncludedAi.address = BuildConfig.RELAY_URL }
    }
    @Test fun ajouterGemini() { fresh(); shot("ajouter-gemini", AiSetupActivity::class.java, 980) }
    @Test fun aider() = shot("aider", HelpActivity::class.java, 1100) { it.tagged<android.widget.EditText>("aider:prenom")!!.setText("Claire") }
    @Test fun lienDunProche() { fresh(); shot("lien", RelativeActivity::class.java, 891, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("guidoigt://aide?" + HelpLink("Claire", letters = true, voice = true, remote = true, ask = "envoyer une photo sur WhatsApp").query()))) }

    @Test fun bulles() {
        fresh()
        shot("bulle-accueil", MainActivity::class.java) { a -> Bubbles.show(a, Tour.HOME); idle(); a.touch("bulles:suivant") }
        knacks()
        shot("bulle-tours", MainActivity::class.java) { a -> Bubbles.show(a, Tour.MORE); idle() }
        shot("bulle-parametres", SettingsActivity::class.java) { a -> Bubbles.show(a, Tour.SETTINGS); idle(); repeat(4) { a.touch("bulles:suivant") } }
    }

    @Test fun tours() { knacks(); shot("tours", KnacksActivity::class.java) }
    @Test fun reflexesListe() { reflexes(); shot("reflexes", AutomationsActivity::class.java, 1000) }
    @Test fun questions() = shot("questions", AnswerActivity::class.java, 1000)

    @Test fun reponse() {
        AnswerSamples.play(AnswerSamples.CAPTURE)
        shot("reponse", AnswerActivity::class.java, 891, AnswerActivity.intent(app, "Comment faire une capture d'écran ?"), ready = { it.tagged<View>("question:ecouter") != null })
    }

    @Test fun parametres() { prefs.remoteHelp = true; prefs.relatives = setOf("Claire"); shot("parametres", SettingsActivity::class.java, 1700) }
    @Test fun accord() { prefs.accessConsent = false; shot("accord", ConsentActivity::class.java, 1100) }
    @Test fun signaler() = shot("signaler", AiReportActivity::class.java, 891, Intent(app, AiReportActivity::class.java).putExtra("reponse", "Appuie sur Marche et Volume moins."))

    /** La vraie carte de guidage, seule. */
    @Test fun carte() {
        fun card(name: String, c: GuideCard) {
            val overlay = GuideOverlay(app, {}, {})
            val v = overlay.build()
            v.findViewWithTag<TextView>("guide:consigne").text = overlay.words(c)
            v.findViewWithTag<TextView>("guide:compteur").text = c.counter
            if (c.button.isNotEmpty()) v.findViewWithTag<TextView>("guide:ouvrir").apply { text = c.button; visibility = View.VISIBLE }
            v.measure(View.MeasureSpec.makeMeasureSpec((330 * app.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            save(v, name, Color.TRANSPARENT)
        }
        card("carte", GuideCard("Touche « Photo ».", place = "En bas à gauche", counter = "2 sur 4"))
        card("carte-premiere", GuideCard(Tour.GUIDE.steps.first().text, button = "J'ai compris"))
    }
}
