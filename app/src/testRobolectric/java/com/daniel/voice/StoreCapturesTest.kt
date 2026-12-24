package com.daniel.voice

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Captures pour la fiche Google Play : les vrais écrans, et des morceaux de ces écrans à agrandir, avec des données inventées
 * et sans nom de marque. docs/play/visuels/generer.mjs les habille (cadre de téléphone, titre).
 *
 * Ignoré par la suite normale, comme [ScreenCapturesTest]. Pour produire toutes les captures dans le même dossier :
 *   ./gradlew --no-daemon -Probolectric=true -Pcaptures=true -PcapturesDir=/chemin :app:testPlayDebugUnitTest --tests 'com.daniel.voice.*CapturesTest'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w420dp-h800dp-xxxhdpi")
class StoreCapturesTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val outDir: File by lazy { File(System.getProperty("daniel.captures.dir") ?: "build/captures").apply { mkdirs() } }

    @Before
    fun setUp() {
        val p = System.getProperty("daniel.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }
    }

    // ---------------------------------------------------------------- outils

    private fun settle(ms: Long = 1500) {
        repeat(3) {
            ShadowLooper.idleMainLooper(ms / 3, TimeUnit.MILLISECONDS)
            Thread.sleep(80)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }

    private fun save(b: Bitmap, name: String) {
        val f = File(outDir, "$name.png")
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name vide", f.length() > 1000)
        println("Capture : ${f.absolutePath} (${b.width} x ${b.height})")
    }

    /** La vue telle qu'elle est à l'écran. Sans [background], ce qui l'entoure reste transparent. */
    private fun draw(v: View, background: Int = Color.TRANSPARENT): Bitmap {
        val b = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(background); v.draw(this) }
        return b
    }

    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun <T : Activity> onScreen(cls: Class<T>, body: (T, View) -> Unit) {
        val c = Robolectric.buildActivity(cls).setup()
        settle()
        body(c.get(), c.get().window.decorView)
        c.pause().stop().destroy()
    }

    private fun scroll(v: View): ScrollView? {
        if (v is ScrollView && v.isShown) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) scroll(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun texts(v: View): List<TextView> = when (v) {
        is TextView -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun Activity.text(starts: String) = texts(window.decorView).first { it.text.startsWith(starts) }

    /** Fait défiler l'écran jusqu'à placer [v] en haut (avec du vide en bas de page si elle est trop courte pour ça). */
    private fun Activity.bringUp(v: View) {
        val sv = scroll(window.decorView)!!
        sv.isVerticalScrollBarEnabled = false
        sv.getChildAt(0).apply { setPadding(paddingLeft, paddingTop, paddingRight, dp(700)) }
        settle(300)
        var y = 0
        var p: View = v
        while (p !== sv.getChildAt(0)) { y += p.top; p = p.parent as View }
        sv.scrollTo(0, y + dp(8))   // sans le bord de la carte précédente
        settle(300)
    }

    /** Cette vue seule, découpée dans l'écran (avec [top] et [bottom] points en plus), ou dessinée sur du vide si [screen] est nul. */
    private fun piece(screen: Bitmap?, v: View, name: String, top: Int = 0, bottom: Int = 0) {
        val at = IntArray(2).also { v.getLocationInWindow(it) }
        val y = at[1] - top
        val height = v.height + top + bottom
        save(screen?.let { Bitmap.createBitmap(it, at[0], y, v.width, height) } ?: draw(v), name)
        // Sa place dans l'écran, pour que le script l'agrandisse à l'endroit où il est
        val f = File(outDir, "fiche.json")
        val places = if (f.exists()) JSONObject(f.readText()) else JSONObject()
        places.put(name, JSONObject().put("x", at[0]).put("y", y).put("largeur", v.width).put("hauteur", height).put("ecran", v.rootView.width))
        f.writeText(places.toString(1))
    }

    // ---------------------------------------------------------------- écrans

    /** Accueil : tout ce que Daniel sait faire. */
    @Test
    fun accueil() = onScreen(MainActivity::class.java) { a, decor ->
        // Le numéro de version change à chaque mise à jour : il n'a rien à faire sur une image de la fiche
        (decor.findViewWithTag<View>("accueil_play_store")?.parent as? View)?.visibility = View.GONE
        a.bringUp(a.text("Que veux-tu faire"))
        save(draw(decor, Color.BLACK), "fiche-accueil")
    }

    /** Les deux façons de demander : à l'écrit, ou à voix haute. */
    @Test
    fun parlerOuEcrire() = onScreen(MainActivity::class.java) { a, decor ->
        decor.findViewWithTag<EditText>("accueil_ecrire:champ").setText("Mets un réveil à 7 heures")
        a.bringUp(decor.findViewWithTag("accueil_essais"))
        val screen = draw(decor, Color.BLACK)
        save(screen, "fiche-ecrire")
        piece(null, decor.findViewWithTag("accueil_ecrire"), "fiche-ecrire-champ")
        piece(screen, decor.findViewWithTag("accueil_parler"), "fiche-ecrire-parler")
    }

    @Test
    fun depannage() = onScreen(MaintenanceActivity::class.java) { a, decor ->
        a.bringUp(a.text("Dépannage"))
        val screen = draw(decor, Color.BLACK)
        save(screen, "fiche-depannage")
        val b = decor.findViewWithTag<View>("depannage_appels")
        piece(screen, b, "fiche-depannage-bouton")
    }

    @Test
    fun arnaque() = onScreen(ScamActivity::class.java) { _, decor ->
        decor.findViewWithTag<EditText>("verif:champ").setText(
            "Votre colis est en attente. Réglez 1,95 € de frais de livraison avant ce soir : http://colis-en-attente.example/payer"
        )
        decor.findViewWithTag<View>("verif:verifier").performClick()
        settle(600)
        scroll(decor)?.isVerticalScrollBarEnabled = false
        val screen = draw(decor, Color.BLACK)
        save(screen, "fiche-arnaque")
        piece(screen, decor.findViewWithTag("verif_resultat"), "fiche-arnaque-verdict")
        piece(null, decor.findViewWithTag("verif:champ"), "fiche-arnaque-message")   // plus bas que l'écran
    }

    @Test
    fun regles() {
        fun rule(phrase: String, kind: Automations.Kind, param: String, act: Automations.Act, command: String = "") =
            Automations.add(app, Automations.Rule(0, phrase, kind, param, act, command))
        rule("Quand la batterie est pleine, préviens-moi", Automations.Kind.BATTERY_FULL, "", Automations.Act.NOTIFY)
        rule("Quand Paul m'écrit, lis-moi son message", Automations.Kind.MESSAGE_FROM, "paul", Automations.Act.READ)
        rule("Quand je branche mon casque, mets de la musique", Automations.Kind.HEADPHONES, "", Automations.Act.COMMAND, "mets de la musique")
        onScreen(AutomationsActivity::class.java) { a, decor ->
            scroll(decor)?.isVerticalScrollBarEnabled = false
            // Comme quand Daniel est démarré : le service ne tourne pas dans ce téléphone simulé
            decor.findViewWithTag<View>("automatisations_arret")?.let { card ->
                val list = card.parent as ViewGroup
                list.getChildAt(list.indexOfChild(card) - 1).visibility = View.GONE
                card.visibility = View.GONE
            }
            settle(300)
            val screen = draw(decor, Color.BLACK)
            save(screen, "fiche-regles")
            val title = a.text("Quand la batterie")
            piece(screen, title, "fiche-regles-titre", top = -a.dp(10), bottom = a.dp(11))
        }
    }

    /** Des applis courantes, sans marque : des noms et des icônes de tous les jours. */
    @Test
    fun applis() {
        val fakes = FakeApps(app)
        listOf(
            Triple("Annonces", R.drawable.ic_web, true), Triple("Appareil photo", R.drawable.ic_camera, false), Triple("Cuisine", R.drawable.ic_guide, true),
            Triple("Films", R.drawable.ic_play, true), Triple("Horloge", R.drawable.ic_alarm, false), Triple("Journal", R.drawable.ic_document, true),
            Triple("Messages", R.drawable.ic_notes, false), Triple("Musique", R.drawable.ic_music, true), Triple("Téléphone", R.drawable.ic_phone, false),
        ).forEachIndexed { i, (name, icon, search) ->
            val pkg = "fr.exemple.${TextUtil.norm(name).replace(" ", "")}"
            if (search) fakes.install(name, pkg, FakeApps.search()) else fakes.install(name, pkg)
            shadowOf(app.packageManager).setApplicationIcon(pkg, appIcon(app.getDrawable(icon)!!.mutate().apply { setTint(Color.WHITE) }, COLORS[i % COLORS.size], 9))
        }
        shadowOf(app.packageManager).setApplicationIcon(app.packageName, appIcon(app.getDrawable(R.drawable.ic_daniel_emblem)!!, DanielScreen.NAVY, 7))
        onScreen(AppsActivity::class.java) { _, decor ->
            settle(3000)
            decor.findViewWithTag<View>("applis_liste").isVerticalScrollBarEnabled = false
            val screen = draw(decor, Color.BLACK)
            save(screen, "fiche-applis")
            val row = decor.findViewWithTag<View>("appli:fr.exemple.cuisine")
            piece(screen, row, "fiche-applis-une")
        }
    }

    private fun appIcon(image: Drawable, color: Int, margin: Int): Drawable = LayerDrawable(
        arrayOf(GradientDrawable().apply { cornerRadius = app.dp(11).toFloat(); setColor(color) }, InsetDrawable(image, app.dp(margin)))
    )

    @Test
    fun entretien() = onScreen(MaintenanceActivity::class.java) { _, decor ->
        scroll(decor)?.isVerticalScrollBarEnabled = false
        val screen = draw(decor, Color.BLACK)
        save(screen, "fiche-entretien")
        val tile = decor.findViewWithTag<View>("entretien_sante")
        piece(screen, tile, "fiche-entretien-bilan")
    }

    // ---------------------------------------------------------------- Daniel par-dessus une autre appli

    /** La vraie bulle flottante, avec ce qu'elle dit. */
    private fun bubble(state: Bubble.State, text: String, name: String) {
        ShadowSettings.setCanDrawOverlays(true)
        val b = Bubble(app, {}, {})
        b.show()
        b.setState(state)
        b.setLevel(0.2f)
        b.message(text)
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val root = Bubble::class.java.getDeclaredField("root").apply { isAccessible = true }.get(b) as View
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        save(draw(root), name)
        b.hide()
    }

    /** « Je n'entends pas mes appels » : ce que Daniel répond vraiment, puis il écoute la réponse avant de toucher à quoi que ce soit. */
    @Test
    fun bulleCorrige() {
        val found = Troubleshoot.sound(Troubleshoot.Issue.RING, Troubleshoot.SoundState(ring = 80, media = 60, call = 80, ringer = 0, dnd = false, bluetoothAudio = false))
        val said = Troubleshoot.speech(found)
        assertEquals("J'ai trouvé : ton téléphone est en mode silencieux. Je corrige ?", said)
        bubble(Bubble.State.LISTENING, said, "fiche-bulle-corrige")
    }

    /** « Montre-moi comment » : la carte, avec la consigne donnée pour un bouton nommé « Photo ». */
    @Test
    fun carteMontre() {
        val overlay = GuideOverlay(app, {}, {})
        val card = overlay.build()
        card.findViewWithTag<TextView>("guide:consigne").text = overlay.words(GuideCard("Touche « Photo ».", place = "En bas à gauche"))
        card.findViewWithTag<TextView>("guide:compteur").text = "2 sur 4"
        card.measure(View.MeasureSpec.makeMeasureSpec((330 * app.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        save(draw(card), "fiche-carte-montre")
    }

    /** La carte « Daniel te demande » (édition complète : les tâches de l'IA). */
    @Test
    fun question() {
        val c = Robolectric.buildActivity(Activity::class.java).setup()
        val a = c.get()
        val nb = '\u00A0'
        val v = AskCard(a, { _, _ -> }, {}).build(a, Questions.Question(1, "Dans Messages, j'envoie : « J'arrive à 12${nb}h${nb}30 avec le dessert ». C'est d'accord${nb}?"))
        v.measure(View.MeasureSpec.makeMeasureSpec(a.dp(420), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        save(draw(v), "fiche-question")
        c.pause().stop().destroy()
    }

    private companion object {
        val COLORS = listOf(0xFF5B5BF7, 0xFF3B82F6, 0xFF0EA5C6, 0xFF7C6CF8, 0xFF2F6BDB).map { it.toInt() }
    }
}
