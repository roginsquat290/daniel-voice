# Déclarations de Guidâge dans la Play Console

Textes prêts à copier, pour l'**édition Google Play** (`com.pasapasdev.guidage`). Tout se remplit dans **Monitor and improve > App content**.

Règle d'or : ce qui est écrit ici, dans la [politique de confidentialité](../CONFIDENTIALITE.md), sur la [fiche](FICHE.md) et dans l'appli doit dire la même chose. Google compare. Les règles citées ont été lues le 22 décembre 2026, et celles sur la santé et la partie 3 le 2 janvier 2027 : relis-les avant l'envoi.

Ces textes valent pour une version qui contient l'IA incluse. Sans elle (`guidage.relayUrl` vide à la compilation), enlève partout les mots « **ou l'IA incluse, qui passe par notre serveur** » et « **or the included AI, which goes through our own server** ».

Pas de micro, de caméra, de contacts, d'appels ni de service au premier plan : ces déclarations-là ne sont pas à faire. Quand l'utilisateur parle, c'est la dictée du téléphone qui écoute : Guidâge ne reçoit que du texte, et ne déclare donc aucun enregistrement audio.

| Formulaire | Réponse en bref |
|---|---|
| Politique de confidentialité | `https://github.com/roginsquat290/guidage/blob/main/docs/CONFIDENTIALITE.md` |
| Accessibilité | Pas un outil d'accessibilité. Usage déclaré, avec une vidéo ([1](#1-accessibilité-api-accessibilityservice)) |
| Permissions | Trois, sans déclaration spéciale ([2](#2-permissions)) |
| Sécurité des données | Des données partent, seulement si l'utilisateur ajoute l'IA ([3](#3-sécurité-des-données-data-safety)) |
| Classification du contenu | Appli utilitaire, sans contenu sensible ([4](#4-classification-public-accès)) |
| Public visé | 18 ans et plus |
| Santé (« Health apps ») | **My app doesn't provide any health features.** Le formulaire se remplit même sans fonction de santé |
| Annonces, finance, actualités | Non partout |

**Aucune fonction de santé.** Pour Google, un rappel de médicament est une fonction de santé ([formulaire](https://support.google.com/googleplay/android-developer/answer/14738291?hl=en)), et les applis de santé, comme les applis médicales, demandent un compte d'organisation ([types de compte](https://support.google.com/googleplay/android-developer/answer/13634885?hl=en)). Dans l'édition Google Play, les idées de réflexes n'en parlent donc pas : la personne écrit elle-même ce qu'elle veut se rappeler. N'écris rien sur la santé dans la fiche, les notes de version ou les captures.

## 1. Accessibilité (API AccessibilityService)

| Question de Google | Réponse |
|---|---|
| L'appli est-elle un outil d'accessibilité (`isAccessibilityTool`) ? | **Non.** Ce statut est réservé aux applis faites d'abord pour les personnes handicapées |
| Pourquoi l'appli utilise-t-elle cette API ? | **Fonctionnalités de l'appli** (« App functionality »), et rien d'autre |
| Des données personnelles sont-elles collectées ou partagées par cette API ? | **Oui.** Le nom des boutons, des titres et des personnes affichés peut partir vers Gemini, si l'utilisateur a ajouté l'IA : sa propre clé, ou l'IA incluse, qui passe par notre serveur |
| Lesquelles ? | Contacts (noms affichés à l'écran), messages (une image de l'écran peut en contenir), applis installées, autre contenu de l'utilisateur, photos (image de l'écran) |
| Vidéo | Le lien vers la vidéo décrite plus bas |

Source : [utiliser l'API AccessibilityService](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en).

### Texte court, en français

```text
Guidâge montre comment se servir de son téléphone. L'API d'accessibilité lui sert à entourer l'endroit à toucher, à refaire une tâche que l'utilisateur lui a montrée, à suivre les règles qu'il a créées et, s'il le choisit, à recevoir l'aide d'un proche. Aucune IA ne fait un geste. L'appli demande un accord clair avant l'activation.
```

### Texte complet, en français

```text
À quoi elle sert
- « Pas à pas » : l'utilisateur dit ou écrit ce qu'il veut faire. Guidâge entoure le bouton à toucher dans l'appli ouverte et attend. C'est toujours l'utilisateur qui touche.
- « Tours de main » : l'utilisateur montre une tâche une fois et lui donne un nom. Quand il le demande, Guidâge refait la même suite de gestes : ouvrir une appli, toucher, écrire, faire défiler, revenir en arrière, ouvrir les réglages rapides, toucher la loupe du clavier.
- « Réflexes » : Guidâge lit les notifications pour suivre les règles que l'utilisateur a relues et activées, comme « quand Paul m'écrit, lis-moi son message ». Si une règle le demande, il remarque aussi l'ouverture d'une appli choisie par l'utilisateur. Un rappel s'affiche par-dessus l'appli ouverte, jamais sur une banque ni sur un écran d'Android.
- Chercher sur internet : l'utilisateur écrit lui-même ses mots dans son navigateur. Guidâge lit l'adresse et les liens de la page de résultats, sur le téléphone, pour entourer le bon, et laisse de côté les publicités et les sites qui en imitent un officiel. Il n'ouvre aucun lien.
- L'aide d'un proche, coupée au départ : si l'utilisateur l'active, Guidâge reconnaît une notification de messagerie qui commence par « Guidâge : » et propose de montrer le geste demandé. Rien ne se fait sans un « oui », et c'est l'utilisateur qui touche.
- Ajouter sa propre clé Gemini : sur la page de Google où se crée la clé, Guidâge entoure les boutons. Il ne remplit rien et ne garde rien de la connexion.
- Montrer la touche du clavier qui valide : Guidâge lit le nom des touches, jamais les mots que le clavier propose, et jamais devant un mot de passe ou un code.

Pourquoi c'est le cœur de l'appli
Android n'offre à une appli ordinaire aucun autre moyen de savoir où se trouve un bouton dans une autre appli. Sans cette API, « montre-moi où toucher » ne peut pas exister.

Pourquoi il n'y a pas d'action autonome
- Pas à pas ne fait que montrer. Pour les demandes courantes, la suite des gestes est écrite d'avance dans l'appli. Pour les autres, Gemini la décrit par du texte. Guidâge n'ouvre lui-même que l'appli nommée dans la demande, ou la page de réglages demandée.
- Un tour de main rejoue les mêmes gestes dans le même ordre. Si un bouton est introuvable, il rend la main à l'utilisateur, qui le touche lui-même. Un mot de passe, un code ou un numéro de carte n'est jamais retenu : l'utilisateur l'écrit lui-même. Avant d'envoyer, d'appeler, de publier, de payer, de supprimer, d'installer ou d'accorder une autorisation, il demande un « oui ».
- Un réflexe exécute des actions d'une liste fixe : un rappel, une phrase lue, la sonnerie, la musique, une appli qui s'ouvre, un tour de main. Il n'écrit à personne, n'appelle pas et ne paie pas. Quand l'appli ne comprend pas la phrase de l'utilisateur, et s'il dit oui, l'IA la met en forme de règle. Le code n'accepte que les moments et les actions de la liste. L'utilisateur relit la règle, puis l'active : ensuite, aucune IA n'intervient.
- Aucune IA n'intervient dans les tours de main.

Les données
L'écran est lu sur le téléphone. L'utilisateur peut ajouter Gemini, l'IA de Google : sa propre clé, ou l'IA incluse, qui passe par notre serveur. S'il demande alors un pas à pas que l'appli ne connaît pas, cette demande, la marque, la langue et la version du téléphone, les noms de ses applis et les noms des boutons, des titres et des personnes affichés partent vers Gemini, sans le texte des messages. S'il manque le nom d'un bouton, même d'un seul, une image de l'écran part aussi. Pour une recherche sur internet, c'est ce que l'utilisateur cherche, sa langue et son pays ; pour une règle que l'appli ne comprend pas, sa phrase, sa langue et la date. Les notifications ne partent jamais. L'appli n'envoie pas ce qu'elle reconnaît comme une banque, une appli de santé ou un mot de passe ; cette protection peut se tromper, et la politique de confidentialité le dit. Rien n'est vendu et rien ne sert à la publicité.

L'accord
Avant d'ouvrir le réglage d'Android, l'appli affiche l'écran « Avant d'activer ». Il dit ce que Guidâge lit, pourquoi, et ce qui peut partir. Tant que l'utilisateur n'a pas accepté, le service ne lit rien, même s'il est activé dans les réglages d'Android. L'accord se retire dans Paramètres > Vie privée. L'IA demande un autre accord, sur une page qui dit ce qui part, où, et combien de temps c'est gardé.
```

### Short text, in English

```text
Guidâge shows people how to use their phone. The AccessibilityService API lets it circle the spot to tap, repeat a task the user has shown, follow rules the user has created and, if the user chooses so, receive help from a relative. No AI performs any action. The app asks for clear consent before the service is turned on.
```

### Full text, in English

```text
What it is used for
- "Step by step": the user says or types what they want to do. Guidâge circles the button to tap in the current app and waits. The user always does the tapping.
- "Learned tasks": the user shows a task once and names it. When asked, Guidâge repeats the same steps: opening an app, tapping, typing, scrolling, going back, opening quick settings, tapping the keyboard's search key.
- "Reflexes": Guidâge reads notifications to follow the rules the user has checked and turned on, such as "when Paul texts me, read me the message". If a rule asks for it, it also notices that an app chosen by the user has been opened. A reminder is shown over the current app, never over a bank or an Android screen.
- Searching the internet: the user types the words into their browser. Guidâge reads the address and the links of the results page, on the phone, to circle the right one, and leaves out the ads and the sites that imitate an official one. It opens no link.
- Help from a relative, off by default: if the user turns it on, Guidâge recognises a messaging notification that starts with "Guidâge:" and offers to show the requested steps. Nothing happens without a "yes", and the user does the tapping.
- Adding the user's own Gemini key: on Google's page where the key is created, Guidâge circles the buttons. It fills in nothing and keeps nothing from the sign-in.
- Pointing at the keyboard's confirm key: Guidâge reads the names of the keys, never the words the keyboard suggests, and never while a password or a code is being typed.

Why it is core to the app
Android gives a regular app no other way to know where a button is in another app. Without this API, "show me where to tap" cannot exist.

Why there is no autonomous action
- Step by step only points. For common requests, the steps are written in the app in advance. For the others, Gemini describes them as text. Guidâge only opens by itself the app named in the request, or the settings page the user asked for.
- A learned task replays the same steps in the same order. If a button cannot be found, it hands over to the user, who taps it. A password, a code or a card number is never recorded: the user types it. Before sending, calling, publishing, paying, deleting, installing or granting a permission, it asks for a "yes".
- A reflex runs actions from a fixed list: a reminder, a sentence read aloud, the ringer, music, opening an app, a learned task. It writes to nobody, calls nobody and pays nothing. When the app does not understand the user's sentence, and if they say yes, the AI turns it into a rule. The code only accepts the triggers and actions of the list. The user checks the rule, then turns it on: from then on, no AI is involved.
- No AI is involved in learned tasks.

Data
The screen is read on the phone. The user can add Gemini, Google's AI: their own key, or the included AI, which goes through our own server. If they then ask for steps the app does not know, that request, the phone's brand, language and version, the names of their apps and the names of the buttons, titles and people on screen are sent to Gemini, not the text of messages. If the name of a button, even a single one, is missing, a screenshot is sent as well. For an internet search, it is what the user is looking for, their language and their country; for a rule the app does not understand, their sentence, their language and the date. Notifications are never sent. The app does not send what it recognises as a bank, a health app or a password; this protection can fail, and the privacy policy says so. Nothing is sold and nothing is used for advertising.

Consent
Before opening the Android setting, the app shows the screen "Before you turn it on". It says what Guidâge reads, why, and what may leave the phone. Until the user accepts, the service reads nothing, even if it is turned on in Android settings. Consent can be withdrawn in Settings > Privacy. The AI asks for a separate consent, on a page that says what is sent, where, and how long it is kept.
```

### La vidéo à filmer

Installe l'édition Google Play, mets Ne pas déranger et retire tout ce qui montre un nom ou une photo privée. Vérifie que l'application Contacts de Google est installée, pour la scène 5. Deux minutes suffisent.

| Scène | Ce que tu fais | Sous-titre à ajouter |
|---|---|---|
| 1. Ouvrir | Touche l'icône de Guidâge et passe les premiers pas | `Guidâge shows people how to use their phone, in French and in English` |
| 2. L'écran d'accord | Touche « Faire ce réglage ». Suis le dessin, puis touche « Ouvrir le vrai réglage ». Fais défiler « Avant d'activer » très lentement jusqu'en bas | `The disclosure is shown before the Android setting. It says what is read, why, and what may leave the phone` |
| 3. Refuser | Touche « Non, continuer sans ». Ouvre « Réponses aux questions fréquentes » : elles marchent. Refais le réglage : l'écran d'accord revient | `If the user declines, the setting is not opened. The app still works` |
| 4. Accepter | Touche « J'accepte, ouvrir le réglage ». Active Guidâge, puis reviens | `The user accepts, then turns the service on` |
| 5. Montrer sans toucher | Écris « ajouter un contact ». Touche « Ouvrir Contacts » si la carte le propose. Guidâge entoure un endroit. Attends deux secondes, puis touche toi-même | `Guidâge only points, then waits. The user does the tapping` |
| 6. Refaire une tâche | Montre une tâche simple, nomme-la, puis touche « Refaire maintenant » | `The same steps, in the same order, at the user's request` |

L'examinateur lit l'anglais : avant de filmer, choisis l'anglais dans Paramètres > Langue, avec un téléphone réglé en anglais si tu peux. Les noms des boutons sont dans les instructions de la [partie 4](#4-classification-public-accès).

Mets la vidéo sur YouTube en « non répertoriée ». Ne montre jamais ta clé Gemini.

## 2. Permissions

Un test du projet (`ManifestPlayTest`) échoue si une autre apparaît.

| Permission | En français | In English |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Joindre Gemini si l'utilisateur a ajouté l'IA, télécharger les voix naturelles s'il le demande (des données, aucun programme), et dire quand il n'y a pas d'internet | Reach Gemini if the user has added the AI, download the natural voices if they ask for it (data only, no code), and say when there is no internet |
| `ACCESS_NOTIFICATION_POLICY` | Activer « Ne pas déranger » ou le silencieux quand une règle de l'utilisateur le demande | Turn Do Not Disturb or silent mode on when the user's own rule asks for it |

## 3. Sécurité des données (« Data safety »)

Google appelle « collectées » les données qui **quittent le téléphone**, même si elles ne vont pas chez toi ([page de Google](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en)).

| Question | Réponse |
|---|---|
| L'appli collecte-t-elle ou partage-t-elle des données de la liste ? | **Oui**, vers Gemini, si l'utilisateur a ajouté l'IA : sa propre clé, ou l'IA incluse, qui passe par notre serveur |
| Toutes les données sont-elles chiffrées pendant le transfert ? | **Oui** |
| Comment créer un compte dans l'appli ? | **L'appli ne crée pas de compte** |
| L'utilisateur peut-il demander que ses données soient effacées ? | **Oui**, en écrivant à l'adresse de la politique de confidentialité, pour un signalement ou un message. Le reste s'efface seul en moins de 90 jours, ce que Google accepte aussi : 55 jours chez Google, 30 jours au plus pour le compte du jour de l'IA incluse. Ce qui est sur le téléphone s'efface dans l'appli |

Pour chaque ligne : **collecté, oui ; partagé, non ; facultatif ; but : fonctionnalités de l'appli**. Pour la dernière ligne, ajoute le but « prévention de la fraude, sécurité et conformité ». Tout le reste : non.

| Type dans la Play Console | Ce que c'est dans Guidâge |
|---|---|
| Photos et vidéos > Photos | L'image de l'écran, quand il manque le nom d'un bouton |
| Messages > SMS ou MMS, E-mails, Autres messages | Cette image peut montrer un message |
| Contacts | Les noms de personnes affichés à l'écran, ou écrits dans une demande. Le carnet d'adresses n'est jamais lu : un contact choisi pour un réflexe reste sur le téléphone |
| Activité dans l'appli > Applis installées | Les noms des applis, pour un pas à pas |
| Activité dans l'appli > Historique des recherches dans l'appli | Ce qu'il veut chercher sur internet, quand l'IA prépare la recherche |
| Activité dans l'appli > Autre contenu généré par l'utilisateur | Questions et demandes, les siennes ou celles d'un proche qu'il a acceptées, et la phrase d'un réflexe que l'appli ne comprend pas |
| Identifiants de l'appareil ou autres | Avec l'IA incluse seulement : un numéro tiré au hasard, changé chaque jour, et l'adresse internet. Le relais en garde une empreinte pour compter les demandes du jour, et l'efface chaque nuit |

**Position : non.** Le pays envoyé avec une recherche est celui de la carte SIM ou des réglages. L'appli ne sait pas où est le téléphone.

« Partagé : non », pour deux raisons que Google accepte :

- **l'IA incluse** : Cloudflare, qui héberge le relais, et Google, qui écrit la réponse, travaillent pour toi et selon tes instructions. Ce sont des prestataires (« service providers ») ;
- **sa propre clé** : l'utilisateur déclenche lui-même l'envoi, vers un service dont il a collé la clé, après une page qui le lui explique et un accord.

Si l'examinateur n'est pas d'accord, réponds « partagé : oui » : c'est plus sévère, mais jamais faux.

## 4. Classification, public, accès

- **Catégorie** : utilitaire. Ni jeu, ni réseau social. Pas de violence, de sexe, de drogue ni de jeux d'argent. Pas d'achats, pas de position, pas d'échange entre utilisateurs.
- **Contenu qui ne vient pas de l'appli** : oui. L'utilisateur peut poser une question à une IA. L'appli a un bouton pour signaler une réponse.
- **Public** : 18 ans et plus, et rien d'autre. Gemini est réservé aux adultes ([conditions](https://ai.google.dev/gemini-api/terms)).

Instructions pour l'examinateur, à coller :

```text
No account, no login, no paid key. The app is in French and in English. It follows the phone's language; to change it, tap "Langue" or "Language" on the first screen.
1. Open Guidâge. Choose the text size and the voice, then tap "Later" twice and "Start". Help bubbles explain each screen: "Skip" closes them. Tap "Answers to common questions", then any question: the answer works without any permission.
2. Back on the home screen, tap "Do this setting". The drawing is only a rehearsal: tap "Open the real setting", read the disclosure, tap "I accept, open the setting", then turn Guidâge on. The app comes back by itself.
3. In the box "How do I…", type: add a contact. Guidâge opens Contacts and circles the button to tap. You do the tapping.
4. Tap "Show a task", then "Start". Do two taps in any app, tap the pill at the top, name the task, then tap "Do it again now".
5. In the box "When…, then…", type: when I plug in the charger, let me know. Check the page that opens, tap "Yes, turn it on", then plug in the charger.
6. In the box "How do I…", type: search for a recipe on the internet. Guidâge opens the browser, then circles the address bar. You do the typing and the tapping.
An online AI (Google Gemini) is optional and is not needed for this test.
```
