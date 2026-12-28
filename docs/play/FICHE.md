# Fiche Google Play de Daniel

Textes à copier dans la Play Console, pour l'**édition Google Play**. Chaque compte est fait par un programme, espaces et retours à la ligne compris.

| Texte | Limite de Google | Français | Anglais |
|---|---|---|---|
| Titre conseillé | 30 | 24 | 30 |
| Description courte conseillée | 80 | 78 | 77 |
| Description longue | 4 000 | 3 873 | 3 529 |
| Notes de version | 500 | 437 | 449 |

Limites : [créer et configurer son appli](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en) et [préparer une version](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en), lues le 22 décembre 2026.

Où les coller : dans la Play Console, **Grow users > Store presence > Store listings**. Le français est la langue par défaut. L'anglais est utile : l'examinateur le lit, et l'anglais dit bien que l'appli est en français.

## 1. Titre

| Titre | Caractères | Avis |
|---|---|---|
| `Daniel : assistant vocal` | 24 | **À choisir.** Ce sont les mots que l'on tape dans le Play Store, et c'est exact |
| `Daniel, assistant en français` | 29 | Dit tout de suite la langue. Moins clair sur la voix |
| `Daniel : parle à ton téléphone` | 30 | Le plus vivant, mais peu de gens cherchent ces mots |

