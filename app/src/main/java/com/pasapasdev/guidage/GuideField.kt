package com.pasapasdev.guidage

/**
 * Quoi écrire dans un champ. « À », « Objet » ou « Code postal » ne disent pas grand-chose à qui les voit pour la première fois : Guidâge
 * ajoute toujours ce que l'on y met, avec un exemple. Logique pure (GuideFieldTest).
 *
 * [names] : ce qui est écrit sur le champ, simplifié. [text] : ce qu'il faut y mettre. [keys] : une consigne qui contient l'un de ces mots
 * le dit déjà.
 */
enum class GuideField(names: String, val text: String, keys: String) {
    TO("a|to|destinataire|destinataires|recipient|recipients|pour qui", "Écris le nom ou l'adresse e-mail de la personne.", "nom|prenom|e mail|mail|numero|name|email|number"),
    COPY("cc|cci|bcc|copie|copie carbone", "C'est pour envoyer le même mail à quelqu'un d'autre. Tu peux laisser vide.", "autre|vide|other|else|empty"),
    SUBJECT("objet|subject|sujet", "Écris en deux ou trois mots de quoi parle ton mail. Par exemple : Des nouvelles.", "mots|parle|exemple|titre|words|about|example|title"),
    BODY("rediger un e mail|redigez un e mail|compose email|corps du message|contenu", "Écris ton message, comme une lettre.", "message|texte|lettre|text|letter"),
    MESSAGE("message|message texte|sms|ecrire un message|votre message|ton message|text message|type a message|aa", "Écris ton message. Par exemple : Bonjour, comment vas-tu ?", "message|texte|text"),
    CAPTION("legende|ajouter une legende|caption|add a caption", "Écris un petit mot pour accompagner la photo. Tu peux laisser vide.", "mot|vide|word|empty"),
    FIRST_NAME("prenom|first name|given name", "Écris le prénom.", "prenom|first name"),
    LAST_NAME("nom de famille|last name|surname|family name", "Écris le nom de famille.", "nom|name"),
    FULL_NAME("nom complet|nom et prenom|prenom et nom|full name", "Écris le prénom et le nom.", "prenom|name"),
    PHONE("telephone|numero de telephone|numero|mobile|phone|phone number|mobile number", "Écris le numéro de téléphone.", "numero|number"),
    EMAIL("e mail|email|mail|adresse e mail|adresse email|adresse mail|adresse electronique|courriel|email address|e mail address", "Écris l'adresse e-mail. Par exemple : marie@exemple.fr.", "adresse|address"),
    LOGIN("identifiant|nom d utilisateur|username|user name|login|user id|identifiant ou e mail|e mail ou telephone|email or phone", "Écris ton identifiant. C'est souvent ton adresse e-mail.", "adresse|identifiant que|address"),
    CODE("code de verification|code de confirmation|code recu|code sms|code a 6 chiffres|code a usage unique|verification code|confirmation code|6 digit code|one time code", "Écris le code que tu viens de recevoir. Ne le donne à personne.", "recu|recevoir|received|sent"),
    POSTCODE("code postal|postcode|post code|postal code|zip code|zip", "Écris le code postal de la ville.", "ville|chiffres|town|city|digits"),
    CITY("ville|commune|city|town", "Écris le nom de la ville.", "ville|city|town"),
    ADDRESS("adresse|adresse postale|rue|numero et rue|address|street|street address|address line 1|adresse ligne 1", "Écris l'adresse : le numéro, puis le nom de la rue.", "rue|numero|street|number"),
    BIRTH("date de naissance|ne le|nee le|birthday|date of birth|birth date", "Écris la date de naissance : le jour, le mois, puis l'année.", "jour|mois|annee|day|month|year"),
    LEAVING("depart|gare de depart|lieu de depart|ville de depart|point de depart|d ou partez vous|starting point|choose starting point|origin", "Écris d'où tu pars : une ville, une gare ou une adresse.", "pars|partir|ville|gare|adresse|leave|start|city|station|address"),
    GOING("arrivee|destination|gare d arrivee|lieu d arrivee|ville d arrivee|ou allez vous|ou voulez vous aller|choisir une destination|where to", "Écris où tu vas : une ville, une gare ou une adresse.", "vas|aller|ville|gare|adresse|go|city|station|address"),
    GROUP("nom du groupe|group name|objet du groupe|sujet du groupe", "Écris le nom du groupe. Par exemple : Famille.", "exemple|nom du groupe|example"),
    TITLE("titre|title|nom de l evenement|event title", "Écris un titre court, pour t'y retrouver.", "court|exemple|short|example"),
    NOTE("note|notes|commentaire|commentaires|ajouter un commentaire|comment|add a comment", "Écris ce que tu veux dire.", "dire|veux|say|want"),
    URL("url bar|rechercher ou saisir une url|rechercher ou saisir une adresse web|search or type url|search or type web address|adresse web|web address|url", "Écris ce que tu cherches, avec tes mots.", "cherches|recherche|mots|looking|search"),
    SEARCH("", "Écris un ou deux mots de ce que tu cherches.", "cherche|recherche|mots|nom|looking|search|word|name");

    private val said = names.split('|').filter { it.isNotEmpty() }.toSet()
    private val keys = Regex("(?:^| )(?:$keys)")

    companion object {
        /** « À – Destinataires », « Objet * », « Prénom (obligatoire) » : seul le nom du champ compte. */
        private val EXTRA = Regex(" (?:obligatoire|requis|facultatif|optionnel|required|optional)$")

        /** Ce que l'on écrit dans ce champ, ou null si son nom ne dit rien à Guidâge. */
        fun of(label: String): GuideField? {
            for (part in listOf(label) + label.split(" – ")) {
                val w = GuideMatch.words(part).replace(EXTRA, "")
                if (w.isEmpty()) continue
                entries.firstOrNull { w in it.said }?.let { return it }
                if (GuideSight.searches(w)) return SEARCH
            }
            return null
        }

        /** Cette consigne dit déjà quoi écrire. */
        fun tells(say: String, f: GuideField): Boolean = f.keys.containsMatchIn(GuideMatch.words(say.replace(QUOTED, " ")))
        /** Le nom du champ, entre guillemets, n'explique rien. */
        private val QUOTED = Regex("«[^»]*»|“[^”]*”|\"[^\"]*\"")
    }
}
