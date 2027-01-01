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
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenCapturesTest : Screens() {

    private val outDir: File by lazy { File(System.getProperty("guidoigt.captures.dir") ?: "build/captures").apply { mkdirs() } }

    @Before
    fun setUp() {
        val p = System.getProperty("guidoigt.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis(); prefs.apiKey = "cle-d-essai"
        FakeApps(app).install("WhatsApp", "com.whatsapp")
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
        a.all().filterIsInstance<ScrollView>().forEach { it.isVerticalScrollBarEnabled = false; it.scrollTo(0, 0) }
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

    @Test fun premierLancement() {
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        prefs.apiKey = ""
        shot("premier-lancement", MainActivity::class.java, 1240)
    }

    @Test fun tours() { knacks(); shot("tours", KnacksActivity::class.java) }
    @Test fun reflexesListe() { reflexes(); shot("reflexes", AutomationsActivity::class.java, 1000) }
    @Test fun questions() = shot("questions", AnswerActivity::class.java, 1000)

    @Test fun reponse() {
        AnswerSamples.play(AnswerSamples.CAPTURE)
        shot("reponse", AnswerActivity::class.java, 891, AnswerActivity.intent(app, "Comment faire une capture d'écran ?"), ready = { it.tagged<View>("question:ecouter") != null })
    }

    @Test fun parametres() = shot("parametres", SettingsActivity::class.java, 1500)
    @Test fun cleGemini() { prefs.apiKey = ""; shot("cle-gemini", SettingsActivity::class.java, 1500, SettingsActivity.gemini(app)) }
    @Test fun accord() { prefs.accessConsent = false; shot("accord", ConsentActivity::class.java, 1100) }
    @Test fun signaler() = shot("signaler", AiReportActivity::class.java, 891, Intent(app, AiReportActivity::class.java).putExtra("reponse", "Appuie sur Marche et Volume moins."))

    /** La vraie carte de guidage, seule. */
    @Test fun carte() {
        fun card(name: String, c: GuideCard) {
            val overlay = GuideOverlay(app, {}, {})
            val v = overlay.build()
            v.findViewWithTag<TextView>("guide:consigne").text = overlay.words(c)
            v.findViewWithTag<TextView>("guide:compteur").text = c.counter
            v.measure(View.MeasureSpec.makeMeasureSpec((330 * app.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            save(v, name, Color.TRANSPARENT)
        }
        card("carte", GuideCard("Touche « Photo ».", place = "En bas à gauche", counter = "2 sur 4"))
    }
}
