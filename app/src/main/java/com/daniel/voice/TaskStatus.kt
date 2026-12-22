package com.daniel.voice

import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

/**
 * Ce que Daniel est en train de faire, écrit en clair, avec une estimation du temps restant.
 * La bulle en affiche la dernière ligne.
 */
object TaskStatus {

    enum class Mode(val label: String) {
        DIRECT("Commande directe"),
        SHORTCUT("Raccourci appris"),
        AI("IA"),
        /** Guidage de l'édition play : la durée dépend de l'utilisateur. */
        GUIDE("Je te montre"),
        CAMERA("Caméra")
    }

    class Step(val text: String) {
        @Volatile
        var done = false
    }

    @Volatile
    var goal = ""
        private set

    @Volatile
    var mode = Mode.DIRECT
        private set

    @Volatile
    var active = false
        private set

    val steps = CopyOnWriteArrayList<Step>()

    @Volatile
    var startedAt = 0L
        private set

    /** Fin estimée (horloge [SystemClock.uptimeMillis]), 0 = inconnue. */
    @Volatile
    var etaEnd = 0L
        private set

    @Volatile
    var finishedAt = 0L
        private set

    @Volatile
    var result = ""
        private set

    /** Appelé à chaque changement (la bulle s'y abonne). */
    @Volatile
    var onChange: ((String) -> Unit)? = null

    private fun now() = SystemClock.uptimeMillis()

    fun start(goal: String, mode: Mode, estimateMs: Long) {
        this.goal = goal
        this.mode = mode
        steps.clear()
        startedAt = now()
        etaEnd = if (estimateMs > 0) startedAt + estimateMs else 0L
        finishedAt = 0L
        result = ""
        active = true
        notifyChange(if (mode == Mode.GUIDE) mode.label else "${mode.label} · ${estimateText(estimateMs)}")
    }

    /** Nouvelle étape en cours ; [remainingMs] = temps restant estimé (0 = inconnu, -1 = inchangé). */
    fun step(text: String, remainingMs: Long = -1) {
        if (!active) return
        steps.lastOrNull()?.done = true
        steps.add(Step(text))
        while (steps.size > 6) steps.removeAt(0)
        if (remainingMs >= 0) etaEnd = if (remainingMs > 0) now() + remainingMs else 0L
        notifyChange(text + (remainingText()?.let { " · $it" } ?: ""))
    }

    fun finish(summary: String = "") {
        if (!active) return
        steps.forEach { it.done = true }
        active = false
        finishedAt = now()
        result = summary
        notifyChange("Terminé en ${seconds(finishedAt - startedAt)}")
    }

    fun elapsedMs(): Long = (if (active) now() else finishedAt) - startedAt

    /** « encore ≈ 6 s », ou null si inconnu. */
    fun remainingText(): String? {
        if (!active || etaEnd == 0L) return null
        val left = etaEnd - now()
        return if (left <= 800) "presque fini" else "encore ≈ ${seconds(left)}"
    }

    /** Avancement de 0 à 1 (null si inconnu). */
    fun progress(): Float? {
        if (!active) return 1f
        if (etaEnd == 0L) return null
        val total = (etaEnd - startedAt).coerceAtLeast(1)
        return ((now() - startedAt).toFloat() / total).coerceIn(0f, 0.97f)
    }

    fun estimateText(ms: Long): String = when {
        ms <= 0 -> "durée inconnue"
        ms < 1000 -> "moins d'une seconde"
        else -> "≈ ${seconds(ms)}"
    }

    fun seconds(ms: Long): String {
        val s = ms / 1000f
        return when {
            s < 10 -> String.format(java.util.Locale.FRANCE, "%.1f s", s)
            s < 90 -> "${s.roundToInt()} s"
            else -> "${(s / 60f).roundToInt()} min"
        }
    }

    private fun notifyChange(line: String) {
        try {
            onChange?.invoke(line)
        } catch (_: Exception) {
        }
    }
}
