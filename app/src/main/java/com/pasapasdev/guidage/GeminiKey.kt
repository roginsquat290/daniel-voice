package com.pasapasdev.guidage

/** Clé Gemini : guide, format, test. Partie pure testable (sauf [test], qui appelle Google). */
internal object GeminiKey {
    const val URL = "https://aistudio.google.com/apikey"

    val STEPS get() = listOf(
        tr("Touche « Ouvrir Google AI Studio » ci-dessous."),
        tr("Connecte-toi avec ton compte Google (le même que pour Gmail ou YouTube). La première fois, accepte les conditions d'utilisation."),
        tr("Touche « Create API key » (« Créer une clé API » si la page est en français). S'il te demande un projet, choisis celui qui est proposé (souvent « Default Gemini Project ») ou crées-en un, peu importe son nom. Pour un nouveau compte, une clé est parfois déjà créée : elle apparaît dans la liste."),
        tr("Copie la clé entière avec l'icône de copie, à côté. C'est une longue suite de lettres et de chiffres."),
        tr("Reviens ici. Guidâge te propose la clé copiée ; sinon, touche « Coller ma clé »."),
        tr("Guidâge la vérifie et l'enregistre tout seul. Quand tu lis « Clé valide », c'est fini."),
    )

    /** À lire avant les étapes : ce que deviennent la clé et les échanges. */
    val PRIVACY get() = listOf(tr("Ta clé reste sur ton téléphone. Ne la donne à personne.")) + EXCHANGES

    /** Ce qui part avec une clé, celle de la personne ou celle qu'un proche lui prête. */
    val EXCHANGES get() = listOf(
        IncludedAi.SENT,
        tr("Où ça va : directement chez Google, qui écrit la réponse et garde ces échanges 55 jours, pour repérer les abus. Il peut travailler hors d'Europe."),
        tr("En France et dans l'Union européenne, Google ne s'en sert pas pour améliorer ses produits. Ailleurs, il le peut avec une clé gratuite, et des personnes peuvent alors les relire."),
        IncludedAi.SPARED
    )

    /** Le geste suivant, une fois dans Google AI Studio. */
    val NEXT: String get() = tr("Touche « Create API key », copie la clé, puis reviens dans Guidâge.")

    /**
     * Depuis le 28 mai 2026, Google AI Studio crée des clés « AQ.… » ; les plus anciennes commencent par AIza.
     * Google ne garantit aucune forme : ces débuts servent à reconnaître une clé dans un texte copié, jamais à en refuser une. Seul l'essai tranche.
     */
    private val KNOWN = Regex("(?:AIza|AQ\\.)[0-9A-Za-z._\\-]{26,250}")
    private val PLAUSIBLE = Regex("[0-9A-Za-z._\\-]{30,260}")

    /** Clé d'un autre fournisseur, collée au mauvais endroit. */
    private fun otherProvider(t: String) = when {
        t.startsWith("sk-ant-") -> "Claude"
        t.startsWith("sk-") -> "ChatGPT"
        else -> null
    }

    /** Enlève espaces, retours à la ligne et guillemets autour. */
    fun normalize(raw: String) = raw.trim().trim('"', '\'', '«', '»', ' ', '\u00A0').replace(Regex("\\s"), "")

    fun looksValid(key: String) = normalize(key).let { PLAUSIBLE.matches(it) && otherProvider(it) == null }

    /** Une clé Gemini reconnue à coup sûr dans un texte copié (même entouré d'autre chose), ou null. Sert à la proposer sans qu'on la demande. */
    fun extract(text: String): String? = (KNOWN.matchEntire(normalize(text)) ?: KNOWN.find(text))?.value?.trimEnd('.')

    /** Ce que la personne vient de coller : une clé reconnue, ou tout ce qui peut en être une. */
    fun fromPaste(text: String): String? = extract(text) ?: normalize(text).takeIf { looksValid(it) }

    fun notAKey(text: String): String = otherProvider(normalize(text))?.let { tr("C'est une clé {0}. Guidâge utilise seulement Gemini, qui est gratuit.", it) }
        ?: tr("Ce que tu as copié n'est pas une clé. Dans Google AI Studio, touche l'icône de copie à côté de la clé.")

    fun masked(key: String) = if (key.length > 10) key.take(4) + "…" + key.takeLast(4) else "…"

    /** Google refuse cette clé : inutile de réessayer, il en faut une autre. */
    fun refused(code: Int, body: String) = code == 401 || code == 403 || body.uppercase().let { "API_KEY_INVALID" in it || "API KEY NOT VALID" in it }

    /** Ce que Guidâge dit quand la clé ne marche plus pendant une demande. */
    val REFUSED: String get() = tr("Google refuse ta clé Gemini. Crées-en une nouvelle dans Paramètres, IA gratuite Gemini")

    data class Result(val ok: Boolean, val message: String)

    /** Traduit la réponse de Google en phrase claire. [code] = -1 : pas de connexion. */
    fun interpret(code: Int, body: String): Result {
        val b = body.uppercase()
        return when {
            code in 200..299 -> Result(true, tr("Clé valide, et enregistrée sur ton téléphone. C'est fini."))
            code == -1 -> Result(false, tr("Pas d'internet : vérifie le Wi-Fi ou les données mobiles, puis réessaie."))
            code == 429 || "RESOURCE_EXHAUSTED" in b ->
                Result(true, tr("La clé marche, mais la limite gratuite du moment est atteinte. Elle se remet à zéro, en général le lendemain."))
            (code == 400 || code == 403) && ("LOCATION" in b || "REGION" in b || "COUNTRY" in b) ->
                Result(false, tr("Gemini n'est pas disponible pour ce compte ou ce pays."))
            code == 403 && ("SERVICE_DISABLED" in b || "HAS NOT BEEN USED" in b) ->
                Result(false, tr("Cette clé n'ouvre pas Gemini. Crée-la dans Google AI Studio plutôt que dans Google Cloud."))
            refused(code, b) || code == 400 ->
                Result(false, tr("Google refuse cette clé. Copie-la de nouveau en entier. Si elle date d'avant juin 2026, crées-en une nouvelle : Google a changé ses clés."))
            code >= 500 -> Result(false, tr("Google ne répond pas correctement pour l'instant. Réessaie dans quelques minutes."))
            else -> Result(false, tr("Google a répondu par une erreur ({0}). Réessaie, ou crée une nouvelle clé.", code))
        }
    }

    /** Ce que l'écran appelle : les tests le remplacent, pour ne jamais contacter Google. */
    @Volatile internal var check: (String) -> Result = ::test

    /** Appel réseau : à lancer hors du fil principal. */
    fun test(key: String): Result {
        if (!looksValid(key)) return Result(false, tr("Cette clé est incomplète. Copie-la en entier avec l'icône de copie."))
        val conn = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1").openConnection() as java.net.HttpURLConnection
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15_000; conn.readTimeout = 20_000
            conn.setRequestProperty("x-goog-api-key", key)
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText().take(4000) } ?: ""
            interpret(code, body)
        } catch (_: java.io.IOException) {
            interpret(-1, "")
        } finally {
            conn.disconnect()
        }
    }
}