À éviter : « copilote » (trop proche du nom d'un autre assistant), « Android », « gratuit », « n° 1 ». Google refuse les titres qui parlent de prix, de classement ou de promotion ([règle](https://support.google.com/googleplay/android-developer/answer/9898842?hl=en), lue le 22 décembre 2026).

## 2. Description courte

| Description courte | Caractères | Avis |
|---|---|---|
| `Utilise ton téléphone à la voix. Daniel fait le geste ou te montre où toucher.` | 78 | **À choisir.** Le gain d'abord, puis les deux façons d'aider |
| `Parle ou écris : Daniel ouvre, lit, traduit, scanne et te montre où toucher.` | 76 | Montre l'étendue, mais ressemble à une liste |
| `Ton téléphone te résiste ? Demande : Daniel le fait ou te montre où toucher.` | 76 | Parle à ceux qui sont bloqués, moins aux autres |

## 3. Description longue

3 873 caractères.

```text
Ton téléphone te résiste ? Demande à Daniel. Il fait le geste que tu demandes, ou il te montre où toucher. Tu n'as plus à chercher dans les menus.

Daniel parle et comprend le français. Il est fait pour toi si tu trouves ton téléphone compliqué, si tu as les mains prises ou si tu veux aller plus vite.

Commande ton téléphone
Dis « Daniel », puis ta demande. Tu peux aussi l'écrire.
- Ouvre une appli et cherche dedans.
- Appelle un contact, ou prépare un SMS : c'est toi qui touches Envoyer.
- Règle le son, la lampe, la luminosité, un réveil ou un minuteur.
- Fais défiler, touche un bouton par son nom, écris dans une case, fais lire l'écran.

Pose ta question
- « Comment faire une capture d'écran ? », « comment appeler en masqué ? », « comment créer une adresse mail ? » : l'IA te répond, à voix haute et à l'écran. Sans IA, Daniel a une réponse de secours.
- « À qui est ce numéro ? » : portable, démarchage, numéro surtaxé ou étranger, et quoi faire. Personne ne peut donner tous les noms, et Daniel le dit.

Apprends à ton rythme
- « Montre-moi comment envoyer une photo » : Daniel entoure l'endroit à toucher. Tu fais le geste, la suite s'affiche aussitôt. Les demandes courantes marchent sans IA.
- « Regarde-moi faire » : montre une tâche une fois. Daniel la refait à l'identique quand tu la demandes.
- « Quand… alors… » : crée tes règles, par exemple « quand la batterie est pleine, préviens-moi ».

Lis et comprends
- Fais lire à voix haute un panneau, une étiquette ou une lettre. Daniel t'aide à viser et prend la photo.
- Traduis une photo, ou demande ce qu'on y voit.
- Fais expliquer un courrier en mots simples : qui écrit, quoi faire, avant quand.
- Transforme une feuille en PDF propre. Lis un QR code.

Évite les pièges et les pannes
- Un message te paraît louche ? Colle-le ou partage-le : Daniel dit ce qui cloche, sans internet. Il peut aussi t'avertir quand un message arrive. Il peut se tromper : dans le doute, appelle toi-même l'organisme.
- « Je n'entends pas mes appels », « ma batterie se vide trop vite » : Daniel cherche la cause et ne change un réglage qu'après ton oui.

Une IA, si tu en veux une
Les commandes marchent sans IA. Pour poser une question, faire décrire une photo, faire expliquer un courrier ou te faire montrer un geste plus rare, choisis une IA à installer sur ton téléphone (de 330 Mo à 2,6 Go), ou une IA en ligne avec ta propre clé. Le fournisseur de cette clé peut la faire payer. L'IA répond et montre : elle ne touche jamais l'écran à ta place. Elle peut se tromper, et un bouton te permet de signaler une réponse.

Pourquoi Daniel demande le service d'accessibilité
Daniel utilise l'API AccessibilityService d'Android pour lire le texte affiché, toucher, écrire et faire défiler quand tu le demandes, pour entourer l'endroit à toucher, pour apprendre la tâche que tu lui montres, pour suivre tes règles et pour repérer les messages suspects. Chaque geste vient de ta demande, de ta règle ou de ta tâche. L'appli te demande ton accord avant de l'activer, et tu peux le retirer à tout moment. Sans ce service, les autres fonctions restent disponibles.

Ta vie privée
- Pas de compte, pas de publicité, aucune vente de données.
- Le mot « Daniel » est reconnu sur ton téléphone, sans internet. Ta demande passe ensuite par la reconnaissance vocale du téléphone, qui peut être en ligne.
- Avec une IA en ligne, ce que tu lui confies (question, photo, texte affiché) part chez son fournisseur.
- Ce que Daniel apprend reste sur ton téléphone, et tu peux l'effacer.

Bon à savoir
- L'appli est en français.
- Il faut Android 8 ou plus récent. L'IA du téléphone demande un appareil 64 bits.
- Daniel écoute seulement quand tu l'as démarré. Une notification le montre, avec Pause et Arrêter.
- Daniel est fait pour les adultes (18 ans et plus).

Une question, une idée ? L'adresse pour nous écrire est sur cette fiche.
```

## 4. Version anglaise

| Titre | Caractères | Avis |
|---|---|---|
| `Daniel: French Voice Assistant` | 30 | **À choisir.** Prévient que l'appli est en français |
| `Daniel: French Voice Helper` | 27 | Plus modeste, mots moins cherchés |
| `Daniel: French Phone Helper` | 27 | Ne parle pas de la voix |

| Description courte | Caractères | Avis |
|---|---|---|
| `Use your phone by voice, in French. Daniel does it or shows you where to tap.` | 77 | **À choisir.** Traduit la description française conseillée |
| `Speak or type in French: Daniel opens, reads, translates, scans and guides you.` | 79 | Montre l'étendue |
| `Stuck on your phone? Ask in French: Daniel does it or shows you where to tap.` | 77 | Pour ceux qui sont bloqués |

Description longue, 3 529 caractères :

```text
Stuck on your phone? Ask Daniel. It does what you ask, or shows you where to tap. No more digging through menus.

Please note: Daniel speaks and understands French, and its screens are in French. It is made for you if you find your phone complicated, if your hands are busy, or if you want to go faster.

Control your phone
Say "Daniel", then your request. You can also type it.
- Open an app and search inside it.
- Call a contact, or prepare a text message: you tap Send yourself.
- Set the sound, the torch, the brightness, an alarm or a timer.
- Scroll, tap a button by its name, type in a field, have the screen read aloud.

Ask your question
- "How do I take a screenshot?", "how do I hide my number?", "how do I create an email address?": the AI answers, aloud and on screen. Without an AI, Daniel has a backup answer.
- "Whose number is this?": mobile, cold calling, premium rate or foreign, and what to do. Nobody can name every owner, and Daniel says so.

Learn at your own pace
- "Show me how to send a photo": Daniel circles the spot to tap. You tap, and the next step appears at once. Common requests need no AI.
- "Watch me do it": show a task once. Daniel repeats exactly the same steps when you ask for it.
- "When… then…": create your own rules, such as "when the battery is full, tell me".

Read and understand
- Have a sign, a label or a letter read aloud. Daniel helps you aim and takes the photo.
- Translate a photo into French, or ask what is in it.
- Get a letter explained in plain words: who wrote, what to do, by when.
- Turn a sheet of paper into a clean PDF. Read a QR code.

Avoid traps and fix problems
- A message looks suspicious? Paste it or share it: Daniel says what is wrong with it, without internet. It can also warn you when a message arrives. It can be wrong: when in doubt, call the organisation yourself.
- "I can't hear my calls", "my battery drains too fast": Daniel looks for the cause and changes a setting only after you say yes.

An AI, if you want one
Commands work without AI. To ask a question, have a photo described, have a letter explained or be shown a less common task, choose an AI to install on your phone (330 MB to 2.6 GB), or an online AI with your own key. The provider of that key may charge you. The AI answers and shows: it never touches the screen for you. It can be wrong, and a button lets you report an answer.

Why Daniel asks for the accessibility service
Daniel uses Android's AccessibilityService API to read the text on screen, tap, type and scroll when you ask, to circle the spot to tap, to learn the task you show it, to follow your rules and to spot suspicious messages. Every action comes from your request, your rule or your task. The app asks for your consent before you turn it on, and you can withdraw it at any time. Without this service, the other features still work.

Your privacy
- No account, no ads, no sale of data.
- The word "Daniel" is recognised on your phone, without internet. Your request then goes through your phone's speech recognition, which may be online.
- With an online AI, what you give it (question, photo, text on screen) goes to its provider.
- What Daniel learns stays on your phone, and you can delete it.

Good to know
- The app is in French.
- It needs Android 8 or later. The on-device AI needs a 64-bit phone.
- Daniel listens only once you have started it. A notification shows it, with Pause and Stop.
- Daniel is made for adults (18 and over).

A question, an idea? The address to write to us is on this page.
```

## 5. Catégorie, étiquettes, mots clés

**Catégorie conseillée : Outils** (« Tools »). Google y range les outils pour les appareils Android, et c'est ce que fait Daniel. « Productivité » vise plutôt les notes, les agendas et les claviers ([catégories et étiquettes](https://support.google.com/googleplay/android-developer/answer/9859673?hl=en), lue le 22 décembre 2026).

**Étiquettes** (« tags », cinq au plus, à choisir dans la liste de Google) : prends les plus proches de assistant, commande vocale, traduction, scanner de documents. Laisse de côté l'étiquette accessibilité : Daniel n'est pas déclaré comme outil pour personnes handicapées (voir [DECLARATIONS.md](DECLARATIONS.md)).

**Mots que les gens cherchent**, déjà placés dans des phrases : assistant vocal, utiliser son téléphone à la voix, en français, montrer où toucher, lire l'écran, traduire une photo, scanner en PDF, QR code, capture d'écran, numéro inconnu, numéro masqué, arnaque, courrier expliqué, régler le son, réveil. N'ajoute pas de liste de mots à la fin de la description : Google l'interdit.

## 6. Notes de la première version

Français, 437 caractères :

```text
Première version de Daniel sur Google Play.
- Parle ou écris : Daniel ouvre tes applis, cherche dedans, touche, écrit et lit l'écran.
- « Montre-moi comment » : il entoure l'endroit, c'est toi qui touches.
- « Regarde-moi faire » et tes règles « Quand… alors… ».
- Photo traduite ou décrite, courrier expliqué, scan en PDF.
- Message suspect vérifié, téléphone dépanné.
Un problème, une idée ? Écris-nous : l'adresse est sur cette fiche.
```

Anglais, 449 caractères :

```text
First version of Daniel on Google Play. The app is in French.
- Speak or type: Daniel opens your apps, searches inside them, taps, types and reads the screen.
- "Show me how": it circles the spot, you do the tapping.
- "Watch me do it", and your own "When… then…" rules.
- Photos translated or described, letters explained, PDF scans.
- Suspicious messages checked, phone problems fixed.
A problem, an idea? Write to us: the address is on this page.
```

## 7. Images

L'icône (512 x 512), l'image de présentation (1024 x 500) et les captures sont préparées dans `docs/play/visuels/`. Il faut au moins deux captures de téléphone, et quatre en 1080 x 1920 pour que Google puisse mettre l'appli en avant ([règles des images](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en), lues le 22 décembre 2026).

## 8. À relire avant l'envoi

La fiche doit décrire l'appli envoyée, rien de plus. Relis ces cinq phrases avec l'appli en main :

- « elle ne touche jamais l'écran à ta place » (l'IA) ;
- « un bouton te permet de signaler une réponse » ;
- « L'appli te demande ton accord avant de l'activer » (le service d'accessibilité) ;
- « c'est toi qui touches Envoyer » (les SMS) ;
- « ne change un réglage qu'après ton oui » (le dépannage).

N'écris jamais sur la fiche : « fait tout à ta place », « l'IA s'occupe de tout », « 100 % hors ligne », « détecte toutes les arnaques », « le meilleur », « gratuit ».
