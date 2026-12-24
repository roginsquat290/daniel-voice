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

    /** « Montre-moi comment », par-dessus une fausse conversation : l'anneau, la carte et la flèche qui les relie. */
    private fun show(card: GuideCard, name: String, keyboard: Int = 0) {
        val c = Robolectric.buildActivity(Activity::class.java).setup()
        val a = c.get()
        val d = a.resources.displayMetrics.density
        a.setContentView(android.widget.FrameLayout(a).apply {
            setBackgroundColor(0xFFEDE6DC.toInt())
            addView(View(a).apply { setBackgroundColor(Color.WHITE) }, android.widget.FrameLayout.LayoutParams(-1, (90 * d).toInt()))
            addView(View(a).apply { setBackgroundColor(Color.WHITE) }, android.widget.FrameLayout.LayoutParams(-1, (56 * d).toInt(), android.view.Gravity.BOTTOM).apply { bottomMargin = (40 * d).toInt() })
            if (keyboard > 0) addView(View(a).apply { setBackgroundColor(0xFFD5D9DE.toInt()) }, android.widget.FrameLayout.LayoutParams(-1, -1).apply { topMargin = keyboard })
        })
        val o = GuideOverlay(a, {}, {})
        o.show(card, keyboard); settle()
        val all = draw(a.window.decorView)
        android.view.inspector.WindowInspector.getGlobalWindowViews().filter { (it.layoutParams as? android.view.WindowManager.LayoutParams)?.title == "Daniel" }.forEach { v ->
            val p = v.layoutParams as android.view.WindowManager.LayoutParams
            Canvas(all).run { translate(p.x.toFloat(), p.y.toFloat()); v.draw(this) }
        }
        save(all, name)
        o.close(); settle(300)
        c.pause().stop().destroy()
    }

    @Test fun montreMoi() {
        show(GuideCard("Touche le trombone.", "2 sur 4", Zone(860, 2440, 980, 2540)), "15-montre-bas")
        show(GuideCard("Touche les trois points pour ouvrir le menu.", "Étape 1", Zone(1090, 120, 1200, 230)), "15-montre-haut")
        show(GuideCard("Touche « Notifications ».", "1 sur 3", Zone(0, 1100, 1233, 1300)), "15-montre-ligne")
        show(GuideCard("Ouvre Amazon.", "", null, "Ouvrir Amazon"), "15-montre-ouvrir")
        show(GuideCard("Écris « J'arrive dans dix minutes ».", "3 sur 4", Zone(40, 1450, 1000, 1580)), "15-montre-clavier", keyboard = 1620)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 1.6f)
    fun montreMoiEnGrand() = show(GuideCard("Touche la flèche verte. Attention, ça part tout de suite.", "3 sur 4", Zone(1060, 2440, 1190, 2560)), "15-montre-grand")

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
