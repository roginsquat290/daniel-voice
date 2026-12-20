package com.daniel.voice

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Point
import android.os.SystemClock
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Traduction en direct de ce que filme la caméra, entièrement sur le téléphone :
 * lecture du texte (ML Kit), détection de la langue, traduction vers le français.
 *
 * [analyze] est appelé sur le thread d'analyse de la caméra (jamais sur le thread principal) :
 * il peut donc attendre les résultats de ML Kit de façon bloquante, ce qui garde le code linéaire.
 */
class LiveTranslator {

    /** Un morceau de texte traduit, en coordonnées de l'image redressée. */
    data class Item(
        val key: String,
        val source: String,
        val text: String,
        val cx: Float,
        val cy: Float,
        val w: Float,
        val h: Float,
        val angle: Float,
        val bg: Int,
        val fg: Int,
    )

    /** Résultat d'une analyse : à dessiner par [TranslationOverlayView]. */
    data class Frame(
        val width: Int,
        val height: Int,
        val items: List<Item>,
        val status: String,
        val language: String?,
        /** Tout le texte traduit, dans l'ordre de lecture (pour « Lire » et « Copier »). */
        val text: String,
    )

    private enum class Script { LATIN, CHINESE, JAPANESE, KOREAN, DEVANAGARI }
    private enum class ModelState { READY, DOWNLOADING, FAILED }

    private class Unit(val text: String, val corners: Array<Point>?, val box: android.graphics.Rect)

    companion object {
        private const val MIN_INTERVAL_MS = 250L // ~4 analyses par seconde
        private const val SAMPLE_SCALE = 0.25f
        private const val TRANSLATE_BUDGET_MS = 700L
        const val NO_TEXT = "Pointe la caméra vers un texte"

        /** « en » -> « anglais ». */
        fun languageName(tag: String): String {
            val n = Locale.forLanguageTag(tag).getDisplayLanguage(Locale.FRENCH)
            return if (n.isNullOrBlank() || n == tag) tag else n
        }
    }

    private val recognizers = HashMap<Script, TextRecognizer>()
    private val unavailableUntil = HashMap<Script, Long>()
    private var preferred = Script.LATIN
    private var weakFrames = 0
    private var probe = 1
    private var undHint = false
    private var lastRun = 0L

