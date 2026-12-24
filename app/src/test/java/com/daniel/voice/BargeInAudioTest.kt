package com.daniel.voice

import com.daniel.voice.BargeIn.Heard
import org.json.JSONArray
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.vosk.Model
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Vrais sons dans le vrai code : des lectures de Daniel, et des ordres dits par-dessus, passent par [BargeIn.follow] et le modèle vocal de
 * l'appli. Les sons (154 Mo) ne sont pas dans le dépôt : le test se saute sans le dossier DANIEL_ESSAIS_AUDIO. Voir docs/QA.md.
 */
class BargeInAudioTest {

    private class Case(val id: String, val echo: ShortArray, val user: ShortArray, val text: String, val want: String, val ser: Int, val start: Double)

    private fun wav(f: File): ShortArray {
        val b = f.readBytes()
        return ShortArray((b.size - 44) / 2).also { ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** Joue les deux pistes : celle de Daniel s'arrête 0,15 s après qu'on l'a fait taire. Renvoie l'instant du silence et l'issue. */
    private fun play(m: Model, c: Case, from: Int = 0): Triple<Int, Heard?, Int> {
        var at = from; var mute = Int.MAX_VALUE; var hushed = -1; var end: Heard? = null
        BargeIn.follow(m, "daniel", c.text, read = { block ->
            if (at + block.size > c.echo.size) false else {
                for (i in block.indices) {
                    val his = if (at + i < mute) c.echo[at + i].toInt() else 0
                    block[i] = (his + c.user[at + i]).coerceIn(-32768, 32767).toShort()
                }
                at += block.size; true
            }
        }) { h ->
            if (hushed < 0) { hushed = at; mute = at + BargeIn.RATE * 15 / 100 }
            if (h != Heard.NAME) end = h
        }
        return Triple(hushed, end, at)
    }

    @Test
    fun ordersAreHeardOverHisOwnVoice() {
        val dir = System.getenv("DANIEL_ESSAIS_AUDIO")?.let { File(it) }
        assumeTrue("pas de sons d'essai", dir != null && File(dir, "cases/essais.json").exists())
        System.setProperty("jna.boot.library.path", File(dir, "lib").path)
        System.setProperty("jna.library.path", File(dir, "lib").path)
        System.setProperty("jna.encoding", "UTF-8")   // comme sur Android : sans cela, « arrête » et « ça » n'arrivent pas au modèle
        val m = Model(File("src/main/assets/model-fr").absolutePath)
        val list = JSONArray(File(dir, "cases/essais.json").readText())
        val pool = Executors.newFixedThreadPool(3)
        fun load(i: Int) = list.getJSONObject(i).let { o ->
            Case(o.getString("id"), wav(File(dir, "cases/${o.getString("echo")}.wav")), wav(File(dir, "cases/${o.getString("user")}.wav")), o.getString("text"), o.getString("want"), o.getInt("ser"), o.getDouble("start"))
        }
        val runs = (0 until list.length()).map { i ->
            pool.submit(Callable {
                val c = load(i)
                if (c.want.isEmpty()) {
                    // Une longue lecture sans personne : chaque silence est une fausse alerte, puis Daniel reprend
                    val ends = ArrayList<Heard>(); var at = 0
                    while (true) { val (_, end, next) = play(m, c, at); if (end == null) break; ends.add(end); at = next }
                    c to ends.map { it.name }
                } else {
                    val (hushed, end, _) = play(m, c)
                    c to if (hushed < 0) emptyList() else listOf(if (hushed / BargeIn.RATE.toDouble() < c.start) "TROP TÔT" else end?.name ?: "NAME")
                }
            })
        }.map { it.get() }
        pool.shutdown()
        val report = StringBuilder()
        val alone = runs.filter { it.first.want.isEmpty() }
        val minutes = alone.sumOf { it.first.echo.size } / BargeIn.RATE / 60.0
        val alarms = alone.flatMap { it.second }
        report.append("Sans personne : ${alarms.size} silences en ${minutes.toInt()} min ${alarms.groupingBy { it }.eachCount()}\n")
        val rates = runs.filter { it.first.want.isNotEmpty() }.groupBy { it.first.ser }.map { (ser, z) ->
            val hushed = z.count { it.second.isNotEmpty() && it.second[0] != "TROP TÔT" }; val good = z.count { it.second.firstOrNull() == it.first.want }
            report.append("Voix de Daniel $ser dB plus bas : il se tait $hushed/${z.size}, bon ordre $good/${z.size}\n")
            z.filter { it.second.firstOrNull() != it.first.want }.forEach { report.append("   ${it.first.id} attendu ${it.first.want}, obtenu ${it.second}\n") }
            hushed / z.size.toDouble()
        }
        File(dir, "resultat.txt").writeText(report.toString())
        assertTrue(report.toString(), alarms.size < minutes && rates.all { it > 0.6 })
    }
}
