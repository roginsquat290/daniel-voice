# Politique de confidentialité de Guidâge

Dernière mise à jour : 2 janvier 2027 · [Short version in English](#privacy-policy-of-guidâge-short-version)

Guidâge (`com.pasapasdev.guidage`) est une application Android, en français et en anglais, qui montre comment se servir de son téléphone. Cette page dit ce qu'elle lit, ce qu'elle garde et ce qu'elle envoie. Elle vaut pour l'**édition Google Play** et pour l'**édition GitHub**. Quand une phrase ne concerne qu'une seule édition, c'est écrit.

## En bref

- **Nous ne gardons rien qui vienne de ton téléphone**, sauf ce que tu choisis de nous écrire ou de nous signaler et, avec l'IA incluse, le compte des demandes du jour. Ni compte à créer, ni publicité, ni outil de suivi.
- **Ton écran et tes notifications sont lus sur ton téléphone.**
- **Gemini, l'IA de Google, ne sert que si tu l'ajoutes.** Elle reçoit alors ce que tu demandes : une question, un pas à pas, une recherche à préparer ou un réflexe à écrire. Pour un pas à pas que Guidâge ne connaît pas, elle reçoit aussi le nom des boutons affichés.
- **Tu choisis comment l'ajouter** : avec ta propre clé, qui parle directement à Google, ou avec l'IA incluse, dans les versions qui la proposent. Elle passe par notre serveur, qui transmet tes demandes sans les garder.
- **Ce que Guidâge retient reste sur ton téléphone.** Tu peux tout effacer.
- Guidâge ne demande ni micro, ni appareil photo, ni contacts, ni fichiers, ni position. Quand tu parles, c'est la dictée de ton téléphone qui t'écoute.

« Nous », c'est Florian Ferlicoq, qui développe Guidâge et répond de l'usage de tes données (le « responsable du traitement »). Pour le joindre : <pasapasdev@outlook.fr>. Le code est public : <https://github.com/roginsquat290/guidage>.

## Ce qui peut quitter ton téléphone

### 1. Vers Gemini, l'IA de Google, seulement si tu l'ajoutes

Il y a deux façons de l'ajouter. Dans les deux cas, la connexion est chiffrée et rien ne part avant ton accord, même si c'est un proche qui te la propose.

- **Ta propre clé.** Ton téléphone parle directement à Google. Nous ne voyons pas ces échanges.
- **L'IA incluse**, dans les versions qui la proposent. Ta demande passe par notre serveur, le relais, qui y ajoute notre clé et la transmet à Google. Voir [le relais](#le-relais-de-lia-incluse), plus bas.

Les mêmes choses partent dans les deux cas :

| Quand tu… | Ce qui part vers Gemini |
|---|---|
| poses une question | ta question, la marque et la langue du téléphone. Le numéro de téléphone d'une personne est caché |
| demandes à qui est un numéro | ce que disent ses premiers chiffres : portable, démarchage, pays… Le numéro lui-même ne part que si c'est celui d'un service, par exemple un numéro surtaxé. Si Guidâge te parle en anglais, le nom du pays où tu es part avec lui |
| demandes un pas à pas que Guidâge ne connaît pas | ta demande, le nom des boutons, des titres et des personnes à l'écran, sans le texte de tes messages, les noms de tes applis, la marque du téléphone, sa langue et sa version d'Android. S'il manque le nom d'un bouton, même d'un seul, une image de l'écran aussi : tu peux la couper dans Paramètres > Vie privée |
| cherches quelque chose sur internet | ce que tu cherches, ta langue et ton pays, pour trouver les bons mots et un site connu. Rien ne part sur les sujets où un faux site coûte cher, comme les impôts, la santé, la banque, les papiers ou les colis : Guidâge se sert alors de [sa propre liste](SITES.md). Rien ne part non plus si ta phrase contient le numéro de téléphone d'une personne |
| écris un réflexe que Guidâge ne comprend pas seul | ta phrase, ta langue, la date et l'heure, après un « oui » à part. Puis tes réponses, si l'IA te pose une question. Le nom d'un proche part aussi, s'il est dans ta phrase, mais pas le numéro de téléphone d'une personne |
| vérifies ta clé | ta clé seule |

Rien ne part pour les demandes courantes que Guidâge connaît par cœur, ni pour un chemin déjà montré, sauf si l'appli a changé. Les tours de main n'utilisent jamais l'IA. Un réflexe non plus, une fois activé : l'IA aide seulement à l'écrire, tu le relis, et elle ne reçoit jamais ni notification, ni message. Lire un PDF dans Google Drive et créer une adresse mail sont aussi montrés sans elle : de ces pages, Guidâge n'envoie et ne retient rien.

Google garde ces échanges 55 jours, pour repérer les abus, et seuls certains de ses employés peuvent alors les relire ([ses règles](https://ai.google.dev/gemini-api/docs/usage-policies)). Avec l'IA incluse, il ne s'en sert pas pour améliorer ses produits. Avec une clé gratuite, c'est pareil dans l'Espace économique européen, en Suisse et au Royaume-Uni ; ailleurs, Google peut s'en servir pour améliorer ses produits et les faire relire par des personnes ([ses conditions](https://ai.google.dev/gemini-api/terms)).

Pour tout arrêter : Paramètres, puis coupe « Utiliser l'IA ». Pour effacer ta clé, touche « Changer ou vérifier ma clé », « J'ai déjà une clé », puis « Effacer ma clé », ou vide le champ. Pour retirer ton accord à l'IA incluse, touche « Changer d'IA, ou l'arrêter », puis « Ne plus utiliser l'IA ».

#### Le relais de l'IA incluse

- **Ce qu'il fait** : il lit ta demande pour la vérifier, la transmet à Google, et te rend la réponse. Il ne garde ni l'une, ni l'autre, et n'écrit aucun journal. Son [code est public](https://github.com/roginsquat290/guidage/tree/main/relais).
- **Ce qu'il compte** : le nombre de demandes du jour, pour que personne ne vide notre crédit. Ton téléphone envoie un numéro tiré au hasard, qui change chaque jour. Le relais en garde une empreinte, et une autre de ton adresse internet, faites avec un secret du jour. Tout est effacé chaque nuit, à minuit (heure universelle). Cloudflare garde encore de quoi restaurer ce compte [pendant 30 jours](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/) au plus : nous ne nous en servons pas.
- **Pourquoi nous en avons le droit** : parce que tu as dit oui. Tu peux changer d'avis à tout moment.
- **Qui travaille pour nous** : [Cloudflare](https://www.cloudflare.com/cloudflare-customer-dpa/) héberge le relais, et voit ton adresse internet comme tout hébergeur. Google écrit la réponse. Tous deux s'engagent à protéger tes données selon les règles européennes, même quand elles sont traitées hors d'Europe, par exemple aux États-Unis.

### 2. Les données sensibles : une protection qui a des limites

Guidâge essaie de ne rien envoyer à Gemini de ce qui touche à la banque, à la santé, aux mots de passe et aux codes. Il se fie au nom de l'appli ouverte, à une liste de mots, aux numéros de carte et d'IBAN, et aux champs de mot de passe. **Cette protection peut se tromper.** Tu peux ajouter tes propres mots dans Paramètres > Vie privée.

### 3. La voix de Guidâge

Avec une **voix naturelle**, tout se passe dans ton téléphone : la phrase n'en sort pas, et le son n'y est pas enregistré. Pour installer ces voix, quand tu le demandes, ton téléphone télécharge deux fichiers chez GitHub, qui voit ton adresse internet comme pour toute page web. Rien d'autre n'est envoyé.

Sinon, pour lire une consigne, une réponse ou un message, Guidâge donne la phrase au moteur de voix de ton téléphone, souvent celui de Google. Si la voix choisie est une voix « en ligne », la phrase lui est envoyée. Choisis une voix « hors ligne », ou coupe « Lire les consignes à voix haute ». Un réflexe qui lit un message le lit toujours à voix haute : mets-le en pause si tu ne le veux plus.

### 4. Quand tu parles

Le bouton avec un micro ouvre la dictée de ton téléphone, souvent celle de Google. C'est elle qui t'écoute, avec ses propres règles. Guidâge reçoit seulement le texte, et s'en sert comme si tu l'avais écrit.

### 5. Quand un proche t'aide

Rien de cela n'est activé au départ.

- **Son lien.** Tout ce qu'il règle est écrit dans le lien lui-même, après le signe « # » : cette partie n'est pas envoyée au site. Guidâge te montre la liste et attend ton « oui ». Si le lien propose l'IA, Guidâge te demande un autre « oui », à part. La page web est hébergée par GitHub. Elle ne garde rien et n'a aucun outil de suivi. Pendant que tu télécharges Guidâge, elle copie le lien. Au tout premier lancement, et seulement là, Guidâge regarde le presse-papiers pour le retrouver, puis l'en efface.
- **Sa clé Gemini**, s'il te la prête. Elle est écrite dans le lien. Tes questions passent alors par son compte Google, et il peut les voir. La page qui te demande ton accord le dit. Si tu réponds non, Guidâge efface cette clé. Sans réponse de ta part, il l'efface au bout de 7 jours.
- **Ses messages.** Si tu actives « Un proche peut me montrer un geste », Guidâge cherche, parmi les notifications de tes messageries, celles qui commencent par « Guidâge ». Il te demande ton accord à chaque fois. Les autres messages ne sont ni gardés, ni envoyés. Le message de ton proche suit ensuite les mêmes règles que tes propres demandes.

Si c'est toi qui aides, Guidâge prépare le message ou le lien, et rien ne part : tu choisis toi-même l'appli et la personne.

### 6. Internet et tes autres applis

- **À qui est ce numéro ?** : le numéro est lu sur ton téléphone. Il ne part vers Google que si tu touches « Le chercher sur Internet », et vers le 33700, le service français de signalement, que si tu envoies le SMS préparé.
- **Chercher sur internet** : tu écris toi-même les mots dans ton navigateur. Ils partent alors vers ton moteur de recherche, souvent Google, comme d'habitude. Pour entourer le bon résultat, Guidâge lit l'adresse et les liens de la page, sur ton téléphone. Il n'en garde rien et n'en envoie rien, pas même à l'IA.
- **Réponses** : une page officielle ne s'ouvre que si tu touches son bouton.
- **Créer ta clé Gemini** : la page de Google s'ouvre dans ton navigateur. Pour t'y montrer où toucher, Guidâge lit le nom des boutons sur ton téléphone. Il ne garde et n'envoie rien de cette page, ni de ta connexion à Google.
- **Mises à jour** : l'édition Google Play passe par le Play Store. L'édition GitHub regarde sur GitHub s'il y a une nouvelle version quand tu ouvres l'accueil, deux fois par jour au plus.

Comme pour toute visite sur internet, ces services voient ton adresse IP et, souvent, le modèle de ton téléphone.

### 7. Signaler une réponse de l'IA (édition Google Play)

Sous une réponse de l'IA, un lien permet de nous la signaler. Tu relis le texte et tu effaces ce que tu veux avant l'envoi. Nous recevons ce texte, la raison choisie et la version de Guidâge, par un formulaire en ligne ou par e-mail. Ces signalements sont effacés au bout d'un an au plus.

## Ce que Guidâge lit sur ton téléphone

| Ce qu'il lit | Pourquoi | Ce que ça devient |
|---|---|---|
| **L'écran**, par le service d'accessibilité | Entourer l'endroit à toucher. Retenir puis refaire une tâche que tu montres. Pour montrer la touche du clavier qui valide, il lit le nom de ses touches, jamais les mots que le clavier propose, et jamais devant un mot de passe ou un code | Reste sur le téléphone, sauf pour un pas à pas confié à Gemini (point 1) |
| **Les notifications**, par le même service | Suivre tes réflexes, comme « quand Paul m'écrit, lis-moi son message » ou « préviens-moi si un inconnu m'envoie un lien ». Un code reçu, ou une notification de banque ou de santé, n'est ni lu ni affiché par un réflexe. Reconnaître le message d'un proche qui veut te montrer un geste, si tu l'as choisi | Ni gardées, ni envoyées, même à l'IA. Si un réflexe les lit à voix haute, voir le point 3. Pour un proche, voir le point 5 |
| **La liste de tes applis** | Ouvrir celle que tu nommes, et voir si l'ancienne application est encore là, pour te proposer de l'enlever | Reste sur le téléphone, sauf pour un pas à pas confié à Gemini |
| **La batterie, le chargeur, le Wi-Fi, le Bluetooth, le casque, la sonnerie, le premier déverrouillage du matin et l'appli qui s'ouvre** | Déclencher tes réflexes. L'appli qui s'ouvre ne compte que si tu l'as choisie | Reste sur le téléphone, sans historique |
| **Le nom du contact que tu choisis** | Remplir un réflexe, comme « quand Marie m'écrit ». C'est Android qui montre ton carnet d'adresses : Guidâge ne reçoit que le contact touché | Reste sur le téléphone |
| **La langue du téléphone et le pays de sa carte SIM**, ou de ses réglages s'il n'en a pas | Parler ta langue, lire un numéro selon le pays, et montrer les sites officiels de ton pays | Reste sur le téléphone, sauf pour une question ou une recherche confiée à Gemini (point 1) |
| **Le presse-papiers** | Coller ta clé ou un numéro quand tu touches le bouton, et reprendre la clé que tu viens de copier. Au tout premier lancement, retrouver le lien d'un proche | Ni gardé, ni envoyé |

Dans l'édition Google Play, Guidâge ne lit pas l'écran tant que tu ne l'as pas accepté dans l'appli. Pour changer d'avis : Paramètres > Vie privée > « Retirer mon accord ». Dans les deux éditions, tu peux couper le service à tout moment dans les réglages d'Android. Nous ne vendons et ne louons aucune donnée.

## Ce que Guidâge garde, et comment l'effacer

Tout est rangé dans l'espace privé de Guidâge, que les autres applis ne peuvent pas ouvrir.

| Ce qui est gardé | Comment l'effacer |
|---|---|
| Tes réglages et ta clé Gemini | Paramètres |
| Le nom des proches que tu as dit connaître, tel que ton téléphone l'affiche | Paramètres > « Retirer » |
| Tes tours de main : pour chaque geste, l'appli, le nom du bouton et sa place approximative, et les textes que tu as écrits en les montrant. Guidâge écarte les mots de passe, les codes et les numéros de carte qu'il reconnaît : tu les écris toi-même à chaque fois | Tours de main > « Oublier » |
| Tes réflexes | Réflexes > « Supprimer » |
| Le texte d'un rappel qui attend ta réponse, 12 heures au plus | Il s'efface quand tu touches « C'est fait » |
| Les chemins déjà montrés : ta demande et le nom des boutons. Rien si cela touche à un sujet sensible | Paramètres > « Oublier les chemins retenus » |

**Tout effacer d'un coup** : réglages d'Android > Applications > Guidâge > Stockage > Effacer les données, ou désinstalle Guidâge. Guidâge n'est pas sauvegardé dans ton compte Google.

## Tes droits

Ce que Guidâge retient est sur ton téléphone : c'est toi qui le consultes, le corriges et l'effaces, dans l'appli. Pour ce que tu as envoyé à Gemini avec ta clé, adresse-toi à Google. Avec l'IA incluse, tu peux nous écrire : rien ne nous permet de retrouver tes demandes ni ton compte du jour, mais nous te répondrons. Pour un signalement ou un message, nous l'effaçons si tu le demandes. En Europe, le RGPD te donne un droit d'accès, de rectification, d'effacement, de limitation, d'opposition et de portabilité. En France, tu peux aussi écrire à la [CNIL](https://www.cnil.fr/fr/adresser-une-plainte).

## Enfants

Guidâge est fait pour les adultes. Google demande d'ailleurs d'avoir 18 ans pour utiliser Gemini.

## Changements

Si cette politique change, la date en haut de la page change aussi. Toutes les versions de ce texte sont visibles sur GitHub.

## Nous écrire

Pour une question sur tes données, pour exercer tes droits ou pour signaler un problème de sécurité, écris à Florian Ferlicoq : <pasapasdev@outlook.fr>. Nous te répondons en un mois au plus. Ton adresse et ton message ne servent qu'à te répondre.

Pour une idée ou un défaut de l'application, tu peux aussi ouvrir une demande sur <https://github.com/roginsquat290/guidage/issues>. **Ces messages sont publics** : n'y mets ni nom, ni numéro, ni capture d'un message privé.

---

## Privacy policy of Guidâge (short version)

Last updated: 2 January 2027. The French text above is the full version.

Guidâge (`com.pasapasdev.guidage`) is an Android app, in French and in English, that shows people how to use their phone. This policy covers the Google Play edition and the GitHub edition.

- **We keep nothing from your phone**, except what you write to us or report and, with the included AI, the daily request count. No account, no ads, no tracking.
- **No access** to the microphone, camera, contacts, files or location. When you speak, your phone's own dictation service listens, and the app only receives the text. If you pick a contact for a reflex, Android hands over that contact's name only, and it stays on your phone.
- **Screen and notifications** (accessibility service) are read on your phone to circle the spot to tap, to record and replay a task you have shown, to follow the rules you created (a code you received, or a bank or health notification, is never read out or shown by a rule) and, only if you turn that option on, to recognise a message from a relative that starts with "Guidâge". To point at the keyboard's confirm key, the app reads the names of its keys, never the words the keyboard suggests, and never while you type a password or a code. In the Google Play edition nothing is read until you have agreed in the app; you can withdraw that consent in Settings > Privacy.
- **Google Gemini is optional.** You add it either with your own key (your phone then talks directly to Google) or, in versions that offer it, with the included AI, which goes through our own server. Nothing is sent before you agree, even if a relative offers it to you. It receives your question (any private person's phone number is hidden), your phone's brand and its language. If you ask about the number of a service, it also receives that number and, when the app speaks English, the name of the country you are in. For a step-by-step request the app does not already know, it receives the request, the names of the buttons, titles and people on screen (not the text of messages), the names of your installed apps, your phone's brand, language and Android version, and a screenshot as well if the name of a button, even a single one, is missing (can be turned off). Everything travels over HTTPS, under Google's terms; Google keeps these exchanges for 55 days to detect abuse. For an internet search, it receives what you are looking for, your language and your country. Nothing is sent on subjects where a fake site costs dearly, such as taxes, health, banking, official papers or parcels: the app then uses [its own list of official sites](SITES.md). Nothing is sent either if your sentence contains a private person's phone number. For a reflex the app cannot understand on its own, and after a separate "yes", it receives your sentence (any private person's phone number is hidden), your language, the date and time, then your answers if it asks a question. Learned tasks never use the AI. Neither does a reflex once it is turned on: the AI only helps to write it, you check it, and it never receives a notification or a message. Reading a PDF in Google Drive and creating an email address are shown without it too: nothing from those pages is sent or remembered.
- **Our server for the included AI** (hosted by Cloudflare) checks the request, adds our key, passes it on to Google and returns the answer. It keeps neither the request nor the answer and writes no logs. To limit the number of requests, it stores a fingerprint of a random number that changes every day and one of your IP address; both are erased every night at midnight UTC. Cloudflare can still restore this count for 30 days at most; we do not use that. The legal basis is your consent, which you can withdraw in Settings. Google and Cloudflare act on our behalf, under EU data protection commitments, and may process data outside Europe.
- **Sensitive data**: the app tries not to send banking, health, password and code-related content. This detection can fail.
- **Help from a relative** (off by default): the settings a relative prepares are written in the link itself, after the "#", and are not sent to the web page's host (GitHub). The app shows them and waits for your "yes". If the link offers the AI, the app asks for a separate "yes". On its very first launch only, the app looks in the clipboard for that link. If a relative lends you their Gemini key, your questions go through their Google account and they can see them; if you say no, the app erases that key, and if you never answer, it erases it after 7 days. Every step-by-step proposed by message needs your "yes".
- **Text-to-speech**: with a natural voice, everything is computed on your phone and nothing leaves it. Installing these voices, when you ask for it, downloads two files from GitHub, which sees your IP address. Otherwise, sentences read aloud go to your phone's speech engine, which may be online if you pick an online voice.
- **Internet searches**: you type the words into your browser yourself, and they go to your search engine as usual. To circle the right result, the app reads the address and the links of the page on your phone. It keeps and sends nothing from it, not even to the AI.
- **Other connections**: official pages, a web search about a phone number or a report to 33700 only when you tap the button. GitHub edition only: update check on GitHub.
- **Reporting an AI answer** (Google Play edition): we receive the text you have reviewed, the reason and the app version. Reports are deleted after one year at most.
- **Storage and deletion**: settings, key, learned tasks (the app, the name of each button, its approximate place and the text you typed, but not the passwords, codes and card numbers the app recognises), reflexes, reminders waiting for your answer (12 hours at most) and known routes stay in the app's private storage. Delete them in the app, by clearing its data, or by uninstalling. No cloud backup.
- **We do not sell or rent any data.** Guidâge is intended for adults (18+).
- **Data controller and contact**: Florian Ferlicoq, <pasapasdev@outlook.fr>. Use this address for any question about your data, to exercise your rights or to report a security problem; we answer within one month. <https://github.com/roginsquat290/guidage/issues> is public: do not post personal details there.
