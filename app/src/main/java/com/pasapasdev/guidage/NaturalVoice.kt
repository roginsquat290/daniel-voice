package com.pasapasdev.guidage

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt

/** Ceux qui peuvent parler. [place] : leur rang dans le paquet de voix ([VoicePack]). */
enum class Reader(val place: Int, val man: Boolean) {
    PAUL(5, true), LOUIS(8, true), CLAIRE(2, false), LOUISE(0, false),
    HENRI(9, true), MARC(6, true), JEAN(7, true), JEANNE(4, false), ANNE(1, false), ROSE(3, false);

    val label get() = name[0] + name.drop(1).lowercase()

    companion object { fun of(name: String) = entries.firstOrNull { it.name == name } }
}

/** Calcule une voix. Null : la phrase n'est plus attendue ([going] est devenu faux). */
internal interface VoiceEngine : Closeable {
    fun say(text: String, reader: Reader, lang: String, speed: Float, going: () -> Boolean): ShortArray?
}

/** Le haut-parleur. */
internal interface VoiceOutput : Closeable {
    fun write(pcm: ShortArray, going: () -> Boolean)
    /** Attend que tout soit entendu. */
    fun finish(going: () -> Boolean)
}

/**
 * Les voix naturelles de Guidâge : calculées dans le téléphone, sans internet. Ce qui est lu n'en sort pas, et n'y est pas gardé.
 * Chaque phrase se calcule pendant que l'on entend la précédente ; celles qui reviennent souvent restent un moment en mémoire.
 */
internal object NaturalVoice {
    const val RATE = 44_100

    var engineOf: (File) -> VoiceEngine = { OnnxVoice(it) }
    var outputOf: () -> VoiceOutput = { Loudspeaker() }

    private val calc = Executors.newSingleThreadScheduledExecutor { Thread({ calm(Process.THREAD_PRIORITY_DISPLAY); it.run() }, "voix") }
    private val out = Executors.newSingleThreadExecutor { Thread({ calm(Process.THREAD_PRIORITY_AUDIO); it.run() }, "haut-parleur") }
    private fun calm(priority: Int) = try { Process.setThreadPriority(priority) } catch (_: Exception) { }

    /** Change à chaque nouvelle parole, et à chaque silence demandé : ce qui était en cours s'arrête. */
    @Volatile private var turn = 0
    private var engine: VoiceEngine? = null
    private var rest: Future<*>? = null

    /** Ce qui a été dit récemment, jusqu'à une minute de voix. */
    private val heard = object : LinkedHashMap<String, ShortArray>(16, 0.75f, true) {
        private var samples = 0
        fun keep(key: String, pcm: ShortArray) {
            put(key, pcm)?.let { samples -= it.size }
            samples += pcm.size
            val old = entries.iterator()
            while (samples > 60 * RATE && old.hasNext()) { val e = old.next(); if (e.key == key) break; samples -= e.value.size; old.remove() }
        }
        override fun clear() { super.clear(); samples = 0 }
    }

    private class Part(val pcm: ShortArray?, val at: Int)

    /** Dit [parts] l'une après l'autre. [done] reçoit la première qui n'a pas pu être dite, ou -1. Rien si une autre parole a pris la suite. */
    fun say(ctx: Context, parts: List<String>, reader: Reader, lang: String, speed: Float, done: (Int) -> Unit) {
        val mine = ++turn
        val going = { turn == mine }
        val ready = LinkedBlockingQueue<Part>()
        calc.execute {
            for ((i, p) in parts.withIndex()) {
                val pcm = try { made(ctx, p, reader, lang, speed, going) } catch (_: Throwable) { forget(); null }
                if (!going()) return@execute
                ready.put(Part(pcm, i))
                if (pcm == null) return@execute
            }
            ready.put(Part(null, -1))
        }
        out.execute {
            var track: VoiceOutput? = null
            var left = 0
            try {
                while (going()) {
                    val p = ready.poll(100, TimeUnit.MILLISECONDS) ?: continue
                    left = p.at
                    if (p.pcm == null) break
                    val t = track ?: outputOf().also { track = it }
                    t.write(p.pcm, going)
                    left = -1
                }
                if (going()) track?.finish(going)
            } catch (_: Exception) {
            } finally {
                try { track?.close() } catch (_: Exception) { }
            }
            if (going()) done(left)
        }
    }

