package com.pasapasdev.guidage

/**
 * Les bulles d'aide : la première fois qu'un écran s'ouvre, elles montrent un bouton après l'autre et disent à quoi il sert. Une visite
 * ne revient pas d'elle-même ; le point d'interrogation de l'écran la relance. Logique pure (ToursTest), affichée par [Bubbles].
 */
class Tour(val key: String, vararg steps: Step) {

    /** Une bulle. [anchor] : le nom (tag) de ce qu'elle montre, ou null pour une bulle au milieu de l'écran. */
    class Step(val anchor: String?, val text: String)

    val steps = steps.toList()

    /** Ce qui a déjà été vu. */
    interface Memory {
        fun seen(tour: String): Boolean
        fun setSeen(tour: String, seen: Boolean)
    }

    /**
     * Une visite en cours : seules les bulles dont le bouton est à l'écran sont gardées. Toute fin la marque comme vue, sauf si rien n'a pu
     * être montré : elle reviendra quand l'écran sera prêt.
     */
    class Run(val tour: Tour, private val memory: Memory, present: (String) -> Boolean) {
        val steps = tour.steps.filter { it.anchor == null || present(it.anchor) }
        var index = 0
            private set
        var over = steps.isEmpty()
            private set
        val current: Step? get() = if (over) null else steps[index]
        val last: Boolean get() = index >= steps.size - 1

        /** La bulle suivante, ou null après la dernière. */
        fun next(): Step? {
            if (!over) { if (last) finish() else index++ }
            return current
        }

        fun finish() { if (!over) { over = true; memory.setSeen(tour.key, true) } }
    }

    /** Où poser la bulle, et de quel côté est sa pointe. */
    enum class Tip { NONE, UP, DOWN }
    class Place(val y: Int, val tip: Tip)

