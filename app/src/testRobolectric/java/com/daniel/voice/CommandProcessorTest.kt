package com.daniel.voice

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Les phrases courantes partent vers le bon écran, sans planter et sans IA. */
@RunWith(RobolectricTestRunner::class)
class CommandProcessorTest {

    private lateinit var app: Application
    private lateinit var cp: CommandProcessor
    private val said = mutableListOf<String>()
    private var stopped = false

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() { stopped = true }
            override fun needAccessibility() { said.add("ACCESSIBILITE") }
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) { said.add(prompt) }
        })
    }

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    private fun assertOpens(phrase: String, cls: Class<*>, extraKey: String? = null, extra: String? = null) {
        cp.handle(phrase)
        ShadowLooper.idleMainLooper()
        val i = started()
        assertNotNull("« $phrase » n'ouvre rien", i)
        assertEquals("« $phrase »", cls.name, i!!.component?.className)
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        if (extraKey != null) assertEquals(extra, i.getStringExtra(extraKey))
    }

    @Test fun healthDashboard() {
        assertOpens("fais le point sur mon téléphone", HealthActivity::class.java)
        assertOpens("analyse mon téléphone", HealthActivity::class.java)
        assertOpens("santé du téléphone", HealthActivity::class.java)
        assertOpens("fais un diagnostic du téléphone", HealthActivity::class.java)
    }

    @Test fun storageRequestIsPassedToHealthScreen() {
        assumeTrue("pas d'accès aux fichiers dans l'édition play", Edition.ALL_FILES)
        for (p in listOf("supprime les doublons", "supprime les dossiers vides", "trouve les dossiers vides"))
            assertOpens(p, HealthActivity::class.java, HealthActivity.EXTRA_REQUEST, p)
    }

    @Test fun guide() = assertOpens("qu'est-ce que tu sais faire", GuideActivity::class.java)

    @Test fun viewerModes() {
        assertOpens("traduis", EyesActivity::class.java, EyesActivity.EXTRA_ACTION, EyesActivity.ACT_TRANSLATE)
        assertOpens("c'est quoi ça", EyesActivity::class.java, EyesActivity.EXTRA_ACTION, EyesActivity.ACT_DESCRIBE)
        assertOpens("scanne ce document", ViewerActivity::class.java, ViewerActivity.EXTRA_MODE, "pdf")
        assertOpens("scanne le qr code", ViewerActivity::class.java, ViewerActivity.EXTRA_MODE, "qr")
    }

    /** Ni IA ni contrôle de l'écran : la bonne page s'ouvre quand même, sans chemin à suivre. */
    @Test fun aKnownSettingToSeeOpensDirectly() {
        for (ask in listOf("montre-moi comment activer le partage de connexion", "Explique-moi comment activer le partage de connexion", "comment je fais pour activer le partage de connexion")) {
            said.clear()
            cp.handle(ask)
            assertNotNull("« $ask » n'ouvre rien : $said", started())
            assertTrue(said.toString(), said.single().startsWith("Voici le partage de connexion."))
        }
        assertTrue("les autres demandes ne sont pas des réglages", !cp.knowsAll("montre-moi comment activer le partage de connexion") && cp.asksToSee("montre-moi comment envoyer une photo"))
    }

    @Test fun forgetShortcuts() {
        val sc = Shortcuts(app, onlyTaught = false)
        sc.saveLearned("ouvre la météo", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Météo")))
        // Depuis 1.8.2, une tâche apprise reste « à valider » tant que l'utilisateur ne l'a pas confirmée.
        assertTrue(sc.learned().isEmpty())
        assertTrue(sc.validateLearned("ouvre la météo"))
        sc.setLearnedPinned("ouvre la météo", true)
        sc.saveLearned("ouvre la radio", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Radio")))
        cp.handle("oublie les raccourcis")
        assertEquals(listOf("ouvre la météo"), sc.learned().map { it.phrase.lowercase() })
        assertTrue(said.last().contains("oublié"))
    }

    @Test fun createAndUseAlias() {
        cp.handle("quand je dis bonne nuit, fais quelle heure est-il")
        assertEquals("quelle heure est-il", Shortcuts(app).aliases()["bonne nuit"])
        said.clear()
        cp.handle("bonne nuit")
        ShadowLooper.idleMainLooper()
        assertTrue("l'alias doit passer avant « arrête d'écouter »", !stopped)
    }

    @Test fun stopListening() {
        cp.handle("arrête d'écouter")
        assertTrue(stopped)
    }

    @Test fun phoneInfoDoesNotCrash() {
        for (p in listOf("quelle heure est-il", "combien de stockage il me reste", "quelle version d'android", "combien de ram", "quel processeur")) {
            said.clear()
            cp.handle(p)
            ShadowLooper.idleMainLooper()
            assertTrue("« $p » sans réponse", said.isNotEmpty())
            assertTrue("« $p » a planté : $said", said.none { it.startsWith("Erreur") })
        }
    }

    @Test fun unknownWithoutAiSaysNotUnderstood() {
        cp.handle("blablabla zorglub")
        assertTrue(said.last().contains("pas compris"))
    }
}
