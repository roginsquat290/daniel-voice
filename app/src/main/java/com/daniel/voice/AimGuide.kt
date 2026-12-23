package com.daniel.voice

import kotlin.math.abs

/**
 * Cadrage guidé : dit quoi faire du téléphone pour que le texte entre en entier dans l'image, puis décide du moment de la photo.
 * Demander à la voix, c'est souvent avoir les mains prises ; et quand on ne voit pas l'écran, rien d'autre ne permet de viser.
 * Ne connaît que la place des lignes lues dans l'aperçu : logique pure, testée (AimGuideTest).
 *
 * [wholePage] : une lettre, qui doit être entière ; pour un panneau ou une étiquette, seuls les côtés comptent.
 */
class AimGuide(private val start: Long, private val wholePage: Boolean, private val maxMs: Long = MAX_MS) {

    /** Une ligne de texte dans l'aperçu, en fraction de l'image (0 : bord gauche ou haut, 1 : bord droit ou bas). */
    data class Line(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val height get() = bottom - top
    }

    /** [shoot] : prendre la photo maintenant. [say] : le conseil à dire, s'il y en a un nouveau ou s'il est temps de le redire. */
    data class Step(val shoot: Boolean = false, val say: String? = null)

    private var last: List<Line> = emptyList()
    private var lastHint: String? = null
    private var saidAt = start
    private var good = 0

    /** À appeler à chaque aperçu lu. [lines] vide : aucun texte vu. */
    fun next(lines: List<Line>, now: Long): Step {
        if (now - start >= maxMs) return Step(shoot = true)   // une photo imparfaite vaut mieux qu'une attente sans fin
        val hint = hint(lines)
        val still = steady(last, lines)
        last = lines
        if (hint == null) {
            lastHint = null
            good = if (still) good + 1 else 1
            return Step(shoot = good >= 2 && now - start >= MIN_MS)
        }
        good = 0
        // Un conseil n'est dit que si deux aperçus de suite le donnent : la main bouge, l'aperçu saute
        val sure = hint == lastHint
        lastHint = hint
        if (!sure || now - saidAt < PAUSE_MS) return Step()
        saidAt = now
        return Step(say = hint)
    }

    private var scene = IntArray(0)

    /**
     * Sans texte à viser (« qu'est-ce que tu vois ? ») : la photo attend que le téléphone ait fini de bouger.
     * [gray] : la luminosité de chaque point d'une vignette, de 0 à 255.
     */
    fun nextScene(gray: IntArray, now: Long): Step {
        val still = still(scene, gray)
        scene = gray
        return Step(shoot = now - start >= SCENE_MAX_MS || still && now - start >= SCENE_MIN_MS)
    }

    /** Ce qui empêche une bonne photo, ou null si le texte est bien cadré. */
    internal fun hint(lines: List<Line>): String? {
        if (lines.isEmpty()) return if (wholePage) LIFT else MOVE
        val h = lines.map { it.height }.sorted()[lines.size / 2]
        // Quelques mots isolés au bord (une autre feuille, la table) ne comptent pas : il en faut une part des lignes
        val several = maxOf(1, lines.size / 5)
        val left = lines.count { it.left < EDGE } >= several
        val right = lines.count { it.right > 1 - EDGE } >= several
        // En haut et en bas, une ligne coupée n'est pas lue du tout : c'est l'absence de marge qui la trahit
        val margin = maxOf(EDGE, h * 1.3f)
        val top = wholePage && lines.minOf { it.top } < margin
        val bottom = wholePage && lines.maxOf { it.bottom } > 1 - margin
        return when {
            listOf(left, right, top, bottom).count { it } >= 2 -> BACK
            left -> LEFT
            right -> RIGHT
            top -> UP
            bottom -> DOWN
            h < SMALL -> CLOSER
            else -> null
        }
    }

    companion object {
        /** Le temps de lever le téléphone, puis le temps maximal avant de photographier quand même. */
        const val MIN_MS = 1_200L
        const val MAX_MS = 15_000L
        /** Entre deux conseils : le temps d'entendre et de bouger. */
        const val PAUSE_MS = 3_200L
        const val SCENE_MIN_MS = 1_500L
        const val SCENE_MAX_MS = 5_000L
        private const val EDGE = 0.015f
        /** Plus petites, les lettres ne se lisent plus bien sur la photo. */
        private const val SMALL = 0.007f

        const val LIFT = "Je ne vois pas de texte. Pose le téléphone sur la feuille, puis lève-le doucement."
        const val MOVE = "Je ne vois pas encore de texte. Bouge doucement le téléphone."
        const val BACK = "Le texte déborde. Recule un peu."
        const val LEFT = "Décale le téléphone vers la gauche."
        const val RIGHT = "Décale le téléphone vers la droite."
        const val UP = "Décale le téléphone vers le haut de la feuille."
        const val DOWN = "Décale le téléphone vers le bas de la feuille."
        const val CLOSER = "Approche-toi un peu."

        /** Le téléphone ne bouge presque plus : le même texte, à la même place. */
        internal fun steady(a: List<Line>, b: List<Line>): Boolean {
            if (a.isEmpty() || b.isEmpty() || abs(a.size - b.size) > maxOf(1, b.size / 4)) return false
            fun near(f: (List<Line>) -> Float) = abs(f(a) - f(b)) < 0.04f
            return near { l -> l.minOf { it.left } } && near { l -> l.minOf { it.top } } && near { l -> l.maxOf { it.right } } && near { l -> l.maxOf { it.bottom } }
        }

        /** Deux vignettes d'affilée presque pareilles. */
        internal fun still(a: IntArray, b: IntArray): Boolean =
            a.isNotEmpty() && a.size == b.size && a.indices.sumOf { abs(a[it] - b[it]) } < a.size * 7L
    }
}
