# Notes de version

Toutes les évolutions de Daniel, de la plus récente à la plus ancienne.
Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/). Chaque version renvoie au commit qui la publie.

[Télécharger la dernière version](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk) — ou mets à jour directement depuis l'appli (carte en haut de l'accueil).

## [1.14.1] - 2026-12-23

Un Daniel plus clair : une page par besoin, des réglages qui disent ce qui leur manque, une photo qui se cadre à la voix. Et plus rien ne se supprime sans passer par la corbeille.

### Ajouté
- **Cadrage guidé** : demande « lis ce texte », « explique-moi ce courrier » ou « traduis ce menu ». Daniel dit où bouger le téléphone, puis prend la photo tout seul quand le texte est entier. « Daniel, vas-y » la prend tout de suite, « Daniel, stop » annule.
- **Fait avec ton accord** : le journal des missions liste les envois, les paiements et les suppressions que tu as acceptés. Chaque question rappelle de quelle mission elle vient ; sans réponse, Daniel ne fait rien.
- **Confier une tâche** : un champ pour écrire la mission sur place, et une ligne qui dit quelle IA verra tes écrans.
- **Fichiers et espace libre** : la place qui reste, ce qui en prend le plus, et ce que garde la corbeille, avec la date où la place se libère.
- **Clé Gemini en un geste** : « Coller ma clé » l'enregistre et la vérifie. Au retour de Google AI Studio, Daniel propose la clé que tu viens de copier.

### Modifié
- **Paramètres** : un menu court et une page par sujet. Chaque ligne dit où tu en es. Un interrupteur allumé qui ne peut pas encore marcher le dit, avec le bouton qui règle le problème.
- **Bilan de santé, Accélérer le téléphone, Ranger mes fichiers** : trois pages au lieu d'une longue. Le bilan affiche « À surveiller » tant qu'un point important reste ouvert, et une mesure inconnue ne compte plus dans la note.
- **Vérifier un message** : le conseil est plus sûr (« ne rappelle pas ce numéro »), les trois gestes pour partager un SMS sont expliqués, et tu sais ce que le 33700 te répondra.
- **Photos plus fines** : les petites lettres se lisent mieux. La photo est coupée à ce que montre l'écran.
- **Ce qui part en ligne** est dit en clair : ta voix, une photo, le texte d'un courrier ou d'une traduction, et quelle IA le reçoit.
- Textes et boutons plus lisibles : contraste plus fort, textes d'au moins 13 sp.

### Corrigé
- **Nouvelles clés Gemini** : Google leur a donné une autre forme fin mai 2026, et Daniel les refusait.
- **Rangement** : les documents et les APK supprimés vont à la corbeille de Daniel, et l'historique retrouve chaque fichier.
- **Autorisation refusée deux fois** : Android ne pose plus la question, et le bouton « Autoriser » restait sans effet. Daniel ouvre maintenant la page où elle se donne encore.
- **Caméra refusée ou bloquée** : l'écran le dit, propose un bouton, et reprend dès qu'elle est autorisée.
- Une demande faite pendant que la caméra travaille n'est plus ignorée en silence.

### Retiré
- Deux autorisations qui ne servaient à rien (empêcher la mise en veille, modifier les réglages audio).

### Projet
- @C@ tests automatiques dans l'édition complète, @P@ dans l'édition Google Play. Rien n'a encore été essayé sur un vrai téléphone.
- Remarques des sept profils et suite donnée : [docs/RETOURS-UTILISATEURS.md](docs/RETOURS-UTILISATEURS.md). Ces profils sont joués par une IA, ce ne sont pas de vrais utilisateurs.

## [1.14] - 2026-12-22

Tes applis avant les sites, un accord qui dit à qui part le message, et des écrans qui servent dès la première minute.

