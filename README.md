<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="brand/daniel-logo-sombre.png">
  <img src="brand/daniel-logo.png" alt="Daniel" width="420">
</picture>

### Le copilote de ton téléphone : il écoute, voit, agit et veille sur ton Android.

Daniel est le copilote de ton téléphone. Tu parles ou tu écris, il fait les choses à ta place dans les applis que tu as installées, et il te demande un « oui » avant d'envoyer, de payer ou de supprimer. Il vérifie si un message est une arnaque, et peut mener seul une mission longue jusqu'au compte rendu. Sa caméra lit, traduit ce que tu prends en photo et transforme un tableau en PDF propre. Il analyse la santé de ton téléphone, range tes fichiers, vérifie ton internet et propose de l'optimiser, sans rien toucher sans ton accord. Son IA mixte garde le sensible sur le téléphone et utilise le cloud pour le reste.

![Version 1.14.1](https://img.shields.io/badge/version-1.14.1-5B5BF7)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-22D3EE?logo=android&logoColor=white)
![Langue : français](https://img.shields.io/badge/langue-fran%C3%A7ais-0E1133)

[![Télécharger Daniel](https://img.shields.io/badge/T%C3%A9l%C3%A9charger%20Daniel-APK%201.14.1-5B5BF7?style=for-the-badge&logo=android&logoColor=white)](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk)

**[Télécharger Daniel (APK)](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk)** · [Installation](#installation) · [Ce que Daniel sait faire](#ce-que-daniel-sait-faire) · [IA mixte](#ia-mixte--locale-gemini-et-ia-payantes) · [Clé Gemini gratuite](#obtenir-une-clé-gemini-gratuite) · [FAQ](#faq--dépannage) · [Notes de version](CHANGELOG.md)


</div>

---

## Sommaire

- [Ce que Daniel sait faire](#ce-que-daniel-sait-faire)
  - [Parler à Daniel](#parler-à-daniel)
  - [Le visage dans la bulle](#le-visage-dans-la-bulle)
  - [Tes applis avant les sites](#tes-applis-avant-les-sites)
  - [Un « oui » avant ce qui compte](#un--oui--avant-ce-qui-compte)
  - [Sans parler ni toucher](#sans-parler-ni-toucher)
  - [Les yeux de Daniel (caméra arrière)](#les-yeux-de-daniel-caméra-arrière)
  - [Missions longues et journal des missions](#missions-longues-et-journal-des-missions)
  - [Tout au doigt et bulles d'aide](#tout-au-doigt-et-bulles-daide)
  - [Regarde-moi faire, montre-moi comment](#regarde-moi-faire-montre-moi-comment)
  - [Quand… alors…](#quand-alors)
  - [Anti-arnaque et courrier expliqué](#anti-arnaque-et-courrier-expliqué)
  - [Dépannage et réglages à la voix](#dépannage-et-réglages-à-la-voix)
  - [La visionneuse](#la-visionneuse)
  - [Bilan de santé du téléphone](#bilan-de-santé-du-téléphone)
    - [Accélérer le téléphone](#accélérer-le-téléphone)
    - [Ranger mes fichiers](#ranger-mes-fichiers)
  - [Fichiers et espace libre](#fichiers-et-espace-libre)
  - [Tester internet](#tester-internet)
  - [Mémoire et tâches apprises](#mémoire-et-tâches-apprises)
  - [Contrôler l'écran (accessibilité)](#contrôler-lécran-accessibilité)
- [Installation](#installation)
- [Accueil et paramètres](#accueil-et-paramètres)
- [Mises à jour](#mises-à-jour)
- [Premiers pas](#premiers-pas)
- [IA mixte : locale, Gemini et IA payantes](#ia-mixte--locale-gemini-et-ia-payantes)
  - [Obtenir une clé Gemini gratuite](#obtenir-une-clé-gemini-gratuite)
- [Confidentialité](#confidentialité)
- [Téléphones compatibles et astuces](#téléphones-compatibles-et-astuces)
- [FAQ / Dépannage](#faq--dépannage)
- [Notes de version](#notes-de-version)
- [Pour les développeurs](#pour-les-développeurs)
  - [Comment Daniel est construit](#comment-daniel-est-construit)
- [Identité visuelle](#identité-visuelle)

---

## Ce que Daniel sait faire

> Tout est aussi expliqué **dans l'appli**, sur l'écran « Tout ce que Daniel sait faire » : tu peux y chercher une fonction et toucher un exemple pour l'essayer.

Légende des besoins : **Accessibilité** = contrôle de l'écran (service d'accessibilité) · **IA** = IA du téléphone, Gemini gratuit ou IA payante (voir [IA mixte](#ia-mixte--locale-gemini-et-ia-payantes)) · **IA visuelle** = Gemma 4 (IA du téléphone), Gemini ou IA payante · **Caméra** = caméra du téléphone

### Parler à Daniel

| Comment lui parler | Ce qu'il faut faire |
|---|---|
| Dire « Daniel » | Dis « Daniel » : il **vibre aussitôt et t'écoute directement**, dis ta demande. Ou tout d'une traite : « Daniel, retour ». L'écoute du mot « Daniel » se fait sans internet et sans bip. |
| Toucher la bulle | La bulle flottante reste au bord de l'écran : touche-la pour parler, appui long pour ouvrir l'appli, glisse-la pour la déplacer. |
| Gestes rapides | Appui long sur l'icône → « Parler » ou « Décrire ». Ou la tuile Daniel dans les réglages rapides, ou Daniel comme assistant (appui long sur Accueil). |
| Annuler | « stop » ou « annule » pendant qu'il travaille. |
| Mettre l'écoute en pause | « arrête d'écouter ». |

**Réactif** : la tâche commence dès la fin de ta phrase (« Je m'en occupe »). S'il a mal compris, il ne perd pas de temps : un court « Pardon, répète ? » et il réécoute tout de suite.

**Sa voix** : Daniel choisit tout seul la **voix masculine la plus naturelle** installée sur ton téléphone, et parle de façon plus fluide. Tu peux choisir une autre voix et régler la vitesse dans **Paramètres › Écoute et voix › Voix de Daniel** (les voix hors ligne répondent le plus vite).

### Le visage dans la bulle

La bulle flottante a **le visage de Daniel** : tu vois d'un coup d'œil ce qu'il fait, sans quitter l'appli que tu utilises. Pas de caméra, pas d'écran en plus.

- **Regard calme** quand il attend (il cligne des yeux de temps en temps), **grands yeux** quand il t'écoute (sa bouche suit ta voix), **regard en l'air** quand il réfléchit, **bouche qui bouge** quand il parle, **yeux fermés** en pause.
- **Il écrit ce qu'il fait** : pendant une tâche, la bulle affiche chaque étape (« J'ouvre WhatsApp », « Je touche Paul »…).
- L'ancien écran visage plein écran a été retiré en 1.8.5 : il sortait de l'appli que Daniel pilotait.

### Tes applis avant les sites

Daniel connaît les applis installées sur ton téléphone et tient la liste à jour à chaque installation ou suppression. Il les préfère toujours aux sites.

| Quoi | Exemples |
|---|---|
| Ouvrir l'appli installée | « va sur Facebook », « ouvre Leboncoin » |
| Chercher dans l'appli | « cherche vélo sur Leboncoin », « cherche une recette de crêpes sur YouTube », « mets Stromae sur Deezer », « navigue vers Lyon avec Waze » |
| Savoir ce qui est installé | « est-ce que j'ai Spotify ? », « quelles applis sont installées ? », ou l'écran **Mes applications** (Entretien) |
| Aller quand même sur le site | « va sur le site de Leboncoin », « ouvre Facebook avec Chrome » |

Si l'appli n'est pas installée, Daniel te le dit et ouvre le site. Pour chercher dans une appli qui ne le permet pas directement, il touche sa loupe pour toi (Accessibilité).

### Un « oui » avant ce qui compte

Avant d'**envoyer, publier, payer, supprimer, installer** ou **accorder une autorisation**, Daniel s'arrête et te pose la question, à voix haute et sur une carte à toucher. Il nomme le geste et la personne : « J'envoie ce message à Marie ? ». Ton « oui » ne vaut que pour ce geste-là ; si la conversation ouverte n'est pas la bonne, rien ne part.

Cette règle est écrite dans le code de l'appli, pas seulement dans la consigne donnée à l'IA. Elle reste une protection automatique : garde un œil sur ce que Daniel fait dans tes applis de banque et d'achat.

### Sans parler ni toucher

Daniel s'utilise d'abord **à la voix**, ce qui laisse déjà les mains libres. Pour piloter le téléphone **sans parler ni toucher**, Android propose les **contacteurs caméra** (Accessibilité › Switch Access) : tu choisis un geste du visage (sourire, hausser les sourcils, ouvrir la bouche) pour avancer et un autre pour valider. C'est plus fiable que des clignements. Dis « contacteurs caméra » : Daniel t'ouvre les réglages. Le bouton est aussi dans **Paramètres › Écoute et voix**.

> Les commandes par clignements et clins d'œil (clavier des yeux, lecture mains libres, oui ou non par clignement) ont été retirées en 1.8.4 : la caméra avant d'un téléphone ne les reconnaissait pas assez bien.

### Les yeux de Daniel (caméra arrière)

| Quoi | Exemples | Besoin |
|---|---|---|
| Décrire ce qu'il voit, **en profondeur** : une réponse rapide d'abord, puis une identification précise (œuvre, monument, produit, plante, objet) avec **recherche sur le web** et des références marquées « vérifiée » ou « probable » | « qu'est-ce que tu vois », « décris ce qu'il y a devant moi » | IA visuelle (recherche web : Claude, ou une clé Gemini payante) |
| Lire un texte à voix haute (courrier, panneau, menu) — **sans internet** | « lis ce texte », « lis ce panneau » | Caméra |
| **Se laisser guider pour viser** : quand tu demandes à la voix, Daniel dit où bouger le téléphone (« Recule un peu », « Décale le téléphone vers la droite ») et **prend la photo tout seul** quand le texte est entier et que tu ne bouges plus. « Daniel, vas-y » la prend tout de suite, « Daniel, stop » annule. Utile les mains prises, ou quand on ne voit pas l'écran | « lis ce texte », « explique-moi ce courrier », « traduis ce menu » | Caméra |
| **Voir puis agir** : une affiche, une invitation, une carte de visite, une facture ou une boîte de médicament ? Daniel propose l'action suivante (« Je vois un concert le 14 mars à 20 h. Je l'ajoute à ton agenda ? ») et ouvre l'agenda ou les contacts **préremplis** si tu dis oui. Il le propose aussi tout seul après une description. Rien n'est enregistré sans ta validation. | « agis », « ajoute ça à mon agenda », « enregistre ce contact », bouton **Que faire ?** | Caméra (IA conseillée, règles locales sans IA) |
| Trouver un objet (il cherche pendant une minute) | « où sont mes clés », « aide-moi à trouver mes lunettes » | IA visuelle |

Daniel ne cherche **jamais** à reconnaître qui sont les personnes qu'il voit. La photo est **coupée à ce que montre l'écran** (sauf avec un lecteur d'écran), et Daniel dit où elle part la première fois. **Avant toute analyse en ligne**, il lit le texte de l'image sur le téléphone : si elle paraît sensible (carte bancaire, RIB, ordonnance…), rien ne part sur internet, la description se fait avec l'IA du téléphone ou pas du tout.

### Missions longues et journal des missions

Confie à Daniel une tâche qui demande du temps, comme à un assistant qui travaille seul (l'idée vient des boîtiers IA autonomes). Besoin : Accessibilité, IA.

- **Lancer une mission** : « occupe-toi de… », « mission : compare les prix de trois aspirateurs », « prends ton temps pour… », ou une demande en plusieurs temps (un récapitulatif, un tableau, une liste). Au doigt : écran **Confier une tâche** ou champ **Nouvelle mission** du journal. Daniel se sert du téléphone à ta place : pose-le pendant ce temps.
- **Daniel travaille seul** : il fait un plan, avance jusqu'à 60 étapes et note ce qu'il trouve. Avant tout envoi, paiement ou suppression, il s'arrête et **demande ton accord à voix haute**, en rappelant de quelle mission il s'agit. Sans réponse, il ne fait rien.
- **Il relit son travail** : s'il manque quelque chose, il reprend une fois, puis fait un **compte rendu**, aussi affiché en notification.
- **Pendant la mission** : « où en es-tu ? » donne l'avancement, « stop » ou le bouton **Arrêter la mission** du journal l'arrête.
- **Journal des missions** : chaque tâche confiée à l'IA, avec **ce qui a été fait avec ton accord** (envois, paiements, suppressions), son plan, les étapes horodatées, les notes, la relecture et le compte rendu à copier ou partager. À la voix : « journal des missions », « qu'est-ce que tu as fait ? ».

### Tout au doigt et bulles d'aide

Tout ce que Daniel fait à la voix se fait aussi en touchant l'écran.

- **Écrire à Daniel** : un champ sur l'accueil, avec des exemples à toucher. Il marche même si Daniel est arrêté ou si tu n'as pas autorisé le micro. La réponse s'affiche à l'écran, avec « Oui », « Non » ou un champ quand Daniel te pose une question.
- **Confier une tâche** : un écran qui réunit les missions, « Montre-moi comment », « Regarde-moi faire » et les automatisations.
- **Entretien** : **Dépannage** (les problèmes courants, à toucher), **Vérifier un message** (colle un SMS ou un mail, l'analyse se fait sur le téléphone), **Expliquer un courrier** et **Mes applications**.
- **Bulles d'aide** : une courte visite guidée s'affiche une seule fois sur l'accueil, Confier une tâche, Entretien, le Journal des missions, la caméra et les Paramètres. Le point d'interrogation **Revoir l'aide** la relance ; **Paramètres › Aide › Revoir toutes les aides** les remet toutes ; à la voix, « revoir l'aide ».
- **Lisible par tous** : titres en mots simples, textes plus grands et plus contrastés, boutons d'au moins 48 dp.

### Regarde-moi faire, montre-moi comment

- **Regarde-moi faire** : dis « regarde-moi faire », fais la tâche une fois normalement (commander ta pizza habituelle, pointer au travail), puis « Daniel, c'est fini ». Daniel résume les gestes vus, te demande un nom, puis refait la tâche quand tu dis ce nom, **sans IA**. Les mots de passe tapés ne sont jamais retenus ; l'observation s'arrête seule après 5 minutes. Besoin : Accessibilité.
- **Montre-moi comment** : « montre-moi comment envoyer une photo sur WhatsApp », « apprends-moi à bloquer un numéro ». Daniel trouve chaque étape, **entoure l'endroit à toucher** et explique en une phrase ; c'est toi qui fais le geste, puis il passe à la suite. Pendant le guidage, Daniel n'envoie jamais de SMS et n'appelle jamais à ta place. Idéal pour apprendre, ou pour aider un proche. Besoin : Accessibilité, IA.

### Quand… alors…

Des **automatisations créées à la voix**, avec des conditions du téléphone. Daniel redit la règle (« Je retiens : quand la batterie est pleine, je te préviens. C'est bon ? ») et ne l'enregistre qu'après ton oui.

| Condition | Exemple |
|---|---|
| Batterie pleine, ou sous un seuil | « quand la batterie est pleine, préviens-moi », « quand la batterie passe sous 15 %, ouvre l'économiseur de batterie » |
| Téléphone branché ou débranché | « quand je débranche le téléphone, dis-moi » |
| Casque, écouteurs, appareil Bluetooth audio (voiture) | « quand je branche mon casque, mets de la musique », « quand je monte dans la voiture, lance Waze » |
| Wi-Fi connecté ou perdu | « quand je me connecte au wifi, préviens-moi » |
| Message d'un contact, notification d'une appli | « quand Paul m'écrit, lis-moi son message » |
| Tous les jours à une heure fixe | « tous les jours à 8 heures, dis-moi la date » |

L'action peut être « préviens-moi », « lis-moi son message » ou n'importe quelle commande de Daniel, même enchaînée avec « puis ». Elles fonctionnent tant que Daniel est démarré ; l'heure fixe peut avoir quelques minutes d'écart. Dis « mes automatisations » ou va dans **Paramètres › Mes automatisations** pour les mettre en pause ou les supprimer. Les messages demandent l'Accessibilité.

### Anti-arnaque et courrier expliqué

- **Vérifier un message** : l'écran le plus simple de Daniel, sans IA, sans internet et sans aucune autorisation. Colle le message, ou garde le doigt dessus dans ton appli de messages, puis **Partager** et **Vérifier avec Daniel** (une capture d'écran marche aussi). Daniel dit ce qui est louche et pourquoi. Tu peux ensuite signaler le SMS au **33700** (gratuit). Trop tard ? **J'ai déjà cliqué ou payé** donne la marche à suivre dans l'ordre : banque, mots de passe, preuves, Info Escroqueries. Daniel ne dit jamais qu'un message est sûr : s'il ne reconnaît rien, il te donne les bons réflexes.
- **Alerte anti-arnaque** : quand un SMS, un mail ou un message reçu ressemble fort à une arnaque (faux colis, fausse amende, faux conseiller bancaire, « maman, j'ai changé de numéro », lien piégé ou adresse qui imite un organisme officiel), Daniel te prévient à voix haute et te dit pourquoi. L'analyse se fait sur le téléphone, sans internet. À la demande, sur ce qui est affiché : « est-ce que c'est une arnaque ? », « ce lien est fiable ? », « vérifie ce message » (avec une IA, son avis s'ajoute : elle peut rendre Daniel plus méfiant, jamais moins). Pour un appel, Daniel rappelle les bons réflexes. Réglage : Paramètres › Confidentialité et sécurité. Besoin : Accessibilité.
- **Courrier expliqué** : « explique-moi ce courrier ». Daniel t'aide à cadrer la lettre, la photographie (impôts, banque, assurance, facture, administration) et dit en mots simples qui écrit, ce que ça dit, ce qu'il faut faire, avant quand et le montant. Il propose ensuite un rappel trois jours avant l'échéance (tu confirmes dans l'agenda). Un courrier qui ressemble à une arnaque est signalé. Au doigt : **Voir et lire**, puis **Courrier**. Besoin : Caméra, IA. Un courrier qui parle d'argent ou de santé reste sur l'IA du téléphone ; si tu n'as qu'une IA en ligne, Daniel te demande d'abord, et cache les numéros (compte, carte, dossier).

### Dépannage et réglages à la voix

Dis ce qui ne va pas comme tu le dirais à un proche. Daniel mesure les réglages en cause, te dit ce qu'il a trouvé, puis demande « Je corrige ? ». Rien ne change sans ton « oui ».

- **Son et appels** : « je n'entends pas mes appels », « mon téléphone ne sonne plus », « il n'y a plus de son », « j'entends mal mon correspondant ». Daniel repère le mode silencieux ou vibreur, Ne pas déranger, une sonnerie ou un volume trop bas, et le son parti vers un appareil Bluetooth.
- **Batterie** : « ma batterie se vide trop vite ». Luminosité forte, écran allumé trop longtemps, économiseur coupé : Daniel propose de corriger, puis ouvre la consommation par application.
- **Notifications** : « je ne reçois plus les notifications de WhatsApp ». Daniel vérifie Ne pas déranger et si Android endort l'appli pour économiser la batterie (fréquent sur Xiaomi), puis ouvre les notifications de l'appli.
- **Lenteur, place, internet** : « pourquoi mon téléphone rame », « mon téléphone est plein », « internet ne marche plus » ouvrent l'optimisation, l'analyse du stockage ou le test de connexion.
- **Écran et Bluetooth** : « l'écran s'éteint trop vite », « l'écran ne tourne plus », « mon casque ne se connecte pas ».
- **Aller droit au bon réglage** : une quarantaine de réglages par leur nom, par exemple « ouvre le partage de connexion », « VPN », « filtre de lumière bleue », « thème sombre », « comment agrandir le texte », « applications par défaut », « options pour les développeurs », « mise à jour du système ». Et les pages d'une appli précise : « notifications de WhatsApp », « autorisations de Maps », « batterie de Snapchat ».

Recherche internet seulement si tu la demandes : « cherche le DNS privé » ou « cherche les photos de mon chien » restent sur le téléphone, « qui est Victor Hugo ? » reçoit une réponse à voix haute, « c'est quoi ça ? » ouvre la caméra. Un réglage que Daniel ne connaît pas est cherché dans les Paramètres plutôt qu'ignoré.

Certaines corrections (luminosité, mise en veille, rotation) demandent l'autorisation « Modifier les paramètres système » ; Daniel ouvre l'écran pour l'accorder la première fois.

### La visionneuse

Daniel **traduit un texte en photo**, **scanne en PDF** et **lit les codes**. Pour l'ouvrir : tuiles **« Voir et lire »** (la traduction y est réunie) ou **« Scanner »** de l'accueil, ou à la voix (« scanne le QR code » ouvre directement le mode QR). Tous les boutons restent visibles, en portrait comme en paysage.

| Quoi | Comment | Exemples | Besoin |
|---|---|---|---|
| **Traduire en photo** | Vise un menu, un panneau, une notice ou un document et touche **Traduire** (écran « Les yeux de Daniel »). Daniel prend la photo, lit **tout le texte dans l'ordre** et l'affiche **proprement en français, par paragraphes**, la photo en fond. **Lire** le dit à voix haute, **Original** montre le texte d'origine, **Copier** et **Partager**. Une date ou une échéance dans le texte : Daniel propose de l'ajouter à l'agenda. Avec une IA, la traduction est plus naturelle ; sans IA, elle se fait sur le téléphone (traducteur d'environ 30 Mo téléchargé une fois par langue). Alphabets latin, chinois, japonais, coréen et devanagari. | « traduis ce menu », « traduis ce que je vois » | Caméra |
| **Scanner en PDF organisé** | Photographie un tableau de cours (par exemple le cours de maths), des pages ou une feuille : Daniel **redresse et nettoie** chaque page (scanner de documents de Google), **lit le texte**, le **met en forme** (titre, parties, listes, tableaux, formules) et crée un PDF dans **Téléchargements > Daniel** (Android 10 et plus ; sur Android 8 et 9, dans le dossier des documents de l'application), que tu peux ouvrir ou partager. **Rapide** : les pages sont analysées en parallèle. **Rien n'est oublié** : le titre est toujours repris, et le résultat est comparé au texte lu ; s'il manque trop de mots, Daniel reprend le texte lu. Les **mots mal lus** sont corrigés par ce qui paraît être le bon mot (accents, lettre de travers). La mise en forme est meilleure avec une IA en ligne (Gemini ou IA payante). Le scan PDF n'utilise jamais l'IA du téléphone (trop lente pour un PDF) : avec seulement l'IA du téléphone, sans IA, ou pour une page sensible, Daniel structure lui-même le texte lu, de façon directe et complète. | « scanne ce tableau en PDF », « fais un PDF » | Caméra (IA en ligne conseillée) |
| **QR codes et codes-barres** | Bouton **QR** de la visionneuse, ou à la voix : ouvre un lien, appelle un numéro ou récupère le mot de passe Wi-Fi d'un QR code. | « scanne le QR code » | Caméra |
| **Lampe, zoom et mise au point** | Lampe pour lire dans le noir, pince pour zoomer, touche l'écran pour faire la mise au point. | | Caméra |

### Bilan de santé du téléphone

Une page qui fait le point sur tout ton téléphone et propose **mieux que les réglages d'origine**. Ouvre-la avec la tuile **« Entretien »** de l'accueil (« Bilan de santé »), ou à la voix. La note et les conseils d'abord ; les détails techniques sont repliés, à ouvrir si tu veux. Deux boutons mènent aux pages **Accélérer le téléphone** et **Ranger mes fichiers**. **Toute l'analyse se fait sur le téléphone. Daniel ne supprime, ne déplace et ne désinstalle rien sans ta confirmation.**

| Partie | Ce que tu y trouves |
|---|---|
| **Score** | Une note sur 100, un verdict (« Excellente santé »… « Besoin de soins ») et six notes : stockage, mémoire, batterie, sécurité, applis et température. |
| **Stockage** | Place libre et utilisée, par catégorie (photos, vidéos, audio, documents, applis et données, système), captures d'écran, fichiers APK, doublons, gros fichiers de 100 Mo et plus, messageries. |
| **Mémoire vive (RAM)** | Mémoire libre, seuil critique d'Android, alerte quand Android commence à fermer des applis. |
| **Processeur et GPU** | Cœurs et fréquence maximale, fréquence actuelle, architecture, température du processeur, état thermique, marge thermique, fabricant et version OpenGL ES du GPU. |
| **Batterie** | Niveau, charge, état, température, tension, cycles de charge, technologie. |
| **Système et sécurité** | Modèle, version d'Android, surcouche, niveau d'API, âge du correctif de sécurité, temps depuis le dernier redémarrage. |
| **Applis** | Nombre d'applis, applis pas ouvertes depuis 30 jours, cache total, les plus lourdes, celles qui échappent à l'économie de batterie ou utilisent ta position en arrière-plan. |
| **Écran et réseau** | Définition, densité, fréquence d'affichage, connexion, débit estimé, réseau facturé à l'usage. |

**Optimisations proposées**, classées par importance, chacune avec son bouton : vieux APK, doublons, gros fichiers oubliés, vieilles captures, vieux médias de messageries, téléchargements oubliés, applis inutilisées (Android demande confirmation pour chaque désinstallation), caches énormes, applis sans économie de batterie, position toujours active, correctif de sécurité trop vieux, redémarrage conseillé. Chaque action montre d'abord **la liste exacte** de ce qu'elle va faire.

**Téléphone plus mis à jour par le fabricant** : Daniel le dit honnêtement (il ne peut pas installer un correctif Android lui-même) et te guide pas à pas vers les gestes qui protègent quand même : mise à jour système Google Play, Play Protect, applis, Chrome et WebView, sources inconnues, verrouillage, analyse de sécurité Xiaomi. Les étapes faites sont mémorisées.

| Quoi | Exemples |
|---|---|
| Le bilan complet | « santé du téléphone », « analyse mon téléphone », « état du téléphone » |
| Réponses rapides, sans internet | « combien de stockage libre », « combien de RAM », « quel processeur », « quelle version d'Android » |
| Ranger (plan à vérifier, puis confirmation) | « range mes captures d'écran par mois », « trouve les gros fichiers », « supprime les doublons de photos », « supprime les dossiers vides », « range mes photos de 2024 par mois sauf WhatsApp, puis supprime les PDF de plus d'un an » |

Accès demandés **seulement quand tu touches le bouton qui en a besoin** : photos et fichiers (doublons, gros fichiers, captures), accès à tous les fichiers (APK et documents, facultatif) et données d'utilisation (applis inutilisées et leur taille).

#### Accélérer le téléphone

Entretien > « Accélérer le téléphone », ou « accélère mon téléphone ». La page passe en revue **34 points**, **triés par gain estimé** (fort, moyen, faible). **L'essentiel s'affiche d'abord** : au plus 8 points à améliorer, ceux qui rapportent le plus ; les autres restent accessibles avec « Voir tous les points ». Chaque point a un état : **Bon**, **À améliorer** ou **Non mesurable** (Daniel ne devine jamais une valeur qu'il ne peut pas lire).

| Groupe | Exemples de points |
|---|---|
| Batterie et écran | Batterie adaptative, économie d'énergie programmée, applis sans économie de batterie, plus gros consommateurs, mise en veille de l'écran, luminosité automatique, fréquence d'écran, thème sombre, écran toujours allumé, vibrations au toucher |
| Performances | Animations à 0,5x, limite des processus en arrière-plan, applis actives en arrière-plan, mémoire vive, redémarrage hebdomadaire |
| Stockage | Espace libre, cache des applis, corbeille de la galerie, gros fichiers de plus de 100 Mo |
| Température et charge | État thermique, chaleur pendant la charge, charge optimisée ou limitée à 80 % |
| Réseau et capteurs | Recherche Wi-Fi et Bluetooth permanentes, localisation et précision |
| Notifications | Trop de notifications |
| Outils du fabricant | Nettoyeur de l'appli Sécurité, démarrage automatique, économiseur par appli, entretien de l'appareil, gestionnaire du téléphone |
| Mises à jour et synchronisation | Mise à jour du système, mise à jour système Google Play, mise à jour automatique des applis, synchronisation des comptes |

- **Sans risque** : un réglage ordinaire, réversible à tout moment.
- **Avancé** : passe par les options pour les développeurs, à réserver si tu es à l'aise.
- **Sans retour** : une mise à jour d'Android ne s'annule pas, Daniel le dit avant.

**Daniel ne change aucun réglage lui-même** : chaque bouton ouvre l'écran exact d'Android (ou une liste dans Daniel), et c'est toi qui décides.

#### Ranger mes fichiers

Entretien > « Bilan de santé » > « Ranger mes fichiers », ou à la voix. Uniquement **à ta demande**. Dis ou écris ce que tu veux, Daniel prépare un plan (chaque fichier, sa nouvelle place ou sa suppression, la place gagnée), tu décoches ce que tu veux garder, puis tu confirmes. Les fichiers rangés vont dans des dossiers **« Rangé par Daniel »** (dans Pictures, Movies, Music et Documents), et chaque rangement est noté dans l'[historique](#fichiers-et-espace-libre), d'où tu peux l'annuler. **L'IA analyse toute la demande, même complexe** (plusieurs actions, exceptions comme « sauf WhatsApp », dates, tailles, extensions, dossier) et affiche « J'ai compris : … ». Une demande qui range puis supprime est faite **en deux étapes, chacune confirmée à part**. Si la demande est ambiguë, Daniel pose une question. L'IA ne reçoit que des chiffres, jamais tes noms de fichiers. Sans IA, des règles locales comprennent les demandes simples.

**Rien n'est effacé pour de bon** : tout ce qui est supprimé part à la corbeille, celle d'Android pour les photos et les vidéos (Android 11 et plus), celle de Daniel pour le reste. L'historique permet de tout remettre en place pendant 30 jours. La place se libère quand tu vides la corbeille.

### Fichiers et espace libre

Tuile **« Entretien »** de l'accueil, puis « Fichiers et espace libre », ou dis « ouvre mes fichiers ».

| Quoi | Comment |
|---|---|
| **La place qui reste** | En haut de l'écran : la place libre, ce qui prend le plus de place, et ce que garde encore la corbeille. |
| **Explorer** | Parcours tes dossiers, vois les tailles, cherche, trie, ouvre et partage tes fichiers, y compris les dossiers « Rangé par Daniel ». |
| **Corbeille de 30 jours** | Supprimer met **toujours à la corbeille** : celle d'Android pour les photos, vidéos et audios (Android 11 et plus), sinon la « Corbeille de Daniel ». Tu peux remettre un fichier en place pendant 30 jours depuis l'onglet **Corbeille**. |
| **Suppression définitive** | Uniquement depuis l'onglet Corbeille, après confirmation. |
| **Historique des rangements** | Chaque rangement est noté : quand, quels fichiers, d'où vers où. Tu peux **annuler un rangement**, toujours avec confirmation. |

Exemples : « ouvre mes fichiers », « historique des rangements », « annule le dernier rangement ».

### Tester internet

Tuile **« Entretien »** de l'accueil, puis « Tester internet » : connexion, tests, consommation et réglages au même endroit.

| Quoi | Ce que tu y trouves |
|---|---|
| **État de la connexion** | Un bouton « Tester la connexion » et un résultat en une phrase (« Connexion Wi-Fi active : internet fonctionne normalement. »), avec les détails si tu veux. |
| **Latence et DNS** | Temps de réponse et vitesse de résolution des adresses. |
| **Test de débit** | Débit réel, avec un avertissement avant de le lancer sur données mobiles. Bouton Arrêter à tout moment. |
| **Données par appli** | Consommation de chaque appli (avec l'accès aux données d'utilisation), raccourci vers les limites et alertes de données. |
| **Wi-Fi à proximité** | Réseaux voisins, signal et norme Wi-Fi. Le nom du Wi-Fi et les réseaux voisins demandent la localisation (exigence d'Android), demandée seulement quand tu touches le bouton. |

### Mémoire et tâches apprises

Quand l'IA réussit une tâche, Daniel peut retenir les gestes et la **rejouer en quelques secondes, sans IA**, la fois suivante. Tu décides de ce qu'il garde : **Paramètres › Mémoire**.

- **Seules les tâches claires et validées** : après une tâche réussie, Daniel demande « Je retiens cette tâche pour la refaire plus vite ? » (oui ou non). Sinon, la section **« À valider »** en haut de l'écran Mémoire montre chaque tâche et ses étapes, avec Valider, Refuser ou Tout refuser. Une tâche non validée n'est jamais rejouée et s'oublie au bout de 7 jours.

- **Chercher** dans la mémoire (ex. : « message », « WhatsApp », « lampe ») : tâches apprises et raccourcis personnels, avec leur dernière utilisation.
- **Garder** : épingle un élément (« Gardé ») pour qu'il ne soit jamais oublié automatiquement.
- **Oublier** un élément, ou plusieurs à la fois (sélection).
- **Oubli automatique** de ce qui ne sert plus : après 30, 90 ou 180 jours sans utilisation (les éléments gardés sont toujours conservés).
- **Apprentissage automatique** : coupe-le pour que Daniel n'apprenne plus rien de nouveau, sans perdre ce qui est déjà en mémoire.
- **Trier en une phrase** : dis en une phrase ce qu'il doit garder ou oublier (« oublie tout ce qui concerne WhatsApp », « garde seulement les tâches de messages »). Daniel **propose un tri**, tu décoches ce que tu veux garder, et **rien ne change avant ta confirmation**.

### Raccourcis et vitesse

| Quoi | Exemples |
|---|---|
| **Commandes directes** : ouvrir une appli, appeler, le son, la lampe… tout de suite, sans internet ni IA | « ouvre YouTube », « allume la lampe » |
| **Tâches apprises** (IA) : rejouées en quelques secondes, voir [Mémoire et tâches apprises](#mémoire-et-tâches-apprises) | (la même phrase qu'avant) |
| **Enchaîner** avec « puis » ou « ensuite » | « ouvre YouTube puis monte le son » |
| **Tes raccourcis** | « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe », « liste mes raccourcis », « supprime le raccourci bonne nuit » |
| **Refaire** la dernière commande | « refais », « encore une fois » |

### Contrôler l'écran (accessibilité)

| Quoi | Exemples |
|---|---|
| Naviguer | « retour », « accueil », « applications récentes », « notifications », « réglages rapides » |
| Faire défiler | « descends », « monte », « glisse à gauche », « tout en haut » |
| Toucher un bouton par son nom | « clique sur Envoyer », « appuie sur Paramètres » |
| Numéros sur l'écran | « montre les numéros », « appuie sur 4 », « cache les numéros » |
| Écrire (dans le champ sélectionné) | « écris bonjour à tous », « efface », « valide » |
| Lire l'écran | « lis l'écran », « lis les notifications » |
| Sans les mains | « contacteurs caméra » (ouvre les réglages des contacteurs caméra d'Android) |
| Écran et téléphone | « capture d'écran », « verrouille l'écran », « écran partagé » |

### Appels et messages

Les contacts sont cherchés sur ton téléphone, rien n'est envoyé ailleurs.

- « appelle Marie », « appelle le 06… » (en disant le numéro)
- « envoie un SMS à Paul disant j'arrive » (sans le texte, Daniel te demande quoi écrire). Il relit le message et attend ton « oui » avant de l'envoyer.
- Deux contacts portent le même nom ? Daniel demande lequel.
- « appelle les pompiers », « appelle le 15 » : le numéro s'affiche, prêt à composer.
- « décroche », « raccroche »

### Son, écran et connexions

- **Son** : « monte le son », « baisse le son », « volume à 50 », « coupe le son », « remets le son »
- **Modes** : « mode vibreur », « mode normal », « active ne pas déranger »
- **Lampe et luminosité** : « allume la lampe », « éteins la lampe », « luminosité à 30 », « luminosité automatique »
- **Connexions** (ouvre le bon réglage) : « wifi », « bluetooth », « mode avion », « données mobiles »

### Musique et vidéos

- « pause », « lecture », « chanson suivante », « chanson précédente »
- « joue Daft Punk », « cherche chats drôles sur YouTube »

### Heure, réveil et infos

- « quelle heure est-il », « quel jour sommes-nous », « batterie »
- « réveil à 7 heures 30 », « minuteur de 10 minutes », « montre les alarmes »

### Web, cartes et applis

- « ouvre WhatsApp », « ouvre les paramètres », « ouvre l'appareil photo » (l'appli installée d'abord, voir [Tes applis avant les sites](#tes-applis-avant-les-sites))
- « recherche recette de crêpes », « qui est Victor Hugo »
- « itinéraire vers la gare », « où est la tour Eiffel »

### Le mode IA

Pour tout le reste, l'IA regarde l'écran et enchaîne les gestes toute seule :
« ouvre Gmail et lis-moi le dernier mail », « réponds à Paul sur WhatsApp que j'arrive », « active le mode sombre ».

Si l'écran devient sensible en cours de tâche (appli de banque, champ de mot de passe…), Daniel **bascule sur l'IA du téléphone** pour continuer sans rien envoyer sur internet, ou s'arrête si elle n'est pas installée. Voir [IA mixte](#ia-mixte--locale-gemini-et-ia-payantes).

**Prudence** : avant un envoi, un paiement ou une suppression, Daniel s'arrête et te demande confirmation (voir [Un « oui » avant ce qui compte](#un--oui--avant-ce-qui-compte)).

---

## Installation

Daniel n'est pas sur le Play Store : tu l'installes à partir de son fichier APK.

1. **Télécharge l'APK** sur ton téléphone : [Daniel.apk](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk) (environ 77 Mo).
2. **Ouvre le fichier** (depuis la notification de téléchargement ou l'appli Fichiers).
3. Si Android bloque : autorise **« Installer des applis inconnues »** pour ton navigateur (ou l'appli Fichiers), puis reviens en arrière.
4. Si **Play Protect** affiche un avertissement : touche **« Plus de détails » → « Installer quand même »**. C'est normal pour une appli qui ne vient pas du Play Store.
5. **Ouvre Daniel** : tu peux écrire une demande ou toucher un exemple **tout de suite, sans rien régler**.
6. Suis ensuite la carte des réglages : **une seule étape à la fois**, et le bouton ouvre directement le bon réglage. D'abord le **micro** (pour t'entendre), les **notifications** (pour l'écoute en continu et les alertes) et le **contrôle de l'écran** (service d'accessibilité, pour toucher l'écran à ta place). Tu peux aussi démarrer Daniel sans le contrôle de l'écran et y revenir plus tard.

> **Android 13 et plus** : si le service d'accessibilité est grisé avec « **Paramètre restreint** », va dans
> **Paramètres › Applications › Daniel (Infos sur l'appli) › ⋮ (en haut à droite) › Autoriser les paramètres restreints**, puis réessaie.

Téléphone **Xiaomi / Redmi / POCO** ? Lis aussi [les astuces Xiaomi](#xiaomi--redmi--poco-miui--hyperos).

---

## Accueil et paramètres

Daniel a deux écrans bien séparés.

**L'accueil** sert à utiliser Daniel :

- tant qu'il manque un réglage : le champ pour **écrire à Daniel** et trois exemples à toucher (ils marchent sans rien régler), puis la carte de l'étape suivante ;
- quand tout est prêt : le bouton **Démarrer / Arrêter Daniel**, puis le champ et les exemples ;
- **6 tuiles** : Parler, Voir et lire (décrire, lire et traduire), Confier une tâche (missions, montre-moi comment, regarde-moi faire, automatisations), Scanner, Entretien (vérifier un message, courrier, applications, santé, fichiers, connexion, dépannage), Guide ;
- une tuile pleine largeur **Paramètres**, puis la version et la recherche de mise à jour (elles remontent en haut quand une mise à jour t'attend).

**Les paramètres** réunissent tout le reste, dans un menu court : une page par sujet, et chaque ligne dit où tu en es (par exemple « À autoriser : le micro », ou « Prête : Gemini »).

| Page | Contenu |
|---|---|
| Autorisations | Chaque autorisation avec son état (« Autorisé », « À autoriser », « Facultatif »), **à quoi elle sert**, et le bouton qui ouvre le bon réglage. D'abord les deux principales : le micro et les notifications, le contrôle de l'écran (accessibilité). Puis, selon tes besoins : contacts, appels et SMS, caméra, bulle par-dessus les applis, mode silencieux, luminosité. Celles qui servent à ranger et à surveiller le téléphone sont à part : photos, tous les fichiers, données d'utilisation, position. Enfin la batterie, si Android arrête Daniel tout seul. Si tu as refusé deux fois et qu'Android ne pose plus la question, le bouton ouvre la page où l'accorder. |
| Écoute et voix | Un interrupteur allumé qui ne peut pas encore marcher le dit, avec le bouton qui règle le problème. Réagir quand tu dis « Daniel », changer le mot ou la langue, réponses à voix haute, **Voix de Daniel** (voix et vitesse), bulle flottante, démarrage avec le téléphone, ouverture par un appui long sur Accueil, contacteurs d'Android pour piloter sans parler ni toucher. |
| Intelligence artificielle | Utiliser l'IA ou non, [ta clé Gemini gratuite](#obtenir-une-clé-gemini-gratuite), l'IA du téléphone (installer, mettre à jour, supprimer), le choix entre elles quand tu en as plusieurs, puis, pour aller plus loin, une IA payante facultative et les réglages par usage. |
| Confidentialité et sécurité | Ne jamais envoyer les données sensibles à une IA en ligne, tes mots à protéger aussi, l'alerte anti-arnaque, l'image de l'écran envoyée ou non à l'IA en ligne, la politique de confidentialité. |
| Mémoire | Les [tâches apprises et tes raccourcis](#mémoire-et-tâches-apprises). |
| Mes automatisations | Tes règles « Quand… alors… ». |
| Aide | Tout ce que Daniel sait faire, revoir toutes les aides (les bulles de visite guidée), tes dernières demandes. |

---

## Mises à jour

Pas besoin de revenir ici : **Daniel se met à jour tout seul**.

- En bas de l'accueil, une carte affiche **ta version** et le bouton **« Rechercher une mise à jour »**. Quand une nouvelle version existe, elle remonte en haut avec le bouton pour **l'installer**.
- Après la mise à jour, Daniel **redémarre tout seul** et **revérifie ses autorisations** (Android en retire parfois une) : s'il en manque une, il te le dit et t'emmène au bon endroit.
- Les mises à jour doivent être signées avec la même clé : si tu as installé une version compilée par quelqu'un d'autre, désinstalle-la d'abord.

---

## Premiers pas

1. **Essaie tout de suite** : écris « mets un réveil à 7 heures » ou touche un exemple, aucun réglage n'est nécessaire.
2. **Termine les réglages**, une étape à la fois. La carte disparaît quand tout est prêt. Puis **dis « Daniel, ouvre YouTube »** — ou touche la bulle flottante et dis « ouvre YouTube ».
3. **Suis les bulles d'aide** : chaque écran se présente en quelques bulles la première fois (point d'interrogation pour les revoir).
4. **Explore** : touche « Tout ce que Daniel sait faire » pour voir toutes les fonctions et essayer les exemples d'un toucher. Montre-lui une affiche (« Daniel, agis ») et ouvre la santé du téléphone (« Daniel, santé du téléphone »).

Envie d'aller plus loin ? Active une [IA](#ia-mixte--locale-gemini-et-ia-payantes) pour les demandes libres.

---

## IA mixte : locale, Gemini et IA payantes

Les **commandes fixes** (ouvrir une appli, appeler, le son, la lampe, faire défiler, la santé du téléphone…) marchent **sans internet et sans IA**.
Pour les demandes libres (« réponds à Paul sur WhatsApp que j'arrive »), la caméra (« décris »), la mise en forme des PDF et les questions, Daniel utilise une IA. **Aucune clé payante n'est nécessaire** : l'IA du téléphone et Gemini sont gratuits.

### Les IA disponibles

| | IA du téléphone | Gemini (en ligne) | IA payante (en ligne, facultative) |
|---|---|---|---|
| Prix | Gratuit | Gratuit (clé gratuite, sans carte bancaire) | Facturée à l'usage par le fournisseur |
| Internet | Non, tout reste sur le téléphone | Oui | Oui |
| Installation | Téléchargée dans l'appli (moteur LiteRT-LM) | Clé gratuite à créer sur [Google AI Studio](https://aistudio.google.com/apikey), voir [le pas à pas](#obtenir-une-clé-gemini-gratuite) | Clé API à créer sur la console du fournisseur |
| Modèles | **Qwen3 0.6B** (≈ 330 Mo, pour les petits téléphones) ou **Gemma 4 E2B** (≈ 2,6 Go, voit aussi les images) | `gemini-3.5-flash-lite` par défaut | Claude (`claude-opus-5-5`), OpenAI (`gpt-5-mini`), Mistral (`mistral-medium-latest`) par défaut, modifiables |
| Vitesse / intelligence | Correcte, dépend du téléphone | Rapide et intelligent | La plus précise |
| Téléphones | **64 bits uniquement** (Gemma 4 : idéalement 8 Go de RAM) | Tous | Tous |

**IA payantes prises en charge** :

| Fournisseur | Où créer la clé |
|---|---|
| Claude (Anthropic) | [console.anthropic.com](https://console.anthropic.com/settings/keys) |
| ChatGPT (OpenAI) | [platform.openai.com](https://platform.openai.com/api-keys) |
| Mistral (français) | [console.mistral.ai](https://console.mistral.ai/api-keys) |

> **Important** : un abonnement **Claude Pro** (ou ChatGPT Plus) **ne fonctionne pas** ici. Il faut une **clé API** payée à l'usage, créée sur la console du fournisseur.

### Obtenir une clé Gemini gratuite

La clé Gemini est **gratuite et sans carte bancaire**. Il faut un **compte Google** (le même que pour Gmail ou YouTube) et avoir **18 ans ou plus**. Compte environ deux minutes.

Le même guide est dans l'appli : **Paramètres › Intelligence artificielle › « Obtenir ma clé Gemini gratuite »**.

1. **Ouvre Google AI Studio** : dans Daniel, touche **« Ouvrir Google AI Studio »** dans le guide, ou va sur [aistudio.google.com/apikey](https://aistudio.google.com/apikey) depuis ton téléphone.
2. **Connecte-toi** avec ton compte Google. La première fois, accepte les conditions d'utilisation.
3. **Crée la clé** : touche **« Create API key »** (« Créer une clé API » si la page est en français). S'il te demande un projet, choisis celui qui est proposé (souvent « Default Gemini Project ») ou crées-en un, peu importe son nom. Sur un nouveau compte, une clé est parfois déjà créée : elle apparaît dans la liste.
4. **Copie la clé** : touche l'icône de copie à côté. C'est une longue suite de lettres et de chiffres : prends-la en entier.
5. **Reviens dans Daniel**, page **Paramètres › Intelligence artificielle**. Il te propose d'utiliser la clé copiée ; sinon, touche **« Coller ma clé »**.
6. **C'est tout** : Daniel enlève les espaces, enregistre la clé et demande à Google si elle marche. Quand tu lis « Clé valide », c'est fini.

> **Garde ta clé pour toi** : elle reste enregistrée sur ton téléphone et n'est envoyée qu'à Google. Ne la partage avec personne, elle donne accès à ton quota gratuit. Si tu penses qu'elle a fuité, supprime-la dans Google AI Studio et crées-en une autre.

### Les modes

Avec une seule IA, il n'y a rien à choisir. Dès que tu en as deux, le choix apparaît dans **Paramètres › Intelligence artificielle › Laquelle utiliser ?**

| Mode | Ordre des IA |
|---|---|
| **Automatique (conseillé)** | Le **sensible** reste sur le téléphone avec l'IA du téléphone. Le reste part vers **Gemini** (gratuit et rapide) ; si Gemini est saturé ou ne répond pas, l'**IA payante** prend le relais (si tu as une clé), et l'**IA du téléphone** sert en dernier recours. |
| **IA du téléphone seulement** | Rien ne sort du téléphone, mais c'est plus lent. |
| **Gemini seulement** | Gemini, puis l'IA du téléphone si Gemini ne répond pas. |
| **IA payante d'abord** | L'IA payante, puis Gemini, puis l'IA du téléphone. |

**Réglages avancés** : pour chaque usage, tu peux choisir une IA précise ou laisser « Suit le choix général » :

- Actions sur l'écran
- Caméra (décrire, lire, chercher)
- Scan vers PDF (mise en forme des notes)
- Questions et réponses

### Le sensible, détecté tout seul

Avec **« Ne jamais les envoyer à une IA en ligne »** (Paramètres › Confidentialité et sécurité, activé par défaut), Daniel repère tout seul ce qui est sensible et le confie **uniquement à l'IA du téléphone**, quel que soit le mode :

- les **applis** de banque, de paiement, de santé, de mots de passe, d'authentification et d'administration (impôts, identité…) ;
- les **champs de mot de passe** à l'écran ;
- les **numéros IBAN** et les **numéros de carte** ;
- les **mots-clés** comme « mot de passe », « code », « virement », « solde », « ordonnance », « dossier médical » ;
- ta **liste perso** d'applis ou de sujets à traiter comme sensibles (par exemple : impôts, avocat, mon employeur).

Si l'écran devient sensible **en cours de tâche**, Daniel bascule sur l'IA du téléphone et le dit (« Données sensibles détectées : je continue avec l'IA du téléphone »). Sans IA du téléphone installée, il s'arrête plutôt que d'envoyer quoi que ce soit sur internet.

> **À savoir sur Gemini gratuit** : en France et dans l'Union européenne, Google applique à l'offre gratuite les mêmes règles qu'à l'offre payante (tes échanges ne servent pas à améliorer ses produits). Ailleurs, l'offre gratuite peut les utiliser et les faire relire par des personnes. Dans tous les cas, ce que Daniel repère comme sensible n'est pas envoyé, sauf si tu le permets.

Pour décrire ce que voit la caméra ou trouver un objet, il faut une IA qui voit : **Gemma 4**, **Gemini** ou une **IA payante**. La lecture de texte et la traduction de la visionneuse, elles, marchent sans IA et sans internet.

---

## Confidentialité

Le détail complet est dans la **[politique de confidentialité](docs/CONFIDENTIALITE.md)**. L'essentiel :

- **Pas de compte, pas de publicité, pas de statistiques.** Daniel n'a pas de serveur.
- **Le mot « Daniel » est écouté sur le téléphone**, sans internet (Vosk).
- **Tes commandes** passent par la reconnaissance vocale d'Android (sur le téléphone quand le français hors ligne est installé, sinon par les services de Google selon ton téléphone).
- **Les yeux de Daniel** lisent le texte de l'image sur le téléphone avant tout envoi en ligne. Une photo n'est prise que si tu la demandes, et elle n'est pas gardée. Daniel ne reconnaît pas l'identité des personnes.
- **Rien ne part sur internet sauf si tu ajoutes une clé Gemini ou une clé d'IA payante.** Dans ce cas, pour les demandes non sensibles, le contenu de l'écran (texte et captures, que tu peux couper dans les paramètres), les photos de la caméra pour « décris » / « trouve », les pages scannées et les questions sont envoyés au fournisseur choisi (Google, Anthropic, OpenAI ou Mistral). **Ce qui paraît sensible reste sur le téléphone** (voir [IA mixte](#le-sensible-détecté-tout-seul)) ; cette détection peut se tromper, relis ce que tu montres à une IA en ligne.
- **Vérifier un message** se fait sur le téléphone. Dans cet écran, le message ne part vers une IA que si tu touches « Demander aussi l'avis de l'IA ».
- **Un courrier privé** ne part vers une IA en ligne qu'après ton « oui », et les numéros de compte, de carte et de dossier sont cachés avant l'envoi.
- **Les clés API** sont enregistrées en privé sur le téléphone et envoyées uniquement au fournisseur concerné.
- **La visionneuse** traduit et lit le texte (OCR) **sur le téléphone** : les modèles de traduction et de lecture sont téléchargés une seule fois depuis Google, puis tout marche sans internet. Les codes QR sont lus sur le téléphone.
- **Le PDF scanné** est mis en forme par l'IA choisie pour le scan : avec l'IA du téléphone, rien ne sort du téléphone ; avec une IA en ligne, les images des pages sont envoyées au fournisseur (sauf page sensible). Le PDF est enregistré sur le téléphone, dans Téléchargements › Daniel.
- **La santé du téléphone** est analysée entièrement sur le téléphone. Pour une demande de rangement libre, l'IA reçoit seulement ta phrase et un résumé (nombre de photos, vidéos, captures…), jamais tes fichiers.
- **La description de la caméra** : avant tout envoi, le texte de l'image est lu sur le téléphone ; si l'image paraît sensible, elle ne part pas sur internet, ni vers l'IA en ligne, ni vers la recherche web.
- **Tes fichiers et l'historique des rangements** restent sur le téléphone. Rien n'est supprimé directement : tout passe d'abord par la corbeille de 30 jours.
- **Le gestionnaire de réseau** mesure ta connexion depuis le téléphone. Le test de débit télécharge un fichier de test depuis Cloudflare (speed.cloudflare.com), sans envoyer tes données. La localisation n'est demandée que pour afficher le nom du Wi-Fi et les réseaux voisins.
- **La mémoire** (tâches apprises, raccourcis) est enregistrée sur le téléphone, et tu ne gardes que les tâches que tu as validées.
- **Les contacts** sont cherchés sur le téléphone pour appeler ou envoyer un SMS.

<details>
<summary>Pourquoi autant d'autorisations ?</summary>

| Autorisation | À quoi elle sert |
|---|---|
| Micro, service au premier plan | Entendre « Daniel » et tes commandes |
| Accessibilité | Lire l'écran, toucher, défiler, écrire, faire des captures |
| Caméra | Les yeux de Daniel et la visionneuse (caméra arrière) |
| Notifications | Notification d'écoute, alertes après une mise à jour |
| Superposition | La bulle flottante et la carte des étapes |
| Appels, contacts, SMS | « appelle Marie », « envoie un SMS à Paul » |
| Son, Ne pas déranger, réglages système | Volume, modes, luminosité |
| Réveil | « réveil à 7 heures 30 », minuteurs |
| Photos, vidéos, audio, accès à tous les fichiers (facultatif) | Santé du téléphone : doublons, gros fichiers, vieilles captures, vieux APK, rangement du stockage |
| Données d'utilisation | Santé du téléphone : applis inutilisées, leur taille et leur cache ; réseau : données consommées par appli |
| État du réseau et du Wi-Fi, localisation (sur demande) | Gestionnaire de réseau : état de la connexion, nom du Wi-Fi et réseaux voisins (Android exige la localisation pour les afficher) |
| Lecture des réglages de synchronisation | Santé du téléphone : savoir si la synchronisation automatique des comptes est active (lecture seule, jamais modifiée) |
| Internet, installation d'applis | Télécharger l'IA du téléphone et les mises à jour, utiliser Gemini ou une IA payante |
| Démarrage, batterie | Redémarrer après le démarrage du téléphone et rester actif |

</details>

---

## Téléphones compatibles et astuces

- **Android 8.0 ou plus** (API 26).
- IA du téléphone : téléphones **64 bits** (presque tous les téléphones récents). Sur les anciens téléphones 32 bits, tout le reste fonctionne, avec Gemini ou une IA payante pour l'IA.

### Xiaomi / Redmi / POCO (MIUI / HyperOS)

MIUI est le plus strict avec les applis installées hors Play Store :

- **Accessibilité** : **Paramètres › Paramètres supplémentaires › Accessibilité › Applications téléchargées › Daniel** (le bouton de Daniel essaie plusieurs écrans pour t'y emmener).
- **Démarrage automatique** : active-le pour Daniel.
- **Batterie** : choisis **« Aucune restriction »**.
- Sans ces deux réglages, MIUI endort le service d'accessibilité et Daniel ne peut plus toucher l'écran. Le bouton **« Empêcher qu'Android l'arrête »** (accueil ou Paramètres › Autorisations) t'y emmène.

### Samsung (One UI)

- **Paramètres › Accessibilité › Applications installées › Daniel**.
- **Paramètres › Applications › Daniel › Batterie › Non restreinte**, et vérifie que Daniel n'est pas dans les « applis en veille ».

### Android 13 et plus

- « **Paramètre restreint** » sur l'accessibilité : **Infos sur l'appli › ⋮ › Autoriser les paramètres restreints**.
- Autorise les notifications quand Daniel le demande (nécessaire pour l'écoute en continu).

---

## FAQ / Dépannage

<details>
<summary><b>Daniel ne réagit pas quand je dis « Daniel »</b></summary>

Vérifie que l'écoute est lancée (notification permanente « Daniel »), que le micro est autorisé et qu'une autre appli n'utilise pas le micro (appel, enregistrement). Parle normalement, à une distance raisonnable. Tu peux toujours toucher la bulle pour parler.
</details>

<details>
<summary><b>Il comprend mais ne touche pas l'écran</b></summary>

Le contrôle de l'écran (accessibilité) est coupé. Android le désactive parfois après une mise à jour ou pour économiser la batterie. Ouvre Daniel : la carte de configuration (ou Paramètres › Autorisations, statut « À activer ») te ramène au bon réglage. Sur Xiaomi, active aussi le démarrage automatique et la batterie « Aucune restriction ».
</details>

<details>
<summary><b>Le service d'accessibilité est grisé (« paramètre restreint »)</b></summary>

Android 13+ : Infos sur l'appli › ⋮ › Autoriser les paramètres restreints, puis réactive Daniel dans l'accessibilité.
</details>

<details>
<summary><b>« Application non installée » pendant une mise à jour</b></summary>

La version installée a été signée avec une autre clé (par exemple compilée par toi-même). Désinstalle Daniel puis installe l'APK officiel.
</details>

<details>
<summary><b>Le téléchargement de l'IA du téléphone n'est pas proposé</b></summary>

Ton téléphone est en 32 bits : l'IA du téléphone n'y fonctionne pas. Utilise une clé Gemini gratuite (ou une IA payante). Les demandes sensibles ne pourront alors pas passer par l'IA : utilise une commande précise.
</details>

<details>
<summary><b>« Ceci touche des données sensibles : je ne les envoie pas sur internet »</b></summary>

Daniel a détecté une donnée sensible (appli de banque, mot de passe, IBAN…) et l'IA du téléphone n'est pas installée. Installe-la dans Paramètres › Intelligence artificielle, ou utilise une commande précise. Tu peux aussi couper « Ne jamais les envoyer à une IA en ligne » dans Paramètres › Confidentialité et sécurité, mais ce n'est pas conseillé.
</details>

<details>
<summary><b>Ma clé Claude Pro ne marche pas</b></summary>

L'abonnement Claude Pro ne donne pas accès à l'API. Crée une clé API sur [console.anthropic.com](https://console.anthropic.com/settings/keys) (facturée à l'usage) et colle-la dans Paramètres › Intelligence artificielle › IA payante (facultative).
</details>

<details>
<summary><b>Ma clé Gemini est refusée</b></summary>

Touche « Vérifier ma clé » dans Paramètres › Intelligence artificielle : Daniel te dit pourquoi. Le plus souvent, la clé n'est pas entière : recopie-la depuis [Google AI Studio](https://aistudio.google.com/apikey) avec l'icône de copie, puis touche « Coller ma clé ». Si elle date d'avant juin 2026, crées-en une nouvelle : Google a changé ses clés. Si la limite gratuite est atteinte, attends : elle se remet à zéro, en général le lendemain. Voir [Obtenir une clé Gemini gratuite](#obtenir-une-clé-gemini-gratuite).
</details>

<details>
<summary><b>L'IA est lente</b></summary>

Le premier essai d'une tâche prend du temps ; ensuite Daniel la rejoue sans IA en quelques secondes. Utilise des commandes directes quand c'est possible, crée tes raccourcis (« quand je dis… fais… ») ou passe en mode Automatique avec une clé Gemini, plus rapide que l'IA du téléphone.
</details>

<details>
<summary><b>La traduction ne s'affiche pas la première fois</b></summary>

Le traducteur de cette langue se télécharge (environ 30 Mo, une seule fois) : Daniel affiche le temps restant. La traduction apparaît dès que la langue est prête, ensuite plus besoin d'internet.
</details>

<details>
<summary><b>J'ai trouvé un bug / j'ai une idée</b></summary>

Ouvre une [issue](../../issues/new/choose) : indique le modèle de ton téléphone, la version d'Android, la version de Daniel, l'IA utilisée, ce que tu as dit et ce qui s'est passé.
</details>

---

## Notes de version

Toutes les versions sont détaillées dans **[CHANGELOG.md](CHANGELOG.md)**.

**Daniel 1.14.1** — la photo se cadre à la voix, et Daniel la prend tout seul quand le texte est entier. Paramètres en un menu court, une page par besoin (Bilan, Accélérer, Ranger), nouvelles clés Gemini acceptées, journal de ce qui a été fait avec ton accord. Tout ce qui est supprimé passe par la corbeille.

**Daniel 1.14** — tes applis installées avant les sites, avec la recherche dans l'appli (« cherche vélo sur Leboncoin »). Un « oui » qui nomme le geste et la personne avant tout envoi, paiement ou suppression. « Vérifier un message » sans IA ni autorisation, écrire à Daniel sans micro, accueil utile dès la première minute.

**Daniel 1.13.1** — missions longues (Daniel fait un plan, travaille seul, demande ton accord avant tout envoi, paiement ou suppression, puis fait un compte rendu) et journal des missions. Tout se fait aussi au doigt (Écrire à Daniel, Confier une tâche, Dépannage, Est-ce une arnaque ?), avec des bulles d'aide sur chaque écran et un accueil à 6 tuiles.

**Daniel 1.12** — « Regarde-moi faire » (Daniel apprend une tâche en te regardant) et « Montre-moi comment » (il entoure l'endroit à toucher, tu fais le geste).

**Daniel 1.11** — « Quand… alors… » : des automatisations créées à la voix (batterie, chargeur, casque, voiture, Wi-Fi, messages, heure fixe).

**Daniel 1.10** — anti-arnaque (alerte à voix haute sur les messages suspects, vérification à la demande) et courrier expliqué (une lettre photographiée, expliquée en mots simples, avec rappel avant l'échéance).

**Daniel 1.9.2** — la traduction par caméra passe en mode photo : texte complet traduit et affiché proprement, lu à voix haute sur demande, avec copie, partage et ajout à l'agenda. La traduction en direct sur l'image est retirée.

**Daniel 1.9.1** — « Démarrer Daniel » attend le mot « Daniel », recherche internet seulement si tu la demandes, DNS privé et autres réglages, Entretien plus clair. Corrections : bulle masquée qui réapparaissait, événements sur une journée entière, texte de médicament gardé sur le téléphone, suppression des dossiers vides plus sûre.

**Daniel 1.9** — dépannage et réglages à la voix : dis « je n'entends pas mes appels » ou « ma batterie se vide trop vite », Daniel trouve le réglage en cause et corrige après ton accord. Une quarantaine de réglages s'ouvrent par leur nom.

**Daniel 1.8.6** — « supprime les dossiers vides » trouve vraiment les dossiers vides (jamais ceux d'Android), et l'IA dit ce qu'elle ne sait pas faire au lieu de proposer une liste sans rapport.

**Daniel 1.8.5** — voir puis agir :

- **Voir puis agir** : montre une affiche, une carte de visite ou une facture, Daniel propose l'action (agenda, contact, rappel) et ouvre l'écran prérempli si tu dis oui.
- **Le visage passe dans la bulle** : expressions selon ce que fait Daniel, sans caméra ni écran en plus. L'écran visage plein écran est retiré.
- **Les yeux de Daniel** : nouvel écran caméra (Décrire, Agir, Lire), tuile « Décrire » sur l'accueil.

**Daniel 1.8.4** — commandes au regard retirées (clins d'œil, clavier des yeux, lecture mains libres), car peu fiables. Pour piloter sans parler ni toucher, Daniel guide vers les contacteurs caméra d'Android.

**Daniel 1.8.3** — plus simple et recentré :

- **Entretien** : santé, fichiers et connexion réunis dans une seule tuile. Accueil allégé.
- **Rangement compris par l'IA**, même pour une demande complexe (plusieurs actions, exceptions, dates), étape par étape et toujours confirmé.
- **Optimiser** : l'essentiel d'abord. **État de la connexion** reformulé.
- Retirés car déjà faits par le téléphone : tuile QR codes et bouton Copier.

**Daniel 1.8.2** — fichiers, réseau et optimisations :

- **Mes fichiers** : explorateur, corbeille de 30 jours, historique des rangements avec annulation, dossiers « Rangé par Daniel ».
- **Optimiser le système et le matériel** : 34 points « Sans risque » ou « Avancé », triés par gain. Conseils pour un téléphone plus mis à jour.
- **Gestionnaire de réseau** : « Mon internet marche ? », débit, latence, DNS, données par appli, Wi-Fi voisins.
- **Visionneuse** : traduction à l'endroit et sans chevauchement, outil Copier (texte d'origine ou traduction).
- **Commande au regard** : 3 clins d'œil droits pour parler, clavier plus rapide (pointeur aimanté, maintien 1,2 s, mots appris, Envoyer à Daniel, Contacts).
- **Description approfondie** avec recherche web, jamais en ligne si l'image paraît sensible. **Mémoire** : seules les tâches validées sont gardées.
- **Guide de la clé Gemini** pas à pas, avec « Coller la clé » et « Tester la clé ».

**Daniel 1.8.1** — fiabilité : détection du sensible plus juste, suppression de fichiers et mises à jour plus sûres, guide à jour, modes d'IA expliqués en une ligne, écoute de chaque voix avant de la choisir.

**Daniel 1.8** — le copilote :

- **IA mixte** : le sensible est détecté tout seul et reste sur le téléphone (IA locale), le reste passe par Gemini gratuit, avec Claude, OpenAI ou Mistral en renfort (clé API facultative). Réglage par usage.
- **Accueil et paramètres séparés**, avec des statuts clairs « Autorisé / À autoriser ».
- **Santé du téléphone** : tableau de bord complet, optimisations proposées, rangement du stockage à la demande et après confirmation.
- **Mémoire sélective** : recherche, éléments gardés, oubli automatique, guidage de la mémoire par l'IA.
- **Plus réactif** : réponse quasi immédiate au mot « Daniel », relance rapide (« Pardon, répète ? »).
- **Voix masculine naturelle**, voix et vitesse au choix.
- **Visionneuse** : traduction stable, temps restant du téléchargement de la langue, bouton Stop. **Scan PDF** plus rapide et complet, titre compris.
- Nouvelle définition : « Le copilote de ton téléphone : il écoute, voit, agit et veille sur ton Android. »
- APK d'environ 77 Mo.

---

## Pour les développeurs

### Technologies

| | |
|---|---|
| Langage | Kotlin 2.4.21 |
| Build | Gradle 8.14.3, Android Gradle Plugin 8.13.2, JDK 17 |
| SDK | compileSdk 36, targetSdk 36, minSdk 26 |
| Caméra | CameraX 1.7.0 |
| Vision | ML Kit (Play services) : reconnaissance de texte (latin, chinois, japonais, coréen, devanagari), traduction sur l'appareil, scanner de documents, lecture de codes-barres |
| IA du téléphone | LiteRT-LM 0.21.0 |
| IA en ligne | API REST de Gemini, Anthropic (Messages), OpenAI et Mistral via `HttpURLConnection` (pas de SDK, pour garder l'APK léger) |
| Mot d'activation | vosk-android 0.3.75, modèle `vosk-model-small-fr-0.22` (inclus) |
| Reconnaissance vocale | `SpeechRecognizer` d'Android |

### Compiler

```bash
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleCompletRelease   # → app/build/outputs/apk/complet/release/app-complet-release.apk
```

Le même code donne **deux éditions** :

| Édition | Pour qui | Différence |
|---|---|---|
| `complet` | GitHub (l'APK de cette page) | Tout ce qui est décrit ici |
| `play` | Google Play (pas encore publiée) | L'IA répond et montre où toucher, mais ne touche jamais l'écran elle-même : les règles de Google l'interdisent. Pas de missions, ni de rangement des fichiers, ni de SMS envoyé directement |

Ce qui les sépare est écrit dans l'objet `Edition` (`app/src/complet`, `app/src/play`). Les tests communs passent dans les deux : `./gradlew -Probolectric=true testCompletDebugUnitTest testPlayDebugUnitTest`.

La clé de signature de publication (`keystore/daniel.jks`) **n'est pas dans le dépôt** : sans elle, l'APK est signé avec la clé de debug. Il s'installe, mais ne peut pas mettre à jour l'APK officiel (et inversement).

### Architecture

Code dans [`app/src/main/java/com/daniel/voice/`](app/src/main/java/com/daniel/voice/) :

| Fichier | Rôle |
|---|---|
| `VoiceService` | Service au premier plan : micro, mot d'activation, reconnaissance des commandes, relance rapide |
| `WakeWordEngine` | Détection hors ligne de « Daniel » avec Vosk |
| `CommandProcessor` | Règles en français, enchaînements (« puis »), alias |
| `Missions`, `MissionsActivity` | Missions longues (plan, étapes, notes, relecture, compte rendu) et journal des missions |
| `TasksHubActivity` | Écran « Confier une tâche » |
| `TutorialBubbles` | Bulles d'aide (visites guidées, une fois par écran, « Revoir l'aide ») |
| `TaskRecorder` | « Regarde-moi faire » : gestes observés transformés en tâche apprise |
| `Automations`, `AutomationEngine`, `AutomationsActivity` | « Quand… alors… » : analyse de la phrase, déclencheurs, liste des automatisations |
| `ScamDetector`, `ScamActivity` | Anti-arnaque : règles locales sur les messages, écran « Vérifier un message », avis de l'IA à la demande |
| `AppCatalog`, `InstalledApps`, `AppCommands`, `MagnifierSearch`, `AppsActivity` | Applis installées : catalogue de services, index tenu à jour, « va sur… », « cherche… sur… », recherche par la loupe, écran « Mes applications » |
| `ConsentGuard`, `Questions`, `AskCard`, `AnswerReceiver` | Accord obligatoire avant d'envoyer, publier, payer, supprimer, installer ou autoriser ; question à voix haute, sur une carte et en notification |
| `QuietDaniel`, `Replies` | Demandes écrites ou touchées sans micro, réponses affichées à l'écran |
| `LetterExplainer` | Courrier expliqué : résumé simple, action, échéance et rappel |
| `PhotoTranslator` | Traduction en mode photo : lecture du texte dans l'ordre, langue, traduction (IA ou hors ligne) |
| `SearchIntent` | Distingue recherche internet demandée, question à voix haute, caméra et action sur le téléphone |
| `Helpdesk` | Dépannage à la voix (constats, corrections après un oui) et accès direct aux réglages (`SettingsGuide`, `Troubleshoot`) |
| `AiAgent` | Boucle d'agent sur l'écran, bascule sur l'IA du téléphone si l'écran devient sensible, rejeu des tâches apprises |
| `AiRouter` | Aiguillage de l'IA mixte : modes, réglages par usage, détection du sensible |
| `CloudAi` | Appels à Gemini et aux IA payantes (Claude, OpenAI, Mistral) |
| `AiText` | Question texte simple avec l'aiguillage mixte |
| `LocalAi` | IA du téléphone : LiteRT-LM et catalogue de modèles |
| `AiVision` | Description d'images (rapide puis approfondie, avec recherche web), recherche d'objets |
| `ControlService` | Service d'accessibilité : gestes, clics, texte, captures d'écran |
| `Shortcuts` | Raccourcis personnels et tâches apprises (éléments gardés, oubli automatique) |
| `MemoryActivity` | Mémoire sélective : recherche, garder, oublier, guidage par l'IA |
| `TaskStatus` | Étapes en cours et temps restant estimé |
| `EyesActivity`, `AimGuide`, `SeeAndAct` | Les yeux de Daniel (décrire, lire, trouver), cadrage guidé à la voix et Voir puis agir (agenda, contact, rappel) |
| `Bubble`, `BubbleFace` | Bulle flottante et son visage expressif |
| `ViewerActivity` | Visionneuse : traduction, scan PDF, QR codes |
| `CodeOverlayView` | Cadres des codes QR dans la visionneuse |
| `PdfScanner` | Scan en PDF organisé (pages en parallèle, contrôle de complétude, correction des mots mal lus) |
| `MaintenanceActivity` | Entretien : vérifier un message, courrier, applications, santé, fichiers, connexion, dépannage |
| `HealthActivity`, `HealthAnalyzer`, `HealthViews`, `PanelViews` | Pages Bilan de santé, Accélérer le téléphone et Ranger mes fichiers ; note, conseils, graphiques ; titre et boutons communs |
| `DeviceInfo` | Lecture du stockage, des applis, du système, de la RAM, du CPU, du GPU, de la batterie, de l'écran et du réseau |
| `StorageAssistant` | Plans de rangement du stockage (vérifiés puis confirmés), dossiers « Rangé par Daniel » |
| `StorageHistory` | Historique des rangements et annulation |
| `FileManagerActivity`, `DanielTrash` | Explorateur « Fichiers et espace libre », corbeille de 30 jours |
| `SystemOptimizer` | Points de la page « Accélérer le téléphone » (`OptimizerLogic` : états, gains, tri) |
| `SecurityAdvisor` | Conseils pour un téléphone que le fabricant ne met plus à jour |
| `NetworkActivity`, `NetworkInfo`, `NetworkTools` | Page « Tester internet » : connexion, débit, latence, DNS, données par appli, Wi-Fi voisins |
| `GuideActivity`, `Features` | Guide « Tout ce que Daniel sait faire » (`Features` = liste des fonctions) |
| `MainActivity` | Accueil : exemples et champ pour écrire, étape de réglage, 6 tuiles, carte de mise à jour |
| `Edition`, `ConsentActivity`, `GuideSteps`, `AiReportActivity` | Ce qui sépare les deux éditions ; écran d'accord, guidage sans geste de l'IA et signalement d'une réponse (édition Google Play) |
| `SettingsActivity` | Paramètres : autorisations, écoute et voix, IA, mémoire, historique |
| `DanielScreen` | Base commune des écrans (thème, cartes, boutons, interrupteurs) |
| `Prefs` | Réglages enregistrés sur le téléphone |
| `Permissions` | Ce qui manque et pourquoi, ouverture du bon réglage, même quand Android ne pose plus la question |
| `Updater` | Vérification, téléchargement et installation des mises à jour |
| `Bubble` | Bulle flottante |
| `PhoneActions` | Appels, SMS, son, lampe, réveil… |
| `AppLauncher` | Recherche et lancement des applis |
| `Speaker`, `VoicePicker` | Synthèse vocale (voix masculine automatique), choix de la voix et de la vitesse |
| `DanielTileService` | Tuile des réglages rapides |
| `BootReceiver`, `UpdateReceiver` | Redémarrage après démarrage du téléphone et après mise à jour |

### Comment Daniel est construit

Daniel est développé avec une équipe d'agents IA, chacun avec un rôle professionnel précis, définis dans [`.claude/agents/`](.claude/agents/) :

| Agent | Rôle |
|---|---|
| Chef de projet (orchestrateur) | Pilote le projet, teste l'application, vérifie le dépôt et renvoie chaque erreur à l'agent responsable |
| Ingénieur qualité | Écrit et lance les tests, relit le code à risque, tient [docs/QA.md](docs/QA.md) |
| Ingénieur voix | Mot d'activation, écoute, synthèse vocale, commandes |
| Ingénieur vision | Yeux de Daniel (caméra), visage de la bulle |
| Ingénieur caméra et documents | Visionneuse, traduction en photo, QR codes, scan vers PDF |
| Ingénieur IA | IA mixte (locale, Gemini, payantes), détection du sensible, agent sur l'écran |
| Ingénieur système Android | Santé du téléphone, stockage, autorisations, compilation |
| Développeur interface | Accueil, paramètres, mémoire, guide, mises à jour |
| Designer pédagogique | Bulles d'aide type tutoriel et présentation simple pour tout public |
| Rédacteur technique | README, CHANGELOG, documentation |
| Illustrateur | Illustrations de l'application, visuels de la fiche Play Store |
| Panel de testeurs utilisateurs | Sept profils joués par l'IA (senior, malvoyant, mobilité réduite, lycéen, cheffe d'entreprise, technicien, parent) : des pistes d'amélioration, pas des avis de vraies personnes |
| Analyste du retour d'expérience | Trie les retours, choisit les corrections et vérifie qu'elles règlent bien le problème |

Boucle de travail : modification, puis tests (JVM, téléphone simulé avec Robolectric, lint), captures d'écran, panel, analyse des retours, corrections, puis relecture.
Chaque problème trouvé retourne à l'agent responsable, puis un nouveau contrôle est fait.
La publication n'a lieu que lorsque tout est vert.
Suivi public : [docs/QA.md](docs/QA.md) (problèmes techniques) et [docs/RETOURS-UTILISATEURS.md](docs/RETOURS-UTILISATEURS.md) (retours du panel).

### Publier une version (résumé)

1. Augmente `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Compile l'APK **signé avec la clé de publication**.
3. Sur la branche `updates`, remplace `Daniel.apk` et `latest.json`.
4. Ajoute la version dans [CHANGELOG.md](CHANGELOG.md) (avec le lien vers le commit).

Procédure détaillée et format de `latest.json` : **[docs/RELEASING.md](docs/RELEASING.md)**.

---

## Identité visuelle

<p align="center"><img src="brand/daniel-illustration.png" alt="Illustration Daniel" width="560"></p>

| | |
|---|---|
| Signature | « Le copilote de ton téléphone : il écoute, voit, agit et veille sur ton Android. » |
| Dégradé | indigo `#5B5BF7` → cyan `#22D3EE` |
| Fond | bleu nuit `#0E1133` |
| Police | [Outfit](https://fonts.google.com/specimen/Outfit) (SIL Open Font License) |
| Fichiers | [`brand/`](brand/) : logo clair et sombre, emblème, icône, illustration (SVG et PNG) |

<p align="center">
  <img src="brand/daniel-embleme.png" alt="Emblème" height="96">
  &nbsp;&nbsp;
  <img src="brand/daniel-icone.png" alt="Icône" height="96">
</p>
