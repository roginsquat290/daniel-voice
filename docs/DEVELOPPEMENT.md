# Développer Daniel

Daniel est une application Android native, en Kotlin, sans serveur. Cette page explique comment la compiler, comment elle est organisée et comment elle est testée.

- [Compiler](#compiler)
- [Les deux éditions](#les-deux-éditions)
- [Le chemin d'une demande](#le-chemin-dune-demande)
- [Où se trouve quoi](#où-se-trouve-quoi)
- [Les trajets connus d'avance](#les-trajets-connus-davance)
- [Les questions fréquentes](#les-questions-fréquentes)
- [Tester](#tester)
- [Les images de la documentation](#les-images-de-la-documentation)
- [Les agents](#les-agents)
- [Règles d'écriture](#règles-décriture)
- [Identité visuelle](#identité-visuelle)

## Compiler

Il faut le JDK 17 et le SDK Android 36.

```bash
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleCompletRelease
# app/build/outputs/apk/complet/release/app-complet-release.apk
```

La clé de publication n'est pas dans le dépôt. Sans elle, l'APK est signé avec la clé de debug : il s'installe, mais ne remplace pas l'APK officiel. La publication est décrite dans [Publier une version](RELEASING.md).

| | |
|---|---|
| Langage | Kotlin 2.4, vues Android sans XML de mise en page |
| Compilation | Gradle 8.14, Android Gradle Plugin 8.13 |
| Android | minSdk 26, targetSdk et compileSdk 36 |
| Mot « Daniel » | Vosk 0.3.75 et son petit modèle français, dans l'APK |
| Reconnaissance vocale | `SpeechRecognizer` d'Android |
| Caméra | CameraX 1.7 |
| Lecture, traduction, codes, scan | ML Kit, sur le téléphone |
| IA du téléphone | LiteRT-LM 0.21, avec Qwen3 ou Gemma 4 |
| IA en ligne | API REST de Gemini, Claude, OpenAI et Mistral, sans SDK |

## Les deux éditions

Le même code donne deux applications :

- **`complet`**, celle de ce dépôt. L'IA peut faire les gestes à la place de la personne.
- **`play`**, préparée pour Google Play et pas encore publiée. L'IA répond et montre où toucher, mais ne touche jamais l'écran : les règles de Google l'interdisent. Pas de missions, de rangement de fichiers ni de SMS envoyé directement.

Ce qui les sépare tient dans l'objet `Edition` (`app/src/complet` et `app/src/play`). Tout le reste est commun.

## Le chemin d'une demande

```mermaid
flowchart TD
    A["Voix, bulle ou texte écrit"] --> B["CommandProcessor<br>règles en français"]
    B -->|phrase connue| C["Action immédiate, sans IA"]
    B -->|question| K["AnswerAi<br>l'IA répond, sinon la réponse de secours"]
    B -->|phrase inconnue| D["AiRouter<br>choisit l'IA"]
    D -->|contenu privé| E["IA du téléphone, ou refus"]
    D -->|le reste| F["IA choisie par la personne"]
    E --> G["AiAgent<br>lit l'écran, propose un geste"]
    F --> G
    G --> H["ConsentGuard<br>envoi, paiement, suppression"]
    H -->|oui| I["ControlService<br>fait le geste"]
    H -->|non ou pas de réponse| J["Rien n'est fait"]
```

`ConsentGuard` est du code, pas une consigne donnée à l'IA : un envoi, un paiement ou une suppression ne part pas sans accord, quelle que soit la réponse du modèle.

## Où se trouve quoi

Le code est dans [`app/src/main/java/com/daniel/voice`](../app/src/main/java/com/daniel/voice).

**Écouter et répondre**

- `VoiceService` : service au premier plan, micro, tours de parole
- `WakeWordEngine` : le mot « Daniel », hors ligne
- `CommandProcessor` : règles en français, enchaînements, raccourcis
- `SearchIntent` : recherche internet, question, caméra ou action sur le téléphone
- `Speaker`, `VoicePicker` : voix de Daniel
- `BargeIn`, `TalkButton` : l'interrompre pendant une longue lecture, à la voix ou au doigt
- `QuietDaniel`, `Replies` : demandes écrites, réponses à l'écran
- `AnswerAi`, `AnswerText`, `AnswerActivity` : une question posée à l'IA, sa réponse lue pendant qu'elle s'écrit, et sa page
- `ReadyAnswers`, `UnknownNumber` : ce que Daniel sait de sûr, pour l'IA et comme réponse de secours
- `Bubble`, `BubbleFace` : la bulle et son visage

**Voir**

- `EyesActivity`, `AimGuide` : caméra, cadrage guidé à la voix
- `SeeAndAct` : agenda, contact ou rappel à partir d'une photo
- `LetterExplainer`, `PhotoTranslator` : courrier expliqué, traduction
- `ViewerActivity`, `PdfScanner`, `CodeOverlayView` : scan en PDF, codes QR
- `AiVision` : description, recherche d'un objet

**Agir**

- `ControlService` : service d'accessibilité, lecture de l'écran et gestes
- `AiAgent`, `Missions` : tâches et missions confiées à l'IA
- `GuideRunner`, `GuidePhone` : « Montre-moi comment ». Le téléphone suit chaque geste, sans IA
- `GuideLibrary`, `RouteBook` : les trajets connus d'avance, et ceux déjà montrés
- `GuideAi` : les autres trajets. L'IA donne tout le chemin en une réponse, lue au fil de l'eau
- `GuideOverlay`, `GuidePlace`, `GuideText` : l'anneau et la consigne, la place où elle ne gêne pas, et ses mots
- `ConsentGuard`, `Questions`, `AskCard` : accord avant ce qui compte
- `TaskRecorder`, `Shortcuts` : tâches apprises et raccourcis
- `Automations`, `AutomationEngine` : règles « Quand… alors… »
- `InstalledApps`, `AppCatalog`, `AppCommands`, `MagnifierSearch` : applis installées, recherche dedans
- `PhoneActions` : appels, SMS, son, lampe, réveil

**Veiller**

- `ScamDetector`, `ScamActivity` : arnaques
- `Helpdesk` : dépannage et réglages par leur nom
- `HealthAnalyzer`, `SystemOptimizer`, `SecurityAdvisor`, `DeviceInfo` : santé du téléphone
- `StorageAssistant`, `StorageHistory`, `DanielTrash` : rangement, historique, corbeille
- `NetworkTools`, `NetworkInfo` : test de connexion

**IA**

- `AiRouter` : quelle IA pour quelle demande, repérage de ce qui est privé
- `CloudAi`, `LocalAi`, `AiText` : IA en ligne, IA du téléphone, question simple
- `AiRelay` : si une IA tarde ou refuse, la suivante est interrogée aussi, et la première qui répond l'emporte

**Écrans et réglages**

- `DanielScreen` : base commune, couleurs, cartes, boutons
- `MainActivity`, `TasksHubActivity`, `MaintenanceActivity`, `SettingsActivity`, `GuideActivity`
- `TutorialBubbles` : bulles d'aide
- `Features` : la liste des fonctions, affichée dans le guide et testée
- `Prefs`, `Permissions`, `Updater` : réglages, autorisations, mises à jour

## Les trajets connus d'avance

`GuideLibrary` contient une cinquantaine de demandes courantes, chacune avec ses gestes. Une demande n'est reconnue que si chacun de ses mots est compris : « envoyer un message vocal programmé » part à l'IA. Si un bouton n'est pas à l'écran, parce que l'appli a changé ou que la marque a la sienne, l'IA prend le relais à cet endroit.

Pour en ajouter une, écris la demande et ses gestes dans `GuideLibrary`, avec le nom que TalkBack lit sur chaque bouton, puis une phrase d'essai dans `GuideLibraryTest`. N'écris que des noms vus à l'écran ou dans une aide officielle :

| Appli | Source des noms |
|---|---|
| Gmail | [envoyer un mail](https://support.google.com/mail/answer/6584?hl=fr), [supprimer](https://support.google.com/mail/answer/7401?hl=fr), [signature](https://support.google.com/mail/answer/8395?hl=fr) |
| Messages | [envoyer un SMS](https://support.google.com/messages/answer/6080324?hl=fr), [envoyer une photo](https://support.google.com/messages/answer/6159880?hl=fr), [supprimer](https://support.google.com/messages/answer/7028817?hl=fr), [bloquer](https://support.google.com/messages/answer/7029021?hl=fr) |
| Contacts | [ajouter](https://support.google.com/contacts/answer/1069522?hl=fr), [modifier ou supprimer](https://support.google.com/contacts/answer/7280886?hl=fr) |
| Téléphone | [bloquer un numéro](https://support.google.com/phoneapp/answer/6325463?hl=fr) |
| Google Photos | [partager](https://support.google.com/photos/answer/6131416?hl=fr), [supprimer](https://support.google.com/photos/answer/6128858?hl=fr), [albums](https://support.google.com/photos/answer/6128849?hl=fr) |
| Play Store | [mises à jour](https://support.google.com/googleplay/answer/113412?hl=fr), [abonnements](https://support.google.com/googleplay/answer/7018481?hl=fr) |
| Maps | [itinéraire](https://support.google.com/maps/answer/144339?hl=fr), [plans hors connexion](https://support.google.com/maps/answer/6291838?hl=fr) |
| YouTube | [s'abonner](https://support.google.com/youtube/answer/4489286?hl=fr) |
| Chrome | [historique](https://support.google.com/chrome/answer/95589?hl=fr) |
| Horloge | [alarmes](https://support.google.com/clock/answer/2840926?hl=fr) |
| WhatsApp | Des guides en français, faute d'avoir pu lire son centre d'aide : à confirmer sur un vrai téléphone |

## Les questions fréquentes

L'IA répond la première. `AnswerAi` lui envoie la question avec ce que Daniel sait de sûr, pour qu'elle n'invente ni bouton ni prix. La voix et la page suivent la même réponse pendant qu'elle s'écrit : une question ne part qu'une fois. Sans IA, ou si aucune ne répond, Daniel donne sa réponse de secours et dit pourquoi.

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
| Modifier un PDF | [formulaire](https://support.google.com/drive/answer/9463834?hl=fr) et [annotations](https://support.google.com/drive/answer/13207179?hl=fr) dans Google Drive, [Word](https://support.microsoft.com/fr-fr/word/opening-pdfs-in-word) |
| Adresse mail | [Google](https://support.google.com/accounts/answer/27441?hl=fr) |
| Origine et prix d'un numéro | [Arcep](https://www.arcep.fr/la-regulation/grands-dossiers-thematiques-transverses/la-numerotation.html), [annuaire des numéros surtaxés](https://www.surmafacture.fr/) |
| Appels indésirables | Service Public : [signaler un appel](https://www.service-public.gouv.fr/particuliers/vosdroits/F36525/0?idFicheParent=F33267), [démarchage interdit sans accord](https://www.service-public.gouv.fr/particuliers/actualites/A19003). CNIL : [prix du 33700](https://cnil.fr/cnil-direct/question/185) |

## Tester

Les tests d'écran tournent sur un téléphone simulé (Robolectric), sans émulateur.

```bash
# Toute la suite, dans les deux éditions
./gradlew -Probolectric=true -PtestForks=2 testCompletDebugUnitTest testPlayDebugUnitTest

# Une seule classe
./gradlew -Probolectric=true testCompletDebugUnitTest --tests 'com.daniel.voice.ScamDetectorTest'

# Analyse Android
./gradlew lintCompletDebug lintPlayDebug
```

Le téléphone simulé n'a ni micro, ni caméra, ni voix : ce qui en dépend doit être essayé sur un vrai téléphone. Les problèmes trouvés sont suivis dans [QA.md](QA.md).

`DocsTest` relit cette documentation : chaque phrase à dire doit être comprise, chaque bouton cité doit exister, chaque lien et chaque image doivent mener quelque part.

## Les images de la documentation

Les écrans sont ceux de l'application, capturés sur le téléphone simulé avec des données inventées. Un script les met en page.

```bash
./gradlew -Probolectric=true -Pcaptures=true -PcapturesDir=/tmp/captures \
  :app:testCompletDebugUnitTest --tests com.daniel.voice.DocCapturesTest

node docs/images/source/generer.mjs --captures /tmp/captures
```

Il faut Node, Playwright avec Chromium et, pour alléger les images, `pngquant`. Refais-les quand un écran change.

Les images de la fiche Google Play ont leur propre script, [`play/visuels/generer.mjs`](play/visuels/generer.mjs).

## Les agents

Daniel est développé avec des agents IA, un par métier, décrits dans [`.claude/agents`](../.claude/agents) : chef de projet, ingénieurs (voix, vision, caméra et documents, IA, système, qualité), interface, pédagogie, illustration, rédaction, panel d'utilisateurs, analyse des retours.

Chaque changement est testé, regardé sur captures, critiqué par le panel, corrigé, puis relu. Les profils du panel sont joués par une IA : ils donnent des pistes, pas des avis de vraies personnes.

## Règles d'écriture

- Tutoiement, phrases courtes, mots de tous les jours. Aucun émoji.
- « Daniel » prend toujours une majuscule.
- Tout ce qui se fait à la voix se fait aussi en touchant l'écran.
- Rien d'important sans l'accord de la personne. Une suppression passe toujours par la corbeille.
- Dans la documentation, le gras désigne un bouton de Daniel, et les guillemets une phrase à dire.

## Identité visuelle

<p align="center"><img src="images/partage.png" width="100%" alt="L'emblème de Daniel, sa signature « Le copilote de ton téléphone » et l'écran d'accueil de l'appli."></p>

| | |
|---|---|
| Signature | « Le copilote de ton téléphone : il écoute, voit, agit et veille sur ton Android. » |
| Dégradé | indigo `#5B5BF7`, cyan `#22D3EE` |
| Fond | bleu nuit `#0E1133` |
| Police | [Outfit](https://fonts.google.com/specimen/Outfit), licence SIL Open Font |
| Fichiers | [`brand`](../brand) : logo, emblème et icône, en SVG et en PNG |
| Image d'un lien partagé | [`partage.png`](images/partage.png), à choisir dans GitHub : Settings, General, Social preview |
