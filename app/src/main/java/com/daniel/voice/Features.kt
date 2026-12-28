package com.daniel.voice

/**
 * Toutes les fonctionnalités de Daniel, expliquées simplement. Sert au guide (écran « Tout ce que Daniel sait faire »).
 * [examples] : phrases à dire. Celles qui commencent par « ! » ne sont pas essayables d'un toucher.
 * Le guide ne parle que de ce que fait l'édition installée ([Edition]) : FeaturesPlayTest le vérifie pour l'édition play.
 */
object Features {

    /** [icon] : icône vectorielle (R.drawable.ic_…). */
    data class Section(val icon: Int, val title: String, val intro: String, val items: List<Item>)
    data class Item(val title: String, val text: String, val examples: List<String> = emptyList(), val needs: String = "")

    const val NEEDS_ACC = "Contrôle de l'écran (accessibilité)"
    const val NEEDS_AI = "Gemini gratuit, IA du téléphone ou IA payante"
    const val NEEDS_VISION = "Gemini gratuit ou IA complète du téléphone (Gemma 4)"
    const val NEEDS_CAM = "Caméra"

    /** L'IA fait elle-même les gestes (édition complet) ; sinon elle répond et montre où toucher. */
    private const val ACTS = Edition.AUTONOMOUS_AI
    /** « Confier une tâche » ou, dans l'édition play, « Apprendre une tâche ». */
    private val TASKS = TasksHubActivity.TITLE