    private val langId by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.5f).build())
    }
    private var stickyLang: String? = null
    private var stickyAt = 0L

    private val translators = ConcurrentHashMap<String, Translator>()
    private val models = ConcurrentHashMap<String, ModelState>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private var downloaded: Set<String>? = null
    private val cache = LruCache<String, String>(500)

    // ------------------------------------------------------------------ analyse d'une image

    /** Analyse une image de la caméra. Ferme toujours [proxy]. Renvoie null si l'image est ignorée (cadence). */
    @OptIn(ExperimentalGetImage::class)
    fun analyze(proxy: ImageProxy): Frame? {
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastRun < MIN_INTERVAL_MS) return null
            lastRun = now
            val media = proxy.image ?: return null
            val rot = proxy.imageInfo.rotationDegrees
            val uw = if (rot % 180 == 0) proxy.width else proxy.height
            val uh = if (rot % 180 == 0) proxy.height else proxy.width
            val small = try {
                sampleBitmap(proxy, rot)
            } catch (_: Throwable) {
                null
            }
            val text = recognize(InputImage.fromMediaImage(media, rot))
                ?: return Frame(uw, uh, emptyList(), NO_TEXT, null, "")
            return buildFrame(text, uw, uh, small)
        } catch (_: Throwable) {
            return null
        } finally {
            proxy.close()
        }
    }

    /** Petite copie redressée de l'image, pour lire la couleur du fond autour de chaque texte. */
    private fun sampleBitmap(proxy: ImageProxy, rot: Int): Bitmap {
        val src = proxy.toBitmap()
        val m = Matrix().apply {
            postScale(SAMPLE_SCALE, SAMPLE_SCALE)
            if (rot != 0) postRotate(rot.toFloat())
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, false)
        if (out !== src) src.recycle()
        return out
    }

    // ------------------------------------------------------------------ lecture du texte (écritures multiples)

    private fun client(s: Script): TextRecognizer = recognizers.getOrPut(s) {
        when (s) {
            Script.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            Script.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            Script.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            Script.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            Script.DEVANAGARI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        }
    }

    private fun available(s: Script) = SystemClock.elapsedRealtime() >= (unavailableUntil[s] ?: 0L)

    private fun run(s: Script, input: InputImage): Text? {
        if (!available(s)) return null
        return try {
            Tasks.await(client(s).process(input), 3, TimeUnit.SECONDS)
        } catch (_: Exception) {
            // Modèle pas encore installé par les services Google : on réessaiera plus tard
            unavailableUntil[s] = SystemClock.elapsedRealtime() + 30_000
            null
        }
    }

    private fun letters(t: Text?): Int = t?.text?.count { Character.isLetter(it) } ?: 0

    /**
     * Latin par défaut. Si on trouve peu de texte (ou une langue indéterminée), on essaie de temps
     * en temps une autre écriture (chinois, japonais, coréen, devanagari) et on garde celle qui marche.
     */
    private fun recognize(input: InputImage): Text? {
        if (!available(preferred)) preferred = Script.LATIN
        val main = run(preferred, input)
        val score = letters(main)
        val weak = score < 6 || (undHint && preferred == Script.LATIN)
        if (!weak) {
            weakFrames = 0; return main
        }
        weakFrames++
        if (weakFrames % 3 != 0) return main
        val scripts = Script.values()
        repeat(scripts.size) {
            val s = scripts[probe % scripts.size]
            probe++
            if (s != preferred && available(s)) {
                val alt = run(s, input)
                if (letters(alt) > score + 3) {
                    preferred = s; weakFrames = 0; undHint = false
                    return alt
                }
                return main
            }
        }
        return main
    }

    // ------------------------------------------------------------------ langue + traduction

    private fun identify(text: String): String = try {
        Tasks.await(langId.identifyLanguage(text), 1, TimeUnit.SECONDS)
    } catch (_: Exception) {
        "und"
    }

    private fun downloadedSet(): Set<String> {
        downloaded?.let { return it }
        val set = try {
            Tasks.await(RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java), 3, TimeUnit.SECONDS)
                .map { it.language }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
        downloaded = set
        return set
    }

    private fun translator(lang: String): Translator = translators.getOrPut(lang) {
        Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage(TranslateLanguage.FRENCH).build()
        )
    }

    private fun modelState(lang: String): ModelState {
        val now = SystemClock.elapsedRealtime()
        models[lang]?.let { st ->
            if (st != ModelState.FAILED || now - (failedAt[lang] ?: 0L) < 20_000) return st
        }
        val tr = translator(lang)
        val have = downloadedSet()
        if (lang in have && TranslateLanguage.FRENCH in have) {
            models[lang] = ModelState.READY
            return ModelState.READY
        }
        models[lang] = ModelState.DOWNLOADING
        // Données mobiles autorisées : le modèle fait environ 30 Mo et n'est téléchargé qu'une fois
        tr.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                models[lang] = ModelState.READY
                downloaded = null
            }
            .addOnFailureListener {
                models[lang] = ModelState.FAILED
                failedAt[lang] = SystemClock.elapsedRealtime()
            }
        return ModelState.DOWNLOADING
    }

    private fun normalise(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private fun isCjk(c: Char): Boolean {
        val sc = Character.UnicodeScript.of(c.code)
        return sc == Character.UnicodeScript.HAN || sc == Character.UnicodeScript.HIRAGANA ||
            sc == Character.UnicodeScript.KATAKANA
    }

    /** Recolle les lignes d'un paragraphe (les phrases coupées en fin de ligne se traduisent mieux entières). */
    private fun joinLines(lines: List<Text.Line>): String {
        val sb = StringBuilder()
        for (l in lines) {
            val t = l.text.trim()
            if (t.isEmpty()) continue
            if (sb.isNotEmpty()) {
                val last = sb.last()
                when {
                    last == '-' && t.first().isLowerCase() -> sb.setLength(sb.length - 1)
                    isCjk(last) && isCjk(t.first()) -> {}
                    else -> sb.append(' ')
                }
            }
            sb.append(t)
        }
        return sb.toString()
    }

    private fun buildFrame(text: Text, uw: Int, uh: Int, small: Bitmap?): Frame {
        val units = ArrayList<Unit>()
        for (b in text.textBlocks) {
            val box = b.boundingBox ?: continue
            val huge = b.lines.size > 6 && box.height() > uh * 0.3f
            if (huge) {
                for (l in b.lines) l.boundingBox?.let { units.add(Unit(l.text, l.cornerPoints, it)) }
            } else {
                units.add(Unit(joinLines(b.lines), b.cornerPoints, box))
            }
        }
        units.removeAll { u -> u.text.count { Character.isLetter(it) } < 2 }
        if (units.isEmpty()) {
            undHint = false
            return Frame(uw, uh, emptyList(), NO_TEXT, null, "")
        }

        // Langue de toute l'image (plus stable), puis par bloc quand le bloc est assez long
        val now = SystemClock.elapsedRealtime()
        var frameLang = identify(units.joinToString("\n") { it.text })
        undHint = frameLang == "und"
        if (frameLang != "und") {
            stickyLang = frameLang; stickyAt = now
        } else if (stickyLang != null && now - stickyAt < 5000) {
            frameLang = stickyLang!!
        }

        val items = ArrayList<Item>()
        val start = SystemClock.elapsedRealtime()
        var status: String? = null
        for (u in units) {
            var lang = if (u.text.length >= 25) identify(u.text) else "und"
            if (lang == "und") lang = frameLang
            if (lang == "und" || lang == "fr") continue
            val tl = TranslateLanguage.fromLanguageTag(lang) ?: continue
            if (tl == TranslateLanguage.FRENCH) continue
            val st = modelState(tl)
            if (st == ModelState.DOWNLOADING) {
                status = status ?: "Téléchargement du traducteur ${languageName(tl)} (environ 30 Mo, une seule fois)…"
                continue
            }
            if (st == ModelState.FAILED) {
                status = status ?: "Impossible de télécharger le traducteur ${languageName(tl)}. Vérifie ta connexion internet."
                continue
            }
            val norm = normalise(u.text)
            val key = "$tl|$norm"
            var fr = cache.get(key)
            if (fr == null) {
                if (SystemClock.elapsedRealtime() - start > TRANSLATE_BUDGET_MS) continue // la suite à l'image suivante
                fr = try {
                    Tasks.await(translator(tl).translate(norm), 2, TimeUnit.SECONDS)
                } catch (_: Exception) {
                    // Modèle supprimé entre-temps : on le retélécharge
                    models.remove(tl); downloaded = null
                    null
                } ?: continue
                cache.put(key, fr)
            }
            items.add(makeItem(key, norm, fr, u, small))
        }

        if (status == null) {
            status = when {
                items.isNotEmpty() || (frameLang != "und" && frameLang != "fr" &&
                    TranslateLanguage.fromLanguageTag(frameLang) != null) ->
                    "Langue détectée : ${languageName(frameLang)} → français"
                frameLang == "fr" -> "Ce texte est déjà en français"
                frameLang == "und" -> "Langue pas encore reconnue, approche-toi du texte"
                else -> "Je ne sais pas encore traduire le ${languageName(frameLang)}"
            }
        }
        small?.recycle()
        val reading = items.sortedWith(compareBy({ (it.cy / (uh * 0.04f)).toInt() }, { it.cx })).joinToString("\n") { it.text }
        return Frame(uw, uh, items, status, frameLang.takeIf { it != "und" }, reading)
    }

    // ------------------------------------------------------------------ géométrie + couleurs

    private fun makeItem(key: String, source: String, fr: String, u: Unit, small: Bitmap?): Item {
        val c = u.corners
        val cx: Float
        val cy: Float
        val w: Float
        val h: Float
        var angle: Float
        if (c != null && c.size == 4) {
            cx = (c[0].x + c[1].x + c[2].x + c[3].x) / 4f
            cy = (c[0].y + c[1].y + c[2].y + c[3].y) / 4f
            w = hypot((c[1].x - c[0].x).toFloat(), (c[1].y - c[0].y).toFloat())
            h = hypot((c[2].x - c[1].x).toFloat(), (c[2].y - c[1].y).toFloat())
            angle = Math.toDegrees(atan2((c[1].y - c[0].y).toDouble(), (c[1].x - c[0].x).toDouble())).toFloat()
            if (kotlin.math.abs(angle) < 3f) angle = 0f
        } else {
            cx = u.box.exactCenterX(); cy = u.box.exactCenterY()
            w = u.box.width().toFloat(); h = u.box.height().toFloat()
            angle = 0f
        }
        val bg = small?.let { sampleBackground(it, cx, cy, w, h, angle) } ?: Color.rgb(245, 245, 245)
        val lum = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        val fg = if (lum > 140) Color.rgb(20, 20, 24) else Color.WHITE
        return Item(key, source, fr, cx, cy, w, h, angle, bg, fg)
    }

    /** Couleur médiane des pixels juste autour du texte : c'est en général le fond (papier, tableau, panneau). */
    private fun sampleBackground(b: Bitmap, cx: Float, cy: Float, w: Float, h: Float, angle: Float): Int {
        val pad = maxOf(4f, h * 0.18f)
        val hw = w / 2 + pad
        val hh = h / 2 + pad
        val rad = Math.toRadians(angle.toDouble())
        val cos = kotlin.math.cos(rad).toFloat()
        val sin = kotlin.math.sin(rad).toFloat()
        val rs = ArrayList<Int>(40)
        val gs = ArrayList<Int>(40)
        val bs = ArrayList<Int>(40)
        fun sample(lx: Float, ly: Float) {
            val x = ((cx + lx * cos - ly * sin) * SAMPLE_SCALE).toInt()
            val y = ((cy + lx * sin + ly * cos) * SAMPLE_SCALE).toInt()
            if (x < 0 || y < 0 || x >= b.width || y >= b.height) return
            val p = b.getPixel(x, y)
            rs.add(Color.red(p)); gs.add(Color.green(p)); bs.add(Color.blue(p))
        }
        val n = 10
        for (i in 0..n) {
            val t = -1f + 2f * i / n
            sample(t * hw, -hh); sample(t * hw, hh)
        }
        for (i in 1 until n / 2) {
            val t = -1f + 2f * i / (n / 2)
            sample(-hw, t * hh); sample(hw, t * hh)
        }
        if (rs.isEmpty()) return Color.rgb(245, 245, 245)
        rs.sort(); gs.sort(); bs.sort()
        val m = rs.size / 2
        return Color.rgb(rs[m], gs[m], bs[m])
    }

    /** À appeler sur le thread d'analyse, quand la caméra est arrêtée. */
    fun close() {
        recognizers.values.forEach { runCatching { it.close() } }
        recognizers.clear()
        runCatching { langId.close() }
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
    }
}
