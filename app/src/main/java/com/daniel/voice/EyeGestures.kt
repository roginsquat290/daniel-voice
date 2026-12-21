package com.daniel.voice

/**
 * Reconnaît les gestes des yeux à partir des probabilités « œil ouvert » de la détection de visage :
 *  - BLINK : clignement normal (court) ;
 *  - FIVE_BLINKS : 5 clignements rapprochés (ouvre le clavier discret) ;
 *  - LONG_BLINK : yeux fermés environ 0,75 à 3 s (« oui », pause, valider une touche) ;
 *  - DOUBLE_LONG_BLINK : deux clignements longs de suite (« non », fermer) ;
 *  - WINK_LEFT / WINK_RIGHT : clin d'œil (un seul œil fermé), gauche et droite de la personne ;
 *  - FIRM_BLINK : clignement appuyé (environ 0,4 à 0,75 s), plus long qu'un clignement naturel
 *    (valide une touche du clavier des yeux sans attendre) ;
 *  - THREE_RIGHT_WINKS : 3 clins d'œil droit en moins de 3,5 s, l'œil gauche restant ouvert
 *    (active l'écoute sur l'écran du visage). Un clignement des deux yeux ou un clin d'œil gauche
 *    remet le compte à zéro : ni les clignements naturels ni la lecture mains libres ne le déclenchent.
 *
 * Les seuils s'adaptent à la personne : certains visages (lunettes, petits yeux, faible lumière)
 * ne dépassent jamais 0,6 « œil ouvert ». On prend donc comme référence la valeur habituelle des
 * yeux ouverts sur les dernières secondes, et on cherche une forte baisse par rapport à elle.
 *
 * Une image sans visage (le détecteur perd souvent le visage pendant un clignement) est ignorée
 * tant que la perte est courte, au lieu d'effacer le clignement en cours.
 *
 * Pure logique (aucune dépendance Android) : testée dans EyeGesturesTest.
 */
class EyeGestures(private val onGesture: (Gesture) -> Unit) {

    enum class Gesture { BLINK, FIRM_BLINK, FIVE_BLINKS, LONG_BLINK, DOUBLE_LONG_BLINK, WINK_LEFT, WINK_RIGHT, THREE_RIGHT_WINKS }

    private enum class State { OPEN, BOTH_CLOSED, LEFT_WINK, RIGHT_WINK }

    private var state = State.OPEN
    private var since = 0L
    private var cooldownUntil = 0L
    private val blinkTimes = ArrayDeque<Long>()
    private val rightWinkTimes = ArrayDeque<Long>()
    private var pendingLongAt = -1L
    private var lostSince = -1L

    /** Valeurs récentes (moyenne des deux yeux) pour la référence « yeux ouverts ». */
    private val recent = ArrayDeque<Pair<Long, Float>>()

    /** Nombre de clignements rapprochés comptés au dernier clignement (pour l'afficher : « 3/5 »). */
    @Volatile
    var blinkCount = 0
        private set

    /** Clins d'œil droit comptés vers les 3 (pour l'afficher : « 2/3 »). */
    @Volatile
    var rightWinkCount = 0
        private set

    /** Référence actuelle « yeux ouverts » (0..1). */
    var baseline = DEFAULT_BASELINE
        private set

    val closedThreshold: Float get() = (baseline * CLOSED_RATIO).coerceIn(CLOSED_MIN, CLOSED_MAX)
    val openThreshold: Float get() = (baseline * OPEN_RATIO).coerceIn(OPEN_MIN, OPEN_MAX)

    /**
     * [left] / [right] : probabilité que l'œil gauche / droit (de la personne) soit ouvert, 0..1 (null = inconnu).
     * À appeler à chaque image analysée, puis [tick] régulièrement même sans visage.
     */
    fun feed(left: Float?, right: Float?, now: Long) {
        tick(now)
        if (left == null || right == null) {
            // Courte perte du visage : on garde l'état (le clignement continue). Longue : on repart à zéro.
            if (lostSince < 0) lostSince = now
            if (now - lostSince > LOST_RESET && state != State.OPEN) {
                state = State.OPEN; since = now
            }
            return
        }
        lostSince = -1
        updateBaseline((left + right) / 2f, now)
        val closedT = closedThreshold
        val openT = openThreshold
        val lClosed = left < closedT
        val rClosed = right < closedT
        val lOpen = left > openT
        val rOpen = right > openT
        val next = when {
            lClosed && rClosed -> State.BOTH_CLOSED
            lClosed && rOpen -> State.LEFT_WINK
            rClosed && lOpen -> State.RIGHT_WINK
            lOpen && rOpen -> State.OPEN
            // un œil fermé, l'autre à moitié : pendant un clignement, on reste « fermé »
            state == State.BOTH_CLOSED && (lClosed || rClosed) -> State.BOTH_CLOSED
            else -> state // zone intermédiaire : on garde l'état
        }
        if (next == state) return
        val dur = now - since
        // Fin d'un état « fermé » : on regarde combien de temps il a duré
        when (state) {
            State.BOTH_CLOSED -> if (next == State.OPEN) onBothClosedEnded(dur, now)
            State.LEFT_WINK -> if (next == State.OPEN && dur >= WINK_MIN && now >= cooldownUntil) {
                clearRightWinks()
                emit(Gesture.WINK_LEFT, now)
            }
            State.RIGHT_WINK -> if (next == State.OPEN && dur in WINK_MIN..WINK_MAX && now >= cooldownUntil) onRightWink(now)
            State.OPEN -> {}
        }
        state = next
        since = now
    }

