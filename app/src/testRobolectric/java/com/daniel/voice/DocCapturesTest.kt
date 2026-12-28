package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Captures pour la documentation (README.md et docs/) : les vrais écrans de l'édition complète, sur un téléphone déjà réglé,
 * avec des données inventées et sans nom de marque. docs/images/source/generer.mjs les met en page.
 *
 * Ignoré par la suite normale, comme [ScreenCapturesTest]. Pour produire les images :
 *   ./gradlew -Probolectric=true -Pcaptures=true -PcapturesDir=/chemin :app:testCompletDebugUnitTest --tests com.daniel.voice.DocCapturesTest
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DocCapturesTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val outDir: File by lazy { File(System.getProperty("daniel.captures.dir") ?: "build/captures").apply { mkdirs() } }

    @Before
    fun setUp() {
        val p = System.getProperty("daniel.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        assumeTrue("la documentation décrit l'édition complète", Edition.AUTONOMOUS_AI)
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        ShadowEnvironment.addExternalDir(File(app.cacheDir, "sdcard").apply { mkdirs() }.absolutePath)
        Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }
    }

    @After fun rest() { running(false); AnswerAi.wire = null }

    // ---------------------------------------------------------------- outils

    /** Un téléphone où tout est autorisé et où Daniel est démarré, avec une clé Gemini si [ai]. */
    private fun ready(ai: Boolean = true) {
        Prefs(app).apiKey = if (ai) "cle-d-essai" else ""
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        shadowOf(app).grantPermissions(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.CAMERA,
            Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS
        )
        ShadowSettings.setCanDrawOverlays(true)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, ComponentName(app, ControlService::class.java).flattenToString())
        running(true)
    }

    private fun running(on: Boolean) {
        ReflectionHelpers.setStaticField(VoiceService::class.java, "instance", if (on) Robolectric.buildService(VoiceService::class.java).get() else null)
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", if (on) Robolectric.buildService(ControlService::class.java).get() else null)
    }

    private fun settle(ms: Long = 1500) = repeat(3) {
        ShadowLooper.idleMainLooper(ms / 3, TimeUnit.MILLISECONDS)
        Thread.sleep(80)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
    }

    private fun save(b: Bitmap, name: String) {
        val f = File(outDir, "$name.png")
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name vide", f.length() > 1000)
    }

    /** [background] transparent : ce qui n'est pas dessiné le reste (la bulle, une carte, les boutons par-dessus la caméra). */
    private fun draw(v: View, background: Int = Color.BLACK): Bitmap =
        Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { b ->
            Canvas(b).apply { drawColor(background); v.draw(this) }
        }

    private fun dp(v: Int) = (v * app.resources.displayMetrics.density).toInt()

    /** Ouvre un écran sur un téléphone de [height] points de haut, pour montrer une page entière sans la faire défiler. */
    private fun <T : Activity> open(cls: Class<T>, height: Int = 891, intent: Intent = Intent(app, cls), done: (T) -> Boolean = { true }, body: (T, View) -> Unit) {
        RuntimeEnvironment.setQualifiers("+h${height}dp")
        val c = Robolectric.buildActivity(cls, intent).setup()
        settle()
        val a = c.get()
        repeat(200) { if (!done(a)) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        settle(300)
        val decor = a.window.decorView
        all(decor).filterIsInstance<ScrollView>().forEach { it.isVerticalScrollBarEnabled = false }
        body(a, decor)
        c.pause().stop().destroy()
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun View.text(starts: String) = all(this).filterIsInstance<TextView>().first { it.isShown && it.text.startsWith(starts) }
    private fun View.tagged(tag: String): View = findViewWithTag(tag) ?: throw AssertionError("pas de « $tag » à l'écran")
    private fun Any.field(name: String): Any? = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)

    /** La partie de l'écran qui va de [from] à [to], sur toute la largeur, avec un peu de place [above] et dessous ([margin]). */
    private fun cut(decor: View, name: String, from: View?, to: View?, margin: Int = 12, above: Int = margin) {
        fun top(v: View) = IntArray(2).also { v.getLocationInWindow(it) }[1]
        val y0 = from?.let { (top(it) - dp(above)).coerceAtLeast(0) } ?: 0
        val y1 = to?.let { (top(it) + it.height + dp(margin)).coerceAtMost(decor.height) } ?: decor.height
        save(Bitmap.createBitmap(draw(decor), 0, y0, decor.width, y1 - y0), name)
    }

    /** Une vue seule, sans rien autour. */
    private fun alone(v: View, name: String, width: Int = 0) {
        v.measure(if (width > 0) View.MeasureSpec.makeMeasureSpec(dp(width), View.MeasureSpec.EXACTLY) else View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        save(draw(v, Color.TRANSPARENT), name)
    }

    // ---------------------------------------------------------------- premiers pas

    @Test fun premierLancement() = open(MainActivity::class.java, 760) { _, d -> save(draw(d), "premier-lancement") }

    @Test fun accueil() {
        ready()
        open(MainActivity::class.java, 960) { _, d -> save(draw(d), "accueil") }
    }

    @Test fun accueilBoutons() {
        ready()
        open(MainActivity::class.java, 1700) { _, d -> cut(d, "accueil-boutons", d.text("Que veux-tu faire"), d.tagged("accueil_parametres"), 4) }
    }

    @Test fun autorisations() = open(SettingsActivity::class.java, 1200, SettingsActivity.pageIntent(app, SettingsActivity.Page.ACCESS)) { _, d ->
        cut(d, "autorisations", null, d.text("Infos sur l'appli"), 30)
    }

    @Test fun voix() {
        ready()
        open(SettingsActivity::class.java, 1300, SettingsActivity.pageIntent(app, SettingsActivity.Page.VOICE)) { _, d -> cut(d, "voix", null, d.text("Tu peux aussi ajouter la tuile"), 22) }
    }

    @Test fun cleGemini() {
        ready(ai = false)
        open(SettingsActivity::class.java, 1500, Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true)) { _, d ->
            all(d).filterIsInstance<ScrollView>().first().scrollTo(0, 0); settle(300)
            cut(d, "cle-gemini", null, d.tagged("param_coller"), 30)
        }
    }

    @Test fun bullesAide() {
        ready(); Prefs(app).resetTours()
        open(MainActivity::class.java, 891, Intent(app, MainActivity::class.java).putExtra(TutorialBubbles.EXTRA_SHOW_TOUR, true)) { _, d ->
            settle(2500); save(draw(d), "bulle-aide")
        }
    }

    // ---------------------------------------------------------------- la bulle et son visage

    @Test fun visages() = Bubble.State.entries.forEach { s ->
        val face = BubbleFace(app).apply { state = s; level = if (s == Bubble.State.LISTENING) 0.55f else 0f }
        alone(LinearLayout(app).apply { addView(face, LinearLayout.LayoutParams(dp(160), dp(160))) }, "visage-${s.name.lowercase()}")
    }

    /** La vraie bulle flottante, avec ce qu'elle affiche. */
    private fun bubble(state: Bubble.State, text: String, name: String) {
        ShadowSettings.setCanDrawOverlays(true)
        val b = Bubble(app, {}, {})
        b.show(); b.setState(state); b.setLevel(0.45f); b.message(text)
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        alone(b.field("root") as View, name)
        b.hide()
    }

    @Test fun bulles() {
        bubble(Bubble.State.LISTENING, "« ouvre la météo »", "bulle-ecoute")
        bubble(Bubble.State.SPEAKING, "J'appelle Marie.", "bulle-appelle")
        // « Je n'entends pas mes appels » : ce que Daniel répond vraiment
        val found = Troubleshoot.sound(Troubleshoot.Issue.RING, Troubleshoot.SoundState(ring = 80, media = 60, call = 80, ringer = 0, dnd = false, bluetoothAudio = false))
        bubble(Bubble.State.LISTENING, Troubleshoot.speech(found), "bulle-corrige")
    }

    /** La vraie carte de « Montre-moi comment ». */
    @Test fun carteMontre() {
        val overlay = GuideOverlay(app, {}, {})
        val card = overlay.build()
        card.findViewWithTag<TextView>("guide:consigne").text = overlay.words(GuideCard("Touche « Photo ».", place = "En bas à gauche"))
        card.findViewWithTag<TextView>("guide:compteur").text = "2 sur 4"
        alone(card, "carte-montre", 330)
    }

    // ---------------------------------------------------------------- voir : les boutons et les réponses, par-dessus la caméra

    /** L'écran de la caméra sans son image, absente du téléphone simulé : generer.mjs met ce qu'elle voit derrière. */
    private fun camera(name: String, pieces: Map<String, String> = emptyMap(), height: Int = 800, body: (EyesActivity) -> Unit) {
        ready()
        running(false)   // sans caméra, l'écran parlerait au service, qui n'est pas vraiment lancé
        open(EyesActivity::class.java, height) { a, d ->
            a.call("showCaption", String::class.java, "")
            (a.field("status") as TextView).text = "Vise, puis touche ce que tu veux, ou dis « Daniel, lis ce texte »"
            body(a)
            val preview = a.field("preview") as PreviewView
            preview.visibility = View.GONE
            (preview.parent as View).setBackgroundColor(Color.TRANSPARENT)
            a.window.setBackgroundDrawable(null)
            settle(300)
            save(draw(d, Color.TRANSPARENT), name)
            pieces.forEach { (view, piece) -> save(draw(a.field(view) as View, Color.TRANSPARENT), piece) }
        }
    }

    private fun EyesActivity.call(name: String, type: Class<*>, value: Any) = EyesActivity::class.java.getDeclaredMethod(name, type).apply { isAccessible = true }.invoke(this, value)

    private fun EyesActivity.asks(question: String) {
        (field("proposalText") as TextView).text = question
        (field("proposalCard") as View).visibility = View.VISIBLE
    }

    @Test fun cameraVise() = camera("camera-vise", height = 584) { a -> (a.field("status") as TextView).text = "Je lis le courrier et je te l'explique…" }

    /** Un courrier expliqué : la phrase que Daniel compose à partir de la réponse de l'IA, puis le rappel qu'il propose. */
    @Test fun cameraCourrier() = camera("camera-courrier", mapOf("captionScroll" to "courrier-reponse")) { a ->
        val e = LetterExplainer.parse(
            """{"from":"la régie des eaux de Valmont","summary":"C'est ta facture d'eau pour les six derniers mois.","todo":"payer la facture, en ligne ou par chèque","deadline":"2027-01-15","amount":"64,20 euros","scam":false}"""
        )!!
        a.call("showCaption", String::class.java, LetterExplainer.speech(e))
        a.asks(LetterExplainer.reminder(e, now = SeeAndAct.parseIso("2027-01-04")!!)!!.question)
    }

    @Test fun cameraTraduction() = camera("camera-traduction") { a ->
        a.call(
            "showTranslation", PhotoTranslator.Result::class.java, PhotoTranslator.Result(
                "MENU DEL GIORNO\n\nMinestrone di verdure  6,50\nTagliatelle ai funghi porcini  12,00\nOrata al forno con patate  16,50\nTiramisù della casa  5,50\n\nCoperto 2,00 a persona",
                "MENU DU JOUR\n\nMinestrone de légumes  6,50\nTagliatelles aux cèpes  12,00\nDaurade au four et pommes de terre  16,50\nTiramisu maison  5,50\n\nCouvert : 2,00 par personne",
                "it", byAi = true
            )
        )
    }

    @Test fun cameraAgenda() = camera("camera-agenda") { a -> a.asks("Je vois un concert le 13 mars à 20 h. Je l'ajoute à ton agenda ?") }

    // ---------------------------------------------------------------- agir

    /** La carte « Daniel te demande », seule : la question qu'il pose vraiment avant d'envoyer un SMS. */
    @Test fun question() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val need = ConsentGuard.check("sms", null, ConsentGuard.Sight("", ""), contact = "Paul", text = "J'arrive à 12 h 30 avec le dessert")!!
        val nb = '\u00A0'
        val text = need.question.replace("12 h 30", "12${nb}h${nb}30").replace(" ?", "$nb?").replace("« ", "«$nb").replace(" »", "$nb»")
        val card = AskCard(a, { _, _ -> }, {}).build(a, Questions.Question(1, text))
        card.measure(View.MeasureSpec.makeMeasureSpec(dp(411), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        save(trim(draw(card, Color.TRANSPARENT)), "question")
    }

    /** Sans le vide transparent tout autour. */
    private fun trim(b: Bitmap): Bitmap {
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        val seen = px.indices.filter { Color.alpha(px[it]) > 0 }
        val left = seen.minOf { it % b.width }; val right = seen.maxOf { it % b.width }
        val top = seen.first() / b.width; val bottom = seen.last() / b.width
        return Bitmap.createBitmap(b, left, top, right - left + 1, bottom - top + 1)
    }

    @Test fun taches() {
        ready()
        open(TasksHubActivity::class.java, 1300) { _, d ->
            cut(d, "taches-mission", d.text("Confier une longue tâche"), d.tagged("taches_missions"), 14)
            cut(d, "taches-regarde", d.text("Regarde-moi faire"), d.tagged("taches_regarde"), 14, above = 2)
        }
    }

    @Test fun journal() {
        ready()
        val now = System.currentTimeMillis()
        Missions.save(app, Missions.Mission(
            id = now - 3_600_000, goal = "Retrouver mes factures du mois et envoyer le total à Paul", mission = true,
            started = now - 3_600_000, ended = now - 3_300_000, status = Missions.Status.DONE,
            plan = mutableListOf("Ouvrir la messagerie", "Chercher « facture » sur le mois", "Noter chaque montant", "Envoyer le total à Paul"),
            steps = mutableListOf(Missions.Step(now - 3_590_000, "Ouvre Mail"), Missions.Step(now - 3_550_000, "Cherche « facture »")),
            notes = mutableListOf("Électricité 64,20 euros", "Internet 29,99 euros", "Téléphone 12,99 euros"),
            report = "Trois factures ce mois-ci : électricité 64,20 euros, internet 29,99 euros, téléphone 12,99 euros. Total : 107,18 euros. Le total est envoyé à Paul.",
            verified = true, check = "Les trois factures sont dans le total.",
            acts = mutableListOf("Envoi à Paul Martin, dans Mail : « Total du mois : 107,18 euros »"),
        ))
        open(MissionsActivity::class.java, 1000, MissionsActivity.intent(app, now - 3_600_000)) { _, d -> cut(d, "journal", null, d.text("4. Envoyer"), 26) }
    }

    @Test fun automatisations() {
        ready()
        fun rule(phrase: String, kind: Automations.Kind, param: String, act: Automations.Act, command: String = "") =
            Automations.add(app, Automations.Rule(0, phrase, kind, param, act, command))
        rule("Quand la batterie est pleine, préviens-moi", Automations.Kind.BATTERY_FULL, "", Automations.Act.NOTIFY)
        rule("Quand Paul m'écrit, lis-moi son message", Automations.Kind.MESSAGE_FROM, "paul", Automations.Act.READ)
        rule("Quand je branche mon casque, mets de la musique", Automations.Kind.HEADPHONES, "", Automations.Act.COMMAND, "mets de la musique")
        open(AutomationsActivity::class.java, 900) { _, d ->
            cut(d, "automatisations", null, all(d).filterIsInstance<TextView>().last { it.isShown && it.text.toString() == "Supprimer" }, 26)
        }
    }

    /** Des applis de tous les jours, sans marque. */
    @Test fun applis() {
        ready()
        val fakes = FakeApps(app)
        listOf(
            Triple("Annonces", R.drawable.ic_web, true), Triple("Cuisine", R.drawable.ic_guide, true), Triple("Films", R.drawable.ic_play, true),
            Triple("Horloge", R.drawable.ic_alarm, false), Triple("Messages", R.drawable.ic_notes, false), Triple("Musique", R.drawable.ic_music, true),
        ).forEachIndexed { i, (name, icon, search) ->
            val pkg = "fr.exemple.${TextUtil.norm(name)}"
            if (search) fakes.install(name, pkg, FakeApps.search()) else fakes.install(name, pkg)
            shadowOf(app.packageManager).setApplicationIcon(pkg, appIcon(app.getDrawable(icon)!!.mutate().apply { setTint(Color.WHITE) }, COLORS[i % COLORS.size], 9))
        }
        shadowOf(app.packageManager).setApplicationIcon(app.packageName, appIcon(app.getDrawable(R.drawable.ic_daniel_emblem)!!, DanielScreen.NAVY, 7))
        open(AppsActivity::class.java, 700) { _, d ->
            settle(3000)
            d.tagged("applis_liste").isVerticalScrollBarEnabled = false
            cut(d, "applis", null, d.tagged("appli:fr.exemple.musique"))
        }
    }

    private fun appIcon(image: Drawable, color: Int, margin: Int): Drawable = LayerDrawable(
        arrayOf(GradientDrawable().apply { cornerRadius = dp(11).toFloat(); setColor(color) }, InsetDrawable(image, dp(margin)))
    )

    // ---------------------------------------------------------------- les questions fréquentes

    @Test fun questions() { ready(); open(AnswerActivity::class.java, 1100) { _, d -> cut(d, "questions", null, d.tagged("question:${ReadyAnswers.PDF}"), 14) } }

    @Test fun reponse() = answer(ReadyAnswers.question(ReadyAnswers.CAPTURE), AnswerSamples.CAPTURE) { d -> cut(d, "reponse", null, d.tagged("question:reponse"), 14) }

    /** Un numéro inventé, dont la fin est cachée : aucun vrai numéro dans la documentation. */
    @Test fun numero() = answer("à qui est le 01 62 00 00 00", AnswerSamples.NUMBER) { d ->
        (d.tagged("numero:affiche") as TextView).text = "01 62 \u2022\u2022 \u2022\u2022 \u2022\u2022"
        cut(d, "numero", null, d.tagged("numero:resultat"), 14)
    }

    /** [text] : un exemple de ce que l'IA répond. */
    private fun answer(question: String, text: String, body: (View) -> Unit) {
        ready(); AnswerSamples.play(text)
        open(AnswerActivity::class.java, 1300, AnswerActivity.intent(app, question), done = { it.window.decorView.findViewWithTag<View>("question:ecouter") != null }) { _, d -> body(d) }
    }

    // ---------------------------------------------------------------- veiller

    @Test fun verifier() {
        ready(ai = false)
        open(ScamActivity::class.java, 1200) { _, d ->
            (d.tagged("verif:champ") as EditText).setText("Votre colis est en attente. Réglez 1,95 € de frais avant ce soir : http://colis-en-attente.example/payer")
            d.tagged("verif:verifier").performClick()
            settle(600)
            val card = d.tagged("verif_resultat") as ViewGroup
            cut(d, "verifier", null, card)
            // Le verdict seul, sans les boutons qui le suivent
            (0 until card.childCount).map { card.getChildAt(it) }.filter { it.tag !in listOf("verif:titre", "verif:raisons", "verif:conseil") }.forEach { it.visibility = View.GONE }
            settle(300)
            save(draw(card, Color.TRANSPARENT), "verdict")
        }
    }

    @Test fun entretien() {
        ready()
        open(MaintenanceActivity::class.java, 1300) { _, d ->
            cut(d, "entretien", null, d.tagged("entretien_applis"))
        }
        // Le dépannage, comme si l'écran avait défilé jusque-là
        open(MaintenanceActivity::class.java, 2200) { _, d ->
            val top = IntArray(2).also { d.text("Dépannage").getLocationInWindow(it) }[1] - dp(6)
            save(Bitmap.createBitmap(draw(d), 0, top, d.width, dp(640)), "depannage")
        }
    }

    /** Un téléphone qui va bien. */
    @Test fun bilan() {
        ready()
        val patch = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date(System.currentTimeMillis() - 50L * 86_400_000))
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SECURITY_PATCH", patch)
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 82).putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD).putExtra(BatteryManager.EXTRA_TEMPERATURE, 290)
                .putExtra(BatteryManager.EXTRA_VOLTAGE, 4100).putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                .putExtra(BatteryManager.EXTRA_TECHNOLOGY, "Li-ion")
        )
        open(HealthActivity::class.java, 1100, done = { it.field("analyzing") == false }) { _, d -> save(draw(d), "bilan") }
    }

    @Test fun fichiers() {
        ready()
        val root = Environment.getExternalStorageDirectory()
        fun file(dir: String, name: String, ko: Int) = File(File(root, dir).apply { mkdirs() }, name).apply { writeBytes(ByteArray(ko * 1024)) }
        file("Documents", "Bail.pdf", 840); file("Download", "Notice.pdf", 2300); file("Pictures", "Jardin.jpg", 3100)
        DanielTrash.dir(app)?.let { DanielTrash.moveToTrash(it, file("Download", "Vieille archive.zip", 5200)) }
        open(FileManagerActivity::class.java, 891, done = { it.field("index") != null }) { _, d -> settle(3000); save(draw(d), "fichiers") }
    }

    @Test fun memoire() {
        ready()
        val sc = Shortcuts(app)
        sc.saveLearned("ouvre la météo", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("name", "Météo")))
        sc.setAlias("bonne nuit", "mode silencieux puis éteins la lampe")
        open(MemoryActivity::class.java, 900) { _, d -> cut(d, "memoire", null, d.text("Refuser"), 26) }
    }

    private companion object {
        val COLORS = listOf(0xFF5B5BF7, 0xFF3B82F6, 0xFF0EA5C6, 0xFF7C6CF8, 0xFF2F6BDB).map { it.toInt() }
    }
}
