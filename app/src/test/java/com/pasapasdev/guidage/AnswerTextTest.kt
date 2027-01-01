package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ce que l'IA reçoit avec une question, et ce que Guidâge dit et affiche de sa réponse. */
class AnswerTextTest {

    private fun shown(raw: String) = AnswerText.read(raw).lines.map { it.shown }

    @Test
    fun theEssentialIsSaidAndTheStepsAreRead() {
        val t = AnswerText.read("Ouvre l'appareil photo et vise le code.\nTouche le lien.\n\n1. Ouvre **Appareil photo**.\n2) Vise le code\n\nLis l'adresse avant de toucher.")
        assertEquals("Ouvre l'appareil photo et vise le code. Touche le lien.", t.said)
        assertEquals(listOf("Ouvre l'appareil photo et vise le code.", "Touche le lien.", "1. Ouvre Appareil photo.", "2. Vise le code", "Lis l'adresse avant de toucher."), t.lines.map { it.shown })
        assertEquals("seul l'essentiel s'écrit en grand", listOf(true, true, false, false, false), t.lines.map { it.first })
        assertEquals("les numéros ne se disent pas", "Ouvre l'appareil photo et vise le code.\n\nTouche le lien.\n\nOuvre Appareil photo.\n\nVise le code\n\nLis l'adresse avant de toucher.", t.whole)
        assertTrue(t.complete)
    }

    /** « Avec les boutons : » présente les étapes. Une réponse faite seulement d'étapes se dit en entier. */
    @Test
    fun aTitleIsShownNotSaid() {
        val t = AnswerText.read("Appuie sur Marche et Volume moins.\n## Avec les boutons :\n- Affiche la page\n- Appuie\n**Avec trois doigts :**\n1. Glisse vers le bas")
        assertEquals("Appuie sur Marche et Volume moins.", t.said)
        assertEquals(listOf("Appuie sur Marche et Volume moins.", "Avec les boutons :", "• Affiche la page", "• Appuie", "Avec trois doigts :", "1. Glisse vers le bas"), t.lines.map { it.shown })
        val steps = AnswerText.read("Voici comment faire :\n1. Ouvre Photos.\n2. Touche Albums")
        assertEquals("Voici comment faire : Ouvre Photos. Touche Albums.", steps.said)
        assertFalse("la voix attend la dernière étape", steps.complete)
        assertEquals("Sans deux-points : ils se disent.", "Deux façons :", AnswerText.read("Deux façons :").said)
    }

    /** Pendant qu'elle s'écrit : rien ne clignote, et la voix ne commence que lorsque l'essentiel est entier. */
    @Test
    fun aReplyIsReadWhileItIsWritten() {
        val whole = "Appuie sur Marche et Volume moins.\n\n1. Affiche la page.\n2. Appuie."
        val said = (1..whole.length).map { AnswerText.read(whole.take(it)) }
        assertFalse(said.any { t -> t.lines.any { it.shown.matches(Regex("\\d+[.)]?")) } })
        val first = said.first { it.complete }
        assertEquals("Appuie sur Marche et Volume moins.", first.said)
        assertTrue("dès la première étape", first.lines.size == 2)
        assertTrue("ce qui est dit ne change plus", said.dropWhile { !it.complete }.all { it.complete && it.said == first.said })
        assertEquals("", AnswerText.read("").said); assertEquals("", AnswerText.read(" \n ").said)
    }

    /** Ni pictogramme ni gras. Un code à composer reste tel quel. */
    @Test
    fun nothingButPlainText() {
        assertEquals(listOf("Compose #31# puis le numéro."), shown("\uD83D\uDCDE Compose `#31#` puis le numéro. \u2705"))
        assertEquals(listOf("Ton code : *#06#."), shown("Ton code : *#06#."))
        assertEquals(listOf("• Compose *#06#"), shown("* Compose *#06#"))
        assertEquals("15 est le SAMU.", AnswerText.read("15 est le SAMU.").said)
    }

    // ------------------------------------------------------------------ ce que l'IA reçoit

    @Test
    fun theAiReceivesWhatIsKnown() {
        for (key in ReadyAnswers.LIST) for (brand in ReadyAnswers.Brand.entries) {
            val a = ReadyAnswers.of(key, brand) ?: continue
            val asked = AnswerText.aboutPhone("Xiaomi", AnswerText.facts(a), read = true)
            assertTrue(key, asked.contains("marque Xiaomi") && asked.contains(a.said) && a.parts.all { p -> p.steps.all { it in asked } } && a.good.all { it in asked })
            assertTrue("$key : court, même pour l'IA du téléphone (${asked.length})", asked.length < 3000)
        }
        val steps = GuideLibrary.find("envoyer une photo sur WhatsApp", listOf(InstalledApp("WhatsApp", "com.whatsapp")))!!.steps
        val aloud = AnswerText.aboutPhone("Xiaomi", AnswerText.facts(steps), read = false)
        assertTrue(aloud, aloud.contains("sans liste") && aloud.contains("trombone") && aloud.contains("\n1. "))
    }

    /** Le numéro d'une personne ne quitte jamais le téléphone. Celui d'un service, si : l'IA peut savoir lequel. */
    @Test
    fun theNumberOfAPersonIsNeverSent() {
        fun asked(n: String) = AnswerText.aboutNumber(AnswerText.facts(UnknownNumber.about(n)))
        for (n in listOf("0612345678", "0162345678", "0234567812", "0912345678", "+22507123456", "0692345678", "0700345678")) {
            val v = UnknownNumber.about(n)
            assertTrue(n, v.kind.explained && !v.kind.named)
            val sent = asked(n).filter { it.isDigit() }
            assertFalse("$n : $sent", sent.contains("345678") || sent.contains("123456") || sent.contains("567812"))
            assertTrue(n, asked(n).contains("ne propose aucun nom"))
        }
        for ((n, shown) in listOf("3646" to "36 46", "0899123456" to "08 99 12 34 56", "118218" to "118 218", "38600" to "38600", "1023" to "10 23")) {
            assertTrue(n, UnknownNumber.about(n).kind.let { it.explained && it.named })
            assertTrue(asked(n), asked(n).contains("C'est le $shown.") && asked(n).contains("Si tu es certain"))
        }
        // Rien à expliquer : l'IA n'est pas dérangée
        for (v in listOf(UnknownNumber.about("0612345678", "Marie"), UnknownNumber.about("112"), UnknownNumber.about("06123456"))) assertFalse(v.title, v.kind.explained)
    }
}
