package com.daniel.voice

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

/** Quand l'IA tarde ou échoue, une autre répond à sa place, et l'utilisateur n'attend pas leur tour à chacune. */
@RunWith(RobolectricTestRunner::class)
class GuideRaceTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val started = System.nanoTime()
    /** « gemini-3.5-flash-lite à 0 », dans l'ordre où elles sont interrogées. */
    private val order = CopyOnWriteArrayList<Pair<String, Long>>()
    private val stopped = CopyOnWriteArrayList<String>()
    private lateinit var ai: GuideAi

    @Before
    fun keys() {
        FakeApps(app).run { install("WhatsApp", "com.whatsapp") }
        Prefs(app).apply { apiKey = "cle-de-test"; aiEnabled = true; aiUseScreenshots = false }
    }

    @After
    fun end() { if (::ai.isInitialized) ai.cancelAll() }

    private fun now() = (System.nanoTime() - started) / 1_000_000
    private fun steps(vararg names: String, end: Boolean = true) = names.joinToString(",", """{"route":[""") { """{"do":"tap","on":["$it"]}""" } + if (end) """,{"do":"end"}]}""" else ","

    /** [answers] : ce que fait chaque IA, d'après son nom. */
    private fun race(vararg answers: Pair<String, (CloudAi.Call, (String) -> Unit) -> Unit>): Route {
        ai = GuideAi(app, Prefs(app)).apply {
            wire = { me, _, call, write ->
                val name = me.model.ifEmpty { me.engine!!.id }
                order.add(name to now())
                try { answers.toMap().getValue(name)(call, write) } finally { if (call.cancelled) stopped.add(name) }
            }
        }
        return ai.ask(GuidePlanner.Request("créer un sondage", null))!!
    }

    private fun silent(call: CloudAi.Call) { val until = now() + 15_000; while (!call.cancelled && now() < until) Thread.sleep(5); throw CloudAi.CloudException("demande abandonnée") }
    private fun until(what: String, ms: Long = 5000, ok: () -> Boolean) { val t = now() + ms; while (!ok() && now() < t) Thread.sleep(5); assertTrue("$what. Interrogées : $order", ok()) }
    private fun names(r: Route) = r.steps().map { it.name }

    @Test
    fun aQuickAnswerDisturbsNoOneElse() {
        val r = race(MAIN to { _, write -> Thread.sleep(200); write(steps("Joindre", end = false)); Thread.sleep(1300); write("""{"do":"end"}]}""") }, SPARE to { _, _ -> error("inutile") })
        until("la réponse entière") { r.closed }
        assertEquals(listOf("Joindre", ""), names(r)); assertNull(r.error)
        assertEquals(listOf(MAIN), order.map { it.first })
        assertEquals("Gemini", ai.by?.label)
    }

    @Test
    fun aSlowModelIsRelayed() {
        val r = race(MAIN to { call, _ -> silent(call) }, SPARE to { _, write -> write(steps("Sondage")) })
        until("le relais") { r[0] != null }
        assertTrue("après un peu plus d'une seconde : $order", order[1].let { it.first == SPARE && it.second - order[0].second in 1100..2500 })
        until("la première s'arrête") { stopped.toList() == listOf(MAIN) }
        until("trajet entier") { r.closed }
        assertEquals(listOf("Sondage", ""), names(r)); assertNull(r.error)
    }

    /** Quota atteint, serveur surchargé : personne n'attend une seconde de plus. */
    @Test
    fun aRefusalIsRelayedAtOnce() {
        val r = race(MAIN to { _, _ -> throw CloudAi.CloudException("quota Gemini atteint pour le moment") }, SPARE to { _, write -> write(steps("Sondage")) })
        until("le relais") { r.closed }
        assertTrue("$order", order[1].second - order[0].second < 600)
        assertEquals(listOf("Sondage", ""), names(r)); assertNull(r.error)
    }

    @Test
    fun thePaidOneComesLastAndTheFirstReasonIsGiven() {
        Prefs(app).setPaidKey("claude", "cle")
        val r = race(MAIN to { _, _ -> throw CloudAi.CloudException("quota Gemini atteint pour le moment") }, SPARE to { _, _ -> throw CloudAi.CloudException("Gemini est surchargé") }, "claude" to { _, write -> write("Désolé.") })
        until("fin") { r.closed }
        assertEquals(listOf(MAIN, SPARE, "claude"), order.map { it.first })
        assertEquals("quota Gemini atteint pour le moment", r.error)
        assertNull(ai.by)
    }

    /** Deux trajets ne se mélangent jamais : celle qui a donné le premier geste écrit la suite, même si elle s'arrête en route. */
    @Test
    fun twoRoutesAreNeverMixed() {
        val r = race(MAIN to { call, write -> Thread.sleep(1500); write(steps("Joindre", end = false)); Thread.sleep(100); assertTrue(!call.cancelled); throw CloudAi.CloudException("coupure") },
            SPARE to { call, write -> while (!call.cancelled) Thread.sleep(5); write(steps("Trop tard")) })
        until("fin") { r.closed }
        assertEquals(listOf("Joindre"), names(r)); assertEquals("coupure", r.error)
        assertEquals(listOf(SPARE), stopped.toList())
    }

    @Test
    fun nothingGoesOnOnceDropped() {
        val r = race(MAIN to { call, _ -> silent(call) }, SPARE to { _, _ -> error("inutile") })
        until("partie") { order.size == 1 }
        ai.drop(r)
        until("arrêtée") { stopped.toList() == listOf(MAIN) }
        Thread.sleep(1500)
        assertEquals(1, order.size); assertTrue(r.closed)
    }

    @Test
    fun whoIsAskedAndWhen() {
        val gemini = AiRouter.Engine("gemini"); val claude = AiRouter.Engine("claude"); val phone = AiRouter.LOCAL
        fun plan(vararg ais: AiRouter.Engine, model: String = MAIN) = GuideAi.racers(ais.toList(), model).map { it.model.ifEmpty { it.engine!!.id } to it.after }
        assertEquals(listOf(MAIN to 0L, SPARE to 1200L, "claude" to 3500L, "local" to 9500L), plan(gemini, claude, phone))
        assertEquals("l'IA payante a le temps de réfléchir", listOf("claude" to 0L, MAIN to 6000L, SPARE to 7200L, "local" to 9500L), plan(claude, gemini, phone))
        assertEquals(listOf(MAIN to 0L, SPARE to 1200L, "local" to 8000L), plan(gemini, phone))
        assertEquals("seule, elle n'attend personne", listOf("local" to 0L), plan(phone))
        assertEquals("deux modèles différents, quel que soit celui choisi", listOf(SPARE to 0L, MAIN to 1200L), plan(gemini, model = SPARE))
    }

    private companion object { const val MAIN = "gemini-3.5-flash-lite"; const val SPARE = "gemini-3.1-flash-lite" }
}
