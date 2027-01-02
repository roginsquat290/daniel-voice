# Développer Guidâge

Guidâge est une application Android native, en Kotlin, avec une seule bibliothèque : [ONNX Runtime](https://github.com/microsoft/onnxruntime), qui calcule [les voix naturelles](VOIX.md) dans le téléphone. Son seul serveur est facultatif : c'est [le relais](../relais/README.md) de l'IA incluse. Elle parle français et anglais. Son identifiant, `com.pasapasdev.guidage`, ne doit plus jamais changer : une mise à jour ne s'installerait plus par-dessus.

- [Compiler](#compiler)
- [Les deux éditions](#les-deux-éditions)
- [Le chemin d'une demande](#le-chemin-dune-demande)
- [Où se trouve quoi](#où-se-trouve-quoi)
- [Les trajets connus d'avance](#les-trajets-connus-davance)
- [Les questions fréquentes](#les-questions-fréquentes)
- [Les langues](#les-langues)
- [Tester](#tester)
- [Essai sur un vrai téléphone](#essai-sur-un-vrai-téléphone)
- [Les images](#les-images)
- [Règles d'écriture](#règles-décriture)
- [Identité visuelle](#identité-visuelle)

## Compiler

Il faut le JDK 17 et le SDK Android 36.

```bash
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleCompletRelease
# app/build/outputs/apk/complet/release/app-complet-release.apk
```

Sans la clé de publication, l'APK est signé avec la clé de debug : il s'installe, mais ne remplace pas l'APK officiel. Voir [Publier une version](RELEASING.md).

## Les deux éditions

- **`complet`**, celle de ce dépôt : elle cherche et installe ses mises à jour. Pendant un pas à pas, elle peut ouvrir une appli du trajet et écrire un texte déjà connu dans un champ vide.
- **`play`**, préparée pour Google Play et pas encore publiée : l'utilisateur fait chaque geste, accepte d'abord la lecture de l'écran dans l'appli, et peut signaler une réponse de l'IA.

Ce qui les sépare tient dans l'objet `Edition` (`app/src/complet` et `app/src/play`).

## Le chemin d'une demande

```mermaid
flowchart TD
    A["Demande dite, écrite<br>ou envoyée par un proche"] --> B["Hand.way"]
    B -->|réglage du téléphone| C["SettingsGuide<br>ouvre la page"]
    B -->|question connue| D["AnswerActivity<br>Gemini, sinon la réponse prête"]
    B -->|trajet connu| E["GuideLibrary ou RouteBook"]
    B -->|recherche internet| K["WebSearch<br>les mots et le site"]
    K --> L["WebCoach<br>entoure le bon résultat"]
    L --> I
    B -->|autre demande| F["GuideAi<br>Gemini écrit le trajet"]
    F -->|sujet sensible| G["Refus, rien ne part"]
    B -->|plusieurs sens possibles| J["Une question,<br>avec de grands boutons"]
    J --> B
    E --> H["GuideRunner<br>suit les gestes, sans IA"]
    F --> H
    H --> I["GuideOverlay<br>anneau et consigne"]
```

## Où se trouve quoi

Le code est dans [`app/src/main/java/com/pasapasdev/guidage`](../app/src/main/java/com/pasapasdev/guidage).

**Pas à pas**

- `Hand` : ce qu'on fait d'une demande
- `GuideLibrary`, `RouteBook` : les trajets connus d'avance, et ceux déjà montrés
- `GuideAi` : les autres. L'IA donne tout le chemin en une réponse, lue au fil de l'eau
- `GuideRunner`, `GuidePhone` : le téléphone suit chaque geste, sans IA
- `GuideSight` : ce qui n'était pas prévu : une fenêtre à fermer, des profils entre lesquels choisir, la touche du clavier qui valide
- `GuideField` : quoi écrire dans un champ comme « À » ou « Objet »
- `GuideOverlay`, `GuidePlace`, `GuideText` : l'anneau, la main et la consigne, sa place, ses mots
- `SettingsGuide` : les pages de réglages par leur nom

**Recherche internet**

- `WebSearch` : reconnaît une recherche, choisit ce qu'il faut écrire, et lit les adresses affichées
- `WebSites` : les sujets où un faux site coûte cher, et [les sites officiels](SITES.md) montrés à la place. Sur ces sujets, rien ne part vers l'IA
- `WebAi` : pour le reste, les mots et le site demandés à l'IA en silence. Guidâge n'ouvre jamais son adresse : la personne dit oui, puis le site n'est entouré que s'il est dans les résultats
- `WebCoach` : le bon résultat entouré, jamais une publicité, puis l'adresse lue dans la barre du navigateur

**Réponses**

- `AnswerActivity`, `AnswerAi`, `AnswerText` : la page, la question posée à Gemini, la lecture de sa réponse
- `ReadyAnswers`, `UnknownNumber`, `Numbers` : les faits vérifiés, et la réponse sans IA
- `Demo`, `DemoPainter`, `DemoView` : les gestes dessinés et animés, quand le guidage est impossible : les boutons du téléphone, un ordinateur
- `HandShape` : la main de tous les dessins, tracée en millimètres, aux vraies proportions

**Tours de main**

- `TaskRecorder`, `TaskStep` : voir un geste, et ce qu'on en retient. Jamais un mot de passe, un code ou un numéro de carte
- `Gestures`, `KnackRunner` : refaire la tâche. Un bouton introuvable rend la main à la personne
- `Knacks`, `KnacksActivity` : les garder, la page
- `ConsentGuard`, `Pill` : la question avant un geste qui engage, la pastille en haut de l'écran

**Réflexes**

- `Automations`, `Reflexes` : la phrase comprise, en français et en anglais
- `ReflexTime` : son moment, comme « tous les lundis à 8 h et 20 h » ou « le 12 mars à 10 h »
- `AutomationEngine`, `Reminders` : son déclenchement, et le rappel affiché en grand
- `RuleActions` : la liste fermée des actions. Aucune n'écrit à quelqu'un, n'appelle ou ne paie
- `ReflexAi` : une phrase que Guidâge ne comprend pas, mise en forme par l'IA. Le code refuse en entier un brouillon qui contient autre chose que les déclencheurs et les actions de ces listes, et le nom d'une personne doit venir de la phrase
- `ReflexIdeas`, `ReflexActivity`, `AutomationsActivity` : les idées toutes prêtes, l'écran où un réflexe se relit avant d'être activé, la liste

**Premiers pas et bulles d'aide**

- `WelcomeActivity` : le premier lancement, une chose par écran
- `ScreenSetupActivity`, `Rehearsal`, `SpeechBubble` : le contrôle de l'écran, et le dessin sur lequel on s'entraîne, messages qui font peur compris
- `AiSetupActivity`, `KeyScreen`, `KeyCoach` : dire oui à l'IA incluse, ou ajouter sa clé : la reprendre une fois copiée, montrer où toucher sur la page de Google
- `Tour`, `Bubbles` : les bulles de chaque écran. **Un nouvel écran a toujours ses bulles** ; `ToursTest` et `BubblesUiTest` vérifient qu'elles montrent un vrai bouton
- `Dictation`, `Letters` : la dictée du téléphone, les grandes lettres

**Aider un proche**

- `HelpActivity` : ce qu'envoie le proche
- `HelpLink`, `RelativeActivity` : le lien, et la page qui le montre avant de l'appliquer
- `Helper` : les messages « Guidâge : … », et ce qui est refusé
- [`docs/aide`](aide) : la page web. Elle est servie par GitHub Pages (réglages du dépôt > Pages > `main`, `/docs`), sans aucun code tiers. Ses liens sont lus par `HelpLink` : change les deux ensemble

**Le reste**

- `ControlService` : service d'accessibilité, lecture de l'écran et gestes
- `AiRouter`, `CloudAi`, `AiRelay`, `GeminiKey` : ce qui est sensible, l'appel à Gemini et son modèle de secours, la clé
- `IncludedAi` : l'IA sans clé, par [le relais](../relais/README.md). Elle n'existe que si l'adresse du relais est donnée à la compilation ([Publier une version](RELEASING.md#lia-incluse)). La clé de la personne, si elle en a une, passe toujours avant
- `AppScreen` : base des écrans, couleurs, cartes, boutons
- `MainActivity`, `SettingsActivity`, `ConsentActivity`, `AiReportActivity` : les autres écrans
- `Say`, `Speaker`, `VoiceActivity` : ce que dit Guidâge, et avec quelle voix
- `NaturalVoice`, `VoicePack` : les voix naturelles, calculées dans le téléphone, et leur paquet ([Les voix](VOIX.md))
- `InstalledApps`, `AppCatalog`, `AppLauncher` : les applis installées
- `Prefs`, `Permissions`, `Updater` : réglages, accords d'Android, mises à jour
- `Folded`, `TextUtil` : comparer une phrase sans ses accents, et la relire avec ses vrais mots
- `OldApp` : retrouve l'application d'avant, qui avait un autre nom, pour proposer de l'enlever

## Les trajets connus d'avance

`GuideLibrary` contient une cinquantaine de demandes courantes, chacune avec ses gestes. Une demande n'est reconnue que si chacun de ses mots est compris : « envoyer un message vocal programmé » part à l'IA. Si un bouton n'est pas à l'écran, parce que l'appli a changé ou que la marque a la sienne, l'IA prend le relais à cet endroit.

Pour en ajouter une, écris la demande et ses gestes dans `GuideLibrary`, avec le nom que TalkBack lit sur chaque bouton, puis une phrase d'essai dans `GuideLibraryTest`. N'écris que des noms vus à l'écran ou dans une aide officielle :

| Appli | Source des noms |
|---|---|
| Gmail | [envoyer un mail](https://support.google.com/mail/answer/6584?hl=fr), [supprimer](https://support.google.com/mail/answer/7401?hl=fr), [signature](https://support.google.com/mail/answer/8395?hl=fr) |
| Messages | [envoyer un SMS](https://support.google.com/messages/answer/6080324?hl=fr), [envoyer une photo](https://support.google.com/messages/answer/6159880?hl=fr), [supprimer](https://support.google.com/messages/answer/7028817?hl=fr), [bloquer](https://support.google.com/messages/answer/7029021?hl=fr) |
| Contacts | [ajouter](https://support.google.com/contacts/answer/1069522?hl=fr), [modifier ou supprimer](https://support.google.com/contacts/answer/7280886?hl=fr) |
| Téléphone | [bloquer un numéro](https://support.google.com/phoneapp/answer/6325463?hl=fr) |
| Google Photos | [partager](https://support.google.com/photos/answer/6131416?hl=fr), [supprimer](https://support.google.com/photos/answer/6128858?hl=fr), [albums](https://support.google.com/photos/answer/6128849?hl=fr), [améliorer une photo](https://support.google.com/photos/answer/9343965?hl=fr) |
| Google Drive | [remplir un PDF](https://support.google.com/drive/answer/9463834?hl=fr&co=GENIE.Platform%3DAndroid), [écrire dessus](https://support.google.com/drive/answer/13207179?hl=fr) |
| Play Store | [mises à jour](https://support.google.com/googleplay/answer/113412?hl=fr), [abonnements](https://support.google.com/googleplay/answer/7018481?hl=fr) |
| Maps | [itinéraire](https://support.google.com/maps/answer/144339?hl=fr), [plans hors connexion](https://support.google.com/maps/answer/6291838?hl=fr) |
| YouTube | [s'abonner](https://support.google.com/youtube/answer/4489286?hl=fr) |
| Chrome | [historique](https://support.google.com/chrome/answer/95589?hl=fr), et les textes de [Chromium](https://github.com/chromium/chromium) pour son menu |
| Instagram | [supprimer son compte](https://www.blogdumoderateur.com/comment-supprimer-desactiver-compte-instagram/) : un guide en français, à confirmer sur un vrai téléphone |
| Horloge | [alarmes](https://support.google.com/clock/answer/2840926?hl=fr) |
| WhatsApp, Facebook | Des guides en français, faute d'avoir pu lire leurs centres d'aide : à confirmer sur un vrai téléphone |

## Les questions fréquentes

L'IA répond la première. `AnswerAi` lui envoie la question avec ce que Guidâge sait de sûr, pour qu'elle n'invente ni bouton ni prix. La voix et la page suivent la même réponse pendant qu'elle s'écrit : une question ne part qu'une fois. Sans IA, ou si Gemini ne répond pas, Guidâge donne sa réponse de secours et dit pourquoi.

`ReadyAnswers` contient ce savoir, pour les questions que l'on pose le plus à Google sur son téléphone. Comme pour les trajets, une question n'est reconnue que si chacun de ses mots est compris : « supprimer une photo sur Instagram » n'est pas « supprimer un compte Instagram ». `UnknownNumber` lit les premiers chiffres d'un numéro, et cache celui d'une personne avant qu'une question parte. Les deux sont de la logique pure, sans Android ni réseau.

Pour ajouter une réponse, écris-la dans `ReadyAnswers`, puis des façons de poser la question et des phrases proches dans `ReadyAnswersTest`. N'écris que ce que dit une source officielle, et garde son lien ici :

| Réponse | Source |
|---|---|
| Capture d'écran, téléphone | [Google](https://support.google.com/android/answer/9075928?hl=fr), [Xiaomi](https://www.mi.com/fr/support/faq/details/KA-915322/), [Samsung](https://www.samsung.com/fr/support/mobile-devices/comment-puis-je-faire-une-capture-d-ecran-avec-mon-smartphone-ou-ma-tablette/) |
| Capture d'écran, ordinateur | [Windows](https://support.microsoft.com/fr-fr/windows/apps/use-snipping-tool-to-capture-screenshots), [Mac](https://support.apple.com/fr-afri/102646) |
| QR code | [Google](https://support.google.com/pixelphone/answer/16561572?hl=fr) |
| Numéro masqué | [Samsung](https://www.samsung.com/fr/support/mobile-devices/comment-masquer-mon-numero-lorsque-j-appelle-avec-mon-smartphone/). Le code `#31#` est le même chez tous les opérateurs |
| Bloqué sur WhatsApp | [WhatsApp](https://faq.whatsapp.com/666362298345682) |
| Supprimer un compte | [Instagram](https://help.instagram.com/139886812848894), [Facebook](https://www.facebook.com/help/224562897555674) |
| Modifier le texte d'un PDF | [Word pour Android](https://play.google.com/store/apps/details?id=com.microsoft.office.word), [Word](https://support.microsoft.com/fr-fr/word/opening-pdfs-in-word) |
| Remplir ou signer un PDF | [formulaire](https://support.google.com/drive/answer/9463834?hl=fr) et [annotations](https://support.google.com/drive/answer/13207179?hl=fr) dans Google Drive |
| Adresse mail | [Google](https://support.google.com/accounts/answer/27441?hl=fr) |
| Origine et prix d'un numéro | [Arcep](https://www.arcep.fr/la-regulation/grands-dossiers-thematiques-transverses/la-numerotation.html), [annuaire des numéros surtaxés](https://www.surmafacture.fr/) |
| Appels indésirables | Service Public : [signaler un appel](https://www.service-public.gouv.fr/particuliers/vosdroits/F36525/0?idFicheParent=F33267), [démarchage interdit sans accord](https://www.service-public.gouv.fr/particuliers/actualites/A19003). CNIL : [prix du 33700](https://cnil.fr/cnil-direct/question/185) |

## Les langues

Guidâge parle français et anglais, avec les mêmes fonctions et les mêmes protections.

- Le code est écrit en français. Tout texte passe par `tr("…")`, et par `sys("…")` quand c'est un nom écrit par Android. Les consignes données à l'IA passent par `ai(français, anglais)`.
- L'anglais est dans [`langues/en.txt`](../app/src/main/resources/langues/en.txt), lu par `Book` : les textes, le nom des boutons, les mots des demandes, les réglages, et ce qui doit rester privé. `LanguagesTest` échoue s'il manque une phrase.
- `Gloss` comprend une demande écrite en anglais, sans IA : chaque expression connue devient les mots français que Guidâge comprend déjà. `Guard` ajoute les mots anglais de ce qui engage ou doit rester privé.
- `Lang` retient la langue choisie, et celle du téléphone : les boutons des applis gardent la leur. `App` et `LanguageActivity` la posent.
- Les numéros de téléphone se lisent selon le pays, avec les règles de [libphonenumber](https://github.com/google/libphonenumber) (Google, licence Apache 2.0).

## Tester

Les tests d'écran tournent sur un téléphone simulé (Robolectric), sans émulateur.

```bash
# Toute la suite, dans les deux éditions
./gradlew -Probolectric=true -PtestForks=3 testCompletDebugUnitTest testPlayDebugUnitTest

# Une seule classe
./gradlew -Probolectric=true testCompletDebugUnitTest --tests 'com.pasapasdev.guidage.HandTest'

# Analyse Android
./gradlew lintCompletDebug lintPlayDebug

# Le relais de l'IA incluse, avec Node 22 ou plus
cd relais && npm test
```

Ce qui a été vérifié, et ce qui reste à essayer sur un vrai téléphone, est dans [QA.md](QA.md). `DocsTest` et `DocsPhrasesTest` relisent cette documentation : version, liens, images, boutons cités, et chaque exemple.

## Les images

Les écrans sont ceux de l'application, capturés sur le téléphone simulé avec des données inventées. Un script les met en page, pour la documentation et pour la fiche Google Play.

```bash
./gradlew -Probolectric=true -Pcaptures=true -PcapturesDir=/tmp/captures \
  :app:testCompletDebugUnitTest --tests com.pasapasdev.guidage.ScreenCapturesTest

node docs/images/source/generer.mjs --captures /tmp/captures
node docs/images/source/generer.mjs --captures /tmp/captures --fiche /tmp/fiche
```

Les mêmes en anglais : ajoute `-PcapturesLang=en` à la première commande, avec un autre dossier, puis `--langue en` aux deux autres.

Il faut Node, Playwright avec Chromium et, pour alléger les images, `pngquant` ou Python avec Pillow.

## Règles d'écriture

- Tutoiement, phrases courtes, mots de tous les jours. Aucun émoji.
- « Guidâge » prend toujours une majuscule.
- L'application fait trois choses. Une fonction qui n'aide pas à savoir « comment faire » n'y entre pas.
- Rien qui engage la personne sans son accord.
- Dans la documentation, le gras désigne un bouton de Guidâge.

## Identité visuelle

Le nom réunit « guide » et « âge ». L'emblème est un G dont la barre est un doigt qui touche.

| | |
|---|---|
| Slogan, pour ceux qui l'installent | « Installe-le une fois. Il leur montre mille fois. » |
| Dans l'application, pour ceux qui s'en servent | « Ton téléphone, du bout du doigt. » |
| Encre et fond sombre | vert sapin `#12332B` |
| Boutons | vert `#1B6B50` |
| Ce qu'il faut toucher | corail `#FF7A45`, et `#B23F14` pour un texte |
| Papier | crème `#FBF6EC` |
| Police des images | [Outfit](https://fonts.google.com/specimen/Outfit), licence SIL Open Font |
| Fichiers | [`brand`](../brand), dessinés par [`dessins.py`](../brand/source/dessins.py) |

## Essai sur un vrai téléphone

`app/src/androidTest` active le contrôle de l'écran, demande un pas à pas et touche chaque endroit entouré. Il faut un appareil : il ne se lance pas avec les autres tests.

`./gradlew :app:assembleCompletDebug :app:assembleCompletDebugAndroidTest` produit les deux fichiers à déposer dans Firebase Test Lab (test d'instrumentation, un téléphone physique, langue française). Aucun compte n'est utilisé sur le téléphone.

`RealPhoneTest` suit les pas à pas les plus demandés. `RealPhoneTestMore` essaie le reste : internet, réflexes, tours de main, voix, et un téléphone réglé autrement ou dérangé en route. `RealPhone` tient ce qu'ils partagent. Choisir 45 minutes : au bout de 40, les essais restants sont sautés pour ne pas perdre les autres.
