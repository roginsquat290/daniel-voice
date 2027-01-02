# Fiche Google Play de Guidâge

Textes à copier dans la Play Console, pour l'**édition Google Play** : **Grow users > Store presence > Store listings**. Le français est la langue par défaut. Les comptes sont faits par un programme.

| Texte | Limite de Google | Français | Anglais |
|---|---|---|---|
| Titre conseillé | 30 | 27 | 29 |
| Description courte conseillée | 80 | 66 | 72 |
| Description longue | 4 000 | 3 957 | 3 597 |
| Notes de version | 500 | 330 | 293 |

Limites : [créer et configurer son appli](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en) et [préparer une version](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en), lues le 22 décembre 2026.

Sans l'IA incluse (`guidage.relayUrl` vide à la compilation), écris « tu peux ajouter ta propre clé Gemini, l'IA de Google » et « you can add your own key for Gemini, Google's AI ».

## 1. Titre

| Titre | Caractères | Avis |
|---|---|---|
| `Guidâge, montre-moi comment` | 27 | **À choisir.** Le nom, puis les mots que l'on dit |
| `Guidâge : ton téléphone` | 23 | Simple, mais dit moins ce que fait l'appli |
| `Guidâge : où toucher ?` | 22 | Court et vivant |

## 2. Description courte

| Description courte | Caractères | Avis |
|---|---|---|
| `Demande « comment faire ? » : Guidâge entoure le bouton à toucher.` | 66 | **À choisir.** Dit le geste et le résultat |
| `Ton téléphone, du bout du doigt : il te montre où toucher, pas à pas.` | 69 | La signature de l'appli |
| `Ton téléphone te résiste ? Guidâge te montre où toucher, geste après geste.` | 75 | Parle à ceux qui sont bloqués |
| `Pour tes grands-parents : installe-le une fois, il leur montre mille fois.` | 74 | Parle aux petits-enfants |

## 3. Description longue

```text
Installe-le une fois. Il leur montre mille fois.

Réexpliquer sans cesse les mêmes gestes à tes parents et à tes grands-parents prend du temps, et fatigue. Encore plus quand tes journées sont chargées, ou que tu habites loin. Guidâge leur montre, à ta place, autant de fois qu'il le faut. Et si c'est ton téléphone qui te résiste, il marche aussi pour toi.

Demande « comment envoyer une photo ? », à la voix ou par écrit. Guidâge entoure le bouton à toucher et te dit où il est. Tu fais le geste, la suite s'affiche. Tu apprends, sans chercher dans les menus.

Pas à pas
- Touche le micro et dis ce que tu veux faire, ou écris-le.
- Guidâge ouvre l'appli nommée et entoure chaque endroit, l'un après l'autre. C'est toujours toi qui touches.
- Une cinquantaine de demandes courantes marchent sans internet : photos, messages, contacts, mails, réveil, carte…
- Pour un réglage du téléphone, la bonne page s'ouvre directement.
- Pour chercher sur internet, il entoure le bon résultat, pas les publicités. Pour tes démarches, il connaît les sites officiels.

Réponses
Les questions que tout le monde se pose, montrées pas à pas, dessinées ou expliquées simplement : faire une capture d'écran, appeler en masqué, supprimer un compte, scanner un QR code. Et « à qui est ce numéro ? » : portable, démarchage, numéro surtaxé ou étranger, et quoi faire. Personne ne peut donner tous les noms, et Guidâge le dit.

Tours de main
Montre une tâche une fois et donne-lui un nom. Guidâge refait les mêmes gestes quand tu le demandes. Avant d'envoyer, de payer, de publier ou de supprimer, il attend ton « oui ».

Réflexes
Dis ce que tu veux, avec tes mots. Guidâge te montre ce qu'il a compris, et tu l'actives :
- rappelle-moi de sortir les poubelles tous les mardis à 19 h ;
- quand Paul m'écrit, lis-moi son message ;
- quand un inconnu m'envoie un lien, préviens-moi.

Simple à prendre en main
- De grandes lettres et des consignes lues à voix haute, si tu le choisis. Dix voix naturelles sur les téléphones assez récents.
- Des bulles d'aide montrent chaque bouton, la première fois.
- Un dessin pour s'entraîner avant le seul réglage nécessaire.

Aider tes grands-parents, même de loin
Envoie-leur un lien qui fait les réglages avec eux, puis un message qui leur montre un geste. C'est une option : ils disent oui à chaque fois, et personne ne voit leur écran.

Une IA, si tu en veux une
Pour les demandes moins courantes et les questions libres, tu peux ajouter Gemini, l'IA de Google : ta propre clé, ou l'IA incluse, qui passe par notre serveur. L'IA explique et montre : elle ne touche jamais l'écran à ta place. Elle peut se tromper, et un bouton te permet de signaler une réponse.

Pourquoi Guidâge demande le service d'accessibilité
Guidâge utilise l'API AccessibilityService d'Android pour entourer l'endroit à toucher, pour retenir puis refaire la tâche que tu lui montres, et pour lire les notifications que tes règles attendent ou, si tu l'actives, le message d'un proche qui veut t'aider. L'appli te demande ton accord avant de l'activer, et tu peux le retirer à tout moment. Sans ce service, les réponses et les pages de réglages restent disponibles.

Ta vie privée
- Pas de compte, pas de publicité, aucune vente de données.
- Ni micro, ni appareil photo, ni contacts, ni fichiers. Quand tu parles, c'est la dictée de ton téléphone qui écoute.
- Ton écran est lu sur ton téléphone. Si tu ajoutes l'IA, ce que tu demandes et les noms affichés à l'écran peuvent partir chez Google. Guidâge essaie d'écarter la banque, la santé et les mots de passe, mais il peut se tromper.
- Ce qu'il retient reste sur ton téléphone, et tu peux l'effacer.

Bon à savoir
- L'appli est en français et en anglais. Il faut Android 8 ou plus récent.
- Selon la marque du téléphone, un bouton peut porter un autre nom. Écris-nous, nous corrigeons.
- Guidâge est fait pour les adultes (18 ans et plus).

Une question, une idée ? L'adresse pour nous écrire est sur cette fiche.
```

