# Politique de confidentialité de Daniel

Dernière mise à jour : 28 décembre 2026 · [Short version in English](#privacy-policy-of-daniel-short-version)

Daniel est une application Android (`com.daniel.voice`). Elle te permet d'utiliser ton téléphone en parlant ou en écrivant. Cette page dit ce que Daniel lit, ce qu'il garde et ce qu'il envoie. Elle vaut pour ses deux éditions :

- l'**édition Google Play**, installée depuis le Play Store ;
- l'**édition complète**, téléchargée depuis GitHub.

Quand une phrase ne concerne qu'une seule édition, c'est écrit.

## En bref

- **Nous ne recevons rien de ton téléphone**, sauf ce que tu choisis de nous écrire ou de nous signaler. Daniel n'a ni compte, ni serveur, ni publicité, ni outil de suivi.
- **Ton écran, tes notifications et tes contacts sont lus sur ton téléphone.** Un texte affiché n'en sort que si tu utilises une IA en ligne, ou une voix en ligne pour te le lire.
- **Ta voix** passe par la reconnaissance vocale de ton téléphone, le plus souvent celle de Google.
- **L'IA en ligne ne marche que si tu ajoutes ta propre clé.** Elle reçoit alors ce que tu lui demandes de traiter : une question, une photo, un document, le texte de l'écran.
- **Ce que Daniel retient reste sur ton téléphone.** Tu peux tout effacer.

« Nous », c'est le développeur de Daniel. Son nom et son adresse e-mail sont affichés sur la fiche Google Play de l'application. Le code de Daniel est public : <https://github.com/roginsquat290/daniel-voice>.

## Ce qui peut quitter ton téléphone

### 1. Ta voix

Le mot « Daniel » est reconnu sur ton téléphone, sans internet. Tant que tu ne le dis pas, ce que Daniel entend est oublié aussitôt. C'est pareil pendant qu'il te lit un long texte : le micro reste ouvert pour que tu puisses l'interrompre, et rien de ce qu'il entend ne quitte ton téléphone. Pour couper cette écoute : Paramètres > Écoute et voix > « Pouvoir l'interrompre à la voix ».

Quand il écoute ta demande, Daniel utilise la reconnaissance vocale de ton téléphone. C'est le plus souvent celle de Google, parfois celle de la marque. Elle peut envoyer ta voix à cette société pour la transformer en texte. Si le français hors ligne est installé (Android 13 ou plus récent), Daniel demande à l'utiliser en premier.

Dans deux cas, cette reconnaissance vocale écoute aussi longtemps que Daniel est démarré :

- si tu coupes le mot « Daniel » dans les paramètres : tout ce qui est dit près du téléphone est alors traité comme une demande ;
- si l'écoute sans internet ne marche pas sur ton téléphone : c'est alors elle qui attend le mot « Daniel ».

« Pause » et « Arrêter », dans la notification, coupent le micro. Si Daniel était démarré quand ton téléphone s'est éteint, il peut reprendre l'écoute au redémarrage. Daniel ne garde aucun enregistrement de ta voix.

### 2. La voix de Daniel

Pour te parler, Daniel donne ses phrases au moteur de voix de ton téléphone, souvent celui de Google. Si la voix choisie est une voix « en ligne », ces phrases lui sont envoyées, même quand Daniel te lit un message ou un courrier. Pour l'éviter, choisis une voix « hors ligne » dans Paramètres > Écoute et voix > Voix de Daniel, ou coupe « Daniel répond à voix haute ».

### 3. L'IA en ligne, seulement avec ta clé

Daniel peut utiliser une IA installée sur ton téléphone : dans ce cas, rien ne part. Il peut aussi utiliser une IA en ligne, si tu colles ta propre clé dans les paramètres : Gemini (Google), Claude (Anthropic), OpenAI ou Mistral. Ton téléphone parle alors directement à ce service, par une connexion chiffrée. Nous ne voyons pas ces échanges.

| Quand tu… | Ce qui part vers l'IA que tu as choisie |
|---|---|
| poses une question, ou dis une phrase que Daniel ne connaît pas | ta phrase et, pour une question sur ton téléphone, sa marque. Dans une question, Daniel cache le numéro de téléphone d'une personne |
| demandes à qui est un numéro | ce que disent ses premiers chiffres : portable, démarchage, pays… Le numéro lui-même ne part que si c'est celui d'un service, par exemple un numéro surtaxé ou à quatre chiffres |
| demandes à Daniel si le message affiché est une arnaque | le texte de l'écran |
| touches « Demander aussi l'avis de l'IA » dans l'écran « Vérifier un message » | le message que tu as collé ou partagé. Sans ce bouton, il reste sur ton téléphone |
| fais expliquer un courrier | le texte lu sur la photo, sans les numéros de compte, de carte, de sécurité sociale et de téléphone. Si le courrier parle d'argent ou de santé, Daniel te demande d'abord ton accord |
| traduis une photo ou demandes quoi en faire | le texte lu sur la photo |
| fais décrire une photo | la photo et le texte lu dessus |
| cherches un objet avec l'appareil photo | plusieurs photos, pendant une minute au plus |
| scannes un document en PDF | l'image et le texte de chaque page |
| demandes « montre-moi comment » | ta demande, les noms des boutons, des titres et des personnes à l'écran, sans le texte de tes messages, les noms de tes applis, la marque du téléphone et sa version d'Android. Si les boutons n'ont pas de nom, une capture d'écran (tu peux la couper dans les paramètres). Rien ne part pour les demandes courantes que Daniel connaît d'avance, ni pour un chemin qu'il t'a déjà montré, sauf si l'appli a changé |
| demandes à l'IA de trier la mémoire de Daniel | la liste de tes tâches apprises et de tes raccourcis |
| confies une tâche ou une mission à l'IA (édition complète) | ta demande, le texte de l'écran, les noms de tes applis et une capture d'écran, à chaque étape (tu peux couper la capture dans les paramètres) |
| demandes un rangement de tes fichiers (édition complète) | ta demande et des totaux (nombre de photos, taille…), jamais les fichiers ni leurs noms |

Pour décrire une photo, Gemini et Claude peuvent aussi chercher sur internet.

Pour répondre vite, Daniel ouvre la connexion avec Gemini dès que ta phrase commence par « montre-moi comment », « comment », « pourquoi » ou « à qui » : à ce moment, seule ta clé est envoyée. Une demande « montre-moi comment » part dès que ta phrase semble finie. Si tu continues de parler, elle est abandonnée et la bonne la remplace.

Si l'IA choisie ne répond pas ou tarde, Daniel peut envoyer la même demande à la suivante, dans l'ordre que tu as réglé : un second modèle de Gemini, puis une autre IA dont tu as collé la clé. Avec « IA du téléphone seulement », rien de tout cela ne part.

Chaque service applique ses propres règles : [Gemini](https://ai.google.dev/gemini-api/terms), [Claude](https://privacy.claude.com/en/articles/7996868-is-my-data-used-for-model-training), [OpenAI](https://developers.openai.com/api/docs/guides/your-data), [Mistral](https://legal.mistral.ai/terms/privacy-policy/). Attention à la clé gratuite de Gemini : hors de l'Espace économique européen, de la Suisse et du Royaume-Uni, Google peut utiliser tes échanges pour améliorer ses produits et les faire relire par des personnes.

Pour tout arrêter, va dans Paramètres > Intelligence artificielle : coupe « Utiliser l'IA », ou vide le champ de ta clé.

### 4. Les données sensibles : une protection qui a des limites

Par défaut, Daniel essaie de ne pas envoyer à une IA en ligne ce qui touche à la banque, à la santé, aux mots de passe et aux codes. Il confie ces demandes à l'IA de ton téléphone, ou il refuse. Seul un courrier que tu fais expliquer peut partir, si tu réponds « oui » à la question de Daniel. Il se fie au nom de l'appli ouverte, à une liste de mots, aux numéros de carte et d'IBAN, et aux champs de mot de passe.

**Cette protection peut se tromper.** Une photo floue, un mot absent de la liste ou une appli inconnue peuvent lui échapper. Avant de montrer un document privé à une IA en ligne, demande-toi si tu acceptes de l'envoyer. Tu peux ajouter tes propres mots à la liste, dans Paramètres > Confidentialité et sécurité.

### 5. Lire, traduire et scanner

Pour lire un texte sur une photo, reconnaître une langue, lire un QR code et recadrer un document, Daniel utilise les outils ML Kit de Google. Sans IA en ligne, il s'en sert aussi pour traduire. Tes images et tes textes sont traités sur ton téléphone : ML Kit ne les envoie pas à Google.

ML Kit envoie en revanche à Google des **mesures techniques** : modèle du téléphone, version d'Android et de Daniel, identifiant d'installation, durée et réglages de l'opération, langues, erreurs. Google s'en sert pour surveiller et améliorer ses outils ([détails en anglais](https://developers.google.com/ml-kit/android-data-disclosure)). Nous ne les recevons pas.

### 6. Internet et tes autres applis

- **Recherches, itinéraires, vidéos, musique** : Daniel ouvre l'appli ou le navigateur de ton téléphone avec les mots de ta demande. Une question comme « qui est… » ou « c'est quoi… » devient une recherche internet si aucune IA n'y répond. Pour les autres questions, Daniel te demande d'abord.
- **Appels et SMS** : ils passent par ton téléphone et ton opérateur. Dans l'édition Google Play, Daniel prépare le SMS et c'est toi qui touches « Envoyer ».
- **IA du téléphone** : si tu l'installes, son fichier est téléchargé depuis huggingface.co. Les outils de lecture et les langues de traduction viennent de Google.
- **Test de connexion** : quand tu le lances, Daniel contacte des serveurs de Cloudflare (dont speed.cloudflare.com) et de Google, et cherche les adresses de wikipedia.org et d'example.com.
- **Mises à jour** : dans l'édition Google Play, elles viennent du Play Store. L'édition complète regarde sur GitHub s'il y a une nouvelle version quand tu ouvres son accueil, deux fois par jour au plus.

- **Vérifier un message** : Daniel ouvre ton appli de SMS avec le message prêt à partir vers le 33700, le service français de signalement, ou le site 17cyber.gouv.fr. Rien ne part sans que tu le touches.
- **À qui est ce numéro ?** : le numéro est lu sur ton téléphone. Celui d'une personne ne part vers Google que si tu touches « Le chercher sur Internet », et vers le 33700 que si tu envoies le SMS que Daniel prépare. Ce que reçoit une IA en ligne est écrit au point 3.
- **Questions fréquentes** : avec une IA en ligne, ta question lui est envoyée (point 3). Sans IA, la réponse est déjà dans l'appli. Une page officielle (Instagram, Facebook, Google, annuaire des numéros surtaxés) ne s'ouvre que si tu touches son bouton.

Comme pour toute visite sur internet, ces services voient ton adresse IP et, souvent, le modèle de ton téléphone.

### 7. Signaler une réponse de l'IA (édition Google Play)

Sous une réponse de l'IA, un lien te permet de nous la signaler. Tu relis le texte et tu effaces ce que tu veux avant l'envoi. Nous recevons ce texte, la raison que tu as choisie et la version de Daniel, par un formulaire en ligne ou par e-mail. Nous ne demandons pas ton nom. Ces signalements servent à corriger Daniel et sont effacés au bout d'un an au plus.

## Ce que Daniel lit sur ton téléphone

Dans l'édition Google Play, Daniel n'écoute pas et ne lit pas l'écran tant que tu ne l'as pas accepté dans l'appli. Pour changer d'avis : Paramètres > Confidentialité et sécurité > « Retirer mes accords ».

| Ce qu'il lit | Pourquoi | Ce que ça devient |
|---|---|---|
| **L'écran**, par le service d'accessibilité | Lire, toucher, écrire ou faire défiler quand tu le demandes. Te montrer où toucher. Apprendre une tâche que tu lui montres. Suivre tes règles « Quand… alors… » | Reste sur le téléphone, sauf avec une voix ou une IA en ligne (points 2 et 3) |
| **Les notifications**, par le même service | Suivre tes règles. T'avertir d'un message qui ressemble à une arnaque | Analysées sur le téléphone, jamais gardées. Si une règle te les lit, voir le point 2 |
| **Les contacts** | Trouver le numéro de la personne à appeler ou à qui écrire. Te dire si un numéro que tu lui donnes est celui d'un contact | Ton carnet n'est jamais envoyé |
| **L'appareil photo** | Lire, décrire, traduire, scanner. Quand tu demandes à la voix, Daniel t'aide à viser et prend la photo tout seul, avec un déclic | Photo coupée à ce que montre l'écran (sauf avec un lecteur d'écran), et non gardée. Seul le PDF d'un scan est enregistré. Avec une IA en ligne, voir le point 3 |
| **La liste de tes applis** | Les ouvrir, chercher dedans | Reste sur le téléphone, sauf si une IA en ligne te montre comment faire ou mène une tâche |
| **Le presse-papiers** | Te proposer la clé d'IA que tu viens de copier, coller un message ou un numéro à vérifier quand tu touches le bouton | Ni gardé, ni envoyé |
| **Un message ou une image que tu partages** avec « Vérifier avec Daniel » | Dire s'il ressemble à une arnaque | Analysé sur le téléphone, pas gardé |
| **L'état du téléphone** (batterie, mémoire, réseau, réglages) | Le bilan de santé, le dépannage | Reste sur le téléphone |
| **Fichiers et photos, temps d'utilisation des applis, nom du Wi-Fi** (édition complète, avec ton autorisation) | Le rangement, le bilan de santé, le test du réseau | Restent sur le téléphone |

Tu peux retirer chaque autorisation à tout moment dans les réglages d'Android. Nous ne vendons et ne louons aucune donnée.

## Ce que Daniel garde, et comment l'effacer

Tout est rangé dans l'espace privé de Daniel, que les autres applis ne peuvent pas ouvrir. Tes clés d'IA y sont aussi : protège ton téléphone par un code.

| Ce qui est gardé | Comment l'effacer |
|---|---|
| Tes réglages, tes clés d'IA et la durée du dernier guidage | Paramètres de Daniel |
| Les tâches apprises, avec les textes que tu as écrits en les montrant (jamais les mots de passe), et tes raccourcis | Paramètres > Mémoire. Une tâche que tu ne valides pas est oubliée après 7 jours |
| Les chemins que Daniel t'a montrés : ta demande et les noms des boutons. Rien si cela touche à la banque, à la santé ou à un mot de passe | Paramètres > Mémoire, où tu peux aussi couper « Retenir les gestes que Daniel t'a montrés » |
| Tes règles « Quand… alors… » | Paramètres > Mes automatisations |
| La dernière demande, pour « refais » | Remplacée par la suivante |
| Les PDF scannés | Dossier Téléchargements > Daniel |
| Des images temporaires du scanner | Réglages d'Android > Applications > Daniel > Stockage > Vider le cache |
| L'IA du téléphone | Paramètres > Intelligence artificielle > « Supprimer l'IA » |
| Le journal des 30 dernières missions, avec ce que tu as accepté (à qui, et le début du texte), l'historique des rangements et la corbeille de 30 jours (édition complète) | Journal des missions, et Entretien > Fichiers et espace libre |

Tes dernières demandes sont affichées dans Paramètres > Aide. Elles ne sont pas enregistrées : elles disparaissent quand Android ferme l'appli.

**Tout effacer d'un coup** : Réglages d'Android > Applications > Daniel > Stockage > Effacer les données, ou désinstalle Daniel. Tes PDF restent dans Téléchargements : supprime-les si tu n'en veux plus. Dans l'édition complète, vide aussi la corbeille de Daniel avant de le désinstaller.

Daniel n'est pas sauvegardé dans ton compte Google. Si tu copies ton ancien téléphone directement vers un nouveau, certaines marques peuvent emporter aussi les données de Daniel.

## Tes droits

Nous ne détenons aucune donnée venant de ton téléphone : c'est toi qui les consultes, les corriges et les effaces, dans l'appli. Pour ce que tu as envoyé à un service en ligne (Google, Anthropic, OpenAI, Mistral…), adresse-toi à lui.

En Europe, le RGPD te donne un droit d'accès, de rectification, d'effacement, de limitation, d'opposition et de portabilité. En France, tu peux aussi écrire à la [CNIL](https://www.cnil.fr/fr/adresser-une-plainte).

## Enfants

Daniel est fait pour les adultes. Google demande d'ailleurs d'avoir 18 ans pour utiliser une clé Gemini.

## Changements

Si cette politique change, la date en haut de la page change aussi. Toutes les versions de ce texte sont visibles sur GitHub. Un changement important est annoncé dans les notes de version de Daniel.

## Nous écrire

Ouvre une demande sur <https://github.com/roginsquat290/daniel-voice/issues>. **Ces messages sont publics** : n'y mets ni nom, ni numéro, ni capture d'un message privé. Pour nous écrire en privé, utilise l'adresse e-mail affichée sur la fiche Google Play de Daniel.

---

## Privacy policy of Daniel (short version)

Last updated: 28 December 2026. The French text above is the full version.

Daniel (`com.daniel.voice`) is an Android app that lets you use your phone by voice or by typing, in French. This policy covers the Google Play edition and the full edition distributed on GitHub.

- **We receive nothing from your phone**, except what you write to us. No account, no server of ours, no ads, no tracking tool.
- **Screen (accessibility service), notifications and contacts** are read on your phone, to do what you ask, show you where to tap, follow the rules you created and warn you about suspicious messages. Screen text leaves your phone only when you use an online AI. In the Google Play edition, Daniel neither listens nor reads the screen until you have agreed in the app; you can withdraw that consent in Paramètres > Confidentialité et sécurité.
- **Your voice**: the word "Daniel" is recognised on the phone. Your requests go through your phone's speech recognition service, usually Google's, which may process them online. While Daniel reads a long text aloud, the microphone stays open so that you can interrupt it; this is recognised on the phone only and can be turned off. If you turn the wake word off, or if offline listening fails, that service listens for as long as Daniel is running. Listening may resume after a restart if Daniel was running. Daniel keeps no recordings. If you pick an "online" voice, the sentences Daniel reads aloud are sent to your phone's text-to-speech provider.
- **Online AI is optional and uses your own key** (Google Gemini, Anthropic Claude, OpenAI or Mistral). Depending on your request, it receives your question (with any private person's phone number hidden), the text on screen, a screenshot (can be turned off), a photo, a scanned page, the names of your installed apps, your phone's brand and Android version, or your list of learned tasks. When Daniel shows you where to tap, it receives the names of the buttons, titles and people on screen, not the text of your messages; a screenshot is sent only if the buttons have no name. Nothing is sent for the common requests Daniel already knows. To answer faster, this request may leave just before you finish your sentence. If the AI is slow, the next one you have set up may receive your request or question too. Data is sent directly from your phone over HTTPS. The provider's own terms apply.
- **Camera**: used only on Daniel's camera screens. When you ask by voice, Daniel helps you aim and takes the photo by itself, with a shutter sound. Photos are not kept, except the PDF of a scan.
- **Letters**: account, card, social security and phone numbers are removed before a letter is sent to an online AI, and Daniel asks first if the letter is about money or health.
- **Reporting an AI answer** (Google Play edition): we receive the text you have reviewed, the reason and the app version. We do not ask for your name. Reports are deleted after one year at most.
- **Sensitive data**: by default, Daniel tries not to send banking, health, password and code-related content to an online AI. This detection can fail.
- **Google ML Kit** reads text, translates, scans documents and reads QR codes on the phone. It sends technical metrics (device model, app version, installation identifier, performance, errors) to Google. We do not receive them.
- **Other connections**: optional AI model from huggingface.co; language and reading models from Google; connection test, on request, to Cloudflare and Google servers; searches opened in your own apps or browser. An unknown phone number you ask about is read on the phone; a private person's number leaves only if you tap the web search or the report to 33700, the French reporting service. An online AI receives what the first digits tell, and the number itself only when it belongs to a service, such as a premium-rate number. Full edition only: update check on GitHub.
- **Full edition only**, with your permission: files and photos, app usage, Wi-Fi name (location permission). They stay on the phone.
- **Storage and deletion**: settings, keys, learned tasks, the steps Daniel has shown you and rules are stored in the app's private storage. Delete them in the app, or all at once with Android Settings > Apps > Daniel > Storage > Clear data, or by uninstalling. Scanned PDFs stay in Downloads. Daniel is not included in Google cloud backups.
- **We do not sell or rent any data.** Daniel is intended for adults (18+).
- **Contact**: <https://github.com/roginsquat290/daniel-voice/issues> (public: do not post personal information), or the e-mail address shown on Daniel's Google Play listing.
