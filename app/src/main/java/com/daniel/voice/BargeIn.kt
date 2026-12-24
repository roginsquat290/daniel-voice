package com.daniel.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Couper la parole à Daniel : pendant qu'il dit un long texte, le micro guette son nom.
 *
 * Ce micro entend surtout Daniel lui-même. La reconnaissance reçoit donc le texte qu'il est en train de dire : elle y range ce qui vient
 * de lui, et le nom ressort. Avec une simple liste d'ordres, elle croyait l'entendre toutes les deux secondes.
 * Au nom, Daniel se tait aussitôt, et l'ordre se lit dans le calme. Mesures et limites : docs/QA.md.
 */
class BargeIn(private val model: () -> Model?, /** Appelé sur le fil principal. */ private val onHeard: (Heard) -> Unit) {

    enum class Heard {
        /** Le nom : Daniel doit se taire. Une des réponses suivantes arrive en moins de deux secondes. */
        NAME,
        STOP, LOUDER, SOFTER, SLOWER, FASTER, AGAIN,
        /** Quelqu'un l'a appelé, sans ordre compris. */
        CALL,
        /** Fausse alerte : personne n'a parlé. */
        NOBODY
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var watching: Thread? = null

    @Volatile
    private var mic: AudioRecord? = null

    /** Guette [name] pendant que Daniel dit [spoken]. Sans micro libre ou sans modèle vocal, il parle simplement jusqu'au bout. */
    fun start(spoken: String, name: String) {
        stop()
        val m = model() ?: return
        val n = name.trim().lowercase()
        if (worth(spoken, n)) watching = thread(name = "couper-la-parole") { listen(m, n, spoken) }
    }

    /** Rend le micro avant de revenir : l'écoute suivante en a besoin. */
    fun stop() {
        val t = watching ?: return
        watching = null
        try { mic?.stop() } catch (_: IllegalStateException) {}
        t.join(400)
    }

    private fun listen(m: Model, name: String, spoken: String) {
        val me = Thread.currentThread()
        val r = open() ?: return
        mic = r
        val echo = try { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true } else null } catch (_: Exception) { null }
        try {
            r.startRecording()
            follow(m, name, spoken, read = { block ->
                var n = 0
                while (n < block.size && watching === me) { val k = r.read(block, n, block.size - n); if (k <= 0) break; n += k }
                n == block.size
            }) { heard ->
                // Un autre texte a pu commencer entre-temps : ce qui a été entendu ne le concerne pas
                main.post { if (watching === me) onHeard(heard) }
            }
        } catch (_: Exception) {
            // Sans cette écoute, un appui sur la bulle le fait taire comme avant
        } finally {
            mic = null
            echo?.release()
            r.release()
        }
    }