    companion object {
        /** Une bulle se lit d'un coup d'œil. */
        const val MOST = 120

        private fun s(anchor: String?, text: String) = Step(anchor, text)

        /** L'accueil, la première fois : l'essentiel. */
        val HOME get() = Tour(
            "accueil",
            s("accueil:activer", tr("Commence par ici. Ce réglage me permet de te montrer où toucher.")),
            s("pas:micro", tr("Touche ici, puis dis ce que tu veux faire. Par exemple : envoyer une photo.")),
            s("pas", tr("Tu peux aussi l'écrire ici, puis toucher la flèche verte.")),
            s("pas:exemple0", tr("Ou touche un exemple. J'entoure l'endroit à toucher, et c'est toi qui le touches.")),
            s("accueil:reponses", tr("Ici, les réponses aux questions que tout le monde se pose.")),
            s("aide", tr("Besoin d'un rappel ? Touche ce point d'interrogation pour revoir ces bulles."))
        )
        /** La suite, un autre jour : trop de choses à la fois ne se retiennent pas. */
        val MORE get() = Tour(
            "accueil_suite",
            s("accueil:tours", tr("Une tâche que tu fais souvent ? Fais-la une fois devant moi, je la refais quand tu veux.")),
            s("accueil:reflexes", tr("Un réflexe marche tout seul. Par exemple : quand Paul m'écrit, lis-moi son message.")),
            s("accueil:aider", tr("Un proche a du mal avec son téléphone ? Aide-le d'ici, même de loin."))
        )
        /** Une nouveauté, montrée seule à qui connaît déjà l'accueil. */
        val SEARCH get() = Tour("accueil_recherche", s("pas:exemple2", tr("Pour chercher sur internet aussi, demande-moi. Je te montre le bon résultat, pas les publicités.")))
        /** Tout l'accueil, quand la personne le demande. */
        val WHOLE get() = HOME.steps.let { h -> Tour(HOME.key, *(h.take(4) + SEARCH.steps + h[4] + MORE.steps + h.last()).toTypedArray()) }
        val ANSWERS get() = Tour(
            "reponses",
            s("question:micro", tr("Touche ici, puis pose ta question à voix haute.")),
            s("question", tr("Tu peux aussi l'écrire ici, puis toucher la flèche verte.")),
            s("question:liste", tr("Ou touche une question : la réponse s'affiche aussitôt."))
        )
        val ANSWER get() = Tour(
            "reponse",
            s("question:montrer", tr("Touche ici : j'ouvre l'application et j'entoure chaque endroit à toucher.")),
            s("geste:suivant", tr("Le dessin montre le geste. Touche ici pour le suivant, ou pour le revoir.")),
            s("question:ecouter", tr("Touche ici pour que je te lise la réponse."))
        )
        val KNACKS get() = Tour(
            "tours",
            s("tour:montrer", tr("Touche ici, puis fais ta tâche comme d'habitude. Je regarde tes gestes et je les retiens.")),
            s(null, tr("Quand tu as fini, touche le bouton en haut de l'écran, puis donne un nom à ta tâche."))
        )
        val NAMING get() = Tour("nommer", s("tour:nom", tr("Donne un nom à ta tâche, puis touche la flèche verte. Par exemple : écrire à Marie.")))
        val REDO get() = Tour("refaire", s("tour:refaire", tr("C'est retenu. Touche ici quand tu veux que je refasse cette tâche.")))
        val REFLEXES get() = Tour(
            "reflexes",
            s("reflexe", tr("Écris ou dis ce que tu veux, avec tes mots : quand, puis ce que je dois faire.")),
            s("reflexe:choisir", tr("Tu préfères ne rien écrire ? Touche ici, et choisis dans des listes.")),
            s("reflexe:idees", tr("Pas d'idée ? En voici. Touche celle qui te plaît."))
        )
        /** Un réflexe à relire ([ReflexActivity]). */
        val DRAFT get() = Tour(
            "reflexe_relire",
            s("reflexe:compris", tr("Lis d'abord ceci. C'est exactement ce que je ferai, ni plus ni moins.")),
            s("reflexe:quand", tr("Ici, tu changes l'heure, le jour ou le nom.")),
            s("reflexe:quoi", tr("Et ici, ce que je dois faire.")),
            s("reflexe:activer", tr("Touche ce bouton quand tout te va. Avant cela, rien n'est enregistré."))
        )
        val SETTINGS get() = Tour(
            "parametres",
            s("param:ecran", tr("Ici, tu vois si je peux t'aider à l'écran. Si c'est en rouge, touche le bouton juste dessous.")),
            s("param:langue", tr("Je parle français et anglais. Choisis ta langue ici.")),
            s("param:lettres", tr("Des lettres trop petites ? Choisis les grandes ici.")),
            s("param:voix", tr("Ici, tu choisis si je lis les consignes à voix haute.")),
            s("param:ajouter_ia", tr("Avec l'IA, je réponds à toutes tes questions. Je t'aide à l'ajouter.")),
            s("param:proche", tr("Un proche peut t'aider de loin. Active ceci, puis demande-lui de t'écrire."))
        )
        val LANGUAGE get() = Tour("langue", s("langue", tr("Touche ta langue : tout Guidâge change aussitôt. Tu peux revenir en choisir une autre quand tu veux.")))
        val VOICE get() = Tour(
            "voix",
            s("voix:PAUL", tr("Touche un prénom : tu entends sa voix.")),
            s("voix:installer", tr("Une voix te plaît ? Touche ici pour l'installer : cela prend quelques minutes.")),
            s("voix:moins_vite", tr("Je parle trop vite, ou pas assez ? Change ma vitesse ici."))
        )
        val ADD_AI get() = Tour(
            "gemini",
            s("ia:commencer", tr("Touche ici. J'ouvre la page de Google et j'entoure chaque bouton à toucher.")),
            s("ia:deja", tr("Tu as déjà une clé, ou un proche t'en a donné une ? Touche ici pour la coller."))
        )
        /** L'IA incluse : un seul « oui ». */
        val INCLUDED_AI get() = Tour(
            "ia_incluse",
            s("ia:incluse", tr("Lis ce qui est écrit au-dessus, puis touche ici. C'est prêt tout de suite.")),
            s("ia:ma_cle", tr("Tu as un compte Google et tu préfères ta propre clé, gratuite ? C'est par ici."))
        )
        val HELP get() = Tour(
            "aider",
            s("aider:pas", tr("Dis ou écris ce que ton proche veut faire, puis envoie-lui le message.")),
            s("aider:envoyer_lien", tr("Il n'a pas encore Guidâge ? Ce lien l'installe et fait les réglages avec lui."))
        )

        /** La première fois qu'un geste est montré, par-dessus l'appli ([Hand]). */
        val GUIDE get() = Tour("guidage", s(null, tr("J'entoure en orange ce qu'il faut toucher. Touche à l'intérieur de l'anneau, et je passe à la suite.")))

        val ALL get() = listOf(HOME, MORE, SEARCH, ANSWERS, ANSWER, KNACKS, NAMING, REDO, REFLEXES, DRAFT, SETTINGS, LANGUAGE, VOICE, INCLUDED_AI, ADD_AI, HELP, GUIDE)

        /** Sous ce qu'elle montre si elle y tient, sinon au-dessus, sinon au milieu, sans pointe si elle le recouvre. */
        fun place(top: Float, bottom: Float, height: Int, from: Int, to: Int, gap: Int): Place {
            val y = inside(when {
                bottom + gap + height <= to -> (bottom + gap).toInt()
                top - gap - height >= from -> (top - gap - height).toInt()
                else -> (from + to - height) / 2
            }, height, from, to)
            return Place(y, when { y >= bottom -> Tip.UP; y + height <= top -> Tip.DOWN; else -> Tip.NONE })
        }

        /** Trop haute pour la place qu'il y a, elle dépasse en haut : ses boutons, en bas, restent à portée. */
        fun inside(y: Int, height: Int, from: Int, to: Int) = y.coerceIn(from.coerceAtMost(to - height).coerceAtLeast(0), (to - height).coerceAtLeast(0))
    }
}