### Ajouté
- **Tes applis d'abord** : « va sur Facebook », « ouvre Leboncoin » ou un lien ouvrent l'appli installée. Le site ne s'ouvre que si l'appli manque (Daniel le dit) ou si tu le demandes (« va sur le site de… »).
- **Chercher dans une appli** : « cherche vélo sur Leboncoin », « mets Stromae sur Deezer », « navigue vers Lyon avec Waze ».
- **Mes applications** (Entretien) : la liste de ce qui est installé, avec « Chercher dedans ». Daniel la tient à jour à chaque installation ou suppression. À la voix : « est-ce que j'ai Spotify ? », « quelles applis sont installées ? ».
- **Vérifier un message** : colle un SMS ou un mail, ou partage-le avec « Vérifier avec Daniel » (une capture d'écran marche aussi). L'analyse se fait sur le téléphone, sans IA et sans aucune autorisation. Tu peux signaler le SMS au 33700, et « J'ai déjà cliqué ou payé » donne la marche à suivre.
- **Écrire à Daniel sans micro** : les demandes écrites marchent même si Daniel est arrêté ou le micro refusé. Sa réponse s'affiche à l'écran, avec « Oui », « Non » ou un champ pour répondre.
- **Arrêter la mission** : un bouton dans le journal des missions.
- **Dessins** pour expliquer « Montre-moi comment », « Regarde-moi faire », « Quand… alors… » et les écrans encore vides.

### Modifié
- **Un accord plus sûr** : avant d'envoyer, de publier, de payer, de supprimer, d'installer ou d'accorder une autorisation, Daniel demande un « oui » qui nomme le geste et la personne. Ce « oui » ne vaut que pour ce geste. La règle est dans le code de l'appli, pas seulement dans la consigne donnée à l'IA.
- **SMS dicté** : Daniel le relit avant de l'envoyer. Si deux contacts portent le même nom, il demande lequel.
- **Accueil** : trois exemples à essayer sans rien régler, puis une étape à la fois.
- **Voir et lire** : aucune photo n'est prise toute seule depuis l'accueil, et ce qui demande une IA est dit avant.
- **Expliquer un courrier** : un courrier privé ne part vers une IA en ligne qu'après ton « oui », avec les numéros de compte et de dossier cachés.
- **Anti-arnaque** refait : plus de signes reconnus, moins de fausses alertes. Daniel ne dit jamais qu'un message est sûr.
- **Numéros d'urgence** : « appelle les pompiers », « appelle le 15 » affichent le numéro, prêt à composer.
- **Mes automatisations** : l'écran dit quand Daniel est arrêté, car les règles ne marchent que s'il est démarré.

### Corrigé
- Un message ne peut plus partir vers une autre conversation que celle annoncée dans la question.
- Un SMS que le téléphone refuse d'envoyer s'ouvre déjà écrit dans ton appli de messages.
- « Regarde-moi faire » se termine en touchant un bouton, sans parler.
- « Montre-moi comment » attend vraiment ton geste : une publicité qui défile ne compte plus.
- Retour en arrière adapté à Android 16, champs qui ne passent plus sous le clavier, textes relus un par un.

### Projet
- **Deux éditions du même code** : l'édition complète (GitHub, celle-ci) et une édition préparée pour Google Play, où l'IA répond et montre où toucher sans jamais toucher l'écran elle-même. L'édition Google Play n'est pas encore publiée.
- Politique de confidentialité, textes et images de la fiche Google Play : [docs/play](docs/play).
- Deux nouveaux agents : illustrateur et analyste du retour d'expérience.
- 423 tests automatiques dans l'édition complète, 433 dans l'édition Google Play. Rien n'a encore été essayé sur un vrai téléphone.

## [1.13.1] - 2026-12-21

### Corrigé
- Missions : après une question de Daniel, plus aucune action ne part dans la même étape ; sans « oui » clair, l'action est refusée.
- Commande écrite : elle n'est plus perdue si le micro est refusé (le texte reste dans le champ), et une deuxième commande n'écrase plus la première en attente.
- Bulles d'aide : une visite n'est plus marquée vue sans avoir été montrée ; la flèche pointe toujours vers le bon élément.
- Journal des missions : le champ « Nouvelle mission » garde le focus pendant qu'une mission tourne.
- Notifications de fin de mission qui ne se remplacent plus entre elles ; relecture des longues missions avec leurs premières étapes.
- Guidage : un toucher à une position précise et la validation au clavier sont montrés, pas faits à ta place.
- 208 tests.

## [1.13] - 2026-12-21

Daniel travaille seul sur une mission longue, et tout se fait aussi au doigt.

### Ajouté
- **Missions longues** (inspirées des boîtiers IA qui travaillent seuls) : « occupe-toi de… », « mission : … », « prends ton temps pour… », ou une demande en plusieurs temps (récapitulatif, tableau, liste). Daniel fait un plan, avance seul jusqu'à 60 étapes et note ce qu'il trouve. Avant tout envoi, paiement ou suppression, il demande ton accord à voix haute. À la fin, il relit son travail (une reprise si quelque chose manque) et fait un compte rendu, aussi en notification. « Où en es-tu ? » donne l'avancement, « stop » annule.
- **Journal des missions** : chaque tâche confiée à l'IA, avec son plan, les étapes horodatées, les notes, la relecture et le compte rendu à copier ou partager. Le champ « Nouvelle mission » la lance au doigt. À la voix : « journal des missions », « qu'est-ce que tu as fait ? ».
- **Écrire à Daniel** : un champ sur l'accueil. Toute commande vocale peut s'écrire, y compris la réponse à une question de Daniel.
- **Confier une tâche** : nouvel écran qui réunit les missions, « Montre-moi comment », « Regarde-moi faire » et les automatisations.
- **Entretien** : « Dépannage » (les problèmes courants, au doigt), « Est-ce une arnaque ? » (colle un message, l'analyse se fait sur le téléphone) et « Expliquer un courrier papier ».
- **Bulles d'aide** : une courte visite guidée sur l'accueil, Confier une tâche, Entretien, le Journal des missions, la caméra et les Paramètres, une seule fois chacune. Le point d'interrogation « Revoir l'aide » la relance ; Paramètres > Revoir toutes les aides les remet toutes ; à la voix, « revoir l'aide ».

### Modifié
- **Accueil à 6 tuiles** : Parler, Voir et lire (Traduire y est fusionné), Confier une tâche, Scanner, Entretien, Guide.
- **Présentation pour tout public** : titres en mots simples, textes plus grands et plus contrastés, boutons d'au moins 48 dp.

### Corrigé
- **Traduction photo** : les longs textes ne sont plus coupés à 4000 caractères ; les blocs sont lus dans le bon ordre ; les tirets des mots composés sont gardés ; lecture du texte plus rapide ; la photo figée disparaît après une annulation.
- **Automatisations** : le nom de l'expéditeur est bien reconnu, chaque règle a un identifiant unique, et les règles casque ou Bluetooth ne se redéclenchent plus au redémarrage.
- **Anti-arnaque** : un lien sosie est détecté même placé à côté d'un lien officiel.
- **Montre-moi comment** : Daniel n'envoie jamais de SMS et n'appelle jamais à ta place pendant le guidage.

### Projet
- Nouvel agent de l'équipe : designer pédagogique (bulles d'aide et présentation tout public).
- 199 tests automatiques.

## [1.12] - 2026-12-21

### Ajouté
- **Regarde-moi faire** : « regarde-moi faire », tu fais la tâche une fois, puis « c'est fini ». Daniel résume les gestes, te demande un nom et la refait sans IA quand tu dis ce nom. Les mots de passe ne sont jamais retenus ; arrêt automatique après 5 minutes.
- **Montre-moi comment** : « montre-moi comment envoyer une photo sur WhatsApp ». Daniel trouve chaque étape, entoure l'endroit à toucher et explique ; tu fais le geste, il passe à la suite. Un réglage connu s'ouvre toujours directement.

### Projet
- 174 tests automatiques.

## [1.11] - 2026-12-21

### Ajouté
- **Quand… alors…** : des automatisations créées à la voix. Conditions : batterie pleine ou sous un seuil, téléphone branché ou débranché, casque ou écouteurs, appareil Bluetooth audio (la voiture), Wi-Fi connecté ou perdu, message d'un contact, notification d'une appli, tous les jours à une heure fixe. Action : « préviens-moi », « lis-moi son message » ou n'importe quelle commande, même enchaînée. Daniel redit la règle et ne l'enregistre qu'après ton oui.
- Écran « Mes automatisations » (Paramètres > Mémoire, ou « mes automatisations ») pour les mettre en pause ou les supprimer.

### Projet
- 173 tests automatiques.

## [1.10] - 2026-12-21

Daniel veille sur tes messages et t'explique tes papiers.

### Ajouté
- **Alerte anti-arnaque** : un SMS, un mail ou un message reçu qui ressemble fort à une arnaque (faux colis, fausse amende, faux conseiller bancaire, « maman, j'ai changé de numéro », lien raccourci ou adresse qui imite un organisme officiel) est signalé à voix haute, avec la raison. Analyse sur le téléphone. Réglage dans Paramètres > Écoute et voix.
- **Vérification à la demande** : « est-ce que c'est une arnaque ? », « ce lien est fiable ? », « vérifie ce message » sur ce qui est affiché ; avec une IA, son avis s'ajoute aux règles. Pour un appel, Daniel rappelle les bons réflexes.
- **Courrier expliqué** : « explique-moi ce courrier ». Qui écrit, ce que ça dit, ce qu'il faut faire, avant quand, le montant, puis un rappel proposé trois jours avant l'échéance. Le bouton Agir le fait aussi pour un long texte.

### Projet
- 170 tests automatiques.

## [1.9.2] - 2026-12-21

La traduction par caméra est refaite en mode photo.

### Modifié
- **Traduire en photo** : vise un menu, un panneau, une notice ou un document et touche Traduire (ou dis « traduis ce menu »). Daniel lit tout le texte dans l'ordre et l'affiche proprement en français, par paragraphes, avec la photo en fond. Boutons Lire, Original, Copier et Partager. Une date ou une échéance dans le texte : Daniel propose de l'ajouter à l'agenda. Traduction plus naturelle avec une IA, hors ligne sans IA.
- Tuile d'accueil « Traduire » à la place de « Visionneuse ». La visionneuse garde les codes QR, le scan en PDF et la loupe (pause, lampe, zoom).

### Retiré
- Traduction en direct posée sur l'image, jugée brouillonne.

### Projet
- 164 tests automatiques.

## [1.9.1] - 2026-12-21

Retours de test : Daniel ouvre plus de réglages, ne part plus sur internet sans raison, et attend « Daniel » après le démarrage.

### Modifié
- **« Démarrer Daniel »** ne déclenche plus l'écoute tout de suite : Daniel attend d'entendre « Daniel ». Pour parler sans le nommer, touche la bulle ou la tuile « Parler à Daniel ».
- **Recherche internet seulement si tu la demandes** : « recherche sur internet… », « cherche recette de crêpes » ouvrent le navigateur. « Cherche le DNS privé », « cherche les photos de mon chien » ou « recherche le message de Paul » restent des actions sur le téléphone. « Qui est Victor Hugo ? » obtient une réponse à voix haute (avec une IA), et « c'est quoi ça ? » ouvre la caméra pour regarder.
- **Entretien** : noms plus clairs, « Bilan de santé », « Accélérer le téléphone », « Fichiers et espace libre », « Tester internet ».

### Ajouté
- Nouveaux réglages à la voix : **DNS privé** (Daniel va jusqu'au bon écran, y compris sur Xiaomi), affichage par-dessus les autres applis, accès aux notifications, applis inconnues, assistant et saisie vocale, impression, vibrations, économiseur de données.
- **Réglage inconnu** : au lieu de ne rien faire, Daniel ouvre les Paramètres et va le chercher avec l'IA ; sans IA, il te dit quoi taper dans la loupe.

### Corrigé
- **Bulle** : une bulle masquée ne réapparaît plus quand Daniel la recrée, et son visage ne s'anime plus de plus en plus vite.
- **Voir puis agir** : un événement sur une journée entière finit le lendemain au lieu de deux heures après minuit.
- **Confidentialité** : le texte d'une boîte ou notice de médicament (dosage, comprimés, posologie) reste traité sur le téléphone.
- **Dossiers vides** : un échec de lecture du stockage n'est plus annoncé comme « stockage propre » ; après la suppression, le bouton disparaît ; les étapes suivantes d'une demande en plusieurs temps sont proposées.
- **Dépannage** : Daniel ne dit plus « Voici… » si l'écran de réglage n'a pas pu s'ouvrir ; la luminosité automatique demande l'autorisation si besoin ; « réglages de la taille du texte » ouvre le bon conseil.

### Projet
- 165 tests automatiques.

## [1.9] - 2026-12-21

Daniel dépanne le téléphone à la voix.

### Ajouté
- **Dépannage à la voix** : dis ce qui ne va pas (« je n'entends pas mes appels », « il n'y a plus de son », « ma batterie se vide trop vite », « je ne reçois plus les notifications de WhatsApp », « l'écran s'éteint trop vite », « mon casque ne se connecte pas »). Daniel mesure les réglages en cause (mode silencieux, Ne pas déranger, volumes, son parti en Bluetooth, luminosité, mise en veille, économiseur, mise en veille de l'appli par Android), dit ce qu'il a trouvé et demande « Je corrige ? ». Rien ne change sans ton oui.
- « Pourquoi mon téléphone rame », « mon téléphone est plein » et « internet ne marche plus » ouvrent directement l'optimisation, l'analyse du stockage ou le test de connexion.
- **Accès direct aux réglages** : une quarantaine de réglages par leur nom (partage de connexion, VPN, économiseur, consommation de données, filtre de lumière bleue, thème sombre, taille du texte, applications par défaut, diffusion de l'écran, mise à jour du système, options pour les développeurs…), y compris « comment agrandir le texte ». Pages d'une appli précise : « notifications de WhatsApp », « autorisations de Maps », « batterie de Snapchat ».
- Nouvelle section « Dépannage et réglages à la voix » dans le guide.

### Projet
- 163 tests automatiques.

## [1.8.6] - 2026-12-21

### Corrigé
- **« Supprime les dossiers vides »** montrait les plus gros fichiers. Daniel cherche maintenant les vrais **dossiers vides** (aucun fichier dedans, même dans les sous-dossiers), les liste, puis les supprime après confirmation. Les dossiers d'Android (Android, DCIM, Download, Pictures…) et les dossiers cachés ne sont jamais touchés, et un dossier où un fichier est apparu entre-temps est gardé.
- Quand une demande de rangement porte sur quelque chose que Daniel ne sait pas faire, l'IA le dit au lieu de montrer une liste sans rapport.

## [1.8.5] - 2026-12-21

Daniel voit puis agit, et son visage passe dans la bulle.

### Ajouté
- **Voir puis agir** : sur une affiche, une invitation, une carte de visite, une facture ou une boîte de médicament, Daniel propose l'action suivante (ajouter à l'agenda, créer le contact, mettre un rappel). Si tu dis oui (à la voix ou avec le bouton), il ouvre l'agenda ou les contacts **préremplis** : tu vérifies et tu enregistres. Proposé aussi après une description. Commandes : « agis », « ajoute ça à mon agenda », « enregistre ce contact ». Sans IA, des règles locales reconnaissent les coordonnées et les dates.
- **Visage dans la bulle** : regard calme, écoute (la bouche suit ta voix), réflexion, parole, pause.
- **Les yeux de Daniel** : écran caméra arrière plein écran avec Décrire, Agir et Lire. Tuile « Décrire » sur l'accueil.

### Retiré
- **Écran visage** plein écran (caméra avant, suivi du visage), tuile « Visage », raccourci « Visage » de l'icône et commande « montre-toi ». Bibliothèque de détection de visage retirée.

### Projet
- 154 tests automatiques.

## [1.8.4] - 2026-12-21

Les commandes au regard sont retirées : la caméra avant ne les reconnaissait pas assez bien.

### Retiré
- **3 clins d'œil de l'œil droit** pour faire écouter Daniel.
- **Clavier des yeux** (5 clignements, pointeur à la tête, contacts au regard), **lecture mains libres**, **oui ou non** et **pause** par clignement.
- Option « Commande par les yeux et la tête » des paramètres et autorisation de service caméra au premier plan.

### Ajouté
- **Sans parler ni toucher** : Daniel guide vers les **contacteurs caméra** d'Android (sourire, sourcils, bouche), plus fiables. Dis « contacteurs caméra », ou utilise le bouton dans les paramètres.

### Inchangé
- Le visage te suit toujours des yeux, sourit et s'endort : c'est seulement de l'animation.

### Projet
- 157 tests automatiques (les tests des clignements sont retirés avec la fonction).

## [1.8.3] - 2026-12-21

Daniel se recentre sur ce qu'il fait mieux que le téléphone : voir, comprendre et agir à ta place. L'accueil est plus simple.

### Ajouté
- **Entretien** (tuile de l'accueil) : un seul point d'entrée pour la santé du téléphone, le rendre plus rapide, les fichiers et la connexion.
- **Rangement : l'IA analyse toute la demande**, même complexe (plusieurs actions, exceptions, dates, tailles, extensions, dossier). Exemple : « range mes photos de 2024 par mois sauf celles de WhatsApp, puis supprime les PDF de plus d'un an ». Daniel affiche ce qu'il a compris, range d'abord, puis propose la suppression comme étape suivante, chacune confirmée à part. S'il a un doute, il pose une question. L'IA ne voit que des chiffres, jamais tes noms de fichiers.

### Modifié
- **Accueil allégé** : Parler, Visage, Visionneuse, Scanner en PDF, Entretien, Guide et Paramètres. La Mémoire est dans Paramètres.
- **Optimiser** : l'essentiel d'abord (8 points au maximum, ceux qui rapportent le plus), les autres sur demande.
- **État de la connexion** (ancien « Mon internet marche ? ») : formulations plus professionnelles, bouton « Tester la connexion ».

### Retiré
- Tuile « QR codes » de l'accueil et raccourci QR du visage (l'appareil photo le fait déjà). « scanne le QR code » et le bouton QR de la visionneuse restent.
- Bouton « Copier » de la visionneuse (Google Lens le fait déjà).

### Projet
- 188 tests automatiques.

## [1.8.2] - 2026-12-21

Daniel gère tes fichiers et ton réseau, optimise ton téléphone sans risque, et se commande mieux au regard.

### Ajouté
- **Mes fichiers** (tuile de l'accueil) : explorateur clair (dossiers, tailles, recherche, tri, ouverture, partage). Supprimer met toujours à la **corbeille pendant 30 jours** (corbeille d'Android pour les photos, vidéos et audios sur Android 11 et plus, sinon « Corbeille de Daniel ») ; la suppression définitive se fait uniquement depuis l'onglet Corbeille, après confirmation.
- **Historique des rangements** : quand, quels fichiers, d'où vers où, avec **annulation** d'un rangement (après confirmation). Commandes : « historique des rangements », « annule le dernier rangement », « ouvre mes fichiers ».
- Les rangements vont dans des dossiers **« Rangé par Daniel »** (dans Pictures, Movies, Music et Documents), faciles à retrouver.
- **Optimiser le système et le matériel** (Santé du téléphone) : 34 points (batterie et écran, performances, stockage, température et charge, réseau et capteurs, notifications, outils du fabricant, mises à jour), chacun avec un état (Bon, À améliorer, Non mesurable), **triés par gain estimé**. « **Sans risque** » : réglage ordinaire et réversible. « **Avancé** » : passe par les options pour les développeurs. Daniel ne change aucun réglage lui-même : le bouton ouvre l'écran exact d'Android.
- **Gestionnaire de réseau** (tuile « Réseau ») : « **Mon internet marche ?** » en un toucher, test de débit (avec avertissement sur données mobiles), latence et DNS, données consommées par appli, Wi-Fi à proximité, raccourcis vers les réglages utiles.
- **Outil Copier** de la visionneuse : l'image est figée et tout le texte s'affiche ; tu choisis le texte d'origine ou la traduction.
- **3 clins d'œil de l'œil droit** (en moins de 3 secondes) sur l'écran du visage : Daniel t'écoute. Remplace le regard d'une seconde, qui se déclenchait trop facilement.
- **Clavier au regard** : page **Contacts** pour appeler ou écrire un message (appel avec 3 secondes pour annuler), bouton **« Envoyer à Daniel »** qui exécute la phrase comme une commande.
- **Description approfondie** : une réponse rapide, puis une identification précise (œuvre, monument, produit, plante…) avec recherche sur le web et références marquées « vérifiée » ou « probable ». Si l'image paraît sensible (carte bancaire, RIB, ordonnance), rien ne part sur internet.
- **Guide de la clé Gemini** dans Paramètres › Intelligence artificielle : étapes pas à pas, bouton « Ouvrir Google AI Studio », boutons **« Coller la clé »** et **« Tester la clé »**.

### Amélioré
- **Traduction en direct** : texte toujours à l'endroit, une seule langue affichée à la fois, plus aucun chevauchement des blocs.
- **Clavier au regard** plus rapide : pointeur aimanté à la touche la plus proche, appui par maintien de 1,2 seconde (durée réglable) ou clignement franc, mots appris au fil de l'usage.
- **Mémoire** : seules les tâches claires et réussies sont gardées, et seulement si tu les valides (question après la tâche ou section « À valider » de l'écran Mémoire). Une tâche non validée n'est jamais rejouée et s'oublie au bout de 7 jours.
- **Description sur l'écran du visage** : le texte défile jusqu'à la fin, plus rien n'est coupé.
- **Téléphone plus mis à jour par le fabricant** : Daniel le dit honnêtement et guide pas à pas vers les gestes qui protègent quand même (mise à jour système Google Play, Play Protect, applis, Chrome et WebView, sources inconnues, verrouillage, analyse Xiaomi). Les étapes faites sont mémorisées.

### Corrigé
- Arrêt de l'appli en quittant le scan des réseaux Wi-Fi dans les 4 secondes (QA-12).
- Erreurs de compilation stricte (lint) sur Android 9 dans la partie réseau (QA-13).
- La description de la caméra vérifie le sensible avant tout envoi en ligne (QA-14).
- Rotation de l'écran pendant un test de débit : le test n'est plus annulé (QA-15).
- Le Wi-Fi 802.11ad est affiché « WiGig (60 GHz) » et non plus « Wi-Fi 6 » (QA-16).

### Projet
- 187 tests automatiques.

## [1.8.1] - 2026-12-21

Version de fiabilité : corrections et améliorations issues des retours du panel de testeurs.

### Corrigé
- **Détection du sensible plus juste** : « diagnostic du téléphone » n'est plus classé santé, les numéros de carte sont vérifiés par la clé de Luhn, les ISBN et codes-barres sont ignorés.
- **Santé du téléphone** : la suppression de fichiers annonce le vrai résultat.
- Plantage possible à la fermeture du tableau de bord.
- **Mises à jour** : installation sans figer l'écran, avec un message clair en cas d'erreur.
- « Coupe le son » n'est plus annulé à l'écoute suivante.
- **Scan PDF** : nom de l'IA et emplacement du PDF justes pendant le scan.
- Mots de passe de signature retirés du dépôt.

### Amélioré
- **Guide à jour** : IA mixte, mémoire, voix, raccourcis du visage.
- **Modes d'IA expliqués en une ligne**, avec « En savoir plus ».
- **Bouton d'écoute pour chaque voix** dans le choix de la voix.
- Tutoiement partout sur l'écran du visage.
- L'IA utilisée est indiquée pour la mémoire et le rangement.

### Projet
- Équipe d'agents : chef de projet, ingénieur qualité et panel de 7 testeurs utilisateurs.
- 86 tests automatiques, dont un téléphone simulé.

## [1.8] - 2026-12-21

Daniel devient le copilote de ton téléphone : IA mixte, santé du téléphone, mémoire sélective et beaucoup plus de réactivité.

### Ajouté
- **IA mixte**, mode **Automatique** par défaut : Daniel détecte tout seul ce qui est sensible (applis de banque, de santé ou de mots de passe, champs de mot de passe, numéros IBAN et de carte, mots-clés comme « code » ou « virement », liste perso) et le confie uniquement à l'IA locale, sur le téléphone. Le reste passe par Gemini gratuit, avec l'IA payante en renfort si Gemini est saturé, et l'IA locale en dernier recours.
- Autres modes : **Local seulement**, **Gemini seulement**, **IA payante d'abord**, et un réglage par usage (actions sur l'écran, caméra, scan PDF, questions).
- **IA payantes** facultatives : Claude (clé API Anthropic, l'abonnement Claude Pro ne fonctionne pas), OpenAI et Mistral, avec le modèle au choix.
- **Bascule en cours de tâche** : si l'écran devient sensible, Daniel continue avec l'IA locale, ou s'arrête plutôt que d'envoyer quoi que ce soit sur internet.
- **Santé du téléphone** : tableau de bord avec score sur 100, stockage, RAM, processeur, GPU, batterie, système, applis, température, écran et réseau. Optimisations proposées et classées (vieux APK, doublons, gros fichiers, vieilles captures, applis inutilisées, caches, batterie, position, correctif de sécurité, redémarrage, animations).
- **Ranger mon stockage**, uniquement à la demande : Daniel prépare un plan, tu décoches ce que tu veux garder, rien ne bouge sans ta confirmation.
- Nouvelles commandes vocales : « santé du téléphone », « analyse mon téléphone », « combien de stockage libre », « combien de RAM », « quel processeur », « quelle version d'Android », « range mes captures d'écran par mois », « trouve les gros fichiers », « supprime les doublons de photos ».
- **Mémoire sélective** : recherche dans les tâches apprises et les raccourcis, épingler pour garder, oublier un ou plusieurs éléments, oubli automatique après 30, 90 ou 180 jours, apprentissage automatique à couper.
- **Guidage de la mémoire par l'IA** : une phrase (« oublie tout ce qui concerne WhatsApp »), Daniel propose un tri, rien ne change avant ta confirmation.
- **Choix de la voix et de la vitesse** (Paramètres › Voix de Daniel).
- **Raccourcis sur l'écran du visage** : visionneuse, PDF, QR, décrire, lire, clavier des yeux, santé, paramètres, guide.
- **Visionneuse** : temps restant du téléchargement de la langue affiché clairement la première fois, bouton Stop pendant la lecture à voix haute.

### Amélioré
- **Deux interfaces** : un accueil avec les fonctionnalités en tuiles, et une page **Paramètres** à part (autorisations, écoute et voix, IA, mémoire, historique), avec des statuts clairs « Autorisé / À autoriser ».
- **Réactivité** : réponse au mot « Daniel » quasi immédiate (vibration, écoute directe), la tâche commence tout de suite, relance rapide en cas de mauvaise compréhension (« Pardon, répète ? »).
- **Voix masculine naturelle** choisie automatiquement, phrases plus fluides.
- **5 clignements** ouvrent le clavier des yeux même sans activer l'option, avec un compteur de clignements à l'écran.
- **Traduction en direct stable** : elle ne clignote plus quand la caméra reste fixe.
- **Scan PDF plus rapide** : les pages sont analysées en parallèle.
- **Scan PDF complet** : rien n'est oublié, titre compris ; le résultat est contrôlé avec le texte lu, et les mots mal lus sont corrigés.
- Nouvelle définition de Daniel partout : « Le copilote de ton téléphone : il écoute, voit, agit et veille sur ton Android. »

### Corrigé
- Visionneuse : tous les boutons restent visibles, en portrait comme en paysage.
- Traduction correcte après une rotation de l'écran.

## [1.7] - 2026-12-20

### Ajouté
- **Visionneuse caméra** : bouton « Visionneuse : traduire, scanner en PDF, QR codes » sur l'écran principal.
- **Traduction en direct** : le texte filmé (panneau, menu, notice) apparaît en français à la place du texte d'origine, sur l'image. Hors ligne après un premier téléchargement par langue (environ 30 Mo) ; alphabets latin, chinois, japonais, coréen et devanagari. Boutons Pause, Lire et Copier.
- **Scanner en PDF organisé** (tableau de cours, pages, feuilles) : pages redressées et nettoyées, texte lu, mise en forme par l'IA (Gemma 4 ou Gemini, sinon mise en forme simple), PDF enregistré dans Téléchargements › Daniel, à ouvrir ou partager.
- **QR codes et codes-barres** : ouvrir un lien, appeler un numéro, récupérer le mot de passe Wi-Fi.
- **Lampe, zoom et mise au point** dans la visionneuse.
- Nouvelles commandes vocales : « traduis ce que je vois », « ouvre la visionneuse », « scanne ce tableau en PDF », « fais un PDF », « scanne le QR code ».

### Amélioré
- Nouvelle définition de Daniel partout (appli, guide, GitHub) : « L'assistant Android qui écoute, voit et agit pour toi. »

## [1.6] - 2026-12-20

### Ajouté
- **Commande par les yeux et la tête** : option dans les réglages (« Commande par les yeux et la tête »), désactivée par défaut. Les images de la caméra avant sont analysées sur le téléphone, rien n'est enregistré ni envoyé.
- **Clavier discret** : 5 clignements rapides sur l'écran du visage l'ouvrent ; on vise les touches en bougeant légèrement la tête (2 secondes ou un clignement long pour appuyer), avec mots proposés et phrases rapides (Oui, Non, J'arrive…).
- **Lecture mains libres** dans toutes les applis : clin d'œil droit pour descendre, gauche pour remonter, deux clignements longs pour arrêter.
- **Oui / non et pause** par clignements longs sur l'écran du visage.
- Nouvelles commandes vocales : « ouvre le clavier des yeux », « lecture mains libres », « arrête la lecture mains libres ».

### Amélioré
- Plus aucun émoji : de vraies icônes dans l'appli et sur GitHub.
- Exemple de numéro de téléphone raccourci (« appelle le 06… »).

## [1.5] - 2026-12-20

### Amélioré
- « Démarrer Daniel » suffit : Daniel démarre et t'écoute tout de suite, plus besoin de toucher la bulle.
- Un seul bouton « Démarrer Daniel » à l'écran.
- Les notes de mise à jour s'affichent en entier, avec un bouton « Toutes les notes de version ».

## [1.4] — 2026-12-20

Le visage futuriste, un regard qui te suit vraiment, et beaucoup plus de vitesse.

### Ajouté
- **Nouveau visage holographique** : visière, orbites lumineuses, sol en perspective.
- **Carte des étapes** : Daniel écrit ce qu'il fait (« J'ouvre WhatsApp », « Je touche Paul »…) avec le **temps restant estimé**, aussi affiché dans la bulle.
- **Raccourcis personnels** : « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe », « liste mes raccourcis », « supprime le raccourci… ».
- **Enchaînements** avec « puis » / « ensuite » : « ouvre YouTube puis monte le son ».
- **« refais »** / « encore une fois » pour répéter la dernière commande.
- **Guide « Tout ce que Daniel sait faire »** : toutes les fonctions expliquées, avec recherche et exemples à essayer d'un toucher.
- **Raccourcis sur l'icône** (appui long) : Parler, Visage, Décrire.
- Bouton **« Empêcher qu'Android l'arrête »** : démarrage automatique et batterie sans restriction.

### Amélioré
- **Le regard suit vraiment** : pupilles et parallaxe de la tête, détecteur de secours sur les téléphones sans ML Kit, pastille « Je te vois ».
- **Vitesse** : Daniel attend que l'écran soit prêt au lieu de délais fixes ; les **tâches apprises sont rejouées sans IA** ; réflexion minimale pour Gemini ; moins de captures d'écran.
- **Mises à jour** : version, recherche et installation sont réunies en haut de l'écran principal.

### Corrigé
- Le bouton d'accessibilité essaie plusieurs écrans pour trouver le bon réglage (Xiaomi / MIUI).

## [1.3] — 2026-12-20

Daniel a un visage et des yeux.

### Ajouté
- **Écran du visage vivant**.
- **Caméra avant** : Daniel te suit du regard, réagit quand tu souris, et t'écoute quand tu le regardes (sans dire « Daniel »).
- **Caméra arrière** : décrire ce qu'il voit, lire un texte à voix haute sans internet, trouver un objet.
- Nouvelles commandes : « montre-toi », « qu'est-ce que tu vois », « lis ce texte », « où sont mes clés ».

## [1.2] — 2026-12-20

Une installation guidée, et des réglages qui restent en place.

### Ajouté
- **Carte de configuration guidée** : une seule chose à la fois, expliquée, avec un bouton qui ouvre exactement le bon réglage.
- **Autorisations revérifiées après chaque mise à jour**, avec une notification s'il en manque une.
- **Redémarrage automatique** de Daniel après une mise à jour.

### Amélioré
- Écran principal simplifié.

## [1.1] — 2026-12-20

Le mot « Daniel » écouté hors ligne.

### Ajouté
- **Mot d'activation hors ligne** (Vosk) : plus de bips à répétition.
- « **Daniel, <commande>** » d'une seule traite, avec une petite vibration.
- **Mises à jour dans l'appli**.
- **Identité visuelle** : logo, emblème, illustration.

### Amélioré
- APK plus léger.

## [1.0] — 2026-12-20

Première version.

### Ajouté
- Contrôle du téléphone à la voix grâce au service d'accessibilité.
- Commandes en français.
- Bulle flottante et tuile des réglages rapides.
- IA locale et Gemini (facultatif) pour les demandes libres.

[1.8.2]: https://github.com/roginsquat290/daniel-voice/commit/a42cb4a
[1.8.1]: https://github.com/roginsquat290/daniel-voice/commit/ebe6459
[1.8]: https://github.com/roginsquat290/daniel-voice/commit/97cd8c7
[1.7]: https://github.com/roginsquat290/daniel-voice/commit/ebe6459
[1.6]: https://github.com/roginsquat290/daniel-voice/commit/90ce37c
[1.5]: https://github.com/roginsquat290/daniel-voice/commit/7d3c61d
[1.4]: https://github.com/roginsquat290/daniel-voice/commit/1697919
[1.3]: https://github.com/roginsquat290/daniel-voice/commit/3fbd8c1
[1.2]: https://github.com/roginsquat290/daniel-voice/commit/32df921
[1.1]: https://github.com/roginsquat290/daniel-voice/commit/52887ba
[1.0]: https://github.com/roginsquat290/daniel-voice/commit/ebe6459
