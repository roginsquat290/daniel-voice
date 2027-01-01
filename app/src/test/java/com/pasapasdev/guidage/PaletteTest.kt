package com.pasapasdev.guidage

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Chaque texte se lit sur son fond : contraste de 4,5 au moins (règle WCAG AA). */
class PaletteTest {
    private fun light(c: Int): Double = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (s, w) -> ((c shr s and 255) / 255.0).let { v -> w * if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) } }
    private fun contrast(a: Int, b: Int) = listOf(light(a), light(b)).sorted().let { (it[1] + 0.05) / (it[0] + 0.05) }

    @Test
    fun textsAreReadable() {
        val white = 0xFFFFFF
        with(AppScreen.Companion) {
            val pairs = listOf(INK, SOFT, RUST, GREEN).flatMap { t -> listOf(PAPER, CARD, FIELD).map { t to it } } +
                listOf(white to GREEN, white to NIGHT, white to NIGHT_FIELD, PEACH to NIGHT, NIGHT_SOFT to NIGHT)
            for ((t, b) in pairs) assertTrue("%06X sur %06X : %.1f".format(t and 0xFFFFFF, b and 0xFFFFFF, contrast(t, b)), contrast(t, b) >= 4.5)
        }
    }
}
