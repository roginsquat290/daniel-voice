# Déclarations de Daniel dans la Play Console

Textes prêts à copier, pour l'**édition Google Play** (`com.daniel.voice`). Tout se remplit dans **Monitor and improve > App content**. Un formulaire n'apparaît parfois qu'après l'envoi du premier fichier AAB.

Règle d'or : ce qui est écrit ici, dans la [politique de confidentialité](../CONFIDENTIALITE.md), sur la [fiche](FICHE.md) et dans l'appli doit dire la même chose. Google compare. Une fausse déclaration peut faire retirer l'appli.

| Formulaire | Réponse en bref | Détail |
|---|---|---|
| Politique de confidentialité | Le lien vers la page | [1](#1-politique-de-confidentialité) |
| Accessibilité | Pas un outil d'accessibilité. Usage déclaré, avec une vidéo | [2](#2-accessibilité-api-accessibilityservice) |
| Service au premier plan | Micro, avec une vidéo | [3](#3-service-au-premier-plan-de-type-micro) |
| Permissions | Une phrase pour chacune | [4](#4-chaque-permission-en-une-phrase) |
| Sécurité des données | Des données partent, surtout avec une IA en ligne | [5](#5-sécurité-des-données-data-safety) |
| Classification du contenu | Appli utilitaire, sans contenu sensible | [6](#6-classification-du-contenu) |
| Public visé | 18 ans et plus | [7](#7-public-visé) |
| Accès à l'appli | Aucun compte, aucune clé à payer | [8](#8-accès-à-lappli-pour-lexaminateur) |
| Annonces, finance, santé… | Non partout | [9](#9-les-autres-questions) |

## 1. Politique de confidentialité

Google veut une page publique, sans connexion, que les visiteurs ne peuvent pas modifier, et pas un PDF. Il la veut sur la fiche **et** dans l'appli ([préparer l'examen](https://support.google.com/googleplay/android-developer/answer/9859455?hl=en), lu le 22 décembre 2026).

- Lien à donner : `https://github.com/roginsquat290/daniel-voice/blob/main/docs/CONFIDENTIALITE.md`. C'est aussi celui que l'appli ouvre. Il marche dès que la page est sur la branche `main` (voir [PAS-A-PAS.md](PAS-A-PAS.md)).

## 2. Accessibilité (API AccessibilityService)

### Les réponses

| Question de Google | Réponse |
|---|---|
| L'appli est-elle un outil d'accessibilité (`isAccessibilityTool`) ? | **Non.** Ce statut est réservé aux applis faites d'abord pour les personnes handicapées. Google cite les assistants généralistes parmi celles qui n'y ont pas droit |
| Pourquoi l'appli utilise-t-elle cette API ? | **Fonctionnalités de l'appli** (« App functionality »), et rien d'autre |
| Des données personnelles sont-elles collectées ou partagées par cette API ? | **Oui.** Le texte affiché peut partir vers l'IA en ligne que l'utilisateur a choisie |
| Lesquelles ? | Messages (SMS, e-mails, autres messages), contacts (noms affichés à l'écran), applis installées, autre contenu de l'utilisateur, photos (capture d'écran) |
| Vidéo | Le lien vers la vidéo décrite plus bas |

Source : [utiliser l'API AccessibilityService](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en), lue le 22 décembre 2026. Pour une appli comme Daniel, le formulaire de Google n'a pas toujours de case pour un long texte. Garde quand même ceux-ci : ils servent si Google pose une question, et dans les instructions pour l'examinateur.

### Texte court, en français

```text
Daniel est un assistant vocal en français. L'API d'accessibilité lui sert à lire le texte affiché, toucher, écrire et faire défiler quand l'utilisateur le demande, à entourer l'endroit où toucher, à refaire une tâche que l'utilisateur lui a montrée et à suivre les règles qu'il a créées. Aucune IA ne choisit ni ne fait un geste. L'appli demande un accord clair avant l'activation.
```

### Texte complet, en français

```text
À quoi elle sert
L'utilisateur parle ou écrit à Daniel. L'API d'accessibilité permet à Daniel de faire le geste demandé dans l'appli ouverte : toucher un bouton par son nom ou son numéro, écrire dans une case, faire défiler, revenir en arrière, lire l'écran à voix haute. Elle sert aussi à entourer l'endroit où toucher (« Montre-moi comment »), à apprendre une tâche que l'utilisateur montre (« Regarde-moi faire »), à suivre ses règles (« Quand… alors… ») et à repérer un message qui ressemble à une arnaque.

Pourquoi c'est le cœur de l'appli
Android n'offre à une appli ordinaire aucun autre moyen de toucher, de faire défiler ou de lire l'écran d'une autre appli à la demande de l'utilisateur. Sans cette API, « appuie sur Envoyer », « descends », « lis l'écran » et « montre-moi comment » ne peuvent pas exister. Quand une fonction ordinaire d'Android suffit (ouvrir une appli, régler le volume, créer un réveil, appeler), Daniel utilise cette fonction, pas l'accessibilité.

Pourquoi il n'y a pas d'action autonome
- Chaque geste vient d'une demande de l'utilisateur, d'une tâche qu'il a montrée ou d'une règle qu'il a créée et confirmée.
- Une commande est reconnue par des règles fixes écrites dans l'appli. La même phrase suit toujours la même règle.
- « Regarde-moi faire » rejoue la même suite de gestes, dans le même ordre. Si un bouton a changé, Daniel s'arrête et le dit.
- « Montre-moi comment » ne fait que montrer. Pour les demandes courantes, la suite des gestes est écrite d'avance dans l'appli. Pour les autres, une IA la décrit par du texte. Daniel entoure chaque endroit et attend. C'est toujours l'utilisateur qui touche et qui écrit. Daniel n'ouvre lui-même que l'appli nommée dans la demande, ou la page de réglages demandée.
- Quand une tâche rejouée arrive à un geste qui publie, paie, supprime, installe ou accorde une autorisation, Daniel demande d'abord un « oui ».

Les données
L'écran est lu sur le téléphone. Un texte affiché ne part vers une IA en ligne que si l'utilisateur a ajouté sa propre clé et demande si le message affiché est une arnaque. Pour une demande que l'appli ne connaît pas d'avance, « Montre-moi comment » lui envoie cette demande et les noms des boutons, des titres et des personnes affichés, sans le texte des messages, ou une image de l'écran quand les boutons n'ont pas de nom. Rien n'est vendu et rien ne sert à la publicité.

L'accord
Avant d'ouvrir le réglage d'Android, l'appli affiche l'écran « Avant d'activer ». Il dit ce que Daniel lit, pourquoi, et ce qui peut partir. L'utilisateur accepte ou refuse. S'il refuse, les autres fonctions restent disponibles. Tant qu'il n'a pas accepté, le service ne lit rien, même s'il est activé dans les réglages d'Android. L'accord se retire dans Paramètres > Confidentialité et sécurité.
```

### Short text, in English

```text
Daniel is a voice assistant in French. The AccessibilityService API lets it read the text on screen, tap, type and scroll when the user asks for it, circle the spot to tap, repeat a task the user has shown, and follow rules the user has created. No AI chooses or performs any action. The app asks for clear consent before the service is turned on.
```

### Full text, in English

```text
What it is used for
The user speaks or types a request. The AccessibilityService API lets Daniel perform the requested action in the app on screen: tap a button by its name or number, type in a field, scroll, go back, read the screen aloud. It is also used to circle the spot to tap ("Show me how"), to learn a task the user demonstrates ("Watch me do it"), to follow the user's own rules ("When… then…") and to spot messages that look like scams.

Why it is core to the app
Android gives a regular app no other way to tap, scroll or read another app's screen at the user's request. Without this API, "tap Send", "scroll down", "read the screen" and "show me how" cannot exist. When a standard Android API is enough (opening an app, changing the volume, creating an alarm, placing a call), Daniel uses that API instead.

Why there is no autonomous action
- Every action comes from a request by the user, a task the user has demonstrated, or a rule the user has created and confirmed.
- Commands are recognised by fixed rules written in the app. The same sentence always follows the same rule.
- "Watch me do it" replays the same steps in the same order. If a button has changed, Daniel stops and says so.
- "Show me how" only points. For common requests, the steps are written in the app in advance. For the others, an AI describes them as text. Daniel circles each spot and waits. The user always does the tapping and the typing. Daniel only opens by itself the app named in the request, or the settings page the user asked for.
- When a replayed task reaches a step that publishes, pays, deletes, installs or grants a permission, Daniel first asks for a "yes".

Data
The screen is read on the phone. Text on screen is sent to an online AI only if the user has added their own key and asks whether the message on screen is a scam. For a request the app does not already know, "Show me how" sends that request and the names of the buttons, titles and people on screen, not the text of messages, or a screenshot when the buttons have no name. Nothing is sold and nothing is used for advertising.

Consent
Before opening the Android setting, the app shows the screen "Avant d'activer" ("Before you turn it on"). It says what Daniel reads, why, and what may leave the phone. The user accepts or declines. If they decline, the other features still work. Until they accept, the service reads nothing, even if it is turned on in Android settings. Consent can be withdrawn in Paramètres > Confidentialité et sécurité.
```

### La vidéo à filmer

Google demande cinq choses : l'ouverture de l'appli, le chemin jusqu'à l'écran d'accord avec tout son texte lisible, l'accord suivi de l'activation, le refus et la façon de revoir l'écran, puis une fonction clé qui utilise l'accessibilité.

**Avant de filmer** : installe l'édition Google Play (test fermé). Mets Ne pas déranger, ferme tes messages et tes mails, et retire tout ce qui montre un nom, un numéro ou une photo privée. Vérifie que l'application Contacts de Google est installée, pour la scène 6 : elle ne demande aucune IA. Utilise l'enregistreur d'écran d'Android, avec le son du micro. Compte deux à trois minutes.

| Scène | Ce que tu fais | Sous-titre à ajouter |
|---|---|---|
| 1. Ouvrir | Touche l'icône de Daniel. L'accueil s'affiche | `Daniel, a voice assistant in French` |
| 2. L'écran d'accord | Touche le bouton de l'étape « contrôle de l'écran ». L'écran « Avant d'activer » s'ouvre. Fais défiler très lentement jusqu'en bas. Reste trois secondes sur chaque partie | `The disclosure is shown before the Android setting. It says what is read, why, and what may leave the phone` |
| 3. Refuser | Touche « Non, continuer sans ». L'accueil revient. Écris « quelle heure est-il » : Daniel répond. Retouche le bouton de l'étape : l'écran d'accord revient | `If the user declines, the setting is not opened. The app still works. The screen comes back when the user asks for it` |
| 4. Accepter | Touche « J'accepte, ouvrir le réglage ». Le réglage d'Android s'ouvre. Active « Daniel – contrôle vocal », puis reviens dans Daniel | `The user accepts, then turns the service on` |
| 5. Une commande directe | Touche « Démarrer Daniel ». Ouvre les réglages d'Android. Dis « Daniel, montre les numéros », puis « Daniel, appuie sur 4 », puis « Daniel, retour » | `The user asks, Daniel performs that single action` |
| 6. Montrer sans toucher | Dis « Daniel, montre-moi comment ajouter un contact ». Touche « Ouvrir Contacts ». Daniel entoure un endroit. Attends deux secondes sans rien faire, puis touche toi-même | `Daniel only points, then waits. The user does the tapping` |
| 7. Arrêter | Ouvre la notification et touche « Arrêter » | `The user can stop at any time` |

Mets la vidéo sur YouTube en « non répertoriée », sans publicité, et colle le lien. Ne montre jamais ta clé d'IA.

## 3. Service au premier plan de type micro

Autorisation : `FOREGROUND_SERVICE_MICROPHONE`. Google demande la fonction, l'effet d'un retard ou d'une coupure, et une vidéo ([page de Google](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en), lue le 22 décembre 2026).

**Type** : Microphone. **Cas d'usage** : accès au micro en arrière-plan, commandes vocales d'un assistant, sans enregistrement (« Background Audio Access »).

### En français

```text
Fonction
L'utilisateur touche « Démarrer Daniel ». Un service au premier plan de type micro attend alors le mot « Daniel », reconnu sur le téléphone, sans internet. Après ce mot, il écoute la demande, la fait et répond. L'utilisateur peut ainsi commander son téléphone depuis n'importe quelle appli, même les mains prises. Avant la première écoute, l'écran « Avant d'écouter » dit que le micro reste ouvert en arrière-plan et où va la voix ; l'utilisateur accepte ou refuse. Une notification reste visible pendant l'écoute, avec « Parler », « Pause » et « Arrêter ». Aucun son n'est enregistré. Après un redémarrage du téléphone, l'écoute reprend si le contrôle de l'écran est activé et si Daniel était en marche, ou si l'utilisateur a choisi « Démarrer Daniel automatiquement avec le téléphone ».

Si le démarrage est retardé
L'utilisateur dit « Daniel » et rien ne se passe. La fonction principale de l'appli semble en panne. L'écoute doit commencer dès qu'il touche le bouton.

Si le service est interrompu
Daniel n'entend plus son nom et la demande en cours est perdue. L'utilisateur doit rouvrir l'appli, ce qu'il ne peut pas faire les mains prises. Une tâche programmée ne peut pas remplacer ce service : personne ne sait à l'avance quand l'utilisateur va parler.
```

### In English

```text
Feature
The user taps "Démarrer Daniel" ("Start Daniel"). A microphone foreground service then waits for the word "Daniel", recognised on the device, without internet. After this word, it listens to the request, performs it and answers. The user can control the phone from any app, even with busy hands. Before listening for the first time, the screen "Avant d'écouter" ("Before listening") says that the microphone stays open in the background and where the voice goes; the user accepts or declines. A notification stays visible while the app listens, with "Parler" (talk), "Pause" and "Arrêter" (stop). No audio is recorded. After a phone restart, listening resumes if the accessibility service is on and Daniel was running, or if the user has chosen to start Daniel with the phone.

Impact if the task is deferred
The user says "Daniel" and nothing happens. The main feature of the app looks broken. Listening must start as soon as the user taps the button.

Impact if the task is interrupted
Daniel no longer hears its name and the current request is lost. The user has to open the app again, which is not possible with busy hands. A scheduled job cannot replace this service: nobody knows in advance when the user will speak.
```

### La vidéo à filmer (moins d'une minute)

1. Ouvre Daniel et touche « Démarrer Daniel ». L'écran « Avant d'écouter » s'affiche : laisse-le trois secondes, puis touche « J'accepte, démarrer l'écoute ».
2. Descends le volet des notifications : montre la notification de Daniel, puis referme-le.
3. Va sur l'écran d'accueil du téléphone. Dis « Daniel, quelle heure est-il ? ». Daniel répond.
4. Ouvre une autre appli. Dis « Daniel, monte le son ».
5. Descends le volet et touche « Arrêter ». La notification disparaît, l'écoute aussi.

Sous-titre : `The user starts listening. A notification stays visible. The user asks by voice, then stops.`

## 4. Chaque permission en une phrase

Ce sont toutes les permissions de l'édition Google Play. Un test du projet (`ManifestPlayTest`) échoue si une autre apparaît.

| Permission | En français | In English |
|---|---|---|
| `RECORD_AUDIO` | Entendre le mot « Daniel » et la demande, une fois Daniel démarré par l'utilisateur | Hear the word "Daniel" and the request, once the user has started Daniel |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` | Continuer d'écouter pendant que l'utilisateur est dans une autre appli, avec une notification visible | Keep listening while the user is in another app, with a visible notification |
| `POST_NOTIFICATIONS` | Afficher la notification d'écoute, les questions et les alertes de Daniel | Show the listening notification, Daniel's questions and alerts |
| `SYSTEM_ALERT_WINDOW` | Afficher la bulle de Daniel et ses questions par-dessus l'appli ouverte | Show Daniel's bubble and questions on top of the current app |
| `READ_CONTACTS` | Trouver sur le téléphone le numéro de la personne nommée dans « appelle Marie » ou « écris à Paul », et dire si un numéro donné par l'utilisateur est celui d'un contact | Find, on the device, the number of the person named in "call Marie" or "write to Paul", and tell whether a number given by the user belongs to a contact |
| `CALL_PHONE` | Lancer l'appel que l'utilisateur vient de demander | Place the call the user has just asked for |
| `CAMERA` | Lire, traduire, décrire ou scanner ce que l'utilisateur vise, et lire les QR codes | Read, translate, describe or scan what the user points at, and read QR codes |
| `ACCESS_NOTIFICATION_POLICY` | Activer ou couper « Ne pas déranger » quand l'utilisateur le demande | Turn Do Not Disturb on or off when the user asks |
| `WRITE_SETTINGS` | Changer la luminosité, la mise en veille ou la rotation de l'écran quand l'utilisateur le demande | Change brightness, screen timeout or rotation when the user asks |
| `RECEIVE_BOOT_COMPLETED` | Reprendre l'écoute après un redémarrage, si Daniel tournait ou si l'utilisateur l'a choisi | Resume listening after a restart, if Daniel was running or the user chose it |
| `INTERNET` | Joindre l'IA en ligne choisie par l'utilisateur, télécharger l'IA du téléphone, tester la connexion | Reach the online AI chosen by the user, download the on-device AI, test the connection |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Dire si internet et le Wi-Fi marchent, et aider à dépanner la connexion | Tell whether internet and Wi-Fi work, and help fix the connection |
| `VIBRATE` | Vibrer quand Daniel a entendu son nom | Vibrate when Daniel has heard its name |
| `SET_ALARM` | Créer le réveil ou le minuteur demandé, dans l'appli Horloge | Create the alarm or timer the user asks for, in the Clock app |
| `READ_SYNC_SETTINGS` | Dire, dans le bilan de santé, si la synchronisation est active, sans jamais la changer | Tell, in the phone check-up, whether sync is on, without ever changing it |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Permission interne d'AndroidX : elle empêche les autres applis d'envoyer des messages à Daniel | Internal AndroidX permission: it stops other apps from sending messages to Daniel |

**Contacts, pour plus tard.** Une déclaration sera demandée aux applis qui visent l'API 37 ou plus, au 27 janvier 2027 ([page de Google](https://support.google.com/googleplay/android-developer/answer/16935362?hl=en), lue le 22 décembre 2026). Cette édition vise l'API 36 : rien à faire aujourd'hui. Texte à garder :

```text
Daniel is a personal voice assistant. READ_CONTACTS is used only to find, on the device, the phone number of the person named by the user ("call Marie", "write to Paul"), and to tell whether a number the user asks about belongs to a contact. The user speaks the name, so a contact picker would defeat the hands-free purpose. Contacts are never sent off the device, stored or shared.
```

## 5. Sécurité des données (« Data safety »)

Google appelle « collectées » les données qui **quittent le téléphone**, même si elles ne vont pas chez toi, et même si c'est une bibliothèque qui les envoie. Ce qui est traité sur le téléphone ne compte pas ([page de Google](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en), lue le 22 décembre 2026).

### Questions générales

| Question | Réponse | Pourquoi |
|---|---|---|
| L'appli collecte-t-elle ou partage-t-elle des données de la liste ? | **Oui** | IA en ligne, reconnaissance vocale, mesures de ML Kit |
| Toutes les données collectées sont-elles chiffrées pendant le transfert ? | **Oui** | Toutes les adresses appelées sont en HTTPS |
| Comment créer un compte dans l'appli ? | **L'appli ne crée pas de compte** | Il n'y en a pas |
| L'utilisateur peut-il demander que ses données soient effacées ? | **Non** | Tu ne détiens aucune donnée : tu ne peux pas promettre d'effacer ce qui est chez Google ou chez le fournisseur de l'IA. Ce qui est sur le téléphone s'efface dans l'appli |

### Types de données

Pour chaque ligne : **collecté, oui ; partagé, non ; traité de façon éphémère, non**. Tout ce qui n'est pas dans ce tableau : non.

| Type dans la Play Console | Ce que c'est dans Daniel | L'utilisateur peut-il l'éviter ? | But à cocher |
|---|---|---|---|
| Audio > Enregistrements vocaux ou sonores | La voix, confiée au service de reconnaissance vocale du téléphone | Oui, il peut écrire | Fonctionnalités de l'appli |
| Photos et vidéos > Photos | Photos, pages scannées et captures d'écran envoyées à l'IA en ligne | Oui | Fonctionnalités de l'appli |
| Messages > SMS ou MMS | Texte affiché ou message collé, quand on demande l'avis de l'IA sur un message. « Montre-moi comment » peut envoyer une image de l'écran, si les boutons n'ont pas de nom | Oui | Fonctionnalités de l'appli |
| Messages > E-mails | Pareil | Oui | Fonctionnalités de l'appli |
| Messages > Autres messages dans l'appli | Pareil | Oui | Fonctionnalités de l'appli |
| Contacts | Les noms de personnes affichés à l'écran, pour « montre-moi comment ». Le carnet d'adresses n'est jamais envoyé | Oui | Fonctionnalités de l'appli |
| Fichiers et documents | Courriers et pages scannés | Oui | Fonctionnalités de l'appli |
| Activité dans l'appli > Applis installées | Les noms des applis, pour « montre-moi comment » | Oui | Fonctionnalités de l'appli |
| Activité dans l'appli > Autre contenu généré par l'utilisateur | Questions, demandes, tâches apprises envoyées à l'IA en ligne | Oui | Fonctionnalités de l'appli |
| Infos et performances de l'appli > Diagnostics | Mesures techniques de ML Kit (Google) | Non | Analyse |
| Identifiants de l'appareil ou autres | Identifiant d'installation de ML Kit (Google) | Non | Analyse |

« Peut l'éviter : oui » se dit « facultatif » dans le formulaire. « Non » se dit « obligatoire ».

### Pourquoi « partagé : non »

Google ne compte pas comme un partage un transfert que l'utilisateur déclenche lui-même et auquel il s'attend, ni un transfert vers un prestataire. Dans Daniel, l'utilisateur choisit son IA et colle sa propre clé. Google précise que ML Kit ne transmet pas ses mesures à d'autres sociétés ([page de ML Kit](https://developers.google.com/ml-kit/android-data-disclosure), lue le 22 décembre 2026). Si l'examinateur n'est pas d'accord, réponds « partagé : oui » pour les lignes de l'IA en ligne : c'est plus sévère, mais jamais faux.

### Ce qui n'est pas déclaré, et pourquoi

- **Le carnet d'adresses** : lu sur le téléphone, jamais envoyé. La ligne « Contacts » ne concerne que les noms affichés à l'écran.
- **Position** : aucune permission de localisation dans cette édition.
- **Nom, adresse e-mail, identifiant de compte** : l'appli n'en demande pas.
- **Paiements, santé** : l'appli n'en collecte pas. Elle essaie même de ne pas envoyer ces sujets à une IA en ligne.
- **Rapports de plantage, publicité** : aucun outil dans l'appli.

## 6. Classification du contenu

Le questionnaire vient de l'organisme IARC. Google n'en publie pas la liste des questions ([page de Google](https://support.google.com/googleplay/android-developer/answer/9859655?hl=en), lue le 22 décembre 2026). Réponds avec ces faits :

- **Adresse e-mail** : à remplir par toi dans la Play Console.
- **Catégorie** : utilitaire, productivité, communication ou autre. Pas un jeu, pas un réseau social.
- **Violence, sexe, grossièretés, drogue, jeux d'argent dans l'appli** : non.
- **Les utilisateurs se parlent ou s'échangent des contenus dans l'appli** : non. Les appels et les SMS passent par les applis du téléphone.
- **L'appli montre la position de l'utilisateur à d'autres** : non.
- **Achats dans l'appli** : non. Si tu en ajoutes un jour, refais le questionnaire.
- **Navigateur ou moteur de recherche** : non. Daniel ouvre le navigateur du téléphone.
- **Contenu qui ne vient pas de l'appli elle-même** : oui. L'utilisateur peut poser une question libre à une IA. L'appli a un bouton pour signaler une réponse.

## 7. Public visé

- **Tranche d'âge : 18 ans et plus, et rien d'autre.** L'IA en ligne proposée en premier, Gemini, est réservée aux adultes, et ses conditions interdisent de la proposer dans une appli destinée aux mineurs ([conditions de Gemini](https://ai.google.dev/gemini-api/terms), lues le 22 décembre 2026).
- **L'appli peut-elle attirer des enfants sans le vouloir ?** Non. Le visage de la bulle est un simple repère, pas un personnage de jeu.
- **Restreindre l'accès aux mineurs** (« Restrict Minor Access ») : conseillé, pour la même raison ([page de Google](https://support.google.com/googleplay/android-developer/answer/9867159?hl=en), lue le 22 décembre 2026).

## 8. Accès à l'appli, pour l'examinateur

Daniel n'a ni compte, ni mot de passe, ni partie payante. Une clé d'IA en ligne est facultative. L'examinateur peut tout tester avec l'IA à installer sur le téléphone.

Choisis l'option qui permet d'ajouter des instructions, même si rien n'est verrouillé : elles évitent un refus pour « on n'a pas compris comment tester ». Si un identifiant est obligatoire, écris « none ». Ne donne jamais ta propre clé d'IA.

### Court (à coller)

```text
No account, no login, no paid key. The app is in French: requests can be typed.
1. Open Daniel. Without any permission, type in the box at the top: quelle heure est-il.
2. No permission, no AI: tap "Ce message est-il une arnaque ?" (scam check), then "Comment faire une capture d'écran ?" (built-in answer).
3. Follow the steps: microphone, notifications, accessibility (consent screen first). Then type: ouvre les paramètres puis montre les numéros.
4. AI without a key: Paramètres > Intelligence artificielle > install « IA légère (Qwen3 0.6B) » (330 MB). Then type: qui est Victor Hugo.
```

### Complet, si Google demande plus

| À écrire ou à toucher | What happens |
|---|---|
| `quelle heure est-il` | Daniel says the time |
| `comment appeler en masqué` | The answer is written in the app: it shows at once, without AI or permission |
| `allume la lampe`, puis `éteins la lampe` | The torch turns on, then off |
| `mets un réveil à 7 heures` | The Clock app creates an alarm |
| `ouvre les paramètres puis montre les numéros` | Android settings open, each button gets a number |
| Touch the bubble, say `appuie sur 4` | Daniel taps button 4 (accessibility) |
| `ouvre les paramètres puis descends` | The page scrolls (accessibility) |
| Entretien > Vérifier un message. Paste: `Votre colis est en attente. Réglez 1,95 € avant ce soir : http://colis-en-attente.example/payer` | A warning, with the reasons. Works without AI |
| Entretien > Dépannage > the first button | Daniel checks the sound settings and asks before changing anything |
| Voir et lire > Lire, in front of any printed text | The text is read aloud, on the device |
| Paramètres > Intelligence artificielle > install « IA légère (Qwen3 0.6B) », then `qui est Victor Hugo` | A short answer from the on-device AI, with a button to report it |
| `montre-moi comment ajouter un contact` | A button opens Contacts. Daniel circles where to tap and waits. The user taps. Works without AI |
| Notification > Arrêter | The service stops |

Précisions utiles à ajouter :

- Typed requests work without the microphone permission and without starting the listening service.
- The light on-device AI (330 MB) answers questions but cannot see images. Describing a photo needs the larger one (2.6 GB) or an online key.
- Voice commands must be spoken in French.

## 9. Les autres questions

| Question | Réponse |
|---|---|
| L'appli contient-elle des annonces ? | Non |
| Utilise-t-elle l'identifiant publicitaire ? | Non. La permission `AD_ID` n'est pas dans l'appli |
| Est-ce une appli d'actualités ? | Non |
| Est-ce une appli d'une administration ? | Non |
| Propose-t-elle des services financiers ? | Non |
| Est-ce une appli de santé ? | Non. Le « bilan de santé » est celui du téléphone, pas de la personne |
| Contient-elle du contenu créé par une IA ? (si la question est posée) | Oui : des réponses en texte. L'utilisateur peut les signaler sans quitter l'appli, comme Google le demande ([règle](https://support.google.com/googleplay/android-developer/answer/13985936?hl=en), lue le 22 décembre 2026) |

## 10. Avant d'envoyer

- [ ] Le lien de la politique s'ouvre dans une fenêtre privée du navigateur, sans connexion.
- [ ] La politique est aussi accessible dans l'appli.
- [ ] L'écran « Avant d'activer » s'ouvre avant le réglage d'Android, et son texte dit la même chose que la partie 2.
- [ ] Sans accord, aucun chemin de l'appli n'ouvre le réglage d'accessibilité.
- [ ] Le lien « Réponse d'une IA. La signaler » est sous chaque réponse de l'IA, et l'envoi arrive bien chez toi (il faut d'abord remplir l'adresse et le formulaire, voir [PAS-A-PAS.md](PAS-A-PAS.md)).
- [ ] Les deux vidéos ne montrent ni nom, ni numéro, ni clé.
- [ ] Les réponses « Sécurité des données » correspondent à la version envoyée.