    /** Prépare ce qui sera sans doute dit ensuite, une fois le reste calculé. */
    fun prepare(ctx: Context, parts: List<String>, reader: Reader, lang: String, speed: Float) {
        val now = turn
        calc.execute { for (p in parts) if (turn == now) try { made(ctx, p, reader, lang, speed) { turn == now } } catch (_: Throwable) { forget() } }
    }

    /** Se tient prête : la première phrase n'attendra pas que la voix soit chargée. */
    fun warm(ctx: Context) = calc.execute { try { awake(ctx) } catch (_: Throwable) { forget() } }

    fun stop() { turn++ }

    /** Rend la mémoire du téléphone. */
    fun sleep() = calc.execute { forget() }

    private fun made(ctx: Context, text: String, reader: Reader, lang: String, speed: Float, going: () -> Boolean): ShortArray? {
        val key = "$reader $lang $speed $text"
        heard[key]?.let { return it }
        val e = awake(ctx)
        val from = SystemClock.elapsedRealtime()
        val pcm = e.say(text, reader, lang, speed, going) ?: return null
        VoicePack.worked(ctx, (SystemClock.elapsedRealtime() - from) / (pcm.size * 1000f / RATE).coerceAtLeast(1f))
        heard.keep(key, pcm)
        return pcm
    }

    private fun awake(ctx: Context): VoiceEngine {
        rest?.cancel(false)
        rest = calc.schedule({ forget() }, 3, TimeUnit.MINUTES)
        engine?.let { return it }
        VoicePack.trying(ctx)
        return engineOf(VoicePack.dir(ctx)).also { engine = it }
    }

    private fun forget() {
        rest?.cancel(false); rest = null
        try { engine?.close() } catch (_: Exception) { }
        engine = null
        heard.clear()
    }

    // ------------------------------------------------------------------ le texte

    /** Une phrase par morceau. La première, si elle est longue, commence par ses premiers mots : on les entend plus tôt. */
    fun parts(text: String): List<String> {
        val out = ArrayList<String>()
        for (s in text.trim().split(Regex("(?<=[.!?…])\\s+(?=[^\\p{Ll}\\s])")).filter { it.any(Char::isLetterOrDigit) }) {
            var left = s
            while (left.length > LONG) {
                val cut = left.lastIndexOfAny(charArrayOf(',', ';', ':'), LONG).takeIf { it > 40 } ?: left.lastIndexOf(' ', LONG).takeIf { it > 40 } ?: LONG
                out += left.substring(0, cut + 1).trim(); left = left.substring(cut + 1).trim()
            }
            if (left.isNotEmpty()) out += left
        }
        val first = out.firstOrNull() ?: return listOf(text)
        if (first.length > 60) first.indexOf(", ", 12).takeIf { it in 12..50 }?.let { out[0] = first.substring(0, it + 1); out.add(1, first.substring(it + 2)) }
        return out
    }
    private const val LONG = 200

    /** Le silence après un morceau. */
    fun pause(text: String): Float = when (text.trimEnd(' ', '»', '"', ')').lastOrNull()) { '.', '!', '?', '…' -> 0.32f; ',', ';', ':' -> 0.14f; else -> 0.2f }

    private val MARKS = mapOf('–' to "-", '‑' to "-", '—' to "-", '¯' to " ", '_' to " ", '“' to "\"", '”' to "\"", '‘' to "'", '’' to "'", '´' to "'", '`' to "'",
        '[' to " ", ']' to " ", '|' to " ", '/' to " ", '#' to " ", '→' to " ", '←' to " ", '<' to " ", '>' to " ", '\\' to " ", '©' to " ")

