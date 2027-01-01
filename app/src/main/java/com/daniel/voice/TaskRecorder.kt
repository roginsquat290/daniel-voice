package com.daniel.voice

import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * « Regarde-moi faire » : Guidoigt observe les gestes de l'utilisateur (via le contrôle de l'écran)
 * et en fait une tâche apprise, rejouable sans IA. Les mots de passe, les codes et les numéros de carte
 * ne sont jamais enregistrés ([secret]).
 * La mise en forme des étapes ([compact]) est pure et testée.
 */
class TaskRecorder(private val ownPackage: String, private val launchers: Set<String>) {

    data class Step(val type: String, val label: String = "", val text: String = "", val pkg: String = "")

    private val raw = ArrayList<Step>()

    /** Un mot de passe, un code ou un numéro de carte a été écrit ou composé : il n'est pas dans [steps]. */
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

    fun steps(): List<Step> {
        val all = synchronized(raw) { raw.toList() }
        val kept = withoutKeypad(all)
        val clean = compact(kept)
        return clean.filterNot { secret(it) }.also { if (kept.size < all.size || it.size < clean.size) sawPassword = true }
    }

    companion object {
        private val CODE_FIELD = Regex("\\b(?:codes?|pin|cvv|cvc|cryptogramme|otp|2fa|verification|confirmation|securite|chiffres?|digits?)\\b")
        private val PASSWORD_FIELD = Regex("\\b(?:password|passcode|passphrase|mots? de passe)\\b")
        private val POSTAL = Regex("\\b(?:postal|zip)\\b")

        /** Là où composer des chiffres est l'usage normal : téléphone, calculatrice, horloge. */
        private val KEYPADS = Regex("dialer|phone|telecom|incallui|contacts|calc|clock")
        private const val CODE_TAPS = 3

        /** Retire un code composé sur un clavier de chiffres affiché à l'écran : plusieurs chiffres touchés d'affilée. */
        fun withoutKeypad(steps: List<Step>): List<Step> {
            fun digit(s: Step) = s.type == "tap" && s.label.trim().let { it.length == 1 && it[0].isDigit() } && !KEYPADS.containsMatchIn(s.pkg.lowercase())
            val out = ArrayList<Step>()
            var i = 0
            while (i < steps.size) {
                var end = i
                while (end < steps.size && digit(steps[end])) end++
                if (end - i < CODE_TAPS) { end = maxOf(end, i + 1); out += steps.subList(i, end) }
                i = end
            }
            return out
        }

        /**
         * Ce qui ne se garde pas, même écrit dans un champ ordinaire : un numéro de carte ou d'IBAN, un code reçu, et tout ce qui est
         * écrit ou composé chiffre à chiffre dans une appli de banque ou de santé. Un nombre court dans un champ sans nom est pris pour un code.
         */
        fun secret(s: Step): Boolean {
            val private = AiRouter.privateApp(s.pkg)
            if (s.type != "type") return private && s.label.trim().let { it.length == 1 && it[0].isDigit() }
            if (private || AiRouter.bankNumber(s.text.uppercase())) return true
            val field = TextUtil.norm(s.label)
            val words = AppCatalog.words(s.label)
            if (POSTAL.containsMatchIn(field) || Guards.holds("code postal", words)) return false
            if (PASSWORD_FIELD.containsMatchIn(field) || Guards.holds("mot de passe", words)) return true
            val digits = s.text.count { it.isDigit() }
            if (CODE_FIELD.containsMatchIn(field) || Guards.holds("code", words)) return digits > 0
            // Sans nom de champ : un nombre court, ou des chiffres mêlés de majuscules (« G-48291 »)
            return field.isBlank() && digits in 1..8 && s.text.length <= 12 && s.text.all { it.isDigit() || it == ' ' || it == '-' || digits >= 2 && it.isUpperCase() }
        }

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
                    "type" -> JSONObject().put("type", "type").put("text", s.text).apply { if (s.label.isNotBlank()) put("label", s.label); if (s.pkg.isNotBlank()) put("pkg", s.pkg) }
                    else -> JSONObject().put("type", s.type).put("label", s.label)
                }
            )
            return a
        }

        /** Résumé court lu à voix haute. */
        fun summary(steps: List<Step>): String = steps.take(6).joinToString(", ") { s ->
            when (s.type) {
                "open_app" -> tr("ouvrir {0}", s.label)
                "type" -> tr("écrire « {0} »", s.text.take(30))
                "long_press" -> tr("appui long sur {0}", s.label)
                else -> tr("toucher {0}", s.label)
            }
        } + if (steps.size > 6) tr(", et {0} autres", steps.size - 6) else ""
    }
}
