package com.daniel.voice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import kotlin.math.abs

/**
 * Traduction en direct de ce que filme la caméra, entièrement sur le téléphone :
 * lecture du texte (ML Kit), détection de la langue, traduction vers le français.
 *
 * [analyze] est appelé sur le thread d'analyse de la caméra (jamais sur le thread principal) :
 * il peut donc attendre les résultats de ML Kit de façon bloquante, ce qui garde le code linéaire.
 */
class LiveTranslator(context: Context) {

    private val app = context.applicationContext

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
        /** Rotation (degrés) de l'image analysée : sert à détecter un changement d'orientation. */
        val rotation: Int = 0,
        /** Vrai si [status] parle d'un téléchargement de langue (message prioritaire). */
        val important: Boolean = false,
    )

    private enum class Script { LATIN, CHINESE, JAPANESE, KOREAN, DEVANAGARI }
    private enum class ModelState { READY, DOWNLOADING, FAILED }

    companion object {
        private const val MIN_INTERVAL_MS = 250L // ~4 analyses par seconde
        private const val SAMPLE_SCALE = 0.25f
        private const val TRANSLATE_BUDGET_MS = 900L
        private const val MODEL_BYTES = 30_000_000L
        private const val DEFAULT_SPEED = 1_000_000L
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
            if (text == null) {
                small?.recycle()
                val dl = downloadStatus()
                return Frame(uw, uh, emptyList(), dl ?: NO_TEXT, null, "", rot, dl != null)
            }
            return buildFrame(text, media.width, media.height, uw, uh, small, rot)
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
        // Estimation : environ 30 Mo par langue manquante (la langue étrangère, et le français s'il manque aussi)
        val missing = (if (lang in have) 0 else 1) + (if (TranslateLanguage.FRENCH in have) 0 else 1)
        val bytes = MODEL_BYTES * missing.coerceAtLeast(1)
        val speed = estimatedSpeed()
        downloads[lang] = Download(now, bytes, if (speed > 0) bytes * 1000L / speed else -1L)
        // Données mobiles autorisées : le modèle n'est téléchargé qu'une fois
        tr.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                models[lang] = ModelState.READY
                downloads.remove(lang)
                readyAt[lang] = SystemClock.elapsedRealtime()
                downloaded = null
            }
            .addOnFailureListener {
                models[lang] = ModelState.FAILED
                downloads.remove(lang)
                failedAt[lang] = SystemClock.elapsedRealtime()
            }
        return ModelState.DOWNLOADING
    }

    private class Download(val startedAt: Long, val bytes: Long, val estimateMs: Long)

    private val downloads = ConcurrentHashMap<String, Download>()
    private val readyAt = ConcurrentHashMap<String, Long>()

    /** Débit utile estimé en octets par seconde, 0 si pas de connexion, -1 si inconnu. */
    private fun estimatedSpeed(): Long = try {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        when {
            net == null || caps == null -> 0L
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> 0L
            else -> {
                val kbps = caps.linkDownstreamBandwidthKbps
                if (kbps <= 0) DEFAULT_SPEED
                // Le débit annoncé est souvent optimiste : on en garde environ 40 %
                else (kbps * 1000L / 8L * 4L / 10L).coerceIn(150_000L, 6_000_000L)
            }
        }
    } catch (_: Throwable) {
        -1L
    }

    private fun formatSeconds(sec: Long): String = when {
        sec < 60 -> "$sec s"
        sec % 60 == 0L -> "${sec / 60} min"
        else -> "${sec / 60} min ${sec % 60} s"
    }

    /**
     * Message clair sur le téléchargement en cours d'une langue (ML Kit ne donne pas la progression :
     * on l'estime d'après la taille habituelle du modèle et le débit du réseau), ou « Langue prête ».
     */
    fun downloadStatus(): String? {
        val now = SystemClock.elapsedRealtime()
        val entry = downloads.entries.firstOrNull()
        if (entry != null) {
            val name = languageName(entry.key)
            val d = entry.value
            val mo = d.bytes / 1_000_000L
            val de = if (name.firstOrNull()?.lowercaseChar() in setOf('a','e','i','o','u','h','é')) "de l'$name" else "du $name"
            val what = "Première traduction $de : téléchargement du traducteur $name-français"
            val elapsed = now - d.startedAt
            if (estimatedSpeed() == 0L) {
                return "$what en attente : pas de connexion internet. Il faut le télécharger une seule fois ($mo Mo), ensuite tout marche sans internet."
            }
            val est = if (d.estimateMs > 0) d.estimateMs else d.bytes * 1000L / DEFAULT_SPEED
            val remaining = (est - elapsed) / 1000L
            return when {
                remaining > 2 -> "$what, environ ${formatSeconds(((remaining + 4) / 5) * 5)} restantes ($mo Mo, une seule fois). La traduction s'affichera juste après."
                elapsed < est * 2 -> "$what, presque terminé ($mo Mo, une seule fois). La traduction s'affichera juste après."
                else -> "$what : la connexion est lente, encore un peu de patience ($mo Mo, une seule fois). La traduction s'affichera juste après."
            }
        }
        val ready = readyAt.entries.maxByOrNull { it.value }
        if (ready != null && now - ready.value < 3500) {
            return "Langue prête : ${languageName(ready.key)} vers français. Plus besoin d'internet pour cette langue."
        }
        return null
    }

    /** Vrai si au moins une langue est en cours de téléchargement. */
    val downloading: Boolean get() = downloads.isNotEmpty()

    private fun normalise(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private fun isCjk(c: Char): Boolean {
        val sc = Character.UnicodeScript.of(c.code)
        return sc == Character.UnicodeScript.HAN || sc == Character.UnicodeScript.HIRAGANA ||
            sc == Character.UnicodeScript.KATAKANA
    }

    /** Recolle les lignes d'un paragraphe (les phrases coupées en fin de ligne se traduisent mieux entières). */
    private fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (l in lines) {
            val t = l.trim()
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

    /** Langue déjà décidée pour un texte : le même texte garde la même langue d'une image à l'autre. */
    private val langCache = LruCache<String, String>(300)

    /** Traductions récentes, pour réutiliser la même quand l'OCR varie d'une lettre (stabilité). */
    private class Recent(val lang: String, val source: String, val grams: Set<String>, val text: String)

    private val recent = ArrayDeque<Recent>()

    private fun bigrams(s: String): Set<String> {
        val t = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == ' ' }
        if (t.length < 2) return setOf(t)
        val out = HashSet<String>(t.length)
        for (i in 0 until t.length - 1) out.add(t.substring(i, i + 2))
        return out
    }

    private fun dice(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        var inter = 0
        for (g in a) if (g in b) inter++
        return 2f * inter / (a.size + b.size)
    }

    /** Traduction récente d'un texte presque identique (même langue), avec sa similarité. */
    private fun similarRecent(lang: String, norm: String): Pair<Recent, Float>? {
        val g = bigrams(norm)
        val digits = norm.filter { it.isDigit() }
        var best: Recent? = null
        var bestScore = 0f
        for (r in recent) {
            if (r.lang != lang) continue
            val lenRatio = minOf(r.source.length, norm.length).toFloat() / maxOf(r.source.length, norm.length)
            if (lenRatio < 0.7f) continue
            // Les nombres doivent être identiques (un prix ou une date ne se devine pas)
            if (r.source.filter { it.isDigit() } != digits) continue
            val d = dice(g, r.grams)
            if (d > bestScore) {
                bestScore = d; best = r
            }
        }
        return best?.let { it to bestScore }
    }

    private fun remember(lang: String, norm: String, fr: String) {
        recent.removeAll { it.lang == lang && it.source == norm }
        recent.addFirst(Recent(lang, norm, bigrams(norm), fr))
        while (recent.size > 80) recent.removeLast()
    }

    /** Une ligne lue, avec son cadre dans l'image redressée et sa langue. */
    private class LineU(val norm: String, val geo: OverlayGeometry.Geo, val block: Int) {
        var lang = "und"
    }

    /** Lignes voisines de même langue, traduites ensemble (jamais deux langues dans une même carte). */
    private class Group(val lang: String, val lines: MutableList<LineU>)

    private fun lineGeo(l: Text.Line, rawW: Int, rawH: Int, rot: Int, forceRaw: Boolean): OverlayGeometry.Geo? {
        var box = l.boundingBox?.let { OverlayGeometry.Box(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
        val pts = l.cornerPoints?.takeIf { it.size == 4 }?.let { c ->
            FloatArray(8).also { a -> for (i in 0 until 4) { a[2 * i] = c[i].x.toFloat(); a[2 * i + 1] = c[i].y.toFloat() } }
        }
        if (forceRaw) {
            // Tout le résultat est dans le tampon brut de la caméra : on redresse coins et cadre
            fun turn(p: FloatArray) = FloatArray(p.size).also { o ->
                var i = 0
                while (i + 1 < p.size) {
                    val (x, y) = OverlayGeometry.rawToUpright(p[i], p[i + 1], rawW, rawH, rot); o[i] = x; o[i + 1] = y; i += 2
                }
            }
            box = box?.let { b -> OverlayGeometry.bounds(turn(floatArrayOf(b.left, b.top, b.right, b.bottom))) }
            return OverlayGeometry.geometry(pts?.let { turn(it) }, box)
        }
        val up = pts?.let { OverlayGeometry.uprightCorners(it, box, rawW, rawH, rot) }
        return OverlayGeometry.geometry(up, box)
    }

    private fun collectLines(text: Text, rawW: Int, rawH: Int, rot: Int, forceRaw: Boolean): List<LineU> {
        val out = ArrayList<LineU>()
        text.textBlocks.forEachIndexed { bi, b ->
            for (l in b.lines) {
                val norm = normalise(l.text)
                if (norm.count { Character.isLetter(it) } < 2) continue
                val g = lineGeo(l, rawW, rawH, rot, forceRaw) ?: continue
                out.add(LineU(norm, g, bi))
            }
        }
        return out
    }

    private fun lineLang(norm: String): String {
        langCache.get(norm)?.let { return it }
        val letters = norm.count { Character.isLetter(it) }
        val l = if (letters >= 10) identify(norm) else "und"
        if (l != "und") langCache.put(norm, l)
        return l
    }

    private fun buildFrame(text: Text, rawW: Int, rawH: Int, uw: Int, uh: Int, small: Bitmap?, rot: Int): Frame {
        var lines = collectLines(text, rawW, rawH, rot, false)
        // Garde-fou : presque toutes les lignes « verticales » alors que l'image a été tournée de 90/270 degrés,
        // c'est que les coordonnées rendues sont encore celles du tampon brut
        if (OverlayGeometry.frameLooksRaw(lines.map { it.geo.angle }, rot)) {
            lines = collectLines(text, rawW, rawH, rot, true)
        }
        if (lines.isEmpty()) {
            undHint = false
            small?.recycle()
            val dl = downloadStatus()
            return Frame(uw, uh, emptyList(), dl ?: NO_TEXT, null, "", rot, dl != null)
        }

        // 1) Langue de chaque ligne assez longue (étiquettes multilingues : une langue par paragraphe)
        for (l in lines) l.lang = lineLang(l.norm)
        // 2) Lignes trop courtes : même langue que la ligne voisine du même bloc
        val byBlock = lines.groupBy { it.block }
        for ((_, bl) in byBlock) {
            var prev = "und"
            for (l in bl) if (l.lang == "und") l.lang = prev else prev = l.lang
            var next = "und"
            for (l in bl.asReversed()) if (l.lang == "und") l.lang = next else next = l.lang
        }
        // 3) Une seule langue dans l'image : les lignes restantes la prennent ; plusieurs : on ne devine pas
        val now = SystemClock.elapsedRealtime()
        val known = lines.filter { it.lang != "und" }.groupingBy { it.lang }.eachCount()
        var frameLang = known.maxByOrNull { it.value }?.key ?: "und"
        if (known.isEmpty()) {
            frameLang = identify(lines.joinToString("\n") { it.norm })
            if (frameLang == "und" && stickyLang != null && now - stickyAt < 5000) frameLang = stickyLang!!
        }
        val single = known.size <= 1
        if (single && frameLang != "und") for (l in lines) if (l.lang == "und") l.lang = frameLang
        undHint = known.isEmpty() && frameLang == "und"
        if (frameLang != "und") {
            stickyLang = frameLang; stickyAt = now
        }

        // 4) Paragraphes : lignes consécutives d'un même bloc et d'une même langue
        val groups = ArrayList<Group>()
        for ((_, bl) in byBlock) {
            var cur: Group? = null
            for (l in bl) {
                if (cur != null && cur.lang == l.lang) cur.lines.add(l)
                else cur = Group(l.lang, mutableListOf(l)).also { groups.add(it) }
            }
        }
        // 5) Moins de cartes, plus grandes : paragraphes voisins de même langue réunis
        val merged = mergeNeighbours(groups)

        val items = ArrayList<Item>()
        val start = SystemClock.elapsedRealtime()
        var status: String? = null
        for (g in merged) {
            val lang = g.lang
            if (lang == "und" || lang == "fr") continue
            val tl = TranslateLanguage.fromLanguageTag(lang) ?: continue
            if (tl == TranslateLanguage.FRENCH) continue
            val geo = OverlayGeometry.union(g.lines.map { it.geo }) ?: continue
            val norm = normalise(joinLines(g.lines.map { it.norm }))
            val st = modelState(tl)
            if (st == ModelState.DOWNLOADING) {
                status = status ?: downloadStatus()
                continue
            }
            if (st == ModelState.FAILED) {
                status = status ?: "Impossible de télécharger le traducteur ${languageName(tl)} (une seule fois, environ 30 Mo). Vérifie ta connexion internet, je réessaierai automatiquement."
                continue
            }
            var key = "$tl|$norm"
            var fr = cache.get(key)
            if (fr == null) {
                // OCR presque identique à un texte déjà traduit : on garde la même traduction (pas de clignotement)
                val sim = similarRecent(tl, norm)
                if (sim != null && sim.second >= 0.88f) {
                    fr = sim.first.text
                    key = "$tl|${sim.first.source}"
                } else if (SystemClock.elapsedRealtime() - start > TRANSLATE_BUDGET_MS) {
                    // Plus le temps sur cette image : traduction proche si elle existe, sinon à l'image suivante
                    if (sim != null && sim.second >= 0.7f) {
                        fr = sim.first.text; key = "$tl|${sim.first.source}"
                    } else continue
                } else {
                    fr = try {
                        Tasks.await(translator(tl).translate(norm), 2, TimeUnit.SECONDS)
                    } catch (_: Exception) {
                        // Modèle supprimé entre-temps : on le retélécharge
                        models.remove(tl); downloaded = null
                        null
                    }
                    if (fr == null) {
                        if (sim != null && sim.second >= 0.7f) {
                            fr = sim.first.text; key = "$tl|${sim.first.source}"
                        } else continue
                    } else cache.put(key, fr)
                }
            }
            remember(tl, key.substringAfter('|'), fr!!)
            items.add(makeItem(key, norm, fr, geo, small))
        }

        val dl = downloadStatus()
        if (status == null && dl != null) status = dl
        val important = status != null
        if (status == null) {
            val foreign = known.keys.filter { it != "fr" && TranslateLanguage.fromLanguageTag(it) != null }
            status = when {
                foreign.size > 1 -> "Plusieurs langues détectées (${foreign.size}) → français. Le texte déjà en français est laissé tel quel."
                items.isNotEmpty() || (frameLang != "und" && frameLang != "fr" &&
                    TranslateLanguage.fromLanguageTag(frameLang) != null) ->
                    "Langue détectée : ${languageName(foreign.firstOrNull() ?: frameLang)} → français"
                frameLang == "fr" -> "Ce texte est déjà en français"
                frameLang == "und" -> "Langue pas encore reconnue, approche-toi du texte"
                else -> "Je ne sais pas encore traduire le ${languageName(frameLang)}"
            }
        }
        small?.recycle()
        val reading = items.sortedWith(compareBy({ (it.cy / (uh * 0.04f)).toInt() }, { it.cx })).joinToString("\n") { it.text }
        return Frame(uw, uh, items, status, frameLang.takeIf { it != "und" }, reading, rot, important)
    }

    /** Réunit deux paragraphes de même langue l'un sous l'autre (écart vertical faible, colonnes qui se recouvrent). */
    private fun mergeNeighbours(groups: List<Group>): List<Group> {
        val out = ArrayList<Group>()
        for (g in groups.sortedBy { it.lines.first().geo.cy }) {
            val gb = OverlayGeometry.union(g.lines.map { it.geo }) ?: continue
            val target = out.lastOrNull { o ->
                if (o.lang != g.lang) return@lastOrNull false
                val ob = OverlayGeometry.union(o.lines.map { it.geo }) ?: return@lastOrNull false
                val lineH = o.lines.map { it.geo.h }.average().toFloat()
                val gap = (gb.cy - gb.h / 2) - (ob.cy + ob.h / 2)
                val hov = minOf(gb.cx + gb.w / 2, ob.cx + ob.w / 2) - maxOf(gb.cx - gb.w / 2, ob.cx - ob.w / 2)
                gap < lineH * 1.2f && gap > -lineH && hov > minOf(gb.w, ob.w) * 0.5f &&
                    abs(gb.angle - ob.angle) < 8f
            }
            // Pas de fusion par-dessus un paragraphe d'une autre langue placé entre les deux
            if (target != null && out.last() === target) target.lines.addAll(g.lines) else out.add(Group(g.lang, g.lines.toMutableList()))
        }
        return out
    }

    // ------------------------------------------------------------------ géométrie + couleurs

    private fun makeItem(key: String, source: String, fr: String, g: OverlayGeometry.Geo, small: Bitmap?): Item {
        val bg = small?.let { sampleBackground(it, g.cx, g.cy, g.w, g.h, g.angle) } ?: Color.rgb(245, 245, 245)
        val lum = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        val fg = if (lum > 140) Color.rgb(20, 20, 24) else Color.WHITE
        return Item(key, source, fr, g.cx, g.cy, g.w, g.h, g.angle, bg, fg)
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

    // ------------------------------------------------------------------ outil Copier (texte d'origine)

    /**
     * Lit le texte d'origine d'une image figée (outil Copier), avec la position de chaque bloc
     * en pixels de [bitmap]. Bloquant : à appeler sur le thread d'analyse (caméra en pause).
     * Essaie l'écriture habituelle, puis les autres si on trouve peu de lettres.
     */
    fun readOriginal(bitmap: Bitmap): List<CopyText.Block> {
        val input = InputImage.fromBitmap(bitmap, 0)
        if (!available(preferred)) preferred = Script.LATIN
        var best = run(preferred, input)
        var bestScore = letters(best)
        if (bestScore < 6) {
            for (s in Script.values()) {
                if (s == preferred || !available(s)) continue
                val alt = run(s, input)
                val sc = letters(alt)
                if (sc > bestScore + 3) {
                    best = alt; bestScore = sc
                }
            }
        }
        val t = best ?: return emptyList()
        val out = ArrayList<CopyText.Block>()
        for (b in t.textBlocks) {
            val r = b.boundingBox ?: continue
            val txt = b.lines.joinToString("\n") { it.text.trim() }.trim()
            if (txt.isEmpty()) continue
            out.add(CopyText.Block(txt, r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()))
        }
        return CopyText.readingOrder(out)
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

/** Logique pure de l'outil Copier : ordre de lecture des blocs et texte à copier. */
object CopyText {
    /** Un bloc de texte d'origine et son cadre (pixels de l'image figée). */
    data class Block(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val height get() = bottom - top
        fun contains(x: Float, y: Float, slop: Float = 0f) =
            x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop
    }

    /** De haut en bas, puis de gauche à droite pour des blocs sur la même ligne (chevauchement vertical). */
    fun readingOrder(blocks: List<Block>): List<Block> {
        val byTop = blocks.sortedBy { it.top }
        val rows = ArrayList<MutableList<Block>>()
        for (b in byTop) {
            val row = rows.lastOrNull()
            val ref = row?.minByOrNull { it.top }
            if (ref != null && b.top < ref.top + minOf(ref.height, b.height) * 0.5f) row.add(b)
            else rows.add(mutableListOf(b))
        }
        return rows.flatMap { r -> r.sortedBy { it.left } }
    }

    /** Texte complet (tous les blocs) ou seulement les blocs choisis, dans l'ordre de lecture. */
    fun join(blocks: List<Block>, selected: Set<Int>? = null): String =
        blocks.withIndex()
            .filter { selected == null || it.index in selected }
            .joinToString("\n\n") { it.value.text }

    /** Index du bloc touché (le plus petit qui contient le point, avec une marge pour le doigt), ou -1. */
    fun hit(blocks: List<Block>, x: Float, y: Float, slop: Float): Int {
        var best = -1
        var bestArea = Float.MAX_VALUE
        for ((i, b) in blocks.withIndex()) {
            if (!b.contains(x, y, slop)) continue
            val a = (b.right - b.left) * (b.bottom - b.top)
            if (a < bestArea) {
                bestArea = a; best = i
            }
        }
        return best
    }
}
