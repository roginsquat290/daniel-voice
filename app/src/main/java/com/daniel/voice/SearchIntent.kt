package com.daniel.voice

/**
 * Fait la différence entre trois demandes qui se ressemblent :
 * - une recherche internet demandée comme telle (« recherche sur internet… », « cherche recette de crêpes ») ;
 * - une question de culture générale (« c'est quoi… », « qui est… ») : réponse à voix haute par l'IA si elle est là ;
 * - une action sur le téléphone (« cherche le DNS privé », « cherche dans mes photos ») : jamais envoyée sur internet.
 * La caméra a son propre chemin (EyesActivity / AiVision, avec recherche web pour l'objet vu).
 * Logique pure, testée.
 */
object SearchIntent {

    enum class Kind { WEB, QUESTION, PHONE, CAMERA }

    data class Result(val kind: Kind, val query: String)

    /** Mots qui désignent quelque chose du téléphone : on agit dessus au lieu de chercher sur internet. */
    private val PHONE = Regex(
        "\\b(reglages?|parametres?|options?|dns|applis?|applications?|fichiers?|photos?|galerie|contacts?|messages?|sms|mails?|" +
            "e mails?|notifications?|dossiers?|telechargements?|captures?( d ecran)?|wifi|wi fi|bluetooth|conversations?|" +
            "batterie|stockage|memoire|sonnerie|alarmes?|reveils?|agenda|calendrier|appels?|appele)\\b|" +
            "\\b(dans|sur) (mon|le|ma|mes) (telephone|portable|smartphone|tel)\\b|\\bdans (mes|mon|ma|l application|l appli|les reglages|les parametres)\\b"
    )

    private val EXPLICIT_LEAD = Regex(
        "^(?:fais une |lance une |fais moi une )?(?:recherche|cherche|trouve|regarde)(?: moi)? (?:sur|dans|avec) (?:internet|google|le web|le net)(?: pour| sur| de| des| du)? (.+)$"
    )
    private val EXPLICIT_TAIL = Regex("^(?:recherche|cherche|trouve|regarde)(?: moi)? (.+?) (?:sur|dans|avec) (?:internet|google|le web|le net)$")
    private val GOOGLE = Regex("^(?:google|recherche google|recherche web|fais une recherche(?: internet)?(?: sur| pour)?) (.+)$")
    private val SEARCH = Regex("^(?:recherche|cherche)(?: moi)? (.+)$")
    private val QUESTION = Regex("^(?:c est quoi|qu est ce que|qu est ce qu|qui est|qui etait|qui a|que veut dire|ca veut dire quoi|definition de)\\b ?(.*)$")

    /** Cette phrase parle du téléphone et de ce qu'il contient : Internet n'a pas la réponse. */
    fun aboutPhone(n: String): Boolean = PHONE.containsMatchIn(n)

    /** null : la phrase n'est ni une recherche ni une question. */
    fun classify(n: String): Result? {
        (EXPLICIT_LEAD.find(n) ?: EXPLICIT_TAIL.find(n) ?: GOOGLE.find(n))?.let {
            return Result(Kind.WEB, it.groupValues[1].trim())
        }
        SEARCH.find(n)?.let {
            val q = it.groupValues[1].trim()
            return Result(if (PHONE.containsMatchIn(q)) Kind.PHONE else Kind.WEB, q)
        }
        QUESTION.find(n)?.let {
            if (Regex("^(?:ca|ceci|cela|ce truc|ce machin|cet objet|cette chose|ce que je (?:te )?montre|ce que tu vois|ce qu il y a devant (?:toi|moi)|ce produit|cette plante|cet animal|cette fleur)$").matches(it.groupValues[1].trim()))
                return Result(Kind.CAMERA, n)
            return Result(if (PHONE.containsMatchIn(n)) Kind.PHONE else Kind.QUESTION, n)
        }
        return null
    }
}
