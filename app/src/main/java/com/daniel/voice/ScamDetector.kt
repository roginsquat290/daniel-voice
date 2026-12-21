package com.daniel.voice

import org.json.JSONObject

/**
 * Anti-arnaque : repère les SMS, mails et messages qui ressemblent à une arnaque
 * (faux colis, fausse amende, faux conseiller bancaire, « maman, j'ai changé de numéro », lien piégé).
 * Les règles tournent sur le téléphone, sans internet. Logique pure, testée.
 */
object ScamDetector {

    /** level : 0 rien de suspect, 1 à vérifier, 2 très probablement une arnaque. */
    data class Verdict(val level: Int, val reasons: List<String>, val score: Int) {
        val suspicious get() = level > 0
    }

    private class Rule(val weight: Int, val reason: String, val pattern: Regex)

    private fun r(w: Int, reason: String, p: String) = Rule(w, reason, Regex(p))

    /** Nom de domaine complet d'un vrai site officiel (le domaine doit finir ainsi, pas seulement le contenir). */
    private val OFFICIAL_HOST = Regex("(?:^|\\.)(?:[a-z0-9-]+\\.gouv\\.fr|ameli\\.fr|laposte\\.fr)$")

    private const val LOOKALIKE = "l'adresse du lien imite un organisme officiel"

    /** Le nom de domaine qui entoure la position [start]..[end] (lettres, chiffres, points, tirets). */
    private fun hostAround(s: String, start: Int, end: Int): String {
        fun hostChar(c: Char) = c.isLetterOrDigit() || c == '.' || c == '-'
        var a = start
        while (a > 0 && hostChar(s[a - 1])) a--
        var b = end
        while (b < s.length && hostChar(s[b])) b++
        return s.substring(a, b).trim('.', '-')
    }

    /**
     * Vrai si une adresse imite un organisme : chaque adresse est jugée seule, un vrai lien officiel
     * ailleurs dans le message n'excuse pas un lien sosie.
     */
    private fun hasLookalike(pattern: Regex, s: String): Boolean = pattern.findAll(s).any { m ->
        val v = m.value
        v.contains("-gouv.") || v.contains("gouv-") ||
            !OFFICIAL_HOST.containsMatchIn(hostAround(s, m.range.first, m.range.last + 1))
    }

    private val RULES = listOf(
        r(3, "il demande des codes, un mot de passe ou des informations bancaires",
            "\\b(code (de confirmation|de validation|recu|re u|sms|secret|confidentiel)|mot de passe|identifiants?|coordonnees bancaires|numero de (ta |votre )?carte|cryptogramme|" +
                "(valider|verifier|mettre a jour|confirmer|actualiser) (vos|tes|ses) (informations|coordonnees|donnees)|confirme[rz]? (votre|ton) identite)\\b"),
        r(5, "un proche qui dirait avoir changé de numéro : appelle-le sur son ancien numéro avant de répondre",
            "\\b(maman|papa|mamie|papi|mam|pap)\\b.{0,60}(nouveau (numero|telephone)|change de (numero|telephone)|telephone (est )?(casse|perdu|tombe))|" +
                "j ai change de numero|c est mon nouveau numero|(enregistre|note) mon nouveau numero|ecris moi sur (whatsapp|ce numero)"),
        r(2, "il te presse pour que tu agisses sans réfléchir",
            "\\b(urgent|urgence|immediatement|sans delai|dernier (rappel|avis|delai)|derniere relance|sous (24|48|72) ?h(eures)?|avant ce soir|" +
                "expire|expiration|suspendu|suspension|bloque|desactive|sera (supprime|cloture|resilie))\\b"),
        r(2, "il parle d'argent à payer ou à recevoir",
            "\\b(frais (de (livraison|port|douane|reexpedition|traitement|dossier))|droits de douane|amende|majoration|remboursement|rembourse|trop percu|" +
                "cpf|compte (personnel de )?formation|carte vitale|vous avez gagne|tu as gagne|loterie|heritage|crypto|bitcoin|investissement garanti|rendement)\\b|" +
                "\\b(regler|payer|paiement de|montant de) \\d+([.,]\\d{1,2})? ?(eur|euros?|€)"),
        r(2, "un « conseiller » qui parle de fraude : ta banque ne te demande jamais de codes ni de virement",
            "\\b(conseiller (bancaire|de (ta|votre) banque)|service (anti )?fraude|operation suspecte|virement suspect|paiement suspect|tentative de fraude|mettre (vos|tes) fonds en securite)\\b"),
        r(2, "le lien passe par un raccourcisseur qui cache la vraie adresse",
            "\\b(bit\\.ly|tinyurl\\.com|t\\.co|cutt\\.ly|is\\.gd|rb\\.gy|shorturl\\.at|tiny\\.cc|ow\\.ly|s\\.id)/"),
        r(2, "le lien a une adresse inhabituelle",
            "https?://\\d{1,3}(\\.\\d{1,3}){3}|\\.(xyz|top|icu|live|shop|click|online|site|buzz|cfd|sbs|rest|monster|support|info)(/|\\b)"),
        r(3, LOOKALIKE,
            "\\b(ameli|laposte|colissimo|chronopost|impots|antai|caf|franceconnect|ants|vitale|netflix|paypal|amazon|banque|credit|societe ?generale|bnp|lcl)[-.][a-z0-9-]+\\.(com|net|org|info|online|site|xyz|top|fr)\\b|-gouv\\.|gouv-"),
        r(1, "il parle d'un colis", "\\b(colis|livraison|chronopost|colissimo|dhl|ups|mondial relay|fedex)\\b"),
        r(1, "il contient un lien", "https?://|www\\.|\\b[a-z0-9-]+\\.(com|net|fr|org|info|xyz|top|ly)/\\S"),
        r(1, "il se présente comme un organisme connu",
            "\\b(ameli|assurance maladie|impots|antai|caf|france travail|pole emploi|la poste|edf|engie|netflix|amazon|paypal|ta banque|votre banque|gendarmerie|police)\\b"),
    )

