package com.daniel.voice

import android.content.Context

/**
 * Aiguillage des IA (mode mixte).
 *  - Sensible (banque, santé, mots de passe, codes…) : IA locale uniquement, rien ne sort du téléphone.
 *  - Le reste : Gemini (gratuit et rapide), l'IA payante en renfort si Gemini échoue, puis l'IA locale.
 *  - Mode « IA payante » : l'IA payante d'abord, puis Gemini, puis l'IA locale.
 */
object AiRouter {

    /** Moteur : "local", "gemini", ou un fournisseur payant ("claude", "openai", "mistral"). */
    data class Engine(val id: String) {
        val local get() = id == "local"
        val paid get() = id in CloudAi.PAID
        /** Clé pour les statistiques de durée par étape. */
        val statKey get() = if (paid) "paid" else id
        val label get() = if (local) "IA locale" else CloudAi.label(id)
    }

    val LOCAL = Engine("local")

    fun modeLabel(mode: String) = when (mode) {
        "local" -> "IA locale seulement"
        "gemini" -> "Gemini seulement"
        "paid" -> "IA payante d'abord"
        else -> "Automatique (mixte)"
    }

    val MODES = listOf("auto", "local", "gemini", "paid")

    /** Usages réglables séparément dans les paramètres. */
    val USAGES = listOf(
        "tasks" to "Actions sur l'écran",
        "vision" to "Caméra (décrire, lire, chercher)",
        "pdf" to "Scan vers PDF (mise en forme des notes)",
        "chat" to "Questions et réponses"
    )

    /** Au moins une IA utilisable ? */
    fun anyReady(ctx: Context, usage: String = "tasks"): Boolean = order(ctx, false, false, usage).isNotEmpty()

    /**
     * IA à essayer, dans l'ordre. Liste vide = aucune IA possible (par exemple, tâche sensible sans IA locale).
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
            "Ceci touche des données sensibles : je ne les envoie pas sur internet. Installe l'IA intégrée pour que je puisse le faire sur le téléphone, ou utilise une commande précise."
        else "Ceci touche des données sensibles et l'IA intégrée ne peut pas le faire seule. Utilise une commande précise."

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
        "sécurité sociale", "securite sociale", "ordonnance", "diagnostic", "dossier médical", "dossier medical",
        "résultats d'analyse", "resultats d'analyse", "traitement médical", "maladie"
    )

    private val IBAN = Regex("""\b[A-Z]{2}\d{2}(?:[ ]?[A-Z0-9]{4}){3,7}\b""")
    private val CARD = Regex("""\b(?:\d{4}[ -]?){3}\d{1,4}\b""")

    /** La demande ou l'écran touche-t-il des données sensibles ? */
    fun isSensitive(ctx: Context, goal: String, pkg: String = "", screenText: String = "", passwordField: Boolean = false): Boolean {
        if (passwordField) return true
        val extra = Prefs(ctx).sensitiveExtra.split(',', ';').map { it.trim().lowercase() }.filter { it.length >= 3 }
        val p = pkg.lowercase()
        if (p.isNotEmpty() && (SENSITIVE_PACKAGES.any { p.contains(it) && it.length >= 3 && wordish(p, it) } || extra.any { p.contains(it) })) return true
        val text = (goal + "\n" + screenText).lowercase()
        if (SENSITIVE_WORDS.any { containsWord(text, it) } || extra.any { containsWord(text, it) }) return true
        val raw = goal + "\n" + screenText
        return IBAN.containsMatchIn(raw) || CARD.containsMatchIn(raw)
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
