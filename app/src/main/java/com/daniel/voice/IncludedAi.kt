package com.daniel.voice

import org.json.JSONException
import org.json.JSONObject

/**
 * L'IA incluse : la même Gemini, sans compte ni clé à créer. La demande passe par le relais de Guidoigt (dossier relais/ du dépôt), qui y
 * ajoute sa clé, compte les demandes du jour et n'en garde rien. Rien ne part avant le « oui » de la personne, et sa propre clé, si elle
 * en a une, passe toujours avant.
 */
internal object IncludedAi {

    /** L'adresse du relais, ou rien : cette version n'a pas d'IA incluse. Les tests en mettent une autre. */
    @Volatile internal var address: String = BuildConfig.RELAY_URL

    val available: Boolean get() = address.isNotEmpty()

    fun url(model: String) = address.trimEnd('/') + "/ia/" + model

    /** À lire avant de dire oui : par où passent les demandes, et ce qui ne part jamais. */
    val PRIVACY get() = listOf(
        tr("Ce que tu demandes passe par le serveur de Guidoigt, puis par Google, qui écrit la réponse. Pour te montrer un chemin, j'envoie aussi le nom des boutons de ton écran, ou une image s'ils n'ont pas de nom."),
        tr("Le serveur de Guidoigt ne garde rien de tes demandes. Je n'envoie rien quand je reconnais une banque, une appli de santé ou un mot de passe.")
    )

    /** Ce que demande l'IA, avec ou sans relais. */
    val needs get() = if (available) tr("C'est gratuit, sans compte à créer. Il faut avoir 18 ans ou plus.") else tr("C'est gratuit : il faut un compte Google et avoir 18 ans ou plus.")
    /** Le bouton qui y mène. */
    val add get() = if (available) tr("Ajouter l'IA") else tr("Obtenir Gemini")

    /** Le « oui » de la personne. */
    fun accept(prefs: Prefs) { prefs.includedAi = true; prefs.aiEnabled = true }

    const val LIMIT = "tu as posé beaucoup de questions aujourd'hui, l'IA incluse revient demain"
    const val FULL = "l'IA incluse a reçu trop de demandes aujourd'hui, elle revient demain"
    const val DOWN = "l'IA incluse ne répond pas pour le moment"

    /** Pourquoi le relais refuse, d'après sa réponse (relais/src/relais.js). */
    fun refused(code: Int, body: String): String {
        val why = try { JSONObject(body).optJSONObject("error")?.optString("status") } catch (_: JSONException) { null }
        return if (code != 429) DOWN else if (why == "personne") LIMIT else FULL
    }

    /** Seule l'IA incluse est arrêtée : la clé de la personne, elle, marcherait. */
    fun limited(why: String?) = why == LIMIT || why == FULL
}