    private fun updateBaseline(avg: Float, now: Long) {
        recent.addLast(now to avg)
        while (recent.isNotEmpty() && now - recent.first().first > BASELINE_WINDOW) recent.removeFirst()
        if (recent.size < 8) return
        // 80e centile : la valeur « yeux ouverts » habituelle, sans être faussée par les clignements
        val sorted = recent.map { it.second }.sorted()
        val p80 = sorted[((sorted.size - 1) * 0.8f).toInt()]
        // On ne descend pas sous 0,3 : sinon un visage aux yeux fermés deviendrait la référence
        baseline = p80.coerceIn(0.3f, 1f)
    }

    private fun onRightWink(now: Long) {
        rightWinkTimes.addLast(now)
        while (rightWinkTimes.isNotEmpty() && now - rightWinkTimes.first() > THREE_WINK_WINDOW) rightWinkTimes.removeFirst()
        rightWinkCount = rightWinkTimes.size
        emit(Gesture.WINK_RIGHT, now)
        if (rightWinkTimes.size >= 3) {
            clearRightWinks()
            onGesture(Gesture.THREE_RIGHT_WINKS)
        }
    }

    private fun clearRightWinks() {
        rightWinkTimes.clear(); rightWinkCount = 0
    }

    /** Émet les gestes en attente (un clignement long seul est confirmé après un court délai). */
    fun tick(now: Long) {
        if (pendingLongAt >= 0 && now - pendingLongAt > DOUBLE_LONG_GAP) {
            pendingLongAt = -1
            onGesture(Gesture.LONG_BLINK)
        }
        while (blinkTimes.isNotEmpty() && now - blinkTimes.first() > FIVE_WINDOW) blinkTimes.removeFirst()
        if (blinkTimes.isEmpty()) blinkCount = 0
        while (rightWinkTimes.isNotEmpty() && now - rightWinkTimes.first() > THREE_WINK_WINDOW) rightWinkTimes.removeFirst()
        if (rightWinkTimes.isEmpty()) rightWinkCount = 0
    }

    fun reset() {
        state = State.OPEN; blinkTimes.clear(); pendingLongAt = -1; blinkCount = 0; lostSince = -1; clearRightWinks()
    }

    private fun onBothClosedEnded(dur: Long, now: Long) {
        if (now < cooldownUntil) return
        // Les deux yeux fermés : ce n'est pas un clin d'œil, la série de clins d'œil droit repart à zéro
        if (dur >= BLINK_MIN) clearRightWinks()
        if (dur in FIRM_MIN until LONG_MIN) onGesture(Gesture.FIRM_BLINK)
        when {
            dur in BLINK_MIN..BLINK_MAX -> {
                blinkTimes.addLast(now)
                while (blinkTimes.isNotEmpty() && now - blinkTimes.first() > FIVE_WINDOW) blinkTimes.removeFirst()
                blinkCount = blinkTimes.size
                onGesture(Gesture.BLINK)
                if (blinkTimes.size >= 5) {
                    blinkTimes.clear()
                    emit(Gesture.FIVE_BLINKS, now)
                }
            }
            dur in LONG_MIN..LONG_MAX -> {
                blinkTimes.clear()
                blinkCount = 0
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
        const val DEFAULT_BASELINE = 0.9f
        const val CLOSED_RATIO = 0.42f
        const val CLOSED_MIN = 0.12f
        const val CLOSED_MAX = 0.38f
        const val OPEN_RATIO = 0.7f
        const val OPEN_MIN = 0.3f
        const val OPEN_MAX = 0.6f
        const val BASELINE_WINDOW = 4000L
        const val LOST_RESET = 600L
        const val BLINK_MIN = 30L
        const val BLINK_MAX = 600L
        const val LONG_MIN = 750L
        const val LONG_MAX = 3000L
        const val WINK_MIN = 250L
        const val WINK_MAX = 1500L
        const val FIRM_MIN = 400L
        const val THREE_WINK_WINDOW = 3500L
        const val FIVE_WINDOW = 5000L
        const val DOUBLE_LONG_GAP = 1800L
        const val COOLDOWN = 350L
    }
}

/**
 * Filtre « One Euro » (Casiez et al., 2012) : lisse fortement quand le pointeur bouge peu
 * (supprime le tremblement de la tête) et suit vite quand il bouge franchement (pas de retard).
 * Pure logique : testé dans EyeGesturesTest.
 */
class OneEuroFilter(
    private val minCutoff: Float = 1.0f,
    private val beta: Float = 0.6f,
    private val dCutoff: Float = 1.0f,
) {
    private var x = Float.NaN
    private var dx = 0f
    private var lastMs = 0L

    fun reset() {
        x = Float.NaN; dx = 0f; lastMs = 0L
    }

    fun filter(value: Float, nowMs: Long): Float {
        if (x.isNaN()) {
            x = value; dx = 0f; lastMs = nowMs
            return value
        }
        val dt = ((nowMs - lastMs).coerceIn(1L, 500L)) / 1000f
        lastMs = nowMs
        val rawDx = (value - x) / dt
        dx += alpha(dCutoff, dt) * (rawDx - dx)
        val cutoff = minCutoff + beta * kotlin.math.abs(dx)
        x += alpha(cutoff, dt) * (value - x)
        return x
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * Math.PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }
}
