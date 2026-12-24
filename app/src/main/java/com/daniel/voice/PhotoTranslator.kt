package com.daniel.voice

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit

/**
 * Traduction en mode photo : une photo, tout le texte lu dans l'ordre, traduit en français
 * et affiché proprement (paragraphes), au lieu d'étiquettes posées sur l'image en direct.
 * Avec une IA, la traduction est plus naturelle (menus, notices) ; sans IA, le traducteur
 * du téléphone fonctionne hors ligne (téléchargé une fois par langue).
 */
object PhotoTranslator {

    /** Un bloc de texte lu, avec sa position dans la photo. */
    data class Block(val lines: List<String>, val left: Int, val top: Int, val height: Int)

    data class Result(val original: String, val french: String, val lang: String, val byAi: Boolean) {
        val alreadyFrench get() = lang == "fr"
        val langName get() = languageName(lang)
    }

    /** « en » -> « anglais ». */
    fun languageName(tag: String): String {
        val n = java.util.Locale.forLanguageTag(tag).getDisplayLanguage(java.util.Locale.FRENCH)
        return if (n.isNullOrBlank() || n == tag) tag else n
    }

    /** « anglais » -> « de l'anglais », « chinois » -> « du chinois ». */
    fun fromLanguage(name: String): String =
        if (name.firstOrNull()?.lowercaseChar() in setOf('a', 'e', 'i', 'o', 'u', 'h', 'é')) "de l'$name" else "du $name"

    private fun isCjk(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS || b == Character.UnicodeBlock.HIRAGANA ||
            b == Character.UnicodeBlock.KATAKANA || b == Character.UnicodeBlock.HANGUL_SYLLABLES ||
            b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
    }

    /** Mots qui forment souvent le début d'un mot composé : « porte- » + « monnaie » garde son tiret. */
    private val COMPOUND_HEADS = setOf(
        "arc", "apres", "après", "avant", "arriere", "arrière", "aide", "anti", "auto", "bas", "basse", "beau", "belle", "bien",
        "chef", "contre", "court", "demi", "deux", "extra", "garde", "grand", "grande", "haut", "haute", "hors", "mi", "mini",
        "multi", "non", "nord", "ouest", "est", "sud", "petit", "petite", "porte", "post", "pre", "pré", "pro", "quasi", "rendez",
        "semi", "sans", "sous", "super", "sur", "tire", "vice", "chou", "pomme", "lave", "abat", "coupe", "passe", "pique",
        "self", "well", "long", "short", "high", "low", "full", "half", "over", "under", "cross", "free", "all", "co", "ex", "e"
    )

    /** Fins courantes de mots composés : « est- » + « ce », « celui- » + « ci », « gluten- » + « free ». */
    private val COMPOUND_TAILS = setOf(
        "ci", "là", "la", "t", "il", "ils", "elle", "elles", "on", "je", "tu", "nous", "vous", "ce", "moi", "toi", "lui",
        "même", "meme", "mêmes", "memes", "dessus", "dessous", "dedans", "dehors", "free", "based", "made", "up", "in", "out", "off"
    )

    /**
     * Tiret en fin de ligne : faut-il le garder (vrai mot composé) ou l'enlever (mot coupé) ?
     * Règle simple : on le garde si la suite commence par une majuscule ou un chiffre (« Jean- » « Pierre »),
     * si le morceau avant le tiret est un début de composé courant (« porte- » « monnaie »)
     * ou si la suite est une fin de composé courante (« est- » « ce »). Sinon le mot a été coupé : on recolle.
     */
    fun keepHyphen(before: String, after: String): Boolean {
        val next = after.firstOrNull() ?: return true
        if (next.isUpperCase() || next.isDigit()) return true
        if (!next.isLetter()) return true
        val head = before.takeLastWhile { it.isLetter() }.lowercase()
        val tail = after.takeWhile { it.isLetter() }.lowercase()
        return head in COMPOUND_HEADS || tail in COMPOUND_TAILS
    }