    private fun norm(text: String) = TextUtil.norm(text).replace("'", " ").replace(Regex("\\s+"), " ")

    fun analyze(text: String): Verdict {
        val raw = text.lowercase()
        val n = norm(text)
        var score = 0
        val reasons = ArrayList<String>()
        for (rule in RULES) {
            val hit = if (rule.reason == LOOKALIKE) hasLookalike(rule.pattern, n) || hasLookalike(rule.pattern, raw)
            else rule.pattern.containsMatchIn(n) || rule.pattern.containsMatchIn(raw)
            if (hit) {
                score += rule.weight
                if (rule.weight >= 2) reasons += rule.reason
            }
        }
        // Un message banal qui contient juste un lien ou un colis n'est pas suspect
        val level = when {
            score >= 5 && reasons.isNotEmpty() -> 2
            score >= 3 && reasons.isNotEmpty() -> 1
            else -> 0
        }
        return Verdict(level, reasons, score)
    }

    /** Ce que Daniel dit. */
    fun speech(v: Verdict, asked: Boolean): String = when (v.level) {
        2 -> "Attention, ce message ressemble fort à une arnaque : " + v.reasons.take(2).joinToString(", et ") + ". " +
            "Ne clique pas sur le lien et ne donne aucun code. En cas de doute, appelle l'organisme avec le numéro de son site officiel."
        1 -> "Prudence, ce message a des signes d'arnaque : " + v.reasons.take(2).joinToString(", et ") + ". " +
            "Vérifie auprès de l'expéditeur par un autre moyen avant de répondre ou de payer."
        else -> if (asked) "Je ne vois pas de signe d'arnaque dans ce qui est affiché. Reste prudent avec les liens et ne donne jamais un code reçu par SMS."
        else ""
    }

    const val AI_SYSTEM =
        "Tu aides une personne à repérer les arnaques (SMS, mail, message, page web). Analyse le texte affiché sur son écran. " +
            "Réponds uniquement en JSON : {\"level\": 0, 1 ou 2, \"reasons\": [\"raison courte en français\", ...]}. " +
            "0 = rien de suspect, 1 = à vérifier, 2 = très probablement une arnaque. Raisons courtes, au tutoiement, deux au plus."

    /** Avis de l'IA (JSON), ou null s'il est illisible. */
    fun parseAi(raw: String): Verdict? = try {
        val o = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        val reasons = o.optJSONArray("reasons")?.let { a -> (0 until a.length()).map { a.getString(it) }.filter { it.isNotBlank() } } ?: emptyList()
        Verdict(o.optInt("level", 0).coerceIn(0, 2), reasons, -1)
    } catch (_: Exception) {
        null
    }

    /** Le plus prudent des deux avis. */
    fun merge(rules: Verdict, ai: Verdict?): Verdict =
        if (ai == null || ai.level < rules.level) rules
        else Verdict(ai.level, (ai.reasons + rules.reasons).distinct(), rules.score)

    /** Applis de messages dont les notifications sont vérifiées toutes seules. */
    val MESSAGE_APPS = listOf(
        "messaging", "mms", "sms", "whatsapp", "telegram", "signal", "messenger", "orca", "android.gm", "email", "mail", "outlook", "viber", "instagram", "snapchat"
    )

    fun isMessageApp(pkg: String): Boolean {
        val p = pkg.lowercase()
        return MESSAGE_APPS.any { p.contains(it) }
    }
}
