package com.pasapasdev.guidage

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Le meilleur site pour une recherche, demandé en silence à l'IA avant d'ouvrir le navigateur. Elle reçoit ce qui est cherché, la langue et
 * le pays, rien d'autre ; elle rend les mots à écrire et, si elle en connaît un, le nom d'un site. Guidâge n'ouvre jamais cette adresse : la
 * personne dit oui, écrit les mots, et le site n'est entouré que si Google l'affiche dans ses résultats. Lecture pure (WebSearchTest).
 */
internal object WebAi {

    /** [host] : vide si aucun site ne s'impose. */
    data class Reply(val words: String, val host: String = "", val name: String = "")

    /** Tests : tient le rôle de l'IA (reçoit la consigne et la demande). */
    internal var brain: ((String, String) -> String)? = null

    /** Une IA peut lire cette demande : ni banque, ni santé, ni mot de passe, ni le numéro de téléphone d'une personne, ni appli qui prend la main sur le téléphone. */
    fun ready(ctx: Context, a: WebSearch.Ask): Boolean = (brain != null || AiRouter.ready(ctx)) && a.subject.isNotEmpty() && !AiRouter.isSensitive(ctx, a.subject) && UnknownNumber.hide(a.subject) == a.subject && Helper.takesOver(a.subject) == null

    /** Attend la réponse, sur un fil qui peut attendre. Null : pas de réponse utilisable, ou plus personne ne l'attend ([left]). */
    fun ask(ctx: Context, a: WebSearch.Ask, left: () -> Boolean): Reply? {
        if (!ready(ctx, a)) return null
        val raw = StringBuffer()
        val over = CountDownLatch(1)
        val relay = AiRelay<String>(
            if (brain != null) listOf(AiRelay.Racer("", 0)) else AiRelay.racers(Prefs(ctx).aiModel),
            talk = { me, call, give ->
                val take = { piece: String -> if (piece.isNotEmpty() && !give(piece)) call.cancel() }
                brain?.let { take(it(system(), prompt(a))) } ?: CloudAi.stream(Prefs(ctx), system(), prompt(a), null, call, me.model, onText = take)
            },
            take = { _, piece -> raw.append(piece) },
            over = { over.countDown() }
        )
        Thread(relay, "guidage-recherche").start()
        val until = System.nanoTime() + PATIENCE_MS * 1_000_000
        while (!over.await(100, TimeUnit.MILLISECONDS) && !left() && System.nanoTime() < until) {}
        relay.abandon()
        return if (left()) null else read(raw.toString())
    }

    /** Au-delà, les mots de la personne suffisent. */
    private const val PATIENCE_MS = 8_000L

    fun prompt(a: WebSearch.Ask): String = if (a.site) ai("Site demandé : « ${a.subject} »", "Site wanted: « ${a.subject} »") else ai("Recherche : « ${a.subject} »", "Search: « ${a.subject} »")

    fun system(): String = if (Lang.french) """
Tu es Guidâge, une application qui aide une personne âgée à chercher sur internet. Elle écrira elle-même les mots dans Google : tu les prépares.
Réponds uniquement avec ce JSON, sans rien autour : {"words":"recette crêpes facile","site":"www.marmiton.org","name":"Marmiton"}
- "words" : 2 à 7 mots, ceux qui donnent les meilleurs résultats. Garde les noms, les villes et les dates. Ni adresse, ni guillemets.
- "site" : le domaine du site le plus utile et le plus fiable pour cette demande, tel qu'il s'affiche dans Google (fr.wikipedia.org). Seulement si tu es certain qu'il existe et qu'il traite ce sujet. Sinon "".
- "name" : le nom courant de ce site, ou "".
Préfère un site connu de tous, gratuit, en français, et celui du pays de la personne : ${Lang.inCountry}. Jamais un site de paris, de rencontres, d'argent ou de téléchargement.
""".trimIndent() else """
You are Guidâge, an app that helps an older person search the internet. They will type the words into Google themselves: you prepare them.
Answer only with this JSON, and nothing around it: {"words":"easy pancake recipe","site":"www.bbcgoodfood.com","name":"BBC Good Food"}
- "words": 2 to 7 words, the ones that give the best results. Keep names, towns and dates. No address, no quotation marks.
- "site": the domain of the most useful and reliable site for this request, as Google shows it (en.wikipedia.org). Only if you are certain that it exists and covers this subject. Otherwise "".
- "name": the usual name of this site, or "".
Prefer a site everyone knows, free, in English, and the one for the person's country: ${Lang.inCountry}. Never a betting, dating, money or download site.
""".trimIndent()

    /** La réponse, si elle tient dans ce cadre. Une adresse douteuse est oubliée, et les mots restent. */
    fun read(raw: String): Reply? = try {
        val from = raw.indexOf('{'); val to = raw.lastIndexOf('}')
        if (from < 0 || to < from) null else JSONObject(raw.substring(from, to + 1)).run { reply(optString("words"), optString("site"), optString("name")) }
    } catch (_: Exception) { null }

    /** La même chose, pour un trajet où l'IA a vu d'elle-même qu'il fallait chercher sur internet ([Act.WEB]). */
    fun reply(words: String, site: String, name: String): Reply? {
        val w = line(words).trim('"', '«', '»', ' ', '.')
        if (w.length !in 2..MOST_WORDS || w.none { it.isLetterOrDigit() } || WebSearch.address(w) != null) return null
        val h = WebSearch.host(site)?.takeIf { !WebSearch.engine(it) && !WebSites.lookalike(it) } ?: return Reply(w)
        val n = line(name).trim('"', '«', '»', ' ', '.').takeIf { it.length in 2..30 && WebSearch.address(it) == null && it.any { c -> c.isLetter() } }.orEmpty()
        return Reply(w, h, n)
    }

    private const val MOST_WORDS = 80
    /** Une ligne, sans dessin ni mise en forme. */
    private fun line(s: String) = s.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }.replace(Regex("[*_`\\s]+"), " ").trim()
}
