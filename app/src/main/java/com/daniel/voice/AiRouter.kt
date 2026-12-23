package com.daniel.voice

import android.content.Context

/**
 * Aiguillage des IA (mode mixte).
 *  - Sensible (banque, santé, mots de passe, codes…) : IA du téléphone uniquement, rien ne sort du téléphone.
 *  - Le reste : Gemini (gratuit et rapide), l'IA payante en renfort si Gemini échoue, puis l'IA du téléphone.
 *  - Mode « IA payante » : l'IA payante d'abord, puis Gemini, puis l'IA du téléphone.
 */
object AiRouter {

    /** Moteur : "local", "gemini", ou un fournisseur payant ("claude", "openai", "mistral"). */
    data class Engine(val id: String) {
        val local get() = id == "local"
        val paid get() = id in CloudAi.PAID
        /** Clé pour les statistiques de durée par étape. */
        val statKey get() = if (paid) "paid" else id
        val label get() = if (local) "IA du téléphone" else CloudAi.label(id)
    }

    val LOCAL = Engine("local")

    fun modeLabel(mode: String) = when (mode) {
        "local" -> "IA du téléphone seulement"
        "gemini" -> "Gemini seulement"
        "paid" -> "IA payante d'abord"
        else -> "Automatique (conseillé)"
    }

    val MODES = listOf("auto", "local", "gemini", "paid")

    /** Usages réglables séparément dans les paramètres. */
    val USAGES = listOf(
        "tasks" to if (Edition.AUTONOMOUS_AI) "Actions sur l'écran" else "Te montrer où toucher",
        "vision" to "Caméra (décrire, lire, chercher)",
        "pdf" to "Scan vers PDF (mise en forme des notes)",
        "chat" to "Questions et réponses"
    )

    /** Au moins une IA utilisable ? */
    fun anyReady(ctx: Context, usage: String = "tasks"): Boolean = order(ctx, false, false, usage).isNotEmpty()

    /**
     * IA à essayer, dans l'ordre. Liste vide = aucune IA possible (par exemple, tâche sensible sans IA du téléphone).
     */
    fun order(ctx: Context, sensitive: Boolean, needVision: Boolean, usage: String = "tasks"): List<Engine> {
        val prefs = Prefs(ctx)
        if (!prefs.aiEnabled) return emptyList()
        val inst = LocalAi.installed(ctx)
        val localOk = inst != null && (!needVision || inst.vision)
        val gemini = if (prefs.geminiReady) Engine("gemini") else null
        val paid = if (prefs.paidReady) Engine(prefs.paidProvider) else null
        val local = if (localOk) LOCAL else null

        val mode = prefs.aiModeFor(usage)
        if (sensitive && prefs.protectSensitive && mode != "local") return listOfNotNull(local)
        return when (mode) {
            "local" -> listOfNotNull(local)
            "gemini" -> listOfNotNull(gemini, local)
            "paid" -> listOfNotNull(paid, gemini, local)
            else -> listOfNotNull(gemini, paid, local)
        }
    }

    fun sensitiveBlockedMessage(ctx: Context): String =
        if (LocalAi.installed(ctx) == null)
            "Ceci touche des données sensibles : je ne les envoie pas sur internet. Installe l'IA du téléphone pour que je le fasse ici, ou utilise une commande précise."
        else "Ceci touche des données sensibles et l'IA du téléphone ne peut pas le faire seule. Utilise une commande précise."

    // ------------------------------------------------------------------ détection du sensible

    private val SENSITIVE_PACKAGES = listOf(
        "bank", "banque", "banca", "bnpp", "bnpparibas", "hellobank", "creditagricole", "credit_agricole",
        "caisse", "lcl", "boursorama", "fortuneo", "societegenerale", "socgen", "labanquepostale", "cic", "creditmutuel",
        "revolut", "n26", "paypal", "lydia", "sumeria", "qonto", "shine", "wise", "wallet", "nickel",
        "binance", "coinbase", "crypto", "ledger", "trading", "bourse",
        "ameli", "doctolib", "mutuelle", "health", "sante", "medical", "pharma", "mydoc", "mgen", "alan",
        "password", "keepass", "bitwarden", "lastpass", "onepassword", "1password", "dashlane", "keeper", "proton.pass",
        "authenticator", "authy", "2fa", "otp", "franceconnect", "impots", "dgfip", "identite", "laposte.idn"
    )