    /** Le micro des appels : Android en retire ce qui sort du haut-parleur, comme en mains libres. */
    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord? = try {
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE * 2)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
    } catch (_: Exception) {
        null
    }

    /**
     * Décide, dixième de seconde par dixième de seconde, à partir de ce qui est reconnu et du volume. Logique pure, testée (BargeInTest).
     */
    internal class Judge(private val name: String) {
        private var hits = 0
        private val levels = ArrayList<Float>()
        /** Les volumes depuis que Daniel s'est tu ; null tant qu'il parle. */
        private var quiet: ArrayList<Float>? = null
        private var loud = false

        /** Rien en vue. */
        val idle get() = hits == 0 && quiet == null

        /** [text] : la phrase entendue jusqu'ici ; [last] : elle est finie ; [level] : le volume de ce dixième de seconde. */
        fun next(text: String, last: Boolean, level: Float): Heard? {
            val q = quiet
            if (q == null) {
                levels.add(level)
                hits = if (" $name " in " $text ") hits + 1 else 0
                if (hits < HOLD) { if (last) hits = 0; return null }
                order(text, alone = false)?.let { return it }
                val before = levels.dropLast(RECENT).sorted()
                loud = before.size >= RECENT && levels.takeLast(RECENT).max() > before[before.size * 9 / 10] * 1.4f
                quiet = ArrayList()
                return Heard.NAME
            }
            q.add(level)
            order(text, alone = true)?.let { return it }
            if (q.size < WAIT) return null
            // Une voix après le silence, ou un nom dit plus fort que lui : on l'a bien appelé
            val floor = minOf(levels.sorted()[levels.size / 10], q.min())
            return if (loud || q.drop(TAIL).count { it > maxOf(floor * 3, 120f) } >= 2) Heard.CALL else Heard.NOBODY
        }

        /** L'ordre dit juste après le nom ; dans le calme, il peut aussi venir seul ([alone]). */
        private fun order(text: String, alone: Boolean): Heard? {
            val t = " $text "
            val i = t.lastIndexOf(" $name ")
            if (i >= 0) { val after = t.substring(i + name.length + 1); return ORDERS.entries.firstOrNull { after.startsWith(" ${it.key} ") }?.value }
            return if (alone) ORDERS.entries.firstOrNull { " ${it.key} " in t }?.value else null
        }
    }

    companion object {
        internal const val RATE = 16_000
        /** Un dixième de seconde de son. */
        private const val BLOCK = RATE / 10
        private const val FRESH = 40
        private const val KEPT = 8

        /** Le nom doit tenir trois dixièmes de seconde : la reconnaissance se corrige souvent avant. */
        private const val HOLD = 3
        private const val RECENT = 8
        /** Le temps que le haut-parleur se taise vraiment, puis celui de dire l'ordre. */
        private const val TAIL = 2
        private const val WAIT = 16

        /** Une dizaine de secondes de parole. En dessous, on n'a pas le temps de l'interrompre. */
        private const val MIN_CHARS = 160

        internal val ORDERS = mapOf(
            "stop" to Heard.STOP, "stoppe" to Heard.STOP, "arrête toi" to Heard.STOP, "arrête" to Heard.STOP, "tais toi" to Heard.STOP,
            "ça suffit" to Heard.STOP, "silence" to Heard.STOP, "c'est bon" to Heard.STOP, "merci" to Heard.STOP,
            "plus fort" to Heard.LOUDER, "moins fort" to Heard.SOFTER, "plus lentement" to Heard.SLOWER, "moins vite" to Heard.SLOWER,
            "plus vite" to Heard.FASTER, "répète" to Heard.AGAIN
        )

        /** Débuts d'autres demandes : sans eux, « quelle heure est-il » passait pour « répète ». */
        private val OTHERS = listOf(
            "quelle heure est il", "quel temps fait il", "ouvre", "appelle", "envoie", "cherche", "mets", "lis", "va sur", "c'est quoi", "qu'est ce que",
            "qui est", "dis moi", "montre moi", "combien", "où est", "monte", "baisse", "continue", "rappelle moi", "raconte", "et", "je", "tu peux", "est ce que", "aide moi"
        )

        /** Les nombres se disent en lettres : « 340 euros » se lit « trois cent quarante euros ». */
        private val NUMBERS = ("zéro un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize vingt trente quarante cinquante " +
            "soixante cent mille million virgule et euros heure heures pour").split(' ')

        /** Un texte assez long pour qu'on ait le temps de l'interrompre, et qui ne dit pas lui-même [name]. */
        internal fun worth(spoken: String, name: String) = name.isNotBlank() && spoken.length >= MIN_CHARS && TextUtil.norm(name) !in TextUtil.norm(spoken)

        /** Tout ce que la reconnaissance peut entendre : les phrases de Daniel, son nom suivi d'un ordre, ou autre chose. */
        internal fun grammar(name: String, spoken: String): String {
            val out = JSONArray()
            spoken.lowercase().replace('’', '\'').split(Regex("(?<=[.!?,;:…])\\s+|\n+"))
                .map { it.replace(Regex("[^\\p{L}' ]"), " ").replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotEmpty() }.forEach { out.put(it) }
            if (spoken.any { it.isDigit() }) NUMBERS.forEach { out.put(it) }
            out.put(name)
            // Répétés, ils pèsent davantage face au texte
            ORDERS.keys.forEach { o -> repeat(8) { out.put("$name $o") } }
            OTHERS.forEach { o -> repeat(2) { out.put("$name $o") } }
            out.put("[unk]")
            return out.toString()
        }

        /**
         * Suit le son pendant que Daniel dit [spoken]. [read] remplit un dixième de seconde (false : plus de son). [heard] reçoit d'abord
         * le nom, puis l'issue, et la boucle s'arrête. Sans micro ici : les essais audio passent par le même code (BargeInAudioTest).
         */
        internal fun follow(m: Model, name: String, spoken: String, read: (ShortArray) -> Boolean, heard: (Heard) -> Unit) {
            val grammar = grammar(name, spoken)
            fun fresh() = Recognizer(m, RATE.toFloat(), grammar)
            val judge = Judge(name)
            val recent = ArrayDeque<ShortArray>()
            var ear = fresh()
            var age = 0
            try {
                while (true) {
                    val block = ShortArray(BLOCK)
                    if (!read(block)) return
                    if (judge.idle && ++age > FRESH) {
                        // Neuve toutes les quatre secondes : sinon elle s'habitue à la voix de Daniel, et comprend moins bien les autres
                        ear.close()
                        ear = fresh()
                        recent.forEach { ear.acceptWaveForm(it, BLOCK) }
                        age = 0
                    }
                    recent.addLast(block)
                    if (recent.size > KEPT) recent.removeFirst()
                    val last = ear.acceptWaveForm(block, BLOCK)
                    val text = if (last) JSONObject(ear.result).optString("text") else JSONObject(ear.partialResult).optString("partial")
                    val h = judge.next(text, last, level(block)) ?: continue
                    heard(h)
                    if (h != Heard.NAME) return
                }
            } finally {
                ear.close()
            }
        }

        private fun level(block: ShortArray): Float {
            var sum = 0.0
            for (s in block) sum += s * s.toDouble()
            return sqrt(sum / block.size).toFloat()
        }
    }
}