    val sections = listOfNotNull(
        Section(
            R.drawable.ic_mic, "Parler à Daniel",
            "Quatre façons de lui parler, choisis celle qui te va.",
            listOf(
                Item(
                    "Dire « Daniel »",
                    "Dis « Daniel », attends la petite vibration, puis ta demande. Tu peux aussi tout dire d'une traite : « Daniel, retour ». " +
                        "L'écoute du mot « Daniel » se fait sans internet et sans bip."
                ),
                Item("Toucher la bulle", "La bulle est le petit rond au bord de l'écran. Touche-la pour parler. Garde le doigt appuyé pour ouvrir l'appli. Fais-la glisser pour la déplacer."),
                Item(
                    "Gestes rapides",
                    "Garde le doigt appuyé sur l'icône de Daniel, puis touche « Parler » ou « Décrire ». Tu peux aussi ajouter Daniel aux réglages rapides du téléphone, " +
                        "ou le choisir comme assistant : il répond alors quand tu gardes le doigt sur le bouton Accueil."
                ),
                Item(
                    "Écrire",
                    "Sur l'accueil, écris ta demande dans le champ, au-dessus des exemples, puis touche la flèche d'envoi. Il la fait comme si tu l'avais dite."
                ),
                Item("Annuler", "Dis « stop » ou « annule » pendant qu'il travaille.", listOf("!stop", "!annule")),
            )
        ),
        Section(
            R.drawable.ic_face, "Le visage dans la bulle",
            "La bulle flottante a le visage de Daniel : tu vois d'un coup d'œil ce qu'il fait, sans quitter ton appli.",
            listOf(
                Item(
                    "Ses expressions",
                    "Regard calme quand il attend, grands yeux quand il t'écoute (sa bouche suit ta voix), regard en l'air quand il réfléchit, " +
                        "bouche qui bouge quand il parle, yeux fermés quand il est en pause."
                ),
                Item(
                    "Il écrit ce qu'il fait",
                    "Pendant une tâche, la bulle affiche chaque étape (« J'ouvre WhatsApp », « Je touche Paul »…)."
                ),
            )
        ),
        Section(
            R.drawable.ic_translate, "Traduire et scanner",
            "Traduire un texte, faire un PDF et lire les codes. Sur l'accueil : « Voir et lire » (bouton Traduire) ou « Scanner en PDF ».",
            listOf(
                Item(
                    "Traduire en photo",
                    "Vise un texte dans une autre langue (menu, panneau, notice) et touche Traduire. Daniel prend la photo et l'affiche en français. " +
                        "« Lire » le dit à voix haute. « Original » montre le texte de départ. « Copier » et « Partager » l'envoient où tu veux. " +
                        "S'il y a une date, Daniel propose de l'ajouter à l'agenda. Sans IA, la traduction se fait sur le téléphone " +
                        "(chaque langue se télécharge une seule fois, environ 30 Mo).",
                    listOf("traduis ce menu", "traduis ce que je vois"), NEEDS_CAM
                ),
                Item(
                    "Scanner en PDF",
                    "Photographie un tableau de cours, des pages ou une feuille : Daniel redresse et nettoie chaque page, lit le texte, " +
                        "le met en forme (titre, parties, listes, formules) et crée un PDF dans Téléchargements > Daniel. " +
                        "La mise en forme est meilleure avec Gemma 4 ou Gemini.",
                    listOf("scanne ce tableau en PDF", "fais un PDF"), NEEDS_CAM
                ),
                Item("QR codes et codes-barres", "Dis « scanne le QR code » (ou touche QR dans la visionneuse) : Daniel ouvre le lien, appelle le numéro ou récupère le mot de passe Wi-Fi.", listOf("scanne le QR code"), NEEDS_CAM),
                Item("Lampe, zoom et mise au point", "La lampe aide à lire dans le noir. Écarte deux doigts pour agrandir. Touche l'écran pour rendre l'image nette."),
            )
        ),
        Section(
            R.drawable.ic_accessibility, "Sans parler ni toucher",
            "Pour piloter le téléphone avec le visage, Android propose les « contacteurs caméra » : un sourire ou un sourcil levé vaut un appui.",
            listOf(
                Item(
                    "Contacteurs caméra d'Android",
                    "Accessibilité › Switch Access : choisis un geste du visage (sourire, hausser les sourcils, ouvrir la bouche) pour avancer " +
                        "et un autre pour valider. Daniel t'ouvre les réglages.",
                    listOf("contacteurs caméra", "commande avec le visage")
                ),
            )
        ),
        Section(
            R.drawable.ic_camera, "Les yeux de Daniel (caméra arrière)",
            "Daniel regarde autour de toi avec la caméra de derrière. Tiens le téléphone face à ce que tu veux lui montrer.",
            listOf(
                Item("Décrire ce qu'il voit", "Il décrit la scène en quelques phrases, comme à un ami.", listOf("qu'est-ce que tu vois", "décris ce qu'il y a devant moi"), NEEDS_VISION),
                Item("Lire un texte", "Il lit à voix haute un courrier, un panneau, une étiquette ou un menu, du début à la fin. Marche sans internet.", listOf("lis ce texte", "lis ce panneau"), NEEDS_CAM),
                Item(
                    "Se laisser guider pour viser",
                    "Demande à la voix : Daniel te dit où bouger le téléphone (« Recule un peu ») et prend la photo tout seul quand le texte est entier. " +
                        "« Daniel, vas-y » la prend tout de suite, « Daniel, stop » annule. Utile les mains prises, ou quand tu ne vois pas bien l'écran.",
                    listOf("lis ce texte", "explique-moi ce courrier"), NEEDS_CAM
                ),
                Item(
                    "Trouver un objet",
                    "Balaye doucement la pièce : il cherche pendant une minute et te dit où il voit l'objet.",
                    listOf("où sont mes clés", "aide-moi à trouver mes lunettes"), NEEDS_VISION
                ),
                Item("Respect de la vie privée", "Daniel ne cherche jamais à reconnaître qui sont les personnes qu'il voit."),
            )
        ),
        Section(
            R.drawable.ic_bolt, "Raccourcis et vitesse",
            "Daniel fait tout de suite les demandes courantes, et peut en faire plusieurs à la suite.",
            listOf(
                Item(
                    "Commandes directes",
                    "Les commandes connues (ouvrir une appli, appeler, le son, la lampe…) s'exécutent tout de suite, sans internet ni IA."
                ),
                if (ACTS) Item(
                    "Tâches apprises",
                    "Quand l'IA réussit une tâche, Daniel retient les gestes. La fois suivante, la même phrase est rejouée en quelques secondes, sans réfléchir. " +
                        "Si l'écran a changé, l'IA reprend la main toute seule.",
                    needs = NEEDS_AI
                ) else Item(
                    "Tâches apprises",
                    "Montre une tâche à Daniel une seule fois : il la refait à l'identique en quelques secondes, sans IA. " +
                        "Si un geste ne marche plus, il te le dit et te propose de la lui remontrer.",
                    needs = NEEDS_ACC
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
            R.drawable.ic_smartphone, "Contrôler l'écran",
            "Daniel touche l'écran à ta place.",
            listOf(
                Item("Naviguer", "", listOf("retour", "accueil", "applications récentes", "notifications", "réglages rapides"), NEEDS_ACC),
                Item("Faire défiler", "", listOf("descends", "monte", "glisse vers la gauche", "tout en haut"), NEEDS_ACC),
                Item("Toucher un bouton par son nom", "", listOf("!clique sur Envoyer", "!appuie sur Paramètres"), NEEDS_ACC),
                Item("Numéros sur l'écran", "Daniel met un numéro sur chaque bouton. Dis ensuite le numéro voulu.", listOf("montre les numéros", "!appuie sur 4", "cache les numéros"), NEEDS_ACC),
                Item("Écrire", "Touche d'abord la case où écrire, puis dicte ton texte.", listOf("!écris bonjour à tous", "efface", "valide"), NEEDS_ACC),
                Item("Lire l'écran", "", listOf("lis l'écran", "lis les notifications"), NEEDS_ACC),
                Item("Écran et téléphone", "", listOf("capture d'écran", "verrouille l'écran", "écran partagé"), NEEDS_ACC),
            )
        ),
        Section(
            R.drawable.ic_phone, "Appels et messages",
            "Les contacts sont cherchés sur ton téléphone, rien n'est envoyé ailleurs.",
            listOf(
                Item("Appeler", "", listOf("!appelle Marie", "!appelle le 06…")),
                Item(
                    "Envoyer un SMS",
                    (if (Edition.DIRECT_SMS) "" else "Le message s'ouvre tout écrit dans ton appli de messages, tu n'as plus qu'à toucher « Envoyer ». ") +
                        "Sans le texte, Daniel te demande quoi écrire.",
                    listOf("!envoie un SMS à Paul disant j'arrive")
                ),
                Item("Répondre / raccrocher", "", listOf("!décroche", "!raccroche")),
            )
        ),
        Section(
            R.drawable.ic_eye, "Regarde-moi faire, montre-moi comment",
            "Daniel apprend en te regardant, et t'apprend en te montrant.",
            listOf(
                Item(
                    "Regarde-moi faire",
                    "Dis « regarde-moi faire », fais la tâche une fois normalement, puis « c'est fini ». Daniel retient les gestes, te demande un nom, " +
                        "et refait la tâche quand tu dis ce nom, sans IA. Les mots de passe ne sont jamais retenus. Au doigt : Accueil > $TASKS > Commencer à me regarder.",
                    listOf("regarde-moi faire", "!c'est fini"), NEEDS_ACC
                ),
                Item(
                    "Montre-moi comment",
                    "Daniel entoure l'endroit à toucher et te dit où il est ; c'est toi qui fais le geste, et le suivant s'affiche aussitôt. Dis « suivant » pour passer, « répète » pour réentendre. " +
                        "La consigne se déplace avec le doigt. Il connaît d'avance les demandes les plus courantes, comme ces exemples : elles s'affichent tout de suite, sans IA. " +
                        "Pour les autres, ton IA cherche le chemin la première fois. Au doigt : Accueil > $TASKS.",
                    listOf(
                        "montre-moi comment envoyer un message vocal sur WhatsApp", "montre-moi comment envoyer une photo sur WhatsApp", "montre-moi comment créer un groupe sur WhatsApp",
                        "montre-moi comment ajouter un contact", "montre-moi comment écrire un mail", "montre-moi comment mettre à jour mes applications",
                        "montre-moi comment faire une capture d'écran", "apprends-moi à bloquer un numéro"
                    ), NEEDS_ACC
                ),
            )
        ),
        if (!ACTS) null else Section(
            R.drawable.ic_history, "Missions longues",
            "Confie à Daniel une tâche en plusieurs étapes. Il fait un plan, se sert du téléphone à ta place, note ce qu'il trouve, te demande ton accord avant tout envoi ou suppression, puis relit son travail avant de te rendre compte.",
            listOf(
                Item(
                    "Lancer une mission",
                    "Commence par « occupe-toi de », « mission » ou « prends ton temps pour ». Une demande en plusieurs temps (récapitulatif, tableau, liste) devient aussi une mission.",
                    listOf("occupe-toi de retrouver mes factures du mois et fais-m'en un récapitulatif", "mission : regarde mes mails de la semaine et ajoute les rendez-vous à l'agenda"), NEEDS_AI
                ),
                Item("Suivre et annuler", "Pour savoir où il en est, dis « où en es-tu ». Dis « stop » pour arrêter la mission.", listOf("où en es-tu ?", "!stop")),
                Item(
                    "Journal des missions",
                    "Chaque tâche confiée à l'IA y est inscrite : plan, étapes, informations notées, ce qui a été fait avec ton accord, relecture et compte rendu à copier ou partager. Accueil > Confier une tâche > Journal des missions.",
                    listOf("journal des missions", "qu'est-ce que tu as fait ?")
                ),
            )
        ),
        Section(
            R.drawable.ic_bolt, "Quand… alors…",
            "Des règles qui marchent toutes seules. Dis-les à Daniel, ou écris-les dans « $TASKS ». Il te redit la règle et ne la garde qu'après ton « oui ». Daniel doit être démarré.",
            listOf(
                Item(
                    "Conditions possibles",
                    "Batterie pleine ou sous un seuil, téléphone branché ou débranché, casque ou écouteurs branchés, appareil Bluetooth audio connecté (ta voiture), " +
                        "Wi-Fi connecté ou perdu, message d'un contact, notification d'une appli, tous les jours à une heure fixe.",
                    listOf("quand la batterie est pleine, préviens-moi", "quand Paul m'écrit, lis-moi son message", "quand je branche mon casque, mets de la musique", "tous les jours à 8 heures, dis-moi la date")
                ),
                Item("Les gérer", "Accueil > $TASKS > Mes automatisations (ou Paramètres > Mes automatisations) : mettre en pause ou supprimer. Tu peux aussi y écrire une nouvelle règle.", listOf("mes automatisations")),
            )
        ),
        Section(
            R.drawable.ic_help, "Questions fréquentes",
            "Pose une question sur ton téléphone : l'IA te répond, à voix haute et à l'écran. Sans IA, ou si elle ne répond pas, Daniel a une réponse de secours pour les questions " +
                "les plus courantes. Au doigt : Accueil > $TASKS > Questions fréquentes.",
            listOf(
                Item(
                    "« Comment faire… ? »",
                    "Pose la question avec tes mots. L'IA dit l'essentiel et écrit les étapes ; pour les questions courantes, elle s'appuie sur les aides officielles. Dessous, un bouton pour agir : " +
                        "la page officielle, ton appareil photo, le bon réglage. Quand il connaît le chemin, Daniel propose de te le montrer à l'écran.",
                    listOf(
                        "comment faire une capture d'écran ?", "comment scanner un QR code ?", "comment supprimer un compte Instagram ?", "comment savoir si on m'a bloqué sur WhatsApp ?",
                        "comment modifier un PDF ?", "comment créer une adresse mail ?", "comment partager ma connexion internet ?"
                    )
                ),
                Item(
                    "« À qui est ce numéro ? »",
                    "Daniel lit les premiers chiffres, sur ton téléphone : portable, démarchage, numéro surtaxé et son prix, pays étranger. L'IA t'explique quoi faire, sans recevoir le numéro d'une personne. " +
                        "Personne n'a la liste de tous les noms. Daniel propose de bloquer le numéro, de le signaler ou de le chercher sur Internet.",
                    listOf("à qui est ce numéro ?", "!à qui est le 01 62…")
                ),
                Item(
                    "Appeler sans montrer son numéro",
                    "Ton numéro reste caché pour cet appel seulement. Les secours le voient toujours.",
                    listOf("comment appeler en masqué ?", "!appelle Marie en masqué")
                ),
            )
        ),
        Section(
            R.drawable.ic_shield, "Anti-arnaque et courrier expliqué",
            "Daniel veille sur tes messages et t'explique tes papiers.",
            listOf(
                Item(
                    "Alerte anti-arnaque",
                    "Quand un SMS, un mail ou un message ressemble fort à une arnaque (faux colis, fausse amende, faux conseiller bancaire, « maman, j'ai changé de numéro », lien piégé), " +
                        "Daniel te prévient à voix haute. L'analyse se fait sur le téléphone. Tu peux aussi demander à tout moment, le message affiché à l'écran. " +
                        "Réglage dans Paramètres > Confidentialité et sécurité.",
                    listOf("est-ce que c'est une arnaque ?", "ce lien est fiable ?", "vérifie ce message")
                ),
                Item(
                    "Vérifier un message au doigt",
                    "Accueil > Ce message est-il une arnaque ?, puis colle le message. Plus rapide : depuis tes SMS, tes mails ou une capture d'écran, touche « Partager », puis « Vérifier avec Daniel ». " +
                        "Aucun réglage n'est nécessaire. Daniel dit pourquoi il se méfie, quoi faire, et prépare le signalement au 33700, le service de signalement des SMS indésirables. " +
                        "« Rien reconnu » ne veut pas dire que le message est sûr : au moindre doute, appelle l'organisme.",
                    emptyList()
                ),
                Item(
                    "Trop tard, j'ai cliqué",
                    "Tu as cliqué, payé ou donné un code ? Daniel dit quoi faire, dans l'ordre : ta banque, ton mot de passe, les preuves, puis Info Escroqueries.",
                    listOf("je me suis fait arnaquer", "j'ai donné mon code")
                ),
                Item(
                    "Courrier expliqué",
                    "Montre une lettre papier (impôts, banque, assurance, facture) : Daniel dit qui écrit, ce que ça dit, ce qu'il faut faire et avant quand, puis propose un rappel trois jours avant l'échéance. " +
                        "Au doigt : Accueil > Entretien > Expliquer un courrier. Le bouton « Que faire ? » de la caméra le fait aussi pour un long texte.",
                    listOf("explique-moi ce courrier", "c'est quoi cette lettre ?"), NEEDS_AI
                ),
            )
        ),
        Section(
            R.drawable.ic_health, "Dépannage et réglages à la voix",
            "Dis ce qui ne va pas comme tu le dirais à un proche, ou touche-le dans Accueil > Entretien > Dépannage. Daniel mesure les réglages en cause, te dit ce qu'il a trouvé et ne corrige qu'après ton « oui ».",
            listOf(
                Item(
                    "Le son et les appels",
                    "Mode silencieux, Ne pas déranger, sonnerie trop basse, son parti vers un casque Bluetooth : Daniel le repère et propose de corriger.",
                    listOf("je n'entends pas mes appels", "il n'y a plus de son", "j'entends mal mon correspondant")
                ),
                Item(
                    "Batterie, lenteur, place",
                    "Luminosité forte, écran allumé trop longtemps, économiseur coupé : Daniel le dit, corrige si tu veux, puis montre qui consomme.",
                    listOf("ma batterie se vide trop vite", "pourquoi mon téléphone rame", "mon téléphone est plein")
                ),
                Item(
                    "Notifications, internet, écran, Bluetooth",
                    "Pour une appli qui ne prévient plus, Daniel vérifie Ne pas déranger et la mise en veille par Android (fréquent sur Xiaomi).",
                    listOf("je ne reçois plus les notifications de WhatsApp", "internet ne marche plus", "l'écran s'éteint trop vite", "mon casque ne se connecte pas")
                ),
                Item(
                    "Aller droit au bon réglage",
                    "Une quarantaine de réglages par leur nom, et les pages d'une appli précise.",
                    listOf("ouvre le partage de connexion", "filtre de lumière bleue", "comment agrandir le texte", "notifications de WhatsApp", "autorisations de Maps", "options pour les développeurs")
                ),
            )
        ),
        Section(
            R.drawable.ic_volume, "Son, écran et connexions",
            "Règle le son, la lampe et la luminosité sans chercher dans les menus. Pour le Wi-Fi ou le Bluetooth, Daniel ouvre le bon réglage.",
            listOf(
                Item("Son", "", listOf("monte le son", "baisse le son", "volume à 50", "coupe le son", "remets le son")),
                Item("Modes", "", listOf("mode vibreur", "mode normal", "active ne pas déranger")),
                Item("Lampe et luminosité", "", listOf("allume la lampe", "éteins la lampe", "luminosité à 30", "luminosité automatique")),
                Item("Connexions", "Ouvre le bon réglage directement.", listOf("wifi", "bluetooth", "mode avion", "données mobiles")),
            )
        ),
        Section(
            R.drawable.ic_music, "Musique et vidéos",
            "Mets en pause, passe à la chanson suivante ou demande un morceau, sans toucher l'écran.",
            listOf(
                Item("Contrôler la lecture", "", listOf("pause", "lecture", "chanson suivante", "chanson précédente")),
                Item("Lancer quelque chose", "", listOf("joue Daft Punk", "mets Stromae sur Deezer", "mets la radio", "cherche chats drôles sur YouTube")),
            )
        ),
        Section(
            R.drawable.ic_alarm, "Heure, réveil et infos",
            "Demande l'heure, la date ou la batterie. Daniel règle aussi ton réveil et ton minuteur.",
            listOf(
                Item("Infos", "", listOf("quelle heure est-il", "quel jour sommes-nous", "batterie")),
                Item("Réveil et minuteur", "", listOf("!réveil à 7 heures 30", "!minuteur de 10 minutes", "montre les alarmes")),
            )
        ),
        Section(
            R.drawable.ic_web, "Web, cartes et applis",
            "Ouvre une application, fais une recherche ou demande ton chemin.",
            listOf(
                Item(
                    "Ouvrir une appli", "L'appli installée passe avant le site. Si elle n'est pas là, Daniel ouvre le site et te le dit.",
                    listOf("va sur Facebook", "ouvre WhatsApp", "ouvre ma banque", "ouvre les paramètres", "ouvre l'appareil photo")
                ),
                Item(
                    "Chercher dans une appli",
                    "Dis ce que tu cherches et où. Dans certaines applis (Facebook, Instagram…), Daniel touche la loupe à ta place : il lui faut le contrôle de l'écran.",
                    listOf("cherche vélo sur Leboncoin", "regarde une recette de crêpes sur YouTube")
                ),
                Item(
                    "Mes applications", "La liste de tes applis, avec un bouton « Chercher dedans ». Au doigt : Accueil > Entretien > Mes applications.",
                    listOf("quelles applis sont installées", "est-ce que j'ai Leboncoin", "j'ai quoi comme applis de musique")
                ),
                Item("Chercher", "", listOf("recherche recette de crêpes", "qui est Victor Hugo")),
                Item("Cartes", "", listOf("itinéraire vers la gare", "où est la tour Eiffel")),
            )
        ),
        Section(
            R.drawable.ic_ai, "Le mode IA",
            if (ACTS) "Pour tout le reste, une IA (intelligence artificielle) regarde l'écran et fait les gestes à ta place. Daniel en connaît plusieurs et choisit la bonne."
            else "Pour tout le reste, une IA (intelligence artificielle) répond à tes questions et te montre où toucher : c'est toujours toi qui fais les gestes. Daniel en connaît plusieurs et choisit la bonne.",
            listOf(
                if (ACTS) Item(
                    "Demandes libres",
                    "Exemples : « ouvre Gmail et lis-moi le dernier mail », « réponds à Paul sur WhatsApp que j'arrive », « active le mode sombre ».",
                    needs = NEEDS_AI
                ) else Item(
                    "Questions et demandes libres",
                    "Pose une question (« pourquoi le ciel est bleu ? ») : Daniel te répond. Demande-lui autre chose (« réponds à Paul sur WhatsApp que j'arrive ») : " +
                        "s'il ne sait pas le faire, il te propose de te montrer où toucher, étape par étape.",
                    needs = NEEDS_AI
                ),
                Item(
                    "Mode Automatique (conseillé)",
                    "Ce qui est sensible reste sur le téléphone, avec sa propre IA. Le reste part vers Gemini, gratuit et rapide. " +
                        "Si Gemini est saturé, ton IA payante prend le relais, si tu en as ajouté une. Rien à faire de ton côté."
                ),
                Item(
                    "Données sensibles détectées toutes seules",
                    "Applis de banque, de santé ou de mots de passe, champs de mot de passe, IBAN, numéros de carte, mots comme « code » ou « virement » : " +
                        "Daniel les repère et les traite uniquement avec l'IA du téléphone, même si Gemini est choisi. " +
                        "Tu peux ajouter tes propres applis ou sujets dans Paramètres > Confidentialité et sécurité."
                ),
                Item(
                    "Les autres modes",
                    "IA du téléphone seulement : rien ne part sur internet, mais c'est plus lent. Gemini seulement : rapide et gratuit, le sensible reste quand même sur le téléphone. " +
                        "IA payante d'abord : la plus précise, facturée à l'usage."
                ),
                Item(
                    "IA du téléphone (gratuite, sans internet)",
                    "Se télécharge dans l'appli (Qwen3, environ 330 Mo, ou Gemma 4, environ 2,6 Go, selon ton téléphone). Gemma 4 voit aussi les images. Téléphones 64 bits. " +
                        "Indispensable pour garder le sensible sur le téléphone."
                ),
                Item(
                    "Gemini (gratuit, en ligne)",
                    "Plus rapide et plus intelligent. Clé gratuite, sans carte bancaire, sur Google AI Studio : Daniel te guide pas à pas."
                ),
                Item(
                    "Obtenir ma clé Gemini",
                    "Il faut avoir 18 ans ou plus. Paramètres > Intelligence artificielle > « Obtenir ma clé Gemini gratuite » : ouvre Google AI Studio, connecte-toi avec ton compte Google, " +
                        "touche « Create API key », copie la clé, puis reviens dans Daniel : il te la propose, la vérifie et l'enregistre. " +
                        "La clé reste sur ton téléphone, ne la partage pas."
                ),
                Item(
                    "IA payante (facultative)",
                    "Claude, ChatGPT ou Mistral, pour plus de précision ou en renfort. Il faut une clé (appelée clé API) créée sur le site du fournisseur. Tu paies selon ton usage. " +
                        "Un abonnement Claude Pro ou ChatGPT Plus ne marche pas ici."
                ),
                Item(
                    "Réglages par usage",
                    "Dans Paramètres > Intelligence artificielle > Réglages avancés, choisis une IA différente pour ${if (ACTS) "les actions sur l'écran" else "te montrer où toucher"}, " +
                        "la caméra, le scan vers PDF et les questions. Par défaut, chaque usage suit le mode général."
                ),
                Item(
                    "Prudence",
                    if (ACTS) "Avant un paiement, un achat ou une suppression définitive, Daniel s'arrête et te demande confirmation."
                    else "Quand Daniel refait une tâche que tu lui as montrée, il te demande ton accord avant d'envoyer, de payer ou de supprimer."
                ),
            )
        ),
        Section(
            R.drawable.ic_health, "Santé et rangement du téléphone",
            "Daniel ausculte ton téléphone et propose mieux que les réglages d'origine. Rien n'est supprimé sans ton accord.",
            listOfNotNull(
                Item(
                    "Bilan de santé",
                    "Accueil > Entretien > Bilan de santé. Un score sur 100 et six notes : stockage, mémoire, batterie, sécurité, applis et température. " +
                        "La fiche détaillée montre la place ${if (Edition.ALL_FILES) "prise par type de fichier" else "libre"}, la mémoire, le processeur, la batterie (état, température), " +
                        "la version d'Android et l'âge du correctif de sécurité, l'écran et le réseau.",
                    listOf("santé du téléphone", "analyse mon téléphone", "état du téléphone")
                ),
                if (!Edition.ALL_FILES) Item(
                    "Des conseils pour aller mieux",
                    "Daniel signale ce qui use la batterie, le manque de place et les mises à jour de sécurité en retard. " +
                        "Chaque conseil a son bouton, qui ouvre le bon écran d'Android : c'est toi qui fais le changement."
                ) else Item(
                    "Des conseils pour aller mieux",
                    "Daniel repère les fichiers en double, les gros fichiers oubliés, les vieilles captures et les applis que tu n'ouvres plus. " +
                        "Il signale aussi ce qui use la batterie et les mises à jour de sécurité en retard. " +
                        "Chaque proposition a son bouton : Daniel te montre la liste exacte avant de faire quoi que ce soit."
                ),
                Item(
                    "Accélérer le téléphone",
                    "Accueil > Entretien > Accélérer le téléphone. Les réglages qui rendent ton téléphone plus rapide et qui ménagent la batterie, l'essentiel d'abord. " +
                        "Daniel ne change rien lui-même : chaque bouton ouvre le bon réglage d'Android.",
                    listOf("accélère mon téléphone")
                ),
                if (!Edition.ALL_FILES) Item(
                    "Libérer de la place",
                    "Daniel ouvre l'écran de stockage d'Android, qui montre ce qui prend de la place et ce que tu peux supprimer. Au doigt : Accueil > Entretien > Espace libre.",
                    listOf("mon téléphone est plein", "ce qui prend de la place")
                ) else Item(
                    "Ranger mes fichiers",
                    "Dis ou écris ce que tu veux : Daniel prépare un plan (chaque fichier, sa nouvelle place ou sa suppression, la place gagnée). " +
                        "Tu décoches ce que tu veux garder, puis tu confirmes. Ce qui est supprimé part à la corbeille et peut revenir pendant 30 jours. " +
                        "Les demandes libres sont comprises par l'IA, sans jamais lui montrer tes fichiers.",
                    listOf("range mes captures d'écran par mois", "trouve les gros fichiers", "supprime les doublons de photos")
                ),
                if (!Edition.ALL_FILES) null else Item(
                    "Historique des rangements",
                    "Chaque rangement est noté : quand, quels fichiers, d'où vers où. Tu retrouves ainsi tout ce qui a été déplacé, " +
                        "et tu peux annuler un rangement (toujours avec confirmation).",
                    listOf("historique des rangements", "annule le dernier rangement")
                ),
                if (!Edition.ALL_FILES) null else Item(
                    "Fichiers et espace libre",
                    "Accueil > Entretien > Fichiers et espace libre. Un explorateur clair pour parcourir tes dossiers, voir les tailles et ouvrir tes fichiers, " +
                        "y compris le dossier « Rangé par Daniel ».",
                    listOf("ouvre mes fichiers")
                ),
                Item(
                    "Réponses rapides",
                    "Demande ce que tu veux savoir sur ton téléphone, Daniel répond tout de suite, sans internet.",
                    listOf("combien de stockage libre", "combien de RAM", "quel processeur", "quelle version d'Android")
                ),
                if (!Edition.ALL_FILES) null else Item(
                    "Accès demandés",
                    "Photos et fichiers (pour les doublons et gros fichiers), accès à tous les fichiers (APK et documents, facultatif) et " +
                        "données d'utilisation (applis inutilisées et leur taille). Chacun n'est demandé que lorsque tu touches le bouton qui en a besoin."
                ),
            )
        ),
        Section(
            R.drawable.ic_bookmark, "La mémoire",
            "Tout ce que Daniel a appris (${if (ACTS) "tâches rejouées" else "tâches que tu lui as montrées"}, gestes qu'il t'a montrés et tes raccourcis), et toi qui choisis ce qu'il garde. Paramètres > Mémoire.",
            listOfNotNull(
                Item("Chercher", "Le champ de recherche en haut retrouve une tâche ou un raccourci par un mot (une appli, un contact, une phrase)."),
                Item(
                    "Garder ou oublier",
                    "Le bouton épingle marque un élément « Gardé » : il n'est jamais oublié automatiquement. Coche des éléments puis « Oublier la sélection » pour t'en débarrasser. " +
                        "Daniel demande toujours confirmation avant d'oublier."
                ),
                Item("Oubli automatique", "Tu peux laisser Daniel oublier tout seul ce que tu n'utilises plus depuis longtemps, sauf ce qui est gardé."),
                Item(
                    "Guidage par l'IA",
                    "Dis en une phrase ce qu'il faut garder ou oublier (« oublie tout ce qui concerne WhatsApp ») : Daniel propose un tri, rien ne change avant ta confirmation. " +
                        "Le tri se fait avec l'IA du téléphone si ta mémoire contient des données sensibles, sinon avec Gemini ou ton IA payante selon tes réglages (usage « Questions et réponses »).",
                    needs = NEEDS_AI
                ),
                if (!ACTS) null else Item(
                    "Tâches à valider",
                    "Daniel ne retient que les tâches claires et réussies, et seulement si tu les valides. Après une tâche réussie, il te demande " +
                        "« Je retiens cette tâche pour la refaire plus vite ? » : dis oui ou non. Sinon, la section « À valider » en haut de l'écran Mémoire " +
                        "montre chaque tâche et ses étapes, avec Valider, Refuser ou Tout refuser. Une tâche non validée n'est jamais rejouée et s'oublie au bout de 7 jours."
                ),
                if (!ACTS) null else Item("Apprentissage", "Dans « Réglages de la mémoire », tu peux mettre en pause l'apprentissage automatique des nouvelles tâches."),
            )
        ),
        Section(
            R.drawable.ic_volume, "La voix de Daniel",
            "Choisis comment Daniel te parle. Paramètres > Écoute et voix > « Voix de Daniel ».",
            listOf(
                Item(
                    "Choisir une voix",
                    "La liste montre les voix françaises installées, avec des noms lisibles. Touche une voix pour l'entendre tout de suite, " +
                        "ou le bouton lecture à côté. « Automatique » prend la meilleure voix d'homme disponible."
                ),
                Item("Vitesse de parole", "Le curseur règle la vitesse, de plus lent à plus rapide. Daniel lit un exemple pour que tu compares."),
                Item("Plus de voix", "Un bouton ouvre l'installation de nouvelles voix (moteur de synthèse vocale de Google)."),
                Item(
                    "L'interrompre, puis continuer",
                    "Pendant qu'il lit un long texte, dis « Daniel, stop » : il se tait. « Continue » reprend au début de la phrase. S'il ne t'entend pas, répète plus fort, " +
                        "touche la bulle ou le bouton « Arrêter la lecture ».",
                    listOf("!Daniel, stop", "continue")
                ),
                Item("Le faire répéter ou ralentir", "Il redit sa dernière réponse, ou change de vitesse et la garde.", listOf("répète", "parle plus lentement", "parle plus vite")),
                Item("Répondre à voix haute", "Tu peux couper les réponses parlées : Daniel affiche alors seulement le texte."),
            )
        ),
        Section(
            R.drawable.ic_settings, "L'accueil et les paramètres",
            "Où trouver les choses dans Daniel, et comment revoir l'aide.",
            listOf(
                Item(
                    "L'accueil",
                    "Un champ pour écrire ta demande avec des exemples à toucher, la carte qui t'aide à finir les réglages puis à démarrer Daniel, et les tuiles des fonctionnalités : " +
                        "Parler, Voir et lire (décrire, lire, traduire), $TASKS (${if (ACTS) "missions, " else ""}montre-moi comment, regarde-moi faire, automatisations), " +
                        "Scanner en PDF, Entretien (bilan de santé, accélérer, ${if (Edition.ALL_FILES) "fichiers" else "espace libre"}, internet, mes applications, dépannage, anti-arnaque, courrier) et ce guide."
                ),
                Item(
                    "Les bulles d'aide",
                    "Sur les écrans principaux, des bulles montrent à quoi sert chaque bouton la première fois. Touche « Suivant », ou « Passer » pour les fermer. " +
                        "Pour les revoir : le point d'interrogation en haut de l'écran, ou Paramètres > Aide > « Revoir toutes les aides »."
                ),
                Item(
                    "Écrire à Daniel",
                    "Sur l'accueil, un champ permet d'écrire une demande au lieu de la dire : tout ce qui se dit peut aussi s'écrire, même si Daniel est arrêté ou sans micro. " +
                        "Sa réponse s'affiche en bas de l'écran. S'il te pose une question, touche « Oui » ou « Non », ou réponds par écrit."
                ),
                Item(
                    "Les paramètres",
                    "La roue dentée en haut de l'accueil, ou la tuile « Paramètres » en bas. Un menu court, puis une page par sujet : autorisations, écoute et voix, " +
                        "intelligence artificielle, confidentialité et sécurité, mémoire, automatisations et aide."
                ),
            )
        ),
        Section(
            R.drawable.ic_refresh, "Mises à jour et réglages",
            "Garde Daniel à jour, et arrête l'écoute quand tu veux.",
            listOf(
                Item(
                    "Mises à jour",
                    if (Edition.SELF_UPDATE) "Sur l'accueil, une carte montre la version de Daniel, le bouton pour chercher une mise à jour, celui pour l'installer et les notes de version."
                    else "Le Play Store met Daniel à jour, comme tes autres applis. Sur l'accueil, une carte montre ta version et ouvre la fiche de Daniel dans le Play Store."
                ),
                Item(
                    "Autorisations",
                    "Après chaque mise à jour, Daniel revérifie ses autorisations et t'emmène directement au bon réglage s'il en manque une."
                ),
                Item("Arrêter l'écoute", "", listOf("!arrête d'écouter")),
            )
        ),
    )
}

/**
 * Accès au doigt aux fonctions vocales : chaque phrase ci-dessous est envoyée à Daniel par
 * [VoiceService.typed], comme si elle avait été dite après « Daniel ».
 */
object ScreenAccess {

    /** Un problème courant, tel qu'on le toucherait dans une liste, et la phrase dite à Daniel. */
    data class Trouble(val icon: Int, val title: String, val phrase: String, val tag: String)

    val TROUBLES = listOf(
        Trouble(R.drawable.ic_volume, "Il n'y a plus de son", "il n'y a plus de son", "depannage_son"),
        Trouble(R.drawable.ic_phone, "Je n'entends pas mes appels", "je n'entends pas mes appels", "depannage_appels"),
        Trouble(R.drawable.ic_battery, "Ma batterie se vide trop vite", "ma batterie se vide trop vite", "depannage_batterie"),
        Trouble(R.drawable.ic_bolt, "Mon téléphone est lent", "pourquoi mon téléphone rame", "depannage_lent"),
        Trouble(R.drawable.ic_network, "Internet ne marche plus", "internet ne marche plus", "depannage_internet"),
        Trouble(R.drawable.ic_notifications, "Je ne reçois plus les notifications", "je ne reçois plus les notifications", "depannage_notifications"),
    )

    /** Phrase écrite → commande pour Daniel : sans espaces superflus ni « Daniel » en tête. Null si vide. */
    fun typed(input: String): String? {
        var t = input.trim().replace(Regex("\\s+"), " ")
        t = t.replace(Regex("^(?:ok |dis |hé |he )?daniel\\b[\\s,:.!]*", RegexOption.IGNORE_CASE), "")
        return t.trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Ce que l'utilisateur veut apprendre → « montre-moi comment … ». Accepte « envoyer une photo »,
     * « comment envoyer une photo » ou la phrase complète. Null si vide.
     */
    fun howTo(input: String): String? {
        var t = typed(input) ?: return null
        t = t.replace(Regex("^(?:montre[- ]moi comment|apprends[- ]moi (?:à|a|comment)|comment(?: on fait pour| je fais pour)?)(?:\\s+|$)", RegexOption.IGNORE_CASE), "")
        t = t.trim().trimEnd('?', '.', '!').trim()
        return if (t.isEmpty()) null else "montre-moi comment $t"
    }

}