    /** Lignes d'un bloc en une phrase : « exem- » + « ple » = « exemple », pas d'espace entre idéogrammes. */
    fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (raw in lines) {
            val l = raw.trim()
            if (l.isEmpty()) continue
            if (sb.isEmpty()) { sb.append(l); continue }
            val last = sb.last()
            when {
                last == '-' && sb.length >= 2 && sb[sb.length - 2].isLetter() ->
                    if (!keepHyphen(sb.substring(0, sb.length - 1), l)) sb.setLength(sb.length - 1)
                isCjk(last) || isCjk(l.first()) -> {}
                else -> sb.append(' ')
            }
            sb.append(l)
        }
        return sb.toString()
    }

    /**
     * Ordre de lecture : les blocs sont regroupés en lignes selon leur position verticale réelle
     * (un bloc rejoint la ligne si son haut est à moins de la tolérance du haut de la ligne),
     * puis lus de gauche à droite dans chaque ligne.
     */
    fun paragraphs(blocks: List<Block>): String {
        if (blocks.isEmpty()) return ""
        val tol = (blocks.map { it.height }.sorted()[blocks.size / 2] / 2).coerceAtLeast(8)
        val rows = ArrayList<MutableList<Block>>()
        for (b in blocks.sortedBy { it.top }) {
            val row = rows.lastOrNull()
            if (row != null && kotlin.math.abs(b.top - row.first().top) < tol) row += b else rows += mutableListOf(b)
        }
        return rows.flatMap { r -> r.sortedBy { it.left } }
            .map { joinLines(it.lines) }.filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /**
     * Découpe [text] en morceaux d'au plus [max] caractères, coupés entre les paragraphes ;
     * un paragraphe trop long est coupé à la fin d'une phrase, sinon à un espace.
     */
    fun chunks(text: String, max: Int = 3500): List<String> {
        val pieces = ArrayList<String>()
        for (p in text.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }) {
            var rest = p
            while (rest.length > max) {
                val window = rest.substring(0, max)
                var cut = maxOf(window.lastIndexOf(". "), window.lastIndexOf("! "), window.lastIndexOf("? ")).let { if (it > 0) it + 1 else -1 }
                if (cut <= 0) cut = window.lastIndexOf(' ')
                if (cut <= 0) cut = max
                pieces += rest.substring(0, cut).trim()
                rest = rest.substring(cut).trim()
            }
            if (rest.isNotEmpty()) pieces += rest
        }
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (piece in pieces) {
            if (cur.isNotEmpty() && cur.length + 2 + piece.length > max) { out += cur.toString(); cur.setLength(0) }
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(piece)
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /**
     * Passes successives (lecture OCR par écriture) : on garde la meilleure, et on s'arrête
     * dès qu'une passe donne assez de lettres ([enough]) au lieu de toutes les faire.
     */
    fun <T> bestPass(passes: List<() -> T?>, score: (T?) -> Int, enough: Int): T? {
        var best: T? = null
        for (pass in passes) {
            val r = pass()
            if (best == null || score(r) > score(best) + 3) best = r
            if (score(best) >= enough) break
        }
        return best
    }

    private fun recognize(b: Bitmap, opts: TextRecognizerOptionsInterface): Text? = try {
        val client = TextRecognition.getClient(opts)
        try {
            Tasks.await(client.process(InputImage.fromBitmap(b, 0)), 8, TimeUnit.SECONDS)
        } finally {
            client.close()
        }
    } catch (_: Exception) {
        null
    }

    private fun letters(t: Text?) = t?.text?.count { Character.isLetter(it) } ?: 0

    /** Lit le texte de la photo, paragraphe par paragraphe (latin d'abord, puis chinois, japonais, coréen, devanagari si besoin). Bloquant. */
    fun read(b: Bitmap, latinOnly: Boolean = false): String {
        val latin = { recognize(b, TextRecognizerOptions.DEFAULT_OPTIONS) }
        val best = if (latinOnly) latin() else bestPass(
            listOf<() -> Text?>(
                latin,
                { recognize(b, ChineseTextRecognizerOptions.Builder().build()) },
                { recognize(b, JapaneseTextRecognizerOptions.Builder().build()) },
                { recognize(b, KoreanTextRecognizerOptions.Builder().build()) },
                { recognize(b, DevanagariTextRecognizerOptions.Builder().build()) }
            ),
            ::letters, enough = 12
        )
        val t = best ?: return ""
        return paragraphs(t.textBlocks.map { bl ->
            val r = bl.boundingBox
            Block(bl.lines.map { it.text }, r?.left ?: 0, r?.top ?: 0, (r?.height() ?: 40) / maxOf(1, bl.lines.size))
        })
    }

    /** Code de langue (« en », « es »…) ou « und ». */
    fun identify(text: String): String = try {
        val id = LanguageIdentification.getClient()
        try {
            Tasks.await(id.identifyLanguage(text.take(1000)), 3, TimeUnit.SECONDS)
        } finally {
            id.close()
        }
    } catch (_: Exception) {
        "und"
    }

    const val AI_SYSTEM =
        "Tu traduis en français le texte lu sur une photo (menu, panneau, notice, étiquette, document). " +
            "Garde les paragraphes et l'ordre, corrige les erreurs de lecture évidentes, n'ajoute aucun commentaire. " +
            "Pour un menu, garde les prix tels quels. Réponds uniquement avec la traduction."

    /**
     * Traduit [text] (déjà lu) en français. Bloquant, hors fil principal.
     * [status] reçoit les messages d'attente (téléchargement du traducteur).
     */
    fun translate(ctx: Context, text: String, status: (String) -> Unit): Result {
        val lang = identify(text)
        if (lang == "fr") return Result(text, text, lang, false)
        if (AiText.ready(ctx, "chat")) {
            try {
                // Tout le texte, morceau par morceau (un long document ne doit pas perdre sa fin)
                val parts = chunks(text)
                AiText.first(ctx, text)?.takeIf { !it.local }?.let { status("Je traduis avec ${it.label}, qui reçoit le texte, pas la photo…") }
                val fr = parts.mapIndexed { i, part ->
                    if (parts.size > 1) status("Je traduis (partie ${i + 1} sur ${parts.size})…")
                    AiText.ask(ctx, AI_SYSTEM, part).trim().also { if (it.isBlank()) throw IllegalStateException("réponse vide") }
                }.joinToString("\n\n")
                if (fr.isNotBlank()) return Result(text, fr, lang, true)
            } catch (_: Exception) {
            }
        }
        val src = TranslateLanguage.fromLanguageTag(lang)
            ?: throw IllegalStateException(
                if (lang == "und") "Je n'arrive pas à reconnaître la langue. Rapproche le téléphone du texte."
                else "Cette langue n'est pas encore prise en charge sans IA."
            )
        val tr = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(TranslateLanguage.FRENCH).build()
        )
        try {
            status("Je prépare le traducteur ${languageName(lang)} (une seule fois, environ 30 Mo)…")
            Tasks.await(tr.downloadModelIfNeeded(DownloadConditions.Builder().build()), 3, TimeUnit.MINUTES)
            status("Je traduis…")
            val out = text.split("\n\n").joinToString("\n\n") { p ->
                Tasks.await(tr.translate(p), 30, TimeUnit.SECONDS)
            }
            return Result(text, out, lang, false)
        } finally {
            tr.close()
        }
    }
}