    /** Le texte tel que la voix sait le lire, entre les marques de sa langue. */
    fun spoken(text: String, lang: String): String {
        var t = text.replace(Regex("[\\u00A0\\u202F\\u2009]"), " ").replace(Regex("(\\d) (?=\\d{3}(?!\\d))"), "$1").replace("€", " euros")
        t = if (lang == "fr") t.replace(Regex("\\b1 ?h\\b(?! ?\\d)"), "1 heure").replace(Regex("\\b1 ?h ?(?=\\d{2}\\b)"), "1 heure ")
            .replace(Regex("\\b(\\d{1,2}) ?h ?(?=\\d{2}\\b)"), "$1 heures ").replace(Regex("\\b(\\d{1,2}) ?h\\b"), "$1 heures").replace("@", " arobase ")
        else t.replace("@", " at ")
        t = Normalizer.normalize(t, Normalizer.Form.NFKD)
        t = buildString { for (c in t) append(MARKS[c] ?: if (c.isSurrogate() || c in '\u2600'..'\u27BF' || c == '\uFE0F') " " else c) }
        t = t.replace(Regex("\\s+"), " ").replace(Regex(" ([,.!?;:'])"), "$1").replace(Regex("([\"'])\\1+"), "$1").trim()
        if (t.lastOrNull()?.let { it in ".!?;:,'\")}»…" } != true) t += "."
        return "<$lang>$t</$lang>"
    }

    /** Sans le silence du début et de la fin, à bonne hauteur de son, suivi de [pause]. */
    fun tidy(wave: FloatArray, pause: Float): ShortArray {
        val start = wave.indexOfFirst { abs(it) > QUIET }
        if (start < 0) return ShortArray(0)
        val from = (start - RATE * 6 / 100).coerceAtLeast(0)
        val to = (wave.indexOfLast { abs(it) > QUIET } + RATE * 8 / 100).coerceAtMost(wave.size)
        var top = 0f
        for (i in from until to) top = maxOf(top, abs(wave[i]))
        val gain = (0.95f / top).coerceAtMost(6f) * Short.MAX_VALUE
        val fade = RATE / 200
        return ShortArray(to - from + (pause * RATE).toInt()) { i ->
            if (i >= to - from) 0 else (wave[from + i] * gain * minOf(1f, i / fade.toFloat(), (to - from - i) / fade.toFloat())).toInt().toShort()
        }
    }
    private const val QUIET = 0.012f
}

/**
 * Supertonic 3 (Supertone, licence OpenRAIL-M), lu par ONNX Runtime (Microsoft, licence MIT) : la durée de la phrase, le sens du texte, puis
 * le son, qui se précise en [STEPS] passages à partir d'un bruit.
 */
