package com.daniel.voice

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/**
 * Parcours de bout en bout, comme sur le téléphone : une phrase dite à Daniel, puis ce qu'il répond
 * et l'écran qu'il ouvre. Sans IA configurée et sans contrôle de l'écran (état d'un téléphone neuf).
 */
@RunWith(RobolectricTestRunner::class)
class ParcoursUtilisateurTest {

    private lateinit var app: Application
    private lateinit var cp: CommandProcessor
    private val said = mutableListOf<String>()
    private val followUps = mutableListOf<String>()
    private var accessibilityAsked = 0
    private var pending: ((String) -> Unit)? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() { accessibilityAsked++ }
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) { followUps.add(prompt); pending = handler }
        })
        assertFalse("le parcours suppose un téléphone sans IA", AiRouter.anyReady(app))
    }

    /** Dit la phrase, laisse le fil principal tourner, renvoie (phrases dites, écrans ouverts). */
    private fun dire(phrase: String): Pair<List<String>, List<Intent>> {
        said.clear(); followUps.clear()
        while (shadowOf(app).nextStartedActivity != null) Unit
        cp.handle(phrase)
        ShadowLooper.idleMainLooper()
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        said.forEach(::checkSpeech)
        return said.toList() to opened
    }

    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{2B50}\\x{2B06}\\x{2194}-\\x{21FF}]")

    private fun checkSpeech(s: String) {
        assertFalse("émoji dans « $s »", emoji.containsMatchIn(s))
        assertFalse("« daniel » sans majuscule dans « $s »", Regex("\\bdaniel\\b").containsMatchIn(s))
        assertTrue("phrase vide", s.isNotBlank())
    }

    private fun List<Intent>.screen(cls: Class<*>): Intent {
        val i = firstOrNull { it.component?.className == cls.name }
        assertNotNull("${cls.simpleName} n'est pas ouvert (ouverts : ${map { it.component?.className ?: it.action }})", i)
        assertTrue(i!!.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        return i
    }

    @Test
    fun missionSansIaExpliqueQuilFautUneIa() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        val (s, opened) = dire("occupe-toi de retrouver mes factures du mois et fais-m'en un récapitulatif")
        assertEquals(1, s.size)
        assertTrue(s[0], s[0].contains("il me faut une IA"))
        assertTrue(s[0], s[0].contains("Paramètres, Intelligence artificielle"))
        assertTrue("aucun écran ne doit s'ouvrir", opened.isEmpty())
        assertTrue("aucune mission ne doit être créée", Missions.all(app).isEmpty())
        assertFalse(cp.agentRunning)
    }

    @Test
    fun journalDesMissionsVideOuvreLecranEtDonneUnExemple() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        val (s, opened) = dire("journal des missions")
        opened.screen(MissionsActivity::class.java)
        assertTrue(s.single(), s.single().startsWith("Le journal est vide"))
        assertTrue(s.single().contains("occupe-toi de"))
    }

    @Test
    fun journalDesMissionsRempli() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        val now = System.currentTimeMillis()
        Missions.save(app, Missions.Mission(now, "Retrouver mes factures", true, now, now + 1000, Missions.Status.DONE, report = "Trois factures.", verified = true))
        val (s, opened) = dire("montre-moi le journal")
        opened.screen(MissionsActivity::class.java)
        assertTrue(s.single(), s.single().startsWith("Voici le journal"))
    }

    @Test
    fun ouEnEsTuSansMission() {
        assumeTrue("pas de missions dans l'édition play", Edition.AUTONOMOUS_AI)
        val (s, opened) = dire("où en es-tu ?")
        assertEquals(listOf("Aucune mission en cours. Dis « journal des missions » pour voir les précédentes."), s)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun revoirLaideRouvreLaccueilAvecLaVisite() {
        Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }
        val (s, opened) = dire("revoir l'aide")
        val i = opened.screen(MainActivity::class.java)
        assertTrue(i.getBooleanExtra(TutorialBubbles.EXTRA_SHOW_TOUR, false))
        assertTrue(s.single().contains("l'aide"))
        // Les bulles reviennent sur chaque écran
        Tours.ALL.forEach { assertTrue(it.key, Tutorial.shouldAutoStart(it, Prefs(app))) }
    }

    @Test
    fun reglagesDnsPriveParLeDepannage() {
        val (s, opened) = dire("ouvre les réglages DNS privé")
        assertTrue("réglages non ouverts : $opened", opened.any { it.action == Settings.ACTION_WIRELESS_SETTINGS || it.action == Settings.ACTION_SETTINGS })
        assertTrue(s.joinToString(), s.first().startsWith("Voici le DNS privé"))
        assertTrue(s.first().contains("Xiaomi"))
    }

    @Test
    fun arnaqueSansControleDeLecranProposeDeCollerLeMessage() {
        val (s, opened) = dire("est-ce que c'est une arnaque")
        assertEquals("aucune autorisation n'est réclamée", 0, accessibilityAsked)
        assertEquals(ScamActivity::class.java.name, opened.single().component!!.className)
        assertTrue(s.joinToString(), s.single().startsWith("Colle le message ici."))
    }

    @Test
    fun arnaqueAuTelephoneDonneUnConseilSansEcran() {
        val (s, _) = dire("est-ce que cet appel est une arnaque")
        assertEquals(0, accessibilityAsked)
        assertTrue(s.single(), s.single().contains("Raccroche"))
    }

    @Test
    fun mesAutomatisationsVidesPuisRemplies() {
        val (s, opened) = dire("mes automatisations")
        opened.screen(AutomationsActivity::class.java)
        assertTrue(s.single(), s.single().startsWith("Tu n'as pas encore d'automatisation"))

        Automations.add(app, Automations.Rule(0, "Quand la batterie est pleine, préviens-moi", Automations.Kind.BATTERY_FULL, "", Automations.Act.NOTIFY, ""))
        Automations.add(app, Automations.Rule(0, "Quand Paul m'écrit, lis-moi son message", Automations.Kind.MESSAGE_FROM, "paul", Automations.Act.READ, ""))
        val (s2, opened2) = dire("mes automatisations")
        opened2.screen(AutomationsActivity::class.java)
        assertEquals("Tu as 2 automatisations. Tu peux les mettre en pause ou les supprimer à l'écran.", s2.single())
    }

    @Test
    fun nouvelleAutomatisationDemandeConfirmationAvantEnregistrement() {
        dire("quand la batterie est pleine préviens-moi")
        val prompt = followUps.single()
        checkSpeech(prompt)
        assertTrue(prompt, prompt.startsWith("Je retiens") && prompt.endsWith("C'est bon ?"))
        assertTrue("rien n'est enregistré sans « oui »", Automations.all(app).isEmpty())
        said.clear()
        pending!!.invoke("oui")
        assertEquals(1, Automations.all(app).size)
        checkSpeech(said.single())
        assertTrue(said.single().startsWith("C'est enregistré"))
    }
}
