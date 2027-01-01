package com.pasapasdev.guidage

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** La réponse de l'IA se lit pendant qu'elle s'écrit : chaque geste sert dès qu'il est complet. */
class AiStreamTest {

    private val answer = """{"route":[{"do":"tap","on":["Joindre"],"say":"Touche le « trombone »."},{"do":"end","say":"C'est parti."}]}"""

    /** Les gestes lus, et le nombre de morceaux qu'il a fallu pour chacun. */
    private fun read(sse: String, piece: (JSONObject) -> String?): List<Pair<Int, GuideStep>> {
        val reader = RouteReader()
        val out = mutableListOf<Pair<Int, GuideStep>>()
        var k = 0
        CloudAi.pieces(sse.reader().buffered()) { o -> k++; piece(o)?.let { reader.feed(it).forEach { s -> out.add(k to s) } } }
        return out
    }

    private fun cut() = answer.chunked(25)
    private fun sse(events: List<JSONObject>, end: String = "") = events.joinToString("") { "data: $it\n\n" } + end

    private fun check(got: List<Pair<Int, GuideStep>>, pieces: Int) {
        assertEquals(listOf(Act.TAP, Act.END), got.map { it.second.act })
        assertEquals("Touche le « trombone ».", got[0].second.say)
        assertTrue("le premier geste n'attend pas la fin : ${got.map { it.first }} sur $pieces", got[0].first < got[1].first)
    }

    @Test
    fun gemini() {
        fun part(t: String, thought: Boolean = false) = JSONObject("""{"candidates":[{"content":{"parts":[{"text":""}],"role":"model"}}],"usageMetadata":{"promptTokenCount":9}}""").apply {
            getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).put("text", t).apply { if (thought) put("thought", true) }
        }
        val events = listOf(part("Je réfléchis {", thought = true)) + cut().map { part(it) } + JSONObject("""{"candidates":[{"finishReason":"STOP"}]}""")
        check(read(sse(events), CloudAi::geminiPiece), events.size)
        try { CloudAi.geminiPiece(JSONObject("""{"candidates":[{"finishReason":"SAFETY"}]}""")); fail() } catch (e: CloudAi.CloudException) { assertTrue(e.message!!.contains("refusé")) }
    }

    // ------------------------------------------------------------------ par le réseau, avec un petit serveur sur cette machine

    /** Répond à une seule demande. [handle] reçoit son contenu et écrit la réponse. */
    private fun server(status: String, handle: (String, OutputStream) -> Unit, use: (String) -> Unit) = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { s ->
        thread(isDaemon = true) {
            try {
                s.accept().use { c ->
                    val r = c.getInputStream().bufferedReader()
                    // Toutes les lignes d'en-tête, puis le corps entier : il arrive parfois après elles
                    val head = generateSequence { r.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = head.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
                    val sent = StringBuilder()
                    while (sent.toString().toByteArray().size < length) { val ch = r.read(); if (ch < 0) break; sent.append(ch.toChar()) }
                    val body = sent.toString()
                    val out = c.getOutputStream()
                    out.write("HTTP/1.1 $status\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray()); out.flush()
                    handle(body, out); out.flush()
                }
            } catch (_: java.io.IOException) {
            }
        }
        use("http://127.0.0.1:${s.localPort}/v1")
    }

    @Test
    fun whatIsWrittenIsReadAtOnce() {
        val read = CountDownLatch(1)
        val got = CopyOnWriteArrayList<String>()
        var asked = ""
        var early = false
        server("200 OK", { body, out ->
            asked = body
            out.write("data: {\"t\":\"premier\"}\n\n".toByteArray()); out.flush()
            early = read.await(5, TimeUnit.SECONDS)
            out.write("data: {\"t\":\"dernier\"}\n\ndata: [DONE]\n\n".toByteArray())
        }) { url ->
            CloudAi.events("Essai", url, mapOf("x-cle" to "1"), JSONObject().put("q", "é"), CloudAi.Call()) { got.add(it.getString("t")); read.countDown() }
        }
        assertEquals(listOf("premier", "dernier"), got.toList())
        assertTrue("le premier morceau est lu avant que la suite soit écrite", early)
        assertTrue(asked, asked.contains("""{"q":"é"}"""))
    }

    /** « Arrêter » n'attend pas l'IA, et une réponse abandonnée ne donne plus rien. */
    @Test
    fun anAbandonedAnswerStopsAtOnce() {
        val started = CountDownLatch(1)
        val call = CloudAi.Call()
        server("200 OK", { _, out -> out.write("data: {\"t\":1}\n\n".toByteArray()); out.flush(); Thread.sleep(4000); out.write("data: {\"t\":2}\n\n".toByteArray()) }) { url ->
            val got = CopyOnWriteArrayList<Int>()
            val t = thread(isDaemon = true) { try { CloudAi.events("Essai", url, emptyMap(), JSONObject(), call) { got.add(it.getInt("t")); started.countDown() } } catch (_: Exception) { } }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            call.cancel(); t.join(1500)
            assertTrue("la lecture est finie", !t.isAlive)
            assertEquals(listOf(1), got.toList())
        }
    }

    @Test
    fun aRefusedRequestSaysWhy() = server("400 Bad Request", { _, out -> out.write("""{"error":{"message":"clé invalide"}}""".toByteArray()) }) { url ->
        val e = try { CloudAi.events("Gemini", url, emptyMap(), JSONObject(), CloudAi.Call()) { fail() }; null } catch (e: CloudAi.HttpFail) { e }
        assertEquals(400, e?.code)
    }
}
