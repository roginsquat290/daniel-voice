package com.pasapasdev.guidage

import android.content.Context

/** Quand demander à Gemini, et quand se taire : ce qui est sensible (banque, santé, mots de passe, codes) ne part jamais sur internet. */
object AiRouter {

    /** Gemini est prêt, avec la clé de la personne ou par le relais ([IncludedAi]). */
    fun ready(ctx: Context): Boolean = Prefs(ctx).run { aiEnabled && aiReady }

    /** Gemini peut répondre à cette demande. */
    fun may(ctx: Context, sensitive: Boolean): Boolean = ready(ctx) && !sensitive

    val BLOCKED: String get() = tr("Ceci touche à quelque chose de sensible : je ne l'envoie pas à une IA. Cherche plutôt dans l'appli elle-même.")

    // ------------------------------------------------------------------ détection du sensible

    private val SENSITIVE_PACKAGES = listOf(
        "bank", "banque", "banca", "bnpp", "bnpparibas", "hellobank", "creditagricole", "credit_agricole",
        "caisse", "lcl", "boursorama", "fortuneo", "societegenerale", "socgen", "labanquepostale", "cic", "creditmutuel",
        "revolut", "n26", "paypal", "lydia", "sumeria", "qonto", "shine", "wise", "wallet", "nickel",
        "binance", "coinbase", "crypto", "ledger", "trading", "bourse",
        // Ailleurs qu'en France
        "chase.sig", "wellsfargo", "com.citi", "barclays", "hsbc", "lloyds", "natwest", "halifax", "monzo", "santander", "bbva", "caixa", "sabadell", "unicaja", "unicredit", "intesa", "postepay", "fineco", "sparkasse", "comdirect",
        "com.ing.", "ing.diba", "pl.ing.", "ingdirect", "abnamro", "bunq", "belfius", "kbc", "postfinance", "raiffeisen", "pkobp", "pekao", "bzwbk", "blik", "com.garanti", "ziraat", "yapikredi", "vakif", "enpara", "papara",
        "itau", "bradesco", "picpay", "mercadopago", "bancodobrasil", "mbway", "alrajhi", "stcpay", "emiratesnbd", "attijari", "cashplus", "venmo", "cashapp", "zelle", "klarna", "moneygram", "westernunion",
        "nhs", "medicare", "krankenkasse", "barmer", "enabiz", "edevlet", "digid", "posteid", "cieid",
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

    private val IBAN = Regex("""\b[A-Z]{2}\d{2}(?:[ ]?[A-Z0-9]{4}){3,7}(?:[ ]?[A-Z0-9]{1,3})?\b""")
    /** Suite de 13 à 19 chiffres, groupés ou non par espaces ou tirets ; validée ensuite par Luhn. */
    private val CARD = Regex("""(?<![\d-])\d(?:[ -]?\d){12,18}(?![\d-])""")
    private val CARD_EXCLUDED_PREFIX = Regex("""(?i)\b(?:isbn(?:-1[03])?|ean(?:-?13|-?8)?|gtin)\s*[:#n°.]*\s*$""")

    /** La demande ou l'écran touche-t-il des données sensibles ? */
    fun isSensitive(ctx: Context, goal: String, pkg: String = "", screenText: String = "", passwordField: Boolean = false): Boolean {
        if (passwordField) return true
        val extra = Prefs(ctx).sensitiveExtra.split(',', ';').map { it.trim().lowercase() }.filter { it.length >= 3 }
        if (privateApp(pkg) || pkg.isNotEmpty() && extra.any { pkg.lowercase().contains(it) }) return true
        val text = (goal + "\n" + screenText).lowercase()
        if (SENSITIVE_WORDS.any { containsWord(text, it) } || extra.any { containsWord(text, it) } || Guards.holds("prive", AppCatalog.words(text))) return true
        val raw = goal + "\n" + screenText
        return bankNumber(raw) || MEDICATION.containsMatchIn(text)
    }

    /** Une appli de banque, de santé, d'identité ou de mots de passe, d'après son nom de paquet. */
    fun privateApp(pkg: String): Boolean = pkg.lowercase().let { p -> SENSITIVE_PACKAGES.any { p.contains(it) && wordish(p, it) } }

    /** Un IBAN ou un numéro de carte. */
    fun bankNumber(raw: String): Boolean = IBAN.containsMatchIn(raw) || containsCardNumber(raw)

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
