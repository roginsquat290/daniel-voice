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

    /** Lignes d'un bloc en une phrase : « exem- » + « ple » = « exemple », pas d'espace entre idéogrammes. */
    fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (raw in lines) {
            val l = raw.trim()
            if (l.isEmpty()) continue
            if (sb.isEmpty()) { sb.append(l); continue }
            val last = sb.last()
            when {
                last == '-' && sb.length >= 2 && sb[sb.length - 2].isLetter() && l.first().isLowerCase() -> sb.setLength(sb.length - 1)
                isCjk(last) || isCjk(l.first()) -> {}
                else -> sb.append(' ')
            }
            sb.append(l)
        }
        return sb.toString()
    }

    /** Ordre de lecture : de haut en bas, puis de gauche à droite pour les blocs sur la même ligne. */
    fun paragraphs(blocks: List<Block>): String {
        if (blocks.isEmpty()) return ""
        val tol = (blocks.map { it.height }.sorted()[blocks.size / 2] / 2).coerceAtLeast(8)
        val sorted = blocks.sortedWith(compareBy<Block> { it.top / tol }.thenBy { it.left })
        return sorted.map { joinLines(it.lines) }.filter { it.isNotBlank() }.joinToString("\n\n")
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

    /** Lit le texte de la photo (latin d'abord, puis chinois, japonais, coréen, devanagari si besoin). Bloquant. */
    fun read(b: Bitmap): String {
        var best = recognize(b, TextRecognizerOptions.DEFAULT_OPTIONS)
        if (letters(best) < 12) {
            for (o in listOf(
                ChineseTextRecognizerOptions.Builder().build(), JapaneseTextRecognizerOptions.Builder().build(),
                KoreanTextRecognizerOptions.Builder().build(), DevanagariTextRecognizerOptions.Builder().build()
            )) {
                val alt = recognize(b, o)
                if (letters(alt) > letters(best) + 3) best = alt
            }
        }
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
                val fr = AiText.ask(ctx, AI_SYSTEM, text.take(4000)).trim()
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
