package com.pasapasdev.guidage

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
 * Avec -PcapturesLang=en, les mêmes écrans sur un téléphone réglé en anglais.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xxhdpi")
class ScreenCapturesTest : Screens() {

    private val english = System.getProperty("guidage.captures.langue") == "en"
    private fun t(fr: String, en: String) = if (english) en else fr

    private val outDir: File by lazy { File(System.getProperty("guidage.captures.dir") ?: "build/captures").apply { mkdirs() } }

    @Before
    fun setUp() {
        val p = System.getProperty("guidage.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        if (english) { RuntimeEnvironment.setQualifiers("+en-rUS"); Lang.load(app); assertTrue("l'anglais", Lang.now === Lang.ENGLISH && Lang.phone === Lang.ENGLISH) }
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
        fun tap(vararg l: String) = l.map { TaskStep(TaskStep.Kind.TAP, it) }
        Knacks(app).keep(t("Écrire à Marie", "Write to Mary"), tap(t("Marie", "Mary"), "Message", t("Bonne nuit", "Good night"), t("Envoyer", "Send")))
        Knacks(app).keep(t("Voir mes photos de vacances", "See my holiday photos"), tap("Albums", t("Vacances", "Holidays")))
        Knacks(app).keep(t("Lancer ma radio", "Start my radio"), tap("Radios", t("Mes favoris", "My favorites"), t("Écouter", "Listen")))
    }

    private fun reflexes() = (if (english) listOf("Remind me to take out the trash every Tuesday at 7 pm", "When Paul texts me, read me the message", "Let me know if a stranger sends me a link")
        else listOf("Rappelle-moi de sortir les poubelles tous les mardis à 19 h", "Quand Paul m'écrit, lis-moi son message", "Préviens-moi si un inconnu m'envoie un lien")).forEach { Automations.add(app, Automations.read(it)!!) }

    @Test fun accueil() { knacks(); reflexes(); shot("accueil", MainActivity::class.java, 1240) }

    @Test @Config(fontScale = 1.5f) fun accueilGrandTexte() = shot("accueil-grand-texte", MainActivity::class.java, 1900)

    /** Un téléphone où rien n'est encore réglé. */
    private fun fresh() {
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        prefs.apiKey = ""
    }

    @Test fun voix() {
        val fits = VoicePack.fits
        try {
            VoicePack.fits = { true }
            shot("voix", VoiceActivity::class.java, 1500)
            shot("bulle-voix", VoiceActivity::class.java) { a -> Bubbles.show(a, Tour.VOICE); idle(); a.touch("bulles:suivant") }
            VoicePack.dir(app).mkdirs(); prefs.reader = Reader.PAUL.name
            shot("voix-installees", VoiceActivity::class.java, 2300) { a -> a.touch("voix:autres"); a.touch("voix:liste") }
        } finally { VoicePack.fits = fits; prefs.reader = ""; VoicePack.delete(app) }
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
        if (!Edition.PLAY) shot("reglage-refuse", ScreenSetupActivity::class.java, 1240) { it.touch("reglage:grise") }
        // Xiaomi remplace la question d'Android par une page entière
        org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")
        shot("reglage-danger", ScreenSetupActivity::class.java, 1500) { a -> repeat(3) { a.touch("essai:toucher") } }
        shot("reglage-danger-2", ScreenSetupActivity::class.java, 1500) { a -> repeat(4) { a.touch("essai:toucher") } }
    }

    /** L'IA incluse, dans les versions qui la proposent. */
    @Test fun iaIncluse() {
        IncludedAi.address = "https://relais.test"
        fun step(name: String, height: Int) = shot(name, WelcomeActivity::class.java, height, WelcomeActivity.intent(app).putExtra("etape", WelcomeActivity.Step.AI.ordinal))
        try {
            fresh(); shot("ia-incluse", AiSetupActivity::class.java, 980); shot("ia-incluse-prete", AiSetupActivity::class.java, 720) { it.touch("ia:incluse") }; prefs.includedAi = false
            fresh(); step("pas-ia", 1100)
            fresh(); prefs.lentKey = "Claire" to "cle"; step("pas-cle-pretee", 1240); prefs.lentKey = null
            fresh(); shot("lien-ia", RelativeActivity::class.java, 1100, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("guidage://aide?" + HelpLink("Claire", letters = true, voice = true, remote = true, ai = true, ask = t("envoyer une photo sur WhatsApp", "send a photo on WhatsApp")).query())))
            fresh(); prefs.bigLetters = true; step("pas-ia-grand", 1500)
        } finally { IncludedAi.address = BuildConfig.RELAY_URL }
    }
    @Test fun ajouterGemini() { fresh(); shot("ajouter-gemini", AiSetupActivity::class.java, 980) }
    @Test fun aider() = shot("aider", HelpActivity::class.java, 1100) { it.tagged<android.widget.EditText>("aider:prenom")!!.setText("Claire") }
    @Test fun lienDunProche() { fresh(); shot("lien", RelativeActivity::class.java, 891, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("guidage://aide?" + HelpLink("Claire", letters = true, voice = true, remote = true, ask = t("envoyer une photo sur WhatsApp", "send a photo on WhatsApp")).query()))) }

    @Test fun bulles() {
        fresh()
        shot("bulle-accueil", MainActivity::class.java) { a -> Bubbles.show(a, Tour.HOME); idle(); a.touch("bulles:suivant") }
        knacks()
        shot("bulle-tours", MainActivity::class.java) { a -> Bubbles.show(a, Tour.MORE); idle() }
        shot("bulle-parametres", SettingsActivity::class.java) { a -> Bubbles.show(a, Tour.SETTINGS); idle(); repeat(4) { a.touch("bulles:suivant") } }
    }

    @Test fun tours() { knacks(); shot("tours", KnacksActivity::class.java) }
    @Test fun reflexesListe() { reflexes(); shot("reflexes", AutomationsActivity::class.java, 1300) }

    /** Un réflexe à relire : compris sans IA, à compléter, proposé par l'IA, et activé. */
    @Test fun reflexesARelire() {
        val weekly = t("Rappelle-moi de sortir les poubelles tous les mardis à 19 h", "Remind me to take out the trash every Tuesday at 7 pm")
        shot("reflexe", ReflexActivity::class.java, 1230, ReflexActivity.said(app, weekly))
        shot("reflexe-message", ReflexActivity::class.java, 1300, ReflexActivity.said(app, t("Quand Paul m'écrit, lis-moi son message", "When Paul texts me, read me the message")))
        shot("reflexe-idee", ReflexActivity::class.java, 1500, ReflexActivity.edit(app, ReflexIdeas.ALL[0].ideas.first { RuleActions.blank(it.rule.actions.first()) != null || it.rule.date.isNotEmpty() }.rule))
        shot("reflexe-fait", ReflexActivity::class.java, 1000, ReflexActivity.said(app, weekly)) { it.touch("reflexe:activer") }
        shot("reflexe-perdu", ReflexActivity::class.java, 1000, ReflexActivity.said(app, "?"))
        fresh(); shot("reflexe-accord", ReflexActivity::class.java, 1000, ReflexActivity.said(app, t("Le premier beau jour du printemps, fais quelque chose", "On the first sunny day of spring, do something")))
        for (i in ReflexIdeas.ALL.indices) shot("idees-$i", AutomationsActivity::class.java, 1700) { it.touch("reflexe:theme$i") }
    }

    /** La grande carte d'un rappel, telle qu'elle se pose par-dessus les applis. */
    @Test fun rappel() {
        val text = t("Arroser les fleurs", "Water the flowers")
        for ((name, goal) in listOf("rappel" to "", "rappel-montrer" to text)) {
            val v = Pill(app).panelView(tr("Rappel de {0}", Automations.clock("08:00")), if (goal.isEmpty()) text else t("Écrire à Marie sur WhatsApp", "Text Mary on WhatsApp"), listOfNotNull(
                if (goal.isEmpty()) null else Pill.Choice(tr("Montre-moi"), "a", true) {}, Pill.Choice(tr("C'est fait"), "b", goal.isEmpty()) {}, Pill.Choice(tr("Dans 10 minutes"), "c", false) {}))
            v.measure(View.MeasureSpec.makeMeasureSpec((380 * app.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            save(v, name)
        }
    }
    @Test fun questions() = shot("questions", AnswerActivity::class.java, 1000)

    @Test fun reponse() {
        AnswerSamples.play(t(AnswerSamples.CAPTURE, AnswerSamples.SCREENSHOT))
        shot("reponse", AnswerActivity::class.java, 891, AnswerActivity.intent(app, t("Comment faire une capture d'écran ?", "How do I take a screenshot?")), ready = { it.tagged<View>("question:ecouter") != null })
    }

    /** La même page, selon ce que Guidâge peut montrer : dans l'appli, sur un dessin, ou après un bouton. */
    @Test fun reponses() {
        FakeApps(app).run { install("Instagram", "com.instagram.android"); install("Photos", "com.google.android.apps.photos") }
        fun page(name: String, question: String, height: Int = 1500, answer: String = t(AnswerSamples.CAPTURE, AnswerSamples.SCREENSHOT)) {
            AnswerSamples.play(answer)
            shot("reponse-$name", AnswerActivity::class.java, height, AnswerActivity.intent(app, question), ready = { it.tagged<View>("question:ecouter") != null })
        }
        page("whatsapp", ReadyAnswers.question(ReadyAnswers.BLOCKED), 1000)
        page("envoyer", t("Comment envoyer une photo sur WhatsApp ?", "How do I send a photo on WhatsApp?"), 1000)
        prefs.setSeen(Tour.ANSWER.key, true)
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        page("whatsapp-dessin", ReadyAnswers.question(ReadyAnswers.BLOCKED))
        page("instagram", ReadyAnswers.question(ReadyAnswers.INSTAGRAM), 1600)
        page("facebook", ReadyAnswers.question(ReadyAnswers.FACEBOOK), 1600)
        page("pdf", ReadyAnswers.question(ReadyAnswers.PDF))
        page("mail", ReadyAnswers.question(ReadyAnswers.MAIL))
        page("qr", ReadyAnswers.question(ReadyAnswers.QR))
        page("masque", ReadyAnswers.question(ReadyAnswers.HIDDEN))
        page("libre", t("Comment agrandir les lettres de mes messages ?", "How do I make the letters bigger in my messages?"), 1700,
            t("Les lettres s'agrandissent dans les réglages du téléphone.\n1. Ouvre Paramètres.\n2. Touche Affichage, puis Taille du texte.\n3. Fais glisser le point vers la droite.",
                "You can make the letters bigger in the phone's settings.\n1. Open Settings.\n2. Tap Display, then Font size.\n3. Slide the dot to the right."))
        // Sans IA : les étapes d'une recherche, et celles d'une démarche dont le site officiel est connu
        FakeApps(app).chrome(); prefs.apiKey = ""
        page("internet", t("Comment chercher une recette de crêpes sur internet ?", "How do I search for a pancake recipe on the internet?"), 2100)
        page("officiel", t("Comment renouveler ma carte d'identité ?", "How do I renew my passport?"), 2100)
    }

    /** La main qui montre un geste par-dessus l'appli. */
    @Test fun mains() {
        val d = app.resources.displayMetrics.density
        val cls = Class.forName("com.pasapasdev.guidage.GuideOverlay\$Ring")
        val w = (200 * d).toInt(); val h = (430 * d).toInt()
        val moves = listOf("up", "down", "left", "shade", "shade2", "hold")
        val b = Bitmap.createBitmap(4 * (w + 20), moves.size * (h + 20), Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(Color.GRAY) }
        moves.forEachIndexed { i, m ->
            val v = cls.getDeclaredConstructor(android.content.Context::class.java).apply { isAccessible = true }.newInstance(app) as View
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
            val card = android.graphics.RectF(10 * d, h * 0.66f, w - 10 * d, h - 20 * d)
            cls.getDeclaredMethod("point", Zone::class.java, android.graphics.RectF::class.java, Boolean::class.java, String::class.java).apply { isAccessible = true }
                .invoke(v, if (m == "hold") Zone((120 * d).toInt(), (90 * d).toInt(), (170 * d).toInt(), (130 * d).toInt()) else null, card, true, m)
            var t = 0L
            listOf(300L, 800L, 1150L, 1650L).forEachIndexed { k, to ->
                idle(to - t); t = to
                c.save(); c.translate(k * (w + 20f), i * (h + 20f)); c.clipRect(0, 0, w, h); c.drawColor(Color.WHITE); v.draw(c)
                c.drawRect(card, android.graphics.Paint().apply { color = AppScreen.NIGHT }); c.restore()
            }
        }
        FileOutputStream(File(outDir, "mains.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun parametres() { prefs.remoteHelp = true; prefs.relatives = setOf("Claire"); shot("parametres", SettingsActivity::class.java, 1700) }
    @Test fun accord() { prefs.accessConsent = false; shot("accord", ConsentActivity::class.java, 1100) }
    @Test fun signaler() = shot("signaler", AiReportActivity::class.java, 891, Intent(app, AiReportActivity::class.java).putExtra("reponse", t("Appuie sur Marche et Volume moins.", "Press Power and Volume down.")))

    /** Chaque dessin animé, à quatre instants : une planche pour les relire d'un coup d'œil. */
    @Test fun gestes() {
        val d = app.resources.displayMetrics.density
        fun sheet(name: String, scenes: List<Demo.Scene>, brand: ReadyAnswers.Brand) {
            val w = (330 * d).toInt(); val h = (DemoPainter.HEIGHT * d).toInt(); val gap = (10 * d).toInt()
            val painter = DemoPainter(app, brand) { l -> if (l == "WhatsApp") app.getDrawable(R.drawable.ic_emblem) else null }
            val b = Bitmap.createBitmap(4 * (w + gap), scenes.size * (h + gap), Bitmap.Config.ARGB_8888)
            val c = Canvas(b).apply { drawColor(AppScreen.PAPER) }
            scenes.forEachIndexed { i, s ->
                listOf(0.15f, 0.36f, DemoPainter.still(s), 0.86f).forEachIndexed { k, t ->
                    c.save(); c.translate(k * (w + gap).toFloat(), i * (h + gap).toFloat()); c.clipRect(0, 0, w, h); c.drawColor(Color.WHITE)
                    painter.draw(c, s, t, 330f); c.restore()
                }
            }
            FileOutputStream(File(outDir, "gestes-$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun ready(key: String, brand: ReadyAnswers.Brand) = Demo.ready(ReadyAnswers.of(key, brand)!!)
        sheet("capture", ready(ReadyAnswers.CAPTURE, ReadyAnswers.Brand.XIAOMI) + ready(ReadyAnswers.CAPTURE, ReadyAnswers.Brand.SAMSUNG).last(), ReadyAnswers.Brand.XIAOMI)
        sheet("ordinateur", ready(ReadyAnswers.COMPUTER, ReadyAnswers.Brand.OTHER), ReadyAnswers.Brand.OTHER)
        sheet("whatsapp", ready(ReadyAnswers.BLOCKED, ReadyAnswers.Brand.OTHER), ReadyAnswers.Brand.OTHER)
        sheet("qr", ready(ReadyAnswers.QR, ReadyAnswers.Brand.OTHER) + ready(ReadyAnswers.HIDDEN, ReadyAnswers.Brand.OTHER), ReadyAnswers.Brand.OTHER)
        sheet("trajet", Demo.of(listOf(GuideStep(Act.OPEN, app = "WhatsApp"), GuideStep(Act.PICK, say = "Touche la discussion de ton choix."), GuideStep(Act.TAP, listOf("Joindre"), "bas droite", say = "Touche le trombone."),
            GuideStep(Act.TAP, listOf("Galerie"), say = "Touche Galerie."), GuideStep(Act.PICK, say = "Choisis ta photo."), GuideStep(Act.LONG, listOf("Micro"), "bas droite", say = "Garde le doigt appuyé sur le micro et parle."))), ReadyAnswers.Brand.OTHER)
        sheet("autres", Demo.of(listOf(GuideStep(Act.LONG, say = "Garde le doigt appuyé sur la discussion."), GuideStep(Act.TYPE, listOf("Prénom"), say = "Écris son prénom."), GuideStep(Act.ENTER, say = "Touche la loupe du clavier."),
            GuideStep(Act.SCROLL, listOf("Corbeille"), say = "Fais défiler."), GuideStep(Act.SWIPE, dir = "left"), GuideStep(Act.QUICK), GuideStep(Act.BACK))) + Demo.read("Touche Paramètres, puis Réseau et internet, puis Wi-Fi."), ReadyAnswers.Brand.XIAOMI)
    }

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
        card("carte", GuideCard(t("Touche « Photo ».", "Tap “Photo”."), place = t("En bas à gauche", "At the bottom left"), counter = t("2 sur 4", "2 of 4")))
        card("carte-premiere", GuideCard(Tour.GUIDE.steps.first().text, button = tr("J'ai compris")))
    }
}
