package com.daniel.voice

import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * « Regarde-moi faire » : Daniel observe les gestes de l'utilisateur (via le contrôle de l'écran)
 * et en fait une tâche apprise, rejouable sans IA. Les mots de passe ne sont jamais enregistrés.
 * La mise en forme des étapes ([compact]) est pure et testée.
 */
class TaskRecorder(private val ownPackage: String, private val launchers: Set<String>) {

    data class Step(val type: String, val label: String = "", val text: String = "", val pkg: String = "")

    private val raw = ArrayList<Step>()
    val startedAt = System.currentTimeMillis()

    @Volatile
    var sawPassword = false
        private set

    val count: Int get() = raw.size

    fun onEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString().orEmpty()
        if (pkg.isEmpty() || pkg == ownPackage || pkg == "com.android.systemui") return
        when (e.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val label = labelOf(e)
                if (label.isBlank()) return
                val long = e.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
                synchronized(raw) {
                    raw += if (pkg in launchers && !long) Step("open_app", label, pkg = pkg) else Step(if (long) "long_press" else "tap", label, pkg = pkg)
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (e.isPassword) { sawPassword = true; return }
                val text = e.text.joinToString("").trim()
                val hint = try { e.source?.hintText?.toString() } catch (_: Exception) { null } ?: e.contentDescription?.toString() ?: ""
                synchronized(raw) { raw += Step("type", hint.trim(), text, pkg) }
            }
        }
    }

    private fun labelOf(e: AccessibilityEvent): String {
        val t = e.text.joinToString(" ").trim()
        if (t.isNotBlank()) return t
        e.contentDescription?.toString()?.trim()?.let { if (it.isNotBlank()) return it }
        return try {
            val n = e.source
            (n?.contentDescription ?: n?.text)?.toString()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun steps(): List<Step> = compact(synchronized(raw) { raw.toList() })

    companion object {
        /**
         * Nettoie l'enregistrement : la saisie d'un champ ne garde que le texte final, un double appui
         * devient un seul, une saisie vide est retirée, et les libellés trop longs (un message entier) aussi.
         */
        fun compact(steps: List<Step>): List<Step> {
            val out = ArrayList<Step>()
            for (s in steps) {
                val last = out.lastOrNull()
                when {
                    s.type == "type" && last?.type == "type" && last.pkg == s.pkg && last.label == s.label -> out[out.size - 1] = s
                    s.type != "type" && last != null && last.type == s.type && last.label == s.label -> {}
                    s.type != "type" && s.label.length > 60 -> {}
                    else -> out += s
                }
            }
            return out.filter { it.type != "type" || it.text.isNotBlank() }
        }

        /** Étapes au format des tâches apprises (rejouées par l'agent, par libellé). */
        fun toActions(steps: List<Step>): JSONArray {
            val a = JSONArray()
            for (s in steps) a.put(
                when (s.type) {
                    "open_app" -> JSONObject().put("type", "open_app").put("name", s.label)
                    "type" -> JSONObject().put("type", "type").put("text", s.text).apply { if (s.label.isNotBlank()) put("label", s.label) }
                    else -> JSONObject().put("type", s.type).put("label", s.label)
                }
            )
            return a
        }

        /** Résumé court lu à voix haute. */
        fun summary(steps: List<Step>): String = steps.take(6).joinToString(", ") { s ->
            when (s.type) {
                "open_app" -> "ouvrir ${s.label}"
                "type" -> "écrire « ${s.text.take(30)} »"
                "long_press" -> "appui long sur ${s.label}"
                else -> "toucher ${s.label}"
            }
        } + if (steps.size > 6) ", et ${steps.size - 6} autres" else ""
    }
}
