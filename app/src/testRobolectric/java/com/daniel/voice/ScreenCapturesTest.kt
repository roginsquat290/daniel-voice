package com.daniel.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Captures d'écran des écrans principaux, rendues par Robolectric (téléphone simulé, sans émulateur).
 * Format proche d'un Xiaomi récent : 411 x 891 dp, xxhdpi (1233 x 2673 px).
 *
 * Ignoré par la suite normale. Pour produire les images :
 *   ./gradlew --no-daemon -Probolectric=true -Pcaptures=true :app:testCompletDebugUnitTest --tests com.daniel.voice.ScreenCapturesTest
 * Dossier de sortie : -PcapturesDir=/chemin (par défaut app/build/captures).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenCapturesTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private val outDir: File by lazy {
        File(System.getProperty("daniel.captures.dir") ?: "build/captures").apply { mkdirs() }
    }

    @Before
    fun setUp() {
        val p = System.getProperty("daniel.captures")
        assumeTrue("Captures désactivées (ajouter -Pcaptures=true)", !p.isNullOrBlank() && p != "false")
        ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_MOUNTED)
        ShadowEnvironment.addExternalDir(File(ctx.cacheDir, "sdcard").apply { mkdirs() }.absolutePath)
        // Pas de bulle d'aide automatique sur les captures « normales »
        Tours.ALL.forEach { Prefs(ctx).setTourSeen(it.key, true) }
    }

    private fun settle(ms: Long = 1500) {
        repeat(3) {
            ShadowLooper.idleMainLooper(ms / 3, TimeUnit.MILLISECONDS)
            Thread.sleep(80)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
    }

    private fun draw(root: View): Bitmap {
        val w = root.width.coerceAtLeast(1)
        val h = root.height.coerceAtLeast(1)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.BLACK)
        root.draw(c)
        return b
    }

    private fun save(b: Bitmap, name: String) {
        val f = File(outDir, "$name.png")
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name vide", f.length() > 1000)
        println("Capture : ${f.absolutePath} (${b.width} x ${b.height})")
    }

    private fun firstScroll(v: View): ScrollView? {
        if (v is ScrollView && v.isShown) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) firstScroll(v.getChildAt(i))?.let { return it }
        return null
    }

    /** Capture l'écran, puis la suite de la page (jusqu'à trois écrans de plus) si elle défile. */
    private fun <T : Activity> capture(cls: Class<T>, name: String, intent: Intent? = null, scroll: Boolean = true, delay: Long = 1500, ready: (T) -> Boolean = { true }): T {
        val c = Robolectric.buildActivity(cls, intent ?: Intent(ctx, cls)).setup()
        settle(delay)
        val a = c.get()
        // Un calcul se fait hors du fil principal : l'image attend son résultat (10 s au plus)
        if (!ready(a)) {
            repeat(200) { if (!ready(a)) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
            settle()
        }
        val decor = a.window.decorView
        save(draw(decor), name)
        if (scroll) {
            val sv = firstScroll(decor)
            if (sv != null && sv.childCount > 0) {
                val max = (sv.getChildAt(0).height - sv.height + sv.paddingTop + sv.paddingBottom).coerceAtLeast(0)
                var y = 0
                var k = 1
                while (y < max && k <= 3) {
                    y = (y + (sv.height * 0.9).toInt()).coerceAtMost(max)
                    sv.scrollTo(0, y)
                    settle(300)
                    save(draw(decor), if (k == 1) "$name-suite" else "$name-suite$k")
                    k++
                }
            }
        }
        c.pause().stop().destroy()
        return a
    }

    private fun Activity.field(name: String): Any? = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun tourIntent(cls: Class<*>) = Intent(ctx, cls).putExtra(TutorialBubbles.EXTRA_SHOW_TOUR, true)

    private fun sampleMissions() {
        val now = System.currentTimeMillis()
        val done = Missions.Mission(
            id = now - 3_600_000, goal = "Retrouver mes factures du mois et en faire un récapitulatif", mission = true,
            started = now - 3_600_000, ended = now - 3_300_000, status = Missions.Status.DONE,
            plan = mutableListOf("Ouvrir la messagerie", "Chercher « facture » sur le mois", "Noter chaque montant", "Faire le récapitulatif"),
            steps = mutableListOf(
                Missions.Step(now - 3_590_000, "Ouvre Gmail"),
                Missions.Step(now - 3_550_000, "Cherche « facture décembre »"),
                Missions.Step(now - 3_500_000, "Note : électricité 64,20 euros"),
                Missions.Step(now - 3_450_000, "Note : internet 29,99 euros"),
                Missions.Step(now - 3_400_000, "Note : téléphone 12,99 euros"),
            ),
            notes = mutableListOf("Électricité 64,20 euros", "Internet 29,99 euros", "Téléphone 12,99 euros"),
            report = "Trois factures trouvées en décembre : électricité 64,20 euros, internet 29,99 euros, téléphone 12,99 euros. Total : 107,18 euros.",
            verified = true, check = "Toutes les factures du mois sont listées avec leur montant.",
            acts = mutableListOf("Envoi à Paul Martin, dans Gmail : « Voici le total de décembre »"),
        )
        val running = Missions.Mission(
            id = now - 120_000, goal = "Comparer les prix de trois aspirateurs sans fil", mission = true,
            started = now - 120_000, status = Missions.Status.RUNNING,
            plan = mutableListOf("Chercher les modèles", "Relever les prix", "Faire le tableau"),
            steps = mutableListOf(Missions.Step(now - 100_000, "Ouvre Chrome"), Missions.Step(now - 60_000, "Cherche « aspirateur sans fil comparatif »")),
        )
        Missions.save(ctx, done)
        Missions.save(ctx, running)
    }

    private fun sampleRules() {
        Automations.add(ctx, Automations.Rule(0, "Quand la batterie est pleine, préviens-moi", Automations.Kind.BATTERY_FULL, "", Automations.Act.NOTIFY, ""))
        Automations.add(ctx, Automations.Rule(0, "Quand Paul m'écrit, lis-moi son message", Automations.Kind.MESSAGE_FROM, "paul", Automations.Act.READ, ""))
    }

    @Test fun accueil() { capture(MainActivity::class.java, "01-accueil") }

    @Test fun accueilAide() {
        Prefs(ctx).resetTours()
        capture(MainActivity::class.java, "01-accueil-aide", tourIntent(MainActivity::class.java), scroll = false, delay = 2500)
    }

    @Test fun confierUneTache() {
        capture(TasksHubActivity::class.java, "02-confier-une-tache-sans-ia", scroll = false)
        Prefs(ctx).apiKey = "cle-d-essai"
        capture(TasksHubActivity::class.java, "02-confier-une-tache")
    }

    @Test fun confierUneTacheAide() {
        Prefs(ctx).resetTours()
        capture(TasksHubActivity::class.java, "02-confier-une-tache-aide", tourIntent(TasksHubActivity::class.java), scroll = false, delay = 2500)
    }

    @Test fun entretien() { capture(MaintenanceActivity::class.java, "03-entretien") }

    @Test fun journal() {
        sampleMissions()
        capture(MissionsActivity::class.java, "04-journal")
    }

    @Test fun journalAide() {
        sampleMissions()
        Prefs(ctx).resetTours()
        capture(MissionsActivity::class.java, "04-journal-aide", tourIntent(MissionsActivity::class.java), scroll = false, delay = 2500)
    }

    @Test fun journalDetail() {
        sampleMissions()
        val id = Missions.all(ctx).first { it.status == Missions.Status.DONE }.id
        capture(MissionsActivity::class.java, "04-journal-detail", MissionsActivity.intent(ctx, id))
    }

    @Test fun reglages() {
        Prefs(ctx).lastGuide = "1,2 s, trajet connu d'avance"
        capture(SettingsActivity::class.java, "05-reglages", scroll = false)
        SettingsActivity.Page.entries.filter { it != SettingsActivity.Page.MENU }.forEach {
            capture(SettingsActivity::class.java, "05-reglages-" + it.name.lowercase(), SettingsActivity.pageIntent(ctx, it))
        }
        capture(SettingsActivity::class.java, "05-reglages-cle", Intent(ctx, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true))
    }

    @Test fun guide() { capture(GuideActivity::class.java, "06-guide") }

    @Test fun memoire() {
        val sc = Shortcuts(ctx)
        sc.saveLearned("ouvre la météo", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("name", "Météo")))
        sc.saveLearned("ouvre la radio", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("name", "Radio")))
        sc.validateLearned("ouvre la radio")
        sc.setAlias("bonne nuit", "mode silencieux")
        capture(MemoryActivity::class.java, "07-memoire")
    }

    // ---- premières minutes avec Daniel : rien à montrer encore

    @Test fun journalVide() { capture(MissionsActivity::class.java, "04-journal-vide", scroll = false) }

    @Test fun memoireVide() { capture(MemoryActivity::class.java, "07-memoire-vide", scroll = false) }

    @Test fun automatisationsVides() { capture(AutomationsActivity::class.java, "08-automatisations-vide", scroll = false) }

    @Test fun mesApplications() {
        FakeApps(ApplicationProvider.getApplicationContext()).run {
            chrome(); youtube(); leboncoin(); facebook(); deezer()
            install("WhatsApp", "com.whatsapp", category = android.content.pm.ApplicationInfo.CATEGORY_SOCIAL)
            install("Belote", "com.exemple.belote", category = android.content.pm.ApplicationInfo.CATEGORY_GAME)
            install("Mes Comptes", "fr.exemple.comptes"); install("SNCF Connect", "com.vsct.vsc.mobile.horaireetresa.android")
        }
        capture(AppsActivity::class.java, "09-mes-applications", scroll = false)
    }

    /** La carte « Daniel te demande », posée par-dessus une fausse conversation. */
    private fun ask(q: Questions.Question, name: String) {
        val c = Robolectric.buildActivity(Activity::class.java).setup()
        val a = c.get()
        val d = a.resources.displayMetrics.density
        fun bubble(t: String, mine: Boolean) = android.widget.TextView(a).apply {
            text = t; textSize = 17f; setTextColor(Color.BLACK); setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 14 * d; setColor(if (mine) 0xFFD9FDD3.toInt() else Color.WHITE) }
        }
        val chat = android.widget.LinearLayout(a).apply {
            orientation = android.widget.LinearLayout.VERTICAL; setBackgroundColor(0xFFEDE6DC.toInt()); setPadding((12 * d).toInt(), (60 * d).toInt(), (12 * d).toInt(), 0)
            listOf("Tu viens dimanche ?" to false, "Oui, avec plaisir" to true, "Parfait. Tu arrives vers quelle heure ?" to false).forEach { (t, mine) ->
                addView(bubble(t, mine), android.widget.LinearLayout.LayoutParams(-2, -2).apply { topMargin = (10 * d).toInt(); gravity = if (mine) android.view.Gravity.END else android.view.Gravity.START })
            }
        }
        a.setContentView(android.widget.FrameLayout(a).apply {
            addView(chat, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(AskCard(a, { _, _ -> }, {}).build(a, q), android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM).apply { bottomMargin = (16 * d).toInt() })
        })
        settle()
        save(draw(a.window.decorView), name)
        c.pause().stop().destroy()
    }

    @Test fun questionOuiNon() = ask(Questions.Question(1, "J'envoie à « Paul Martin », dans WhatsApp : « J'arrive à 12 h 30 avec le dessert ». C'est d'accord ?", mission = "Répondre à Paul pour le repas de dimanche"), "10-question")

    @Test fun questionAuChoix() = ask(Questions.Question(2, "Le dentiste propose deux créneaux. Lequel préfères-tu ?", choices = listOf("Mardi à 9 h", "Jeudi à 14 h")), "10-question-choix")

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 1.6f)
    fun questionEnGrand() = ask(
        Questions.Question(3, "J'envoie à « cabinet@exemple.fr », dans Gmail : « Bonjour Madame, je vous confirme notre rendez-vous… ». C'est d'accord ?",
            "Bonjour Madame, je vous confirme notre rendez-vous de mardi à 10 heures. Pouvez-vous me dire quels papiers apporter ? Merci d'avance et bonne journée."), "10-question-grand")

    // ------------------------------------------------------------------ les questions fréquentes

    private fun answers(suffix: String) {
        val capture = ReadyAnswers.question(ReadyAnswers.CAPTURE)
        fun page(name: String, question: String? = null) = capture(AnswerActivity::class.java, "17-$name$suffix", AnswerActivity.intent(ctx, question))
        // Sans laisser passer le temps : au bout de quelques secondes, Daniel n'attend plus l'IA
        fun writing(name: String, question: String) = Robolectric.buildActivity(AnswerActivity::class.java, AnswerActivity.intent(ctx, question)).setup().run {
            repeat(20) { ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); Thread.sleep(10) }
            save(draw(get().window.decorView), "17-$name$suffix"); pause().stop().destroy()
        }
        try {
            page("questions-sans-ia")
            Prefs(ctx).apiKey = "cle-d-essai"
            page("questions")
            AnswerSamples.play("", end = false); writing("reponse-attente", capture)
            AnswerSamples.play(AnswerSamples.CAPTURE.substringBefore(" : un aperçu"), end = false); writing("reponse-s-ecrit", capture)
            AnswerSamples.play(AnswerSamples.CAPTURE); page("reponse", capture)
            AnswerSamples.play(AnswerSamples.NUMBER); page("reponse-numero", "à qui est le 01 62 00 00 00")
            FakeApps(ApplicationProvider.getApplicationContext()).install("WhatsApp", "com.whatsapp")
            AnswerSamples.play(AnswerSamples.PHOTO); page("reponse-trajet", "comment envoyer une photo sur WhatsApp")
            AnswerAi.wire = { _, _, _, _ -> throw CloudAi.CloudException("limite gratuite de Gemini atteinte pour le moment") }
            page("reponse-secours", capture)
        } finally { AnswerAi.wire = null; Prefs(ctx).apiKey = "" }
    }

    @Test fun reponses() = answers("")

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h569dp-xhdpi", fontScale = 1.3f)
    fun reponsesPetitTelephone() = answers("-petit")

    // ------------------------------------------------------------------ « Montre-moi comment »

    /** Une conversation inventée. Ce qu'elle dessine est exactement ce que Daniel lit pour placer sa carte. */
    private class FakeTalk(ctx: Context, private val state: State, private val keyboard: Int) : View(ctx) {
        enum class State { WAITING, HELD, LOCKED, ALBUM }

        val spots = ArrayList<Spot>()
        private val d = resources.displayMetrics.density
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private fun zone(l: Float, t: Float, r: Float, b: Float) = Zone((l * d).toInt(), (t * d).toInt(), (r * d).toInt(), (b * d).toInt())

        override fun onDraw(c: Canvas) {
            spots.clear()
            val w = width / d
            val low = (if (keyboard > 0) keyboard / d else height / d - 48)
            c.scale(d, d)
            fun fill(color: Long) { p.color = color.toInt() }
            fun box(l: Float, t: Float, r: Float, b: Float, round: Float, color: Long) { fill(color); c.drawRoundRect(l, t, r, b, round, round, p) }
            fun text(t: String, x: Float, y: Float, size: Float, color: Long, bold: Boolean = false) { fill(color); p.textSize = size; p.isFakeBoldText = bold; c.drawText(t, x, y, p) }
            fun icon(res: Int, cx: Float, cy: Float, color: Long, size: Float = 24f) = androidx.core.content.ContextCompat.getDrawable(context, res)!!.mutate().run {
                setTint(color.toInt()); setBounds((cx - size / 2).toInt(), (cy - size / 2).toInt(), (cx + size / 2).toInt(), (cy + size / 2).toInt()); draw(c)
            }
            fun button(label: String, l: Float, t: Float, r: Float, b: Float, field: Boolean = false) = spots.add(Spot(label, zone(l, t, r, b), clickable = true, editable = field)).let { }
            if (state == State.ALBUM) {
                fill(0xFFFFFFFF); c.drawRect(0f, 0f, w, height / d, p); icon(R.drawable.ic_close, 28f, 64f, 0xFF1F2937); text("Récents", 64f, 70f, 19f, 0xFF1F2937, true)
                val side = w / 3
                for (k in 0 until 21) { val x = side * (k % 3); val y = 96 + side * (k / 3); box(x + 1, y + 1, x + side - 1, y + side - 1, 0f, listOf(0xFFBFD7EA, 0xFFF4D6A0, 0xFFCDE7C9, 0xFFE8C7D8, 0xFFD8D2F0)[(k * 7) % 5]); button("Photo $k", x, y, x + side, y + side) }
                return
            }
            fill(0xFFEFE7DD); c.drawRect(0f, 0f, w, height / d, p)
            box(0f, 0f, w, 92f, 0f, 0xFFFFFFFF); icon(R.drawable.ic_arrow_back, 24f, 64f, 0xFF1F2937); button("Retour", 0f, 36f, 48f, 92f)
            fill(0xFF93C5FD); c.drawCircle(68f, 64f, 18f, p); text("M", 61f, 70f, 17f, 0xFFFFFFFF, true); text("Marie", 96f, 70f, 19f, 0xFF1F2937, true)
            icon(R.drawable.ic_camera, w - 120, 64f, 0xFF1F2937); button("Appel vidéo", w - 144, 36f, w - 96, 92f); icon(R.drawable.ic_phone, w - 72, 64f, 0xFF1F2937); button("Appel vocal", w - 96, 36f, w - 48, 92f)
            icon(R.drawable.ic_more, w - 24, 64f, 0xFF1F2937); button("Plus d'options", w - 48, 36f, w, 92f)
            listOf("On mange ensemble dimanche ?" to false, "Avec plaisir" to true, "Parfait, vers midi alors" to false, "J'apporte le dessert" to true, "Super, à dimanche" to false).forEachIndexed { k, (t, mine) ->
                val y = low - 392 + 64 * k
                p.textSize = 16f; val tw = p.measureText(t) + 24
                val x = if (mine) w - 10 - tw else 10f
                if (y > 100) { box(x, y, x + tw, y + 44, 12f, if (mine) 0xFFD9FDD3 else 0xFFFFFFFF); text(t, x + 12, y + 28, 16f, 0xFF1F2937); spots.add(Spot(t, zone(x, y, x + tw, y + 44), long = true)) }
            }
            val y = low - 28
            when (state) {
                State.WAITING -> {
                    box(6f, y - 24, w - 62, y + 24, 24f, 0xFFFFFFFF); icon(R.drawable.ic_face, 30f, y, 0xFF6B7280); button("Émoji", 6f, y - 24, 52f, y + 24); text("Message", 58f, y + 6, 17f, 0xFF9CA3AF); button("Message", 52f, y - 24, w - 158, y + 24, field = true)
                    p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 2f; fill(0xFF6B7280)
                    c.save(); c.rotate(40f, w - 134, y); c.drawRoundRect(w - 139, y - 11, w - 129, y + 11, 5f, 5f, p); c.drawLine(w - 134, y - 5, w - 134, y + 5, p); c.restore(); p.style = android.graphics.Paint.Style.FILL
                    button("Joindre", w - 158, y - 24, w - 110, y + 24); icon(R.drawable.ic_camera, w - 86, y, 0xFF6B7280); button("Appareil photo", w - 110, y - 24, w - 62, y + 24)
                    fill(0xFF1DAA61); c.drawCircle(w - 30, y, 24f, p); icon(R.drawable.ic_mic, w - 30, y, 0xFFFFFFFF); button("Message vocal", w - 54, y - 24, w - 6, y + 24)
                }
                State.HELD -> {
                    box(6f, y - 24, w - 62, y + 24, 24f, 0xFFFFFFFF); fill(0xFFEF4444); c.drawCircle(26f, y, 6f, p); text("0:04", 42f, y + 6, 17f, 0xFF1F2937); text("Fais glisser pour annuler", 110f, y + 6, 15f, 0xFF6B7280)
                    box(w - 50, y - 150, w - 10, y - 60, 20f, 0xFFFFFFFF); icon(R.drawable.ic_key, w - 30, y - 126, 0xFF6B7280)
                    fill(0xFF1DAA61); c.drawCircle(w - 30, y, 40f, p); icon(R.drawable.ic_mic, w - 30, y, 0xFFFFFFFF, 32f); button("Message vocal", w - 70, y - 40, w, y + 28)
                }
                State.LOCKED -> {
                    box(0f, y - 72, w, y + 28, 0f, 0xFFFFFFFF); text("0:12", 20f, y - 42, 17f, 0xFF1F2937); fill(0xFF9CA3AF); for (k in 0 until 40) c.drawRect(70f + 7 * k, y - 48 - (k * 37 % 11), 73f + 7 * k, y - 48 + (k * 37 % 11), p)
                    icon(R.drawable.ic_delete, 32f, y, 0xFF6B7280); button("Supprimer", 8f, y - 24, 56f, y + 24); icon(R.drawable.ic_pause, w / 2, y, 0xFFEF4444); button("Pause", w / 2 - 24, y - 24, w / 2 + 24, y + 24)
                    fill(0xFF1DAA61); c.drawCircle(w - 30, y, 24f, p); icon(R.drawable.ic_send, w - 30, y, 0xFFFFFFFF); button("Envoyer", w - 54, y - 24, w - 6, y + 24)
                }
                else -> {}
            }
            if (keyboard > 0) { fill(0xFFD5D9DE); c.drawRect(0f, low, w, height / d, p); for (r in 0 until 4) for (k in 0 until 10) box(4 + k * (w - 8) / 10 + 2, low + 10 + 54 * r, 4 + (k + 1) * (w - 8) / 10 - 2, low + 56 + 54 * r, 6f, 0xFFFFFFFF) }
            else { fill(0xFF111827); c.drawRect(0f, height / d - 48, w, height / d, p) }
        }
    }

    /** L'anneau, la carte et ce qui les relie, là où Daniel les met vraiment. [target] : le bouton entouré, vide s'il n'est pas encore trouvé. */
    private fun shows(name: String, target: String, say: String, act: Act = Act.TAP, at: String = "", counter: String = "2 sur 3", state: FakeTalk.State = FakeTalk.State.WAITING, keyboard: Int = 0, button: String = "") {
        val c = Robolectric.buildActivity(Activity::class.java).setup()
        val a = c.get()
        val talk = FakeTalk(a, state, keyboard)
        a.actionBar?.hide(); a.setContentView(talk); settle(300)
        val all = draw(a.window.decorView)
        val screen = GuideScreen("com.exemple", talk.spots.toList(), all.width, all.height, keyboardTop = keyboard)
        val spot = screen.spots.firstOrNull { it.label == target }
        val o = GuideOverlay(a, {}, {})
        o.around(GuidePlace.things(screen))
        o.show(GuideCard(say, counter, spot?.zone, button, place = if (say == GuideText.TALK) "" else if (spot != null) GuideText.place(spot.zone, screen) else GuideText.expected(at), at = at, free = act == Act.PICK, long = act == Act.LONG), keyboard)
        settle()
        android.view.inspector.WindowInspector.getGlobalWindowViews().filter { (it.layoutParams as? android.view.WindowManager.LayoutParams)?.title == "Daniel" }.forEach { v ->
            val p = v.layoutParams as android.view.WindowManager.LayoutParams
            Canvas(all).run { translate(p.x.toFloat(), p.y.toFloat()); v.draw(this) }
        }
        save(all, name)
        o.close(); settle(300)
        c.pause().stop().destroy()
    }

    private val hold = "Garde ton doigt appuyé sur le micro pour enregistrer."

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
    fun montreMoi() {
        shows("15-montre-micro", "Message vocal", hold, Act.LONG)
        shows("15-montre-micro-cherche", "", hold, Act.LONG, at = "bas droite")
        shows("15-montre-micro-parle", "Message vocal", GuideText.TALK, Act.LONG, state = FakeTalk.State.HELD)
        shows("15-montre-micro-envoi", "Envoyer", GuideText.LOCKED, state = FakeTalk.State.LOCKED)
        shows("15-montre-bas", "Joindre", "Touche le trombone.", counter = "2 sur 4")
        shows("15-montre-haut", "Plus d'options", "Touche les trois points pour ouvrir le menu.", counter = "Étape 1")
        shows("15-montre-choix", "", "Choisis ta photo.", Act.PICK, counter = "3 sur 4", state = FakeTalk.State.ALBUM)
        shows("15-montre-ouvrir", "", "Ouvre Amazon.", counter = "", button = "Ouvrir Amazon")
        shows("15-montre-attente", "", GuideText.SEARCHING_LOCAL, counter = "", button = GuideText.FASTER)
        shows("15-montre-clavier", "Message", "Écris « J'arrive dans dix minutes ».", Act.TYPE, counter = "3 sur 4", keyboard = 1530)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h873dp-440dpi", fontScale = 1.6f)
    fun montreMoiEnGrand() = shows("15-montre-grand", "Message vocal", hold, Act.LONG)

    @Test
    @Config(sdk = [35], qualifiers = "w873dp-h393dp-land-440dpi")
    fun montreMoiCouche() = shows("15-montre-couche", "Message vocal", hold, Act.LONG)

    @Test fun journalQuestion() {
        sampleMissions()
        val q = Questions.open("J'envoie à « Paul Martin », dans WhatsApp : « J'arrive à 12 h 30 ». C'est d'accord ?") {}
        capture(MissionsActivity::class.java, "04-journal-question", scroll = false)
        Questions.close(q.id)
    }

    /** La réponse de Daniel en bas de l'accueil, avec « Oui » et « Non ». */
    @Test fun accueilReponse() {
        VoiceService.typed(ctx, "envoie un SMS au 06 00 00 00 00 disant je suis en route"); settle(300)
        capture(MainActivity::class.java, "01-accueil-question", scroll = false)
        Questions.current?.let { Questions.close(it.id) }; Replies.dismiss()
    }

    @Test fun verifierUnMessage() {
        fun shared(t: String) = Intent(ctx, ScamActivity::class.java).putExtra(Intent.EXTRA_TEXT, t)
        capture(ScamActivity::class.java, "11-verifier", shared("Votre colis est retenu. Payez 1,99 euro sur www.suivi-paquet.com/fr"))
        capture(ScamActivity::class.java, "11-verifier-attention", shared("Coucou maman, mon téléphone est cassé, c'est mon nouveau numéro. Tu peux me faire un virement ?"), scroll = false)
        capture(ScamActivity::class.java, "11-verifier-rien", shared("Votre code de confirmation est 483920. Ne le communiquez à personne."), scroll = false)
        capture(ScamActivity::class.java, "11-verifier-vide", scroll = false)
    }

    // Écrans propres à un sujet : la caméra (absente du téléphone simulé), le téléphone, internet, les fichiers, les accords
    @Test fun voirEtLire() { capture(EyesActivity::class.java, "12-voir-et-lire", scroll = false) }

    @Test fun sante() { capture(HealthActivity::class.java, "13-sante", ready = { it.field("analyzing") == false }) }

    @Test fun accelerer() { capture(HealthActivity::class.java, "13-accelerer", Intent(ctx, HealthActivity::class.java).putExtra(HealthActivity.EXTRA_SECTION, HealthActivity.SECTION_OPTIMIZE), ready = { it.field("optItems") != null }) }

    @Test fun reseau() { capture(NetworkActivity::class.java, "14-internet", delay = 4000) }

    @Test fun fichiers() {
        val root = android.os.Environment.getExternalStorageDirectory()
        fun file(dir: String, name: String, ko: Int) = File(File(root, dir).apply { mkdirs() }, name).apply { writeBytes(ByteArray(ko * 1024)) }
        file("Documents", "Bail.pdf", 840); file("Download", "Notice.pdf", 2300); file("Pictures", "Jardin.jpg", 3100)
        DanielTrash.dir(ctx)?.let { DanielTrash.moveToTrash(it, file("Download", "Vieille archive.zip", 5200)) }
        capture(FileManagerActivity::class.java, "15-fichiers", delay = 4000, ready = { it.field("index") != null })
        capture(FileManagerActivity::class.java, "15-fichiers-corbeille", Intent(ctx, FileManagerActivity::class.java).putExtra("trash", true), scroll = false, delay = 3000)
    }

    @Test fun accords() {
        fun ask(kind: String) = Intent(ctx, ConsentActivity::class.java).putExtra("accord", kind)
        capture(ConsentActivity::class.java, "16-accord-micro", ask(ConsentActivity.MIC), scroll = false)
        capture(ConsentActivity::class.java, "16-accord-ecran", ask(ConsentActivity.ACCESS), scroll = false)
    }

    @Test fun automatisations() {
        sampleRules()
        capture(AutomationsActivity::class.java, "08-automatisations")
    }
}
