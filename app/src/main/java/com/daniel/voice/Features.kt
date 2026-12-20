package com.daniel.voice

/**
 * Toutes les fonctionnalités de Daniel, expliquées simplement. Sert au guide (écran « Tout ce que Daniel sait faire »).
 * [examples] : phrases à dire. Celles qui commencent par « ! » ne sont pas essayables d'un toucher.
 */
object Features {

    data class Section(val icon: String, val title: String, val intro: String, val items: List<Item>)
    data class Item(val title: String, val text: String, val examples: List<String> = emptyList(), val needs: String = "")

    const val NEEDS_ACC = "Contrôle de l'écran (accessibilité)"
    const val NEEDS_AI = "IA locale ou clé Gemini gratuite"
    const val NEEDS_VISION = "Gemma 4 (IA locale) ou clé Gemini gratuite"
    const val NEEDS_CAM = "Caméra"

    val sections = listOf(
        Section(
            "🎙️", "Parler à Daniel",
            "Quatre façons de lui parler, choisis celle qui te va.",
            listOf(
                Item(
                    "Dire « Daniel »",
                    "Dis « Daniel », attends la petite vibration, puis ta demande. Tu peux aussi tout dire d'une traite : « Daniel, retour ». " +
                        "L'écoute du mot « Daniel » se fait sans internet et sans bip."
                ),
                Item("Toucher la bulle", "La bulle flottante reste sur le bord de l'écran. Touche-la pour parler, appui long pour ouvrir l'appli, glisse-la pour la déplacer."),
                Item("Regarder le visage", "Ouvre le visage de Daniel et regarde-le : il t'écoute sans que tu dises son nom (voir « Le visage »)."),
                Item(
                    "Gestes rapides",
                    "Appui long sur l'icône de Daniel → « Parler », « Visage » ou « Décrire ». Tu peux aussi ajouter la tuile Daniel dans les réglages rapides, " +
                        "ou définir Daniel comme assistant (appui long sur le bouton Accueil)."
                ),
                Item("Annuler", "Dis « stop » ou « annule » pendant qu'il travaille.", listOf("!stop", "!annule")),
            )
        ),
        Section(
            "😊", "Le visage",
            "Un visage vivant qui te regarde par la caméra avant. Rien n'est enregistré ni envoyé.",
            listOf(
                Item("L'ouvrir", "Bouton « Voir le visage de Daniel », ou dis-le.", listOf("montre-toi", "regarde-moi")),
                Item(
                    "Il te suit du regard",
                    "Ses pupilles et sa tête suivent ton visage. En haut, « Je te vois » s'allume quand il te repère. " +
                        "Il cligne des yeux, sourit quand tu souris, a l'air surpris quand tu reviens et s'endort quand personne n'est là.",
                    needs = NEEDS_CAM
                ),
                Item(
                    "Regarder pour parler",
                    "Regarde-le en face plus d'une seconde (« Je t'écoute » s'affiche) : dis simplement ta demande, sans « Daniel ».",
                    needs = NEEDS_CAM
                ),
                Item(
                    "Il écrit ce qu'il fait",
                    "Pendant une tâche, une carte en haut montre chaque étape (« J'ouvre WhatsApp », « Je touche Paul »…), " +
                        "le type de commande (directe, raccourci, IA, caméra) et le temps restant estimé."
                ),
            )
        ),
        Section(
            "📷", "Les yeux de Daniel (caméra arrière)",
            "Daniel regarde autour de toi avec la caméra de derrière. Tiens le téléphone face à ce que tu veux lui montrer.",
            listOf(
                Item("Décrire ce qu'il voit", "Il décrit la scène en quelques phrases, comme à un ami.", listOf("qu'est-ce que tu vois", "décris ce qu'il y a devant moi"), NEEDS_VISION),
                Item("Lire un texte", "Il lit à voix haute un courrier, un panneau, une étiquette ou un menu. Marche sans internet.", listOf("lis ce texte", "lis ce panneau"), NEEDS_CAM),
                Item(
                    "Trouver un objet",
                    "Balaye doucement la pièce : il cherche pendant une minute et te dit où il voit l'objet.",
                    listOf("où sont mes clés", "aide-moi à trouver mes lunettes"), NEEDS_VISION
                ),
                Item("Respect de la vie privée", "Daniel ne cherche jamais à reconnaître qui sont les personnes qu'il voit."),
            )
        ),
        Section(
            "⚡", "Raccourcis et vitesse",
            "Daniel va au plus court : commandes directes instantanées, tâches apprises rejouées, enchaînements.",
            listOf(
                Item(
                    "Commandes directes",
                    "Les commandes connues (ouvrir une appli, appeler, le son, la lampe…) s'exécutent tout de suite, sans internet ni IA."
                ),
                Item(
                    "Tâches apprises",
                    "Quand l'IA réussit une tâche, Daniel retient les gestes. La fois suivante, la même phrase est rejouée en quelques secondes, sans réfléchir. " +
                        "Si l'écran a changé, l'IA reprend la main toute seule.",
                    needs = NEEDS_AI
                ),
                Item("Enchaîner", "Relie plusieurs commandes avec « puis » ou « ensuite ».", listOf("ouvre YouTube puis monte le son", "mode silencieux puis éteins la lampe")),
                Item(
                    "Tes raccourcis",
                    "Crée une phrase à toi qui lance une ou plusieurs commandes.",
                    listOf("!quand je dis bonne nuit, fais mode silencieux puis éteins la lampe", "liste mes raccourcis", "!supprime le raccourci bonne nuit")
                ),
                Item("Refaire", "Répète la dernière commande.", listOf("refais", "encore une fois")),
            )
        ),
        Section(
            "📱", "Contrôler l'écran",
            "Daniel touche l'écran à ta place.",
            listOf(
                Item("Naviguer", "", listOf("retour", "accueil", "applications récentes", "notifications", "réglages rapides"), NEEDS_ACC),
                Item("Faire défiler", "", listOf("descends", "monte", "glisse à gauche", "tout en haut"), NEEDS_ACC),
                Item("Toucher un bouton par son nom", "", listOf("!clique sur Envoyer", "!appuie sur Paramètres"), NEEDS_ACC),
                Item("Numéros sur l'écran", "Affiche un numéro sur chaque élément touchable, puis dis le numéro.", listOf("montre les numéros", "!appuie sur 4", "cache les numéros"), NEEDS_ACC),
                Item("Écrire", "Dans le champ de texte sélectionné.", listOf("!écris bonjour à tous", "efface", "valide"), NEEDS_ACC),
                Item("Lire l'écran", "", listOf("lis l'écran", "lis les notifications"), NEEDS_ACC),
                Item("Écran et téléphone", "", listOf("capture d'écran", "verrouille l'écran", "écran partagé"), NEEDS_ACC),
            )
        ),
        Section(
            "📞", "Appels et messages",
            "Les contacts sont cherchés sur ton téléphone, rien n'est envoyé ailleurs.",
            listOf(
                Item("Appeler", "", listOf("!appelle Marie", "!appelle le 06 12 34 56 78")),
                Item("Envoyer un SMS", "Sans le texte, Daniel te demande quoi écrire.", listOf("!envoie un SMS à Paul disant j'arrive")),
                Item("Répondre / raccrocher", "", listOf("!décroche", "!raccroche")),
            )
        ),
        Section(
            "🔊", "Son, écran et connexions",
            "",
            listOf(
                Item("Son", "", listOf("monte le son", "baisse le son", "volume à 50", "coupe le son", "remets le son")),
                Item("Modes", "", listOf("mode vibreur", "mode normal", "active ne pas déranger")),
                Item("Lampe et luminosité", "", listOf("allume la lampe", "éteins la lampe", "luminosité à 30", "luminosité automatique")),
                Item("Connexions", "Ouvre le bon réglage directement.", listOf("wifi", "bluetooth", "mode avion", "données mobiles")),
            )
        ),
        Section(
            "🎵", "Musique et vidéos",
            "",
            listOf(
                Item("Contrôler la lecture", "", listOf("pause", "lecture", "chanson suivante", "chanson précédente")),
                Item("Lancer quelque chose", "", listOf("joue Daft Punk", "cherche chats drôles sur YouTube")),
            )
        ),
        Section(
            "⏰", "Heure, réveil et infos",
            "",
            listOf(
                Item("Infos", "", listOf("quelle heure est-il", "quel jour sommes-nous", "batterie")),
                Item("Réveil et minuteur", "", listOf("!réveil à 7 heures 30", "!minuteur de 10 minutes", "montre les alarmes")),
            )
        ),
        Section(
            "🌍", "Web, cartes et applis",
            "",
            listOf(
                Item("Ouvrir une appli", "", listOf("ouvre WhatsApp", "ouvre les paramètres", "ouvre l'appareil photo")),
                Item("Chercher", "", listOf("recherche recette de crêpes", "qui est Victor Hugo")),
                Item("Cartes", "", listOf("itinéraire vers la gare", "où est la tour Eiffel")),
            )
        ),
        Section(
            "🤖", "Le mode IA",
            "Pour tout le reste, l'IA regarde l'écran et enchaîne les gestes toute seule.",
            listOf(
                Item(
                    "Demandes libres",
                    "Exemples : « ouvre Gmail et lis-moi le dernier mail », « réponds à Paul sur WhatsApp que j'arrive », « active le mode sombre ».",
                    needs = NEEDS_AI
                ),
                Item(
                    "IA locale (gratuite, sans internet)",
                    "Se télécharge dans l'appli (Qwen3 0,6 Go ou Gemma 4 2,6 Go selon ton téléphone). Gemma 4 voit aussi les images. Téléphones 64 bits."
                ),
                Item(
                    "Gemini (gratuit, en ligne)",
                    "Plus rapide et plus intelligent. Clé gratuite sur Google AI Studio, à coller dans les réglages. " +
                        "Évite-le pour des données sensibles (banque, santé)."
                ),
                Item("Prudence", "Avant un paiement, un achat ou une suppression définitive, Daniel s'arrête et te demande confirmation."),
            )
        ),
        Section(
            "🔄", "Mises à jour et réglages",
            "",
            listOf(
                Item("Mises à jour", "En haut de l'écran principal : la version de Daniel, le bouton pour chercher une mise à jour et celui pour l'installer."),
                Item(
                    "Autorisations",
                    "Après chaque mise à jour, Daniel revérifie ses autorisations et t'emmène directement au bon réglage s'il en manque une."
                ),
                Item("Arrêter l'écoute", "", listOf("!arrête d'écouter")),
            )
        ),
    )
}
