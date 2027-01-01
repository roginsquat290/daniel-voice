package com.pasapasdev.guidage

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Le lien qu'un proche envoie : les réglages à faire à la place de la personne et, s'il le veut, un pas à pas à lui montrer. Tout est
 * écrit dans le lien lui-même, après le « # » : rien ne passe par un serveur. Logique pure (HelpLinkTest).
 */
data class HelpLink(
    /** Le prénom du proche. */
    val from: String = "",
    /** La langue de Guidâge ([Lang.Tongue.code]), ou vide : celle du téléphone. */
    val tongue: String = "",
    val letters: Boolean = false,
    val voice: Boolean = false,
    /** Le proche pourra proposer un pas à pas par message ([Helper]). */
    val remote: Boolean = false,
    /** L'IA incluse ([IncludedAi]). */
    val ai: Boolean = false,
    /** La clé Gemini du proche, s'il a choisi de la prêter. */
    val key: String = "",
    /** Ce qu'il veut montrer : « envoyer une photo sur WhatsApp ». */
    val ask: String = ""
) {
    /** Le lien change des réglages, et ne fait pas que proposer un pas à pas. */
    val sets: Boolean get() = tongue.isNotEmpty() || letters || voice || remote || ai || key.isNotEmpty()

    fun query(): String = listOfNotNull(
        "de" to from, "langue" to tongue, "lettres" to if (letters) "1" else "", "voix" to if (voice) "1" else "", "aide" to if (remote) "1" else "", "ia" to if (ai) "1" else "", "cle" to key, "pas" to ask
    ).filter { it.second.isNotEmpty() }.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8").replace("+", "%20") }

    /** À envoyer : une page qui installe Guidâge s'il le faut, puis l'ouvre avec ces réglages. Elle est dans la langue choisie, ou dans celle d'ici. */
    fun url(): String = page(Lang.byCode(tongue) ?: Lang.now) + "#" + query()

    companion object {
        const val PAGE = "https://roginsquat290.github.io/guidage/aide/"
        /** La page française est à l'adresse courte ; l'anglaise, dans son dossier. */
        fun page(t: Lang.Tongue): String = if (t === Lang.FRENCH) PAGE else PAGE + t.code + "/"
        private val KEY = Regex("[A-Za-z0-9_.\\-]{20,200}")

        /** Le lien écrit dans un texte copié : la page d'aide le copie pendant le téléchargement, et le premier lancement le retrouve. */
        fun inside(text: String): String? = Regex(Regex.escape(PAGE) + "(?:[a-z]{2}/)?#\\S+").find(text)?.value?.takeIf { of(it) != null }

        /** Lit un lien. Null s'il ne demande rien. Un texte trop long est coupé, une clé qui n'en est pas une est ignorée. */
        fun of(url: String): HelpLink? {
            val query = url.substringAfter('#', url.substringAfter('?', ""))
            val parts = query.split('&').mapNotNull { p ->
                val k = p.substringBefore('=')
                val v = try { URLDecoder.decode(p.substringAfter('=', ""), "UTF-8") } catch (_: Exception) { return@mapNotNull null }
                k to v.map { if (it.isISOControl()) ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim()
            }.toMap()
            fun text(k: String, max: Int) = parts[k].orEmpty().take(max).trim()
            val link = HelpLink(
                text("de", 40), parts["langue"]?.takeIf { Lang.byCode(it) != null }.orEmpty(), parts["lettres"] == "1", parts["voix"] == "1", parts["aide"] == "1", parts["ia"] == "1",
                text("cle", 300).takeIf { KEY.matches(it) }.orEmpty(), Phrases.goal(text("pas", 160)).orEmpty()
            )
            return link.takeIf { it.sets || it.ask.isNotEmpty() }
        }
    }
}