## 4. Version anglaise

Titre : `Guidâge: Show Me Where to Tap`

Description courte : `Ask how to do it: Guidâge circles the button to tap, one step at a time.`

```text
Install it once. It shows them a thousand times.

Explaining the same phone steps to your parents and grandparents, again and again, takes time and wears you out. Even more so when your days are full, or when you live far away. Guidâge shows them in your place, as many times as they need. And if you are the one who is stuck, it works for you too.

Ask "how do I send a photo?", by voice or in writing. Guidâge circles the button to tap and tells you where it is. You tap, and the next step appears. You learn, without digging through menus.

Step by step
- Tap the microphone and say what you want to do, or type it.
- Guidâge opens the app you named and circles each spot, one after the other. You always do the tapping.
- About fifty common requests work without internet: photos, messages, contacts, emails, alarm, maps…
- For a phone setting, the right page opens directly.
- To search the internet, it circles the right result, not the ads. For official paperwork, it knows the official sites.

Answers
The questions everyone asks, shown step by step, drawn or explained in plain words: taking a screenshot, hiding your number, deleting an account, scanning a QR code. And "whose number is this?": mobile, premium rate or foreign, and what to do. Nobody can name every owner, and Guidâge says so.

Learned tasks
Show a task once and name it. Guidâge repeats the same steps when you ask. Before sending, paying, publishing or deleting, it waits for your "yes".

Reflexes
Say what you want, in your own words. Guidâge shows you what it understood, and you turn it on:
- remind me to take out the trash every Tuesday at 7 pm;
- when Paul texts me, read me the message;
- when a stranger sends me a link, let me know.

Easy to start with
- Large letters and instructions read aloud, if you choose so. Ten natural voices on fairly recent phones.
- Help bubbles show each button the first time.
- A drawing to practice on before the one setting you need.

Help your grandparents, even from afar
Send them a link that does the settings with them, then a message that shows them how to do something. It is optional: they say yes every time, and nobody sees their screen.

An AI, if you want one
For less common requests and open questions, you can add Gemini, Google's AI: your own key, or the included AI, which goes through our own server. The AI explains and shows: it never touches the screen for you. It can be wrong, and a button lets you report an answer.

Why Guidâge asks for the accessibility service
Guidâge uses Android's AccessibilityService API to circle the spot to tap, to record and repeat the task you show it, and to read the notifications your reflexes are waiting for or, if you turn it on, the message of a loved one who wants to help. The app asks for your consent before you turn it on, and you can withdraw it at any time. Without this service, the answers and the settings pages still work.

Your privacy
- No account, no ads, no sale of data.
- No microphone, camera, contacts or files. When you speak, your phone's own dictation listens.
- Your screen is read on your phone. If you add the AI, what you ask and the names on your screen may go to Google. Guidâge tries to leave out banking, health and passwords, but it can be wrong.
- What it remembers stays on your phone, and you can delete it.

Good to know
- The app is in English and in French. It needs Android 8 or later.
- On some brands, a button may have another name. Write to us and we will fix it.
- Guidâge is made for adults (18 and over).

A question, an idea? The address to write to us is on this page.
```

## 5. Catégorie et étiquettes

**Catégorie : Outils** (« Tools »). Étiquettes : les plus proches de tutoriel, aide, automatisation. Laisse de côté l'étiquette accessibilité : Guidâge n'est pas déclaré comme outil pour personnes handicapées (voir [DECLARATIONS.md](DECLARATIONS.md)).

## 6. Notes de la première version

```text
Première version de Guidâge sur Google Play.
- Pas à pas : dis ou écris « comment… », il entoure le bouton à toucher.
- Réponses : les questions que tout le monde se pose.
- Tours de main : montre une tâche une fois, il la refait.
- Réflexes : « quand… alors… ».
Un problème, une idée ? Écris-nous : l'adresse est sur cette fiche.
```

```text
First version of Guidâge on Google Play.
- Step by step: say or type "how do I…" and it circles the button to tap.
- Answers: the questions everyone asks.
- Learned tasks: show a task once, it repeats it.
- Reflexes: "when… then…".
A problem, an idea? Write to us: the address is on this page.
```

## 7. Images

L'icône (512 x 512), l'image de présentation avec le slogan (1024 x 500) et cinq captures (1080 x 1920) sont faites par [`generer.mjs`](../images/source/generer.mjs), avec l'option `--fiche`. Ajoute `--langue en` pour celles de la fiche anglaise ([règles des images](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en)).

## 8. À relire avant l'envoi

La fiche doit décrire l'appli envoyée, rien de plus. N'écris jamais : « fait tout à ta place », « 100 % hors ligne », « connaît toutes les applis », « le meilleur », « gratuit ».
