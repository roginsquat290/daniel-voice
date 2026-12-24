# Développer Daniel

Daniel est une application Android native, en Kotlin, sans serveur. Cette page explique comment la compiler, comment elle est organisée et comment elle est testée.

- [Compiler](#compiler)
- [Les deux éditions](#les-deux-éditions)
- [Le chemin d'une demande](#le-chemin-dune-demande)
- [Où se trouve quoi](#où-se-trouve-quoi)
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
- `GuideAi`, `GuideRunner`, `GuidePhone`, `RouteBook` : « Montre-moi comment ». L'IA donne tout le chemin en une réponse, lue au fil de l'eau ; le téléphone suit ensuite chaque geste sans elle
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

**Écrans et réglages**

- `DanielScreen` : base commune, couleurs, cartes, boutons
- `MainActivity`, `TasksHubActivity`, `MaintenanceActivity`, `SettingsActivity`, `GuideActivity`
- `TutorialBubbles` : bulles d'aide
- `Features` : la liste des fonctions, affichée dans le guide et testée
- `Prefs`, `Permissions`, `Updater` : réglages, autorisations, mises à jour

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
