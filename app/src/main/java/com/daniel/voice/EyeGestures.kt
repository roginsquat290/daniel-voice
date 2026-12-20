package com.daniel.voice

/**
 * Reconnaît les gestes des yeux à partir des probabilités « œil ouvert » de la détection de visage :
 *  - BLINK : clignement normal (court) ;
 *  - FIVE_BLINKS : 5 clignements rapprochés (ouvre le clavier discret) ;
 *  - LONG_BLINK : yeux fermés environ 0,7 à 3 s (« oui », pause, valider une touche) ;
 *  - DOUBLE_LONG_BLINK : deux clignements longs de suite (« non », fermer) ;
 *  - WINK_LEFT / WINK_RIGHT : clin d'œil (un seul œil fermé), gauche et droite de la personne.
 *
 * Pure logique (aucune dépendance Android) : testée dans EyeGesturesTest.
 */
class EyeGestures(private val onGesture: (Gesture) -> Unit) {

    enum class Gesture { BLINK, FIVE_BLINKS, LONG_BLINK, DOUBLE_LONG_BLINK, WINK_LEFT, WINK_RIGHT }

    private enum class State { OPEN, BOTH_CLOSED, LEFT_WINK, RIGHT_WINK }

    private var state = State.OPEN
    private var since = 0L
    private var cooldownUntil = 0L
    private val blinkTimes = ArrayDeque<Long>()
    private var pendingLongAt = -1L

    /**
     * [left] / [right] : probabilité que l'œil gauche / droit (de la personne) soit ouvert, 0..1 (null = inconnu).
     * À appeler à chaque image analysée, puis [tick] régulièrement même sans visage.
     */
    fun feed(left: Float?, right: Float?, now: Long) {
        tick(now)
        if (left == null || right == null) {
            state = State.OPEN; return
        }
        val lClosed = left < CLOSED
        val rClosed = right < CLOSED
        val lOpen = left > OPEN
        val rOpen = right > OPEN
        val next = when {
            lClosed && rClosed -> State.BOTH_CLOSED
            lClosed && rOpen -> State.LEFT_WINK
            rClosed && lOpen -> State.RIGHT_WINK
            lOpen && rOpen -> State.OPEN
            else -> state // zone intermédiaire : on garde l'état
        }
        if (next == state) return
        val dur = now - since
        // Fin d'un état « fermé » : on regarde combien de temps il a duré
        when (state) {
            State.BOTH_CLOSED -> if (next == State.OPEN) onBothClosedEnded(dur, now)
            State.LEFT_WINK -> if (next == State.OPEN && dur >= WINK_MIN && now >= cooldownUntil) emit(Gesture.WINK_LEFT, now)
            State.RIGHT_WINK -> if (next == State.OPEN && dur >= WINK_MIN && now >= cooldownUntil) emit(Gesture.WINK_RIGHT, now)
            State.OPEN -> {}
        }
        state = next
        since = now
    }

    /** Émet les gestes en attente (un clignement long seul est confirmé après un court délai). */
    fun tick(now: Long) {
        if (pendingLongAt >= 0 && now - pendingLongAt > DOUBLE_LONG_GAP) {
            pendingLongAt = -1
            onGesture(Gesture.LONG_BLINK)
        }
        while (blinkTimes.isNotEmpty() && now - blinkTimes.first() > FIVE_WINDOW) blinkTimes.removeFirst()
    }

    fun reset() {
        state = State.OPEN; blinkTimes.clear(); pendingLongAt = -1
    }

    private fun onBothClosedEnded(dur: Long, now: Long) {
        if (now < cooldownUntil) return
        when {
            dur in BLINK_MIN..BLINK_MAX -> {
                onGesture(Gesture.BLINK)
                blinkTimes.addLast(now)
                while (blinkTimes.isNotEmpty() && now - blinkTimes.first() > FIVE_WINDOW) blinkTimes.removeFirst()
                if (blinkTimes.size >= 5) {
                    blinkTimes.clear()
                    emit(Gesture.FIVE_BLINKS, now)
                }
            }
            dur in LONG_MIN..LONG_MAX -> {
                blinkTimes.clear()
                if (pendingLongAt >= 0 && now - pendingLongAt <= DOUBLE_LONG_GAP) {
                    pendingLongAt = -1
                    emit(Gesture.DOUBLE_LONG_BLINK, now)
                } else pendingLongAt = now
            }
        }
    }

    private fun emit(g: Gesture, now: Long) {
        cooldownUntil = now + COOLDOWN
        onGesture(g)
    }

    companion object {
        const val CLOSED = 0.25f
        const val OPEN = 0.6f
        const val BLINK_MIN = 40L
        const val BLINK_MAX = 450L
        const val LONG_MIN = 650L
        const val LONG_MAX = 3000L
        const val WINK_MIN = 250L
        const val FIVE_WINDOW = 4500L
        const val DOUBLE_LONG_GAP = 1800L
        const val COOLDOWN = 350L
    }
}