    private val SENSITIVE_WORDS = listOf(
        "mot de passe", "mots de passe", "password", "code pin", "code secret", "code confidentiel",
        "iban", "bic", "rib", "carte bancaire", "numéro de carte", "numero de carte", "cvv", "cryptogramme",
        "code de vérification", "code de verification", "code de confirmation", "code de sécurité", "code reçu",
        "virement", "solde", "compte bancaire", "relevé de compte", "banque",
        "sécurité sociale", "securite sociale", "ordonnance", "diagnostic médical", "diagnostic medical", "mon diagnostic",
        "compte rendu médical", "compte rendu medical", "compte-rendu médical", "dossier médical", "dossier medical",
        "résultats d'analyse", "resultats d'analyse", "traitement médical", "maladie"
    )

    /** Boîte ou notice de médicament : dosage (500 mg, 5 ml), comprimés, gélules, posologie. */
    private val MEDICATION = Regex("""\b\d+(?:[.,]\d+)?\s?(?:mg|µg|mcg|ui)\b|\b(?:comprimés?|comprimes?|gélules?|gelules?|posologie|médicaments?|medicaments?|notice d'utilisation)\b""")

    private val IBAN = Regex("""\b[A-Z]{2}\d{2}(?:[ ]?[A-Z0-9]{4}){3,7}\b""")
    /** Suite de 13 à 19 chiffres, groupés ou non par espaces ou tirets ; validée ensuite par Luhn. */
    private val CARD = Regex("""(?<![\d-])\d(?:[ -]?\d){12,18}(?![\d-])""")
    private val CARD_EXCLUDED_PREFIX = Regex("""(?i)\b(?:isbn(?:-1[03])?|ean(?:-?13|-?8)?|gtin)\s*[:#n°.]*\s*$""")

    /** La demande ou l'écran touche-t-il des données sensibles ? */
    fun isSensitive(ctx: Context, goal: String, pkg: String = "", screenText: String = "", passwordField: Boolean = false): Boolean {
        if (passwordField) return true
        val extra = Prefs(ctx).sensitiveExtra.split(',', ';').map { it.trim().lowercase() }.filter { it.length >= 3 }
        val p = pkg.lowercase()
        if (p.isNotEmpty() && (SENSITIVE_PACKAGES.any { p.contains(it) && it.length >= 3 && wordish(p, it) } || extra.any { p.contains(it) })) return true
        val text = (goal + "\n" + screenText).lowercase()
        if (SENSITIVE_WORDS.any { containsWord(text, it) } || extra.any { containsWord(text, it) }) return true
        val raw = goal + "\n" + screenText
        return IBAN.containsMatchIn(raw) || containsCardNumber(raw) || MEDICATION.containsMatchIn(text)
    }

    /** Un numéro de carte : 13 à 19 chiffres, somme de Luhn valide, pas précédé de « ISBN » ou « EAN ». */
    private fun containsCardNumber(raw: String): Boolean = CARD.findAll(raw).any { m ->
        val digits = m.value.filter { it.isDigit() }
        digits.length in 13..19 && luhnValid(digits) &&
            !CARD_EXCLUDED_PREFIX.containsMatchIn(raw.substring(maxOf(0, m.range.first - 20), m.range.first))
    }

    private fun luhnValid(digits: String): Boolean {
        var sum = 0
        for ((i, c) in digits.reversed().withIndex()) {
            var d = c - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    /** Le mot clé est-il un vrai segment du nom de paquet (évite « cic » dans « music ») ? */
    private fun wordish(pkg: String, key: String): Boolean {
        if (key.length >= 5) return true
        return pkg.split('.', '_', '-').any { it == key || it.startsWith(key) }
    }

    private fun containsWord(text: String, word: String): Boolean {
        var i = text.indexOf(word)
        while (i >= 0) {
            val before = if (i == 0) ' ' else text[i - 1]
            val afterIdx = i + word.length
            val after = if (afterIdx >= text.length) ' ' else text[afterIdx]
            if (!before.isLetterOrDigit() && !after.isLetterOrDigit()) return true
            i = text.indexOf(word, i + 1)
        }
        return false
    }
}
