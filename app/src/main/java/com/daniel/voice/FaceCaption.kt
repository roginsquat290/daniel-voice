package com.daniel.voice

import kotlin.math.max
import kotlin.math.min

/**
 * Texte de Daniel sur l'écran du visage : une seule zone lisible qui montre toute la réponse,
 * défile au rythme de la voix, reste quelques secondes après la fin puis s'efface.
 * Ce fichier ne contient que la logique (temps, défilement, placement) : elle est testée sans téléphone.
 */
object FaceCaption {

    /** Délai moyen entre la demande de parole et le premier son. */
    const val SPEECH_LATENCY_MS = 300L

    /** Un geste de l'utilisateur sur le texte suspend le défilement automatique pendant ce temps. */
    const val MANUAL_PAUSE_MS = 4000L

    const val FADE_MS = 700L

    /** Texte non dit à voix haute (voix coupée, petit message) : temps avant de commencer à défiler. */
    const val SILENT_START_MS = 1200L

    /** Durée estimée de la parole : environ 15 caractères par seconde à vitesse normale, plus les pauses. */
    fun estimateSpeechMs(text: String, rate: Float): Long {
        val r = rate.coerceIn(0.3f, 3f)
        val pauses = text.count { it in ".!?;:…" } * 220L + text.count { it == ',' } * 90L
        return ((text.length / (15f * r)) * 1000f).toLong() + (pauses / r).toLong()
    }

    /** Temps pendant lequel le texte complet reste affiché après la fin de la parole. */
    fun holdMs(text: String): Long = (4000L + text.length * 15L).coerceAtMost(9000L)

    /**
     * Décalage de défilement : la ligne en cours de lecture reste au tiers haut de la zone ;
     * jamais au-delà de la fin du texte (la dernière ligne s'arrête en bas de la zone).
     */
    fun autoOffset(currentLineTop: Float, contentH: Float, boxH: Float): Float =
        (currentLineTop - boxH * 0.35f).coerceIn(0f, max(0f, contentH - boxH))

    fun clampOffset(offset: Float, contentH: Float, boxH: Float): Float = offset.coerceIn(0f, max(0f, contentH - boxH))

    /** Déroulé d'un texte affiché : apparition, parole, fin, maintien, effacement. Horloge en millisecondes. */
    class Timeline {
        var text = ""
            private set
        private var shownAt = 0L
        private var speechStart = -1L
        private var speechEnd = -1L
        private var estMs = 0L
        private var lastTouch = Long.MIN_VALUE / 2

        val speaking get() = speechStart >= 0 && speechEnd < 0

        fun set(t: String, now: Long, rate: Float) {
            text = t.trim()
            shownAt = now
            speechStart = -1; speechEnd = -1
            estMs = max(600L, estimateSpeechMs(text, rate))
        }

        /** La voix commence : seulement pour un texte qui vient d'arriver (pas pour un ancien déjà effacé). */
        fun onSpeechStart(now: Long) {
            if (text.isNotEmpty() && speechStart < 0 && now - shownAt < 4000L) speechStart = now
        }

        fun onSpeechEnd(now: Long) {
            if (speechStart >= 0 && speechEnd < 0) speechEnd = now
        }

        fun onUserTouch(now: Long) {
            lastTouch = now
        }

        fun autoPaused(now: Long) = now - lastTouch < MANUAL_PAUSE_MS

        /** Part du texte déjà dite (0..1). Tant que la voix parle, on n'atteint pas tout à fait la fin. */
        fun progress(now: Long): Float {
            if (text.isEmpty()) return 0f
            if (speechEnd >= 0) return 1f
            return if (speechStart >= 0) ((now - speechStart - SPEECH_LATENCY_MS).toFloat() / estMs).coerceIn(0f, 0.97f)
            else ((now - shownAt - SILENT_START_MS).toFloat() / estMs).coerceIn(0f, 1f)
        }

        /** Moment où le texte commence à s'effacer. */
        fun hideAt(): Long {
            val end = when {
                speechEnd >= 0 -> speechEnd
                // sécurité si la fin de parole n'arrive jamais
                speechStart >= 0 -> speechStart + estMs * 2 + 10_000L
                else -> shownAt + SILENT_START_MS + estMs
            }
            return max(end + holdMs(text), lastTouch + MANUAL_PAUSE_MS + 1000L)
        }

        fun alpha(now: Long): Float {
            if (text.isEmpty()) return 0f
            val h = hideAt()
            return if (now < h) 1f else (1f - (now - h).toFloat() / FADE_MS).coerceIn(0f, 1f)
        }
    }

