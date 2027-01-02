package com.pasapasdev.guidage

import org.json.JSONException
import org.json.JSONObject

/**
 * L'IA incluse : la même Gemini, sans compte ni clé à créer. La demande passe par le relais de Guidâge (dossier relais/ du dépôt), qui y
 * ajoute sa clé, compte les demandes du jour et n'en garde rien. Rien ne part avant le « oui » de la personne, et sa propre clé, si elle
 * en a une, passe toujours avant.
 */
internal object IncludedAi {

    /** L'adresse du relais, ou rien : cette version n'a pas d'IA incluse. Les tests en mettent une autre. */
    @Volatile internal var address: String = BuildConfig.RELAY_URL

    val available: Boolean get() = address.isNotEmpty()

    fun url(model: String) = address.trimEnd('/') + "/ia/" + model

    /** Ce qui part vers Gemini, avec ou sans relais. Dit la même chose que docs/CONFIDENTIALITE.md. */
    val SENT get() = tr("Ce que j'envoie : ta question, la marque et la langue de ton téléphone. Pour chercher un chemin, j'ajoute ta version d'Android, le nom de tes applis, et celui des boutons, des titres et des personnes affichés à l'écran, sans le texte de tes messages. S'il manque le nom d'un bouton, j'envoie aussi une image de l'écran. Pour écrire un réflexe ou chercher sur internet : ta phrase, ta langue, la date et ton pays.")
    val SPARED get() = tr("Ce que je n'envoie pas : ce que je reconnais comme une banque, une appli de santé ou un mot de passe. Je peux me tromper.")

    /** À lire avant de dire oui : ce qui part, où ça va, ce qui est gardé. */
    val PRIVACY get() = listOf(
        SENT,
        tr("Où ça va : au serveur de Guidâge, puis chez Google, qui écrit la réponse. Ils peuvent travailler hors d'Europe."),
        tr("Ce qui est gardé : Google garde ces échanges 55 jours, pour repérer les abus. Le serveur de Guidâge ne garde pas tes demandes. Il les compte, avec un numéro tiré au hasard et une trace codée de ta connexion, effacés chaque nuit."),
        SPARED
    )

    /** Ce que demande l'IA, avec ou sans relais. */
    val needs get() = if (available) tr("C'est gratuit, sans compte à créer. Il faut avoir 18 ans ou plus.") else tr("C'est gratuit : il faut un compte Google et avoir 18 ans ou plus.")
    /** Le bouton qui y mène. */
    val add get() = if (available) tr("Ajouter l'IA") else tr("Obtenir Gemini")

    /** Le « oui » de la personne. */
    fun accept(prefs: Prefs) { prefs.includedAi = true; prefs.aiEnabled = true }

    val LIMIT: String get() = tr("tu as posé beaucoup de questions aujourd'hui, l'IA incluse revient demain")
    val FULL: String get() = tr("l'IA incluse a reçu trop de demandes aujourd'hui, elle revient demain")
    val DOWN: String get() = tr("l'IA incluse ne répond pas pour le moment")

    /** Pourquoi le relais refuse, d'après sa réponse (relais/src/relais.js). */
    fun refused(code: Int, body: String): String {
        val why = try { JSONObject(body).optJSONObject("error")?.optString("status") } catch (_: JSONException) { null }
        return if (code != 429) DOWN else if (why == "personne") LIMIT else FULL
    }

    /** Seule l'IA incluse est arrêtée : la clé de la personne, elle, marcherait. */
    fun limited(why: String?) = why == LIMIT || why == FULL
}
