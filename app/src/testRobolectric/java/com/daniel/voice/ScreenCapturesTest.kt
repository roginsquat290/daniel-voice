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
 *   ./gradlew --no-daemon -Probolectric=true -Pcaptures=true :app:testDebugUnitTest --tests com.daniel.voice.ScreenCapturesTest
 * Dossier de sortie : propriété daniel.captures.dir (par défaut /mnt/project-files/daniel-app/captures-1.13.1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenCapturesTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private val outDir: File by lazy {
        File(System.getProperty("daniel.captures.dir") ?: "/mnt/project-files/daniel-app/captures-1.13.1").apply { mkdirs() }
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
    private fun <T : Activity> capture(cls: Class<T>, name: String, intent: Intent? = null, scroll: Boolean = true, delay: Long = 1500): T {
        val c = Robolectric.buildActivity(cls, intent ?: Intent(ctx, cls)).setup()
        settle(delay)
        val a = c.get()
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
            verified = true, check = "Toutes les factures du mois sont listées avec leur montant."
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

    @Test fun confierUneTache() { capture(TasksHubActivity::class.java, "02-confier-une-tache") }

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

    @Test fun reglages() { capture(SettingsActivity::class.java, "05-reglages") }

    @Test fun guide() { capture(GuideActivity::class.java, "06-guide") }

    @Test fun memoire() {
        val sc = Shortcuts(ctx)
        sc.saveLearned("ouvre la météo", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Météo")))
        sc.saveLearned("ouvre la radio", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Radio")))
        sc.validateLearned("ouvre la radio")
        sc.setAlias("bonne nuit", "mode silencieux")
        capture(MemoryActivity::class.java, "07-memoire")
    }

    @Test fun automatisations() {
        sampleRules()
        capture(AutomationsActivity::class.java, "08-automatisations")
    }
}