    data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        val w get() = r - l
        val h get() = b - t
        fun intersects(o: Box) = l < o.r && o.l < r && t < o.b && o.t < b
    }

    /** Place de chaque élément dans la zone du visage. [head] = encombrement total de la tête (puce et barres comprises). */
    data class Layout(val headCx: Float, val headCy: Float, val headS: Float, val box: Box?, val statusTop: Float, val hintTop: Float) {
        val head get() = Box(headCx - HEAD_HALF_W * headS, headCy - HEAD_UP * headS, headCx + HEAD_HALF_W * headS, headCy + HEAD_DOWN * headS)
    }

    // Encombrement de la tête en multiples de sa taille s (visière ±0,96 s, orbites 1,55 s, puce à -1,72 s, barres à +1,85 s)
    const val HEAD_HALF_W = 1.6f
    const val HEAD_UP = 1.8f
    const val HEAD_DOWN = 1.9f
    private const val MIN_HEAD_DP = 24f

    /**
     * Calcule le placement sans chevauchement : la consigne en bas, la ligne d'état juste au-dessus,
     * puis la zone de texte, et la tête dans la place restante (au-dessus en portrait, à gauche en paysage).
     * [w] et [h] = zone du visage (l'écran moins les raccourcis). [topPad] = haut libre (sous le bouton Fermer / la carte de tâche).
     * [lens] = lentille de la caméra arrière en mode analyse (null sinon).
     */
    fun layout(
        w: Float, h: Float, dp: Float, topPad: Float, hintH: Float, statusH: Float,
        withText: Boolean, lineH: Float, lens: Box? = null,
    ): Layout {
        val landscape = w > h
        val hintTop = h - 8f * dp - hintH
        val statusTop = hintTop - statusH
        val bottom = statusTop - 6f * dp
        val minBox = 3 * lineH + 28f * dp

        if (lens != null) {
            val s = min(w, h) * 0.11f
            val box = if (!withText) null else {
                val rightW = w - 12f * dp - (lens.r + 12f * dp)
                when {
                    bottom - (lens.b + 8f * dp) >= minBox -> Box(12f * dp, lens.b + 8f * dp, w - 12f * dp, bottom)
                    landscape && rightW >= 140f * dp -> Box(lens.r + 12f * dp, 20f * dp, w - 12f * dp, bottom)
                    else -> Box(12f * dp, max(topPad, bottom - minBox), w - 12f * dp, bottom)
                }
            }
            return Layout(w / 2f, lens.t - s * 1.25f, s, box, statusTop, hintTop)
        }

        if (!withText) {
            val areaTop = topPad
            val areaBottom = bottom
            val s = min(min(w * 0.34f, h * 0.22f), max(1f, (areaBottom - areaTop) / (HEAD_UP + HEAD_DOWN)))
            val cy = (h * 0.40f).coerceIn(areaTop + HEAD_UP * s, max(areaTop + HEAD_UP * s, areaBottom - HEAD_DOWN * s))
            return Layout(w / 2f, cy, s, null, statusTop, hintTop)
        }

        if (landscape) {
            val box = Box(w * 0.5f, 20f * dp, w - 12f * dp, bottom)
            val cx = w * 0.25f
            val top = min(topPad, bottom - (HEAD_UP + HEAD_DOWN) * MIN_HEAD_DP * dp)
            val areaH = bottom - top
            val s = max(1f, min(min((box.l - 12f * dp - cx) / HEAD_HALF_W, cx / HEAD_HALF_W), areaH / (HEAD_UP + HEAD_DOWN)))
            val cy = top + HEAD_UP * s + (areaH - (HEAD_UP + HEAD_DOWN) * s) / 2f
            return Layout(cx, cy, s, box, statusTop, hintTop)
        }

        // Portrait : la zone de texte prend la moitié basse (au moins 3 lignes), la tête au-dessus
        val boxTop = min(max(h * 0.46f, topPad + 90f * dp), bottom - minBox)
        val box = Box(12f * dp, boxTop, w - 12f * dp, bottom)
        val areaBottom = boxTop - 6f * dp
        // Carte de tâche trop haute : la tête garde une taille minimale (la carte s'efface quand le texte a besoin de place)
        val top = min(topPad, areaBottom - (HEAD_UP + HEAD_DOWN) * MIN_HEAD_DP * dp)
        val areaH = max(1f, areaBottom - top)
        val s = max(1f, min(w * 0.34f, areaH / (HEAD_UP + HEAD_DOWN)))
        val cy = top + HEAD_UP * s + (areaH - (HEAD_UP + HEAD_DOWN) * s) / 2f
        return Layout(w / 2f, cy, s, box, statusTop, hintTop)
    }

    fun hintText(wakeWord: Boolean) =
        if (wakeWord) "Fais 3 clins d'œil droits ou dis « Daniel »." else "Fais 3 clins d'œil droits ou touche-moi pour parler."
}
