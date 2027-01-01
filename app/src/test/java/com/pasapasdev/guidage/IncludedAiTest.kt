package com.pasapasdev.guidage

import com.pasapasdev.guidage.testutil.FakeContext
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** L'IA incluse : rien ne part sans le « oui », la clé de la personne passe avant, et un refus se dit en clair. */
class IncludedAiTest {

    private val ctx = FakeContext()
    private val prefs = Prefs(ctx)
    private val asked = CopyOnWriteArrayList<String>()
    private val servers = mutableListOf<ServerSocket>()
    private val piece = """data: {"candidates":[{"content":{"parts":[{"text":"Touche le trombone."}]}}]}""" + "\n\n"

    @Before fun setUp() { IncludedAi.address = ""; CloudAi.google = "http://127.0.0.1:1" }
    @After fun tearDown() { IncludedAi.address = BuildConfig.RELAY_URL; CloudAi.google = CloudAi.GOOGLE; servers.forEach { it.close() } }

    /** Un serveur sur cette machine. [reply] : le statut et le contenu, demande après demande. */
    private fun server(vararg reply: Pair<String, String>): String {
        val s = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).also { servers.add(it) }
        thread(isDaemon = true) {
            try {
                for ((status, body) in reply) s.accept().use { c ->
                    val input = c.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    val length = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    asked.add(head.toString() + String(input.readNBytes(length)))
                    c.getOutputStream().run { write("HTTP/1.1 $status\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n$body".toByteArray()); flush() }
                }
            } catch (_: java.io.IOException) {
            }
        }
        return "http://127.0.0.1:${s.localPort}"
    }

    private fun ask(): String {
        val out = StringBuilder()
        CloudAi.stream(prefs, "Tu es Guidâge.", "Comment envoyer une photo ?", null, CloudAi.Call(), json = false) { out.append(it) }
        return out.toString()
    }
    private fun failure() = try { ask(); "" } catch (e: CloudAi.CloudException) { e.message!! }

    @Test
    fun nothingLeavesWithoutAYes() {
        assertFalse(AiRouter.ready(ctx))
        IncludedAi.address = "https://relais.test"; assertFalse("proposée, pas encore acceptée", AiRouter.ready(ctx))
        IncludedAi.accept(prefs); assertTrue(AiRouter.ready(ctx)); assertFalse("la banque reste à part", AiRouter.may(ctx, sensitive = true))
        prefs.aiEnabled = false; assertFalse("en pause", AiRouter.ready(ctx)); prefs.aiEnabled = true
        IncludedAi.address = ""; assertFalse("cette version n'a pas de relais", AiRouter.ready(ctx))
    }

    /** La même demande qu'à Google, sans clé, avec le numéro du jour que le relais attend. */
    @Test
    fun theRequestGoesThroughTheRelay() {
        IncludedAi.accept(prefs); IncludedAi.address = server("200 OK" to piece) + "/"
        assertEquals("Touche le trombone.", ask())
        val q = asked.single()
        assertTrue(q, q.startsWith("POST /ia/${Prefs.DEFAULT_MODEL} ")); assertFalse("aucune clé", "x-goog-api-key" in q.lowercase())
        val pattern = Regex("const person = [^\n]+\n\\s+if \\(!/(.+)/\\.test\\(person\\)\\)").find(relay())!!.groupValues[1]
        assertTrue("le relais reconnaît ce numéro", Regex(pattern).matches(Regex("(?i)x-guidage: (\\S+)").find(q)!!.groupValues[1]))
        assertTrue(JSONObject(q.substringAfter("\r\n\r\n")).getJSONObject("systemInstruction").toString().contains("Guidâge"))
    }

    /** Un numéro au hasard, le même toute la journée, un autre le lendemain : le relais compte, et ne suit personne. */
    @Test
    fun theNumberChangesEveryDay() {
        val id = prefs.relayId
        assertEquals(id, Prefs(ctx).relayId)
        ctx.getSharedPreferences("guidage", 0).edit().putString("relay_id", "2026-12-31 $id").apply()
        assertNotEquals(id, prefs.relayId)
    }

    @Test
    fun aRefusalSaysWhy() {
        IncludedAi.accept(prefs)
        fun refusal(status: String, why: String) = """{"error":{"status":"$why","message":"x"}}""".let { IncludedAi.address = server(status to it); failure() }
        assertEquals(IncludedAi.LIMIT, refusal("429 Too Many Requests", "personne"))
        assertEquals(IncludedAi.FULL, refusal("429 Too Many Requests", "adresse")); assertEquals(IncludedAi.FULL, refusal("429 Too Many Requests", "jour"))
        assertEquals(IncludedAi.DOWN, refusal("503 Service Unavailable", "relais"))
        IncludedAi.address = server("502 Bad Gateway" to "<html>"); assertEquals(IncludedAi.DOWN, failure())
        assertTrue(IncludedAi.limited(IncludedAi.LIMIT) && IncludedAi.limited(IncludedAi.FULL) && !IncludedAi.limited(IncludedAi.DOWN) && !IncludedAi.limited(null))
        for (why in listOf("personne", "adresse", "jour", "relais")) assertTrue("le relais dit « $why »", "\"$why\"" in relay() || "$why:" in relay())
    }

    /** La clé de la personne passe avant. Refusée, ou épuisée pour aujourd'hui, l'IA incluse prend la suite si elle a été acceptée. */
    @Test
    fun theOwnKeyComesFirst() {
        prefs.apiKey = "AQ." + "a1B2c3D4e5".repeat(4)
        IncludedAi.address = server("200 OK" to piece)
        CloudAi.google = server("200 OK" to piece); ask(); assertTrue(asked.single().contains("x-goog-api-key", ignoreCase = true)); asked.clear()
        CloudAi.google = server("429 Too Many Requests" to "{}"); assertTrue("quota" in failure()); assertEquals("pas de relais sans « oui »", 1, asked.size); asked.clear()
        IncludedAi.accept(prefs)
        CloudAi.google = server("403 Forbidden" to "{}"); assertEquals("Touche le trombone.", ask())
        assertTrue(asked[0].contains("x-goog-api-key", ignoreCase = true) && asked[1].startsWith("POST /ia/") && prefs.apiKey !in asked[1])
    }

    private fun relay() = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "relais/src/relais.js") }.first { it.exists() }.readText()

    /** L'application et le relais parlent des mêmes modèles, et la plus longue demande passe. */
    @Test
    fun theRelayKnowsTheApp() {
        val js = relay()
        for (m in listOf(Prefs.DEFAULT_MODEL, CloudAi.spareModel(Prefs.DEFAULT_MODEL))) assertTrue(m, "\"$m\"" in js)
        fun most(name: String) = Regex("const $name = ([\\d_]+);").find(js)!!.groupValues[1].replace("_", "").toInt()
        assertTrue("la consigne, l'écran et les applis", GuideAi.PROMPT.length + 2_800 + 2_000 < most("MOST_TEXT"))
        assertTrue("« Guidâge » est dans chaque consigne", "Guidâge" in GuideAi.PROMPT && "Guidâge" in AnswerText.free("Google"))
    }
}