internal class OnnxVoice(dir: File) : VoiceEngine {
    private val env = OrtEnvironment.getEnvironment()
    private val open = ArrayList<OrtSession>()
    private val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)) }
    private fun session(dir: File, name: String) = env.createSession(File(dir, name).path, options).also { open += it }

    private val duration: OrtSession
    private val meaning: OrtSession
    private val sound: OrtSession
    private val wave: OrtSession
    private val letters = IntArray(1 shl 16)
    private val styles = FloatArray(PEOPLE * (STYLE + PACE))

    init {
        try {
            duration = session(dir, "duration_predictor.onnx"); meaning = session(dir, "text_encoder.onnx")
            sound = session(dir, "vector_estimator.onnx"); wave = session(dir, "vocoder.onnx")
            ByteBuffer.wrap(File(dir, "unicode_indexer.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(letters)
            // Six nombres de 8 octets disent d'abord les tailles
            ByteBuffer.wrap(File(dir, "voice.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).position(48).let { it as ByteBuffer }.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(styles)
        } catch (e: Throwable) {
            close(); throw e
        }
    }

    override fun say(text: String, reader: Reader, lang: String, speed: Float, going: () -> Boolean): ShortArray? {
        val ids = NaturalVoice.spoken(text, lang).map { letters[it.code] }.filter { it >= 0 }.map { it.toLong() }.toLongArray()
        val n = ids.size.toLong()
        val kept = ArrayList<OnnxTensor>()
        fun keep(t: OnnxTensor) = t.also { kept += it }
        fun floats(a: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(a), shape)
        fun style(at: Int, size: Int, vararg shape: Long) = keep(OnnxTensor.createTensor(env, FloatBuffer.wrap(styles, at, size).slice(), shape))
        fun run(s: OrtSession, vararg given: Pair<String, OnnxTensor>): FloatArray = s.run(mapOf(*given)).use { r -> (r.get(0) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } }
        try {
            val letters = keep(OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, n)))
            val mask = keep(floats(FloatArray(ids.size) { 1f }, 1, 1, n))
            val look = style(reader.place * STYLE, STYLE, 1, 50, 256)
            val seconds = run(duration, "text_ids" to letters, "style_dp" to style(PEOPLE * STYLE + reader.place * PACE, PACE, 1, 8, 16), "text_mask" to mask)[0] / speed
            if (!going()) return null
            val sense = keep(floats(run(meaning, "text_ids" to letters, "style_ttl" to look, "text_mask" to mask), 1, 256, n))
            val samples = (seconds.coerceIn(0.2f, 40f) * NaturalVoice.RATE).toInt()
            val length = (samples + BLOCK - 1) / BLOCK
            val whole = keep(floats(FloatArray(length) { 1f }, 1, 1, length.toLong()))
            val steps = keep(floats(floatArrayOf(STEPS.toFloat()), 1))
            // La même phrase est toujours dite de la même façon
            var z = noise(Random(text.hashCode().toLong()), DEPTH * length)
            for (i in 0 until STEPS) {
                if (!going()) return null
                z = floats(z, 1, DEPTH.toLong(), length.toLong()).use { now -> floats(floatArrayOf(i.toFloat()), 1).use { step ->
                    run(sound, "noisy_latent" to now, "text_emb" to sense, "style_ttl" to look, "latent_mask" to whole, "text_mask" to mask, "current_step" to step, "total_step" to steps)
                } }
            }
            if (!going()) return null
            val w = floats(z, 1, DEPTH.toLong(), length.toLong()).use { run(wave, "latent" to it) }
            return NaturalVoice.tidy(if (w.size > samples) w.copyOf(samples) else w, NaturalVoice.pause(text))
        } finally {
            kept.forEach { it.close() }
        }
    }

    /** Box et Muller : deux fois plus rapide que nextGaussian. */
    private fun noise(r: Random, size: Int) = FloatArray(size) { (sqrt(-2 * ln(1 - r.nextFloat())) * cos(2 * Math.PI.toFloat() * r.nextFloat())) }

    override fun close() { open.forEach { try { it.close() } catch (_: Exception) { } }; open.clear(); options.close() }

    private companion object {
        /** En dessous de cinq, des mots se perdent. */
        const val STEPS = 5
        const val PEOPLE = 10
        const val STYLE = 50 * 256
        const val PACE = 8 * 16
        const val DEPTH = 144
        const val BLOCK = 512 * 6
    }
}

/** Le son part au fur et à mesure, par dixièmes de seconde : on peut le couper à tout moment. */
private class Loudspeaker : VoiceOutput {
    private val size = maxOf(AudioTrack.getMinBufferSize(NaturalVoice.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), NaturalVoice.RATE / 5 * 2)
    private val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(NaturalVoice.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(size).setTransferMode(AudioTrack.MODE_STREAM).build()
    private var written = 0

    override fun write(pcm: ShortArray, going: () -> Boolean) {
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        var at = 0
        while (at < pcm.size && going()) {
            val n = track.write(pcm, at, minOf(NaturalVoice.RATE / 10, pcm.size - at))
            if (n <= 0) throw IllegalStateException("AudioTrack $n")
            at += n; written += n
        }
    }

    override fun finish(going: () -> Boolean) {
        track.stop()   // joue ce qui reste
        val until = SystemClock.elapsedRealtime() + (written - track.playbackHeadPosition).coerceAtLeast(0) * 1000L / NaturalVoice.RATE + 300
        while (going() && track.playbackHeadPosition < written && SystemClock.elapsedRealtime() < until) Thread.sleep(20)
    }

    override fun close() { try { track.pause(); track.flush() } catch (_: IllegalStateException) { }; track.release() }
}
