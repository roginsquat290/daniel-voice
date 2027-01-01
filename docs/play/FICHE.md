# Fiche Google Play de Guidoigt

Textes à copier dans la Play Console, pour l'**édition Google Play** : **Grow users > Store presence > Store listings**. Le français est la langue par défaut. Les comptes sont faits par un programme.

| Texte | Limite de Google | Français | Anglais |
|---|---|---|---|
| Titre conseillé | 30 | 28 | 30 |
| Description courte conseillée | 80 | 65 | 73 |
| Description longue | 4 000 | 2 644 | 2 438 |
| Notes de version | 500 | 324 | 313 |

Limites : [créer et configurer son appli](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en) et [préparer une version](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en), lues le 22 décembre 2026.

## 1. Titre

| Titre | Caractères | Avis |
|---|---|---|
| `Guidoigt, montre-moi comment` | 28 | **À choisir.** Le nom, puis les mots que l'on dit |
| `Guidoigt : ton téléphone` | 24 | Simple, mais dit moins ce que fait l'appli |
| `Guidoigt : où toucher ?` | 23 | Court et vivant |

## 2. Description courte

| Description courte | Caractères | Avis |
|---|---|---|
| `Écris « comment faire ? » : Guidoigt entoure le bouton à toucher.` | 65 | **À choisir.** Dit le geste et le résultat |
| `Ton téléphone, du bout du doigt : il te montre où toucher, pas à pas.` | 69 | La signature de l'appli |
| `Ton téléphone te résiste ? Guidoigt te montre où toucher, geste après geste.` | 76 | Parle à ceux qui sont bloqués |

## 3. Description longue

```text
Ton téléphone te résiste ? Écris « comment envoyer une photo ? ». Guidoigt entoure le bouton à toucher et te dit où il est. Tu fais le geste, la suite s'affiche. Tu apprends, sans chercher dans les menus.

Pas à pas
- Écris ce que tu veux faire, avec tes mots.
- Guidoigt ouvre l'appli nommée et entoure chaque endroit, l'un après l'autre. C'est toujours toi qui touches.
- Une cinquantaine de demandes courantes marchent sans internet : photos, messages, contacts, mails, réveil, carte…
- Pour un réglage du téléphone, la bonne page s'ouvre directement.

Réponses
Les questions que tout le monde se pose, expliquées simplement : faire une capture d'écran, appeler en masqué, supprimer un compte, scanner un QR code. Et « à qui est ce numéro ? » : portable, démarchage, numéro surtaxé ou étranger, et quoi faire. Personne ne peut donner tous les noms, et Guidoigt le dit.

Tours de main
Montre une tâche une fois et donne-lui un nom. Guidoigt refait les mêmes gestes quand tu le demandes. Avant d'envoyer, de payer, de publier ou de supprimer, il attend ton « oui ».

Réflexes
Écris « quand… alors… » :
- quand Paul m'écrit, lis-moi son message ;
- quand la batterie est pleine, préviens-moi ;
- tous les jours à 22 h, active Ne pas déranger.

Une IA, si tu en veux une
Pour les demandes moins courantes et les questions libres, tu peux ajouter ta propre clé Gemini, l'IA de Google. L'IA explique et montre : elle ne touche jamais l'écran à ta place. Elle peut se tromper, et un bouton te permet de signaler une réponse.

Pourquoi Guidoigt demande le service d'accessibilité
Guidoigt utilise l'API AccessibilityService d'Android pour entourer l'endroit à toucher, pour retenir puis refaire la tâche que tu lui montres, et pour lire les notifications que tes règles attendent. L'appli te demande ton accord avant de l'activer, et tu peux le retirer à tout moment. Sans ce service, les réponses et les pages de réglages restent disponibles.

Ta vie privée
- Pas de compte, pas de publicité, aucune vente de données.
- Ni micro, ni appareil photo, ni contacts, ni fichiers.
- Ton écran est lu sur ton téléphone. Avec une clé Gemini, ta question et le nom des boutons affichés peuvent partir chez Google. Guidoigt essaie d'écarter les sujets de banque, de santé et de mot de passe.
- Ce qu'il retient reste sur ton téléphone, et tu peux l'effacer.

Bon à savoir
- L'appli est en français. Il faut Android 8 ou plus récent.
- Selon la marque du téléphone, un bouton peut porter un autre nom. Écris-nous, nous corrigeons.
- Guidoigt est fait pour les adultes (18 ans et plus).

Une question, une idée ? L'adresse pour nous écrire est sur cette fiche.
```

## 4. Version anglaise

Titre : `Guidoigt: Phone Help in French`

Description courte : `Ask how to do it, in French: Guidoigt circles the button you need to tap.`

```text
Stuck on your phone? Type "how do I send a photo?" in French. Guidoigt circles the button to tap and tells you where it is. You tap, and the next step appears. You learn, without digging through menus.

Please note: the app and its screens are in French.

Pas à pas (step by step)
- Type what you want to do, in your own words.
- Guidoigt opens the app you named and circles each spot, one after the other. You always do the tapping.
- About fifty common requests work without internet: photos, messages, contacts, emails, alarm, maps…
- For a phone setting, the right page opens directly.

Réponses (answers)
The questions everyone asks, in plain words: taking a screenshot, hiding your number, deleting an account, scanning a QR code. And "whose number is this?": mobile, cold calling, premium rate or foreign, and what to do. Nobody can name every owner, and Guidoigt says so.

Tours de main (learned tasks)
Show a task once and name it. Guidoigt repeats the same steps when you ask. Before sending, paying, publishing or deleting, it waits for your "yes".

Réflexes (rules)
Write "when… then…":
- when Paul writes to me, read me the message;
- when the battery is full, tell me;
- every day at 10 pm, turn on Do Not Disturb.

An AI, if you want one
For less common requests and open questions, you can add your own key for Gemini, Google's AI. The AI explains and shows: it never touches the screen for you. It can be wrong, and a button lets you report an answer.

Why Guidoigt asks for the accessibility service
Guidoigt uses Android's AccessibilityService API to circle the spot to tap, to record and repeat the task you show it, and to read the notifications your rules are waiting for. The app asks for your consent before you turn it on, and you can withdraw it at any time. Without this service, the answers and the settings pages still work.

Your privacy
- No account, no ads, no sale of data.
- No microphone, camera, contacts or files.
- Your screen is read on your phone. With a Gemini key, your question and the names of the buttons on screen may go to Google. Guidoigt tries to leave out banking, health and passwords.
- What it remembers stays on your phone, and you can delete it.

Good to know
- It needs Android 8 or later.
- On some brands, a button may have another name. Write to us and we will fix it.
- Guidoigt is made for adults (18 and over).

A question, an idea? The address to write to us is on this page.
```

## 5. Catégorie et étiquettes

**Catégorie : Outils** (« Tools »). Étiquettes : les plus proches de tutoriel, aide, automatisation. Laisse de côté l'étiquette accessibilité : Guidoigt n'est pas déclaré comme outil pour personnes handicapées (voir [DECLARATIONS.md](DECLARATIONS.md)).

## 6. Notes de la première version

```text
Première version de Guidoigt sur Google Play.
- Pas à pas : écris « comment… », il entoure le bouton à toucher.
- Réponses : les questions que tout le monde se pose.
- Tours de main : montre une tâche une fois, il la refait.
- Réflexes : « quand… alors… ».
Un problème, une idée ? Écris-nous : l'adresse est sur cette fiche.
```

```text
First version of Guidoigt on Google Play. The app is in French.
- Pas à pas: type "how do I…" and it circles the button to tap.
- Réponses: the questions everyone asks.
- Tours de main: show a task once, it repeats it.
- Réflexes: "when… then…" rules.
A problem, an idea? Write to us: the address is on this page.
```

## 7. Images

L'icône (512 x 512), l'image de présentation (1024 x 500) et quatre captures (1080 x 1920) sont faites par [`generer.mjs`](../images/source/generer.mjs), avec l'option `--fiche` ([règles des images](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en)).

## 8. À relire avant l'envoi

La fiche doit décrire l'appli envoyée, rien de plus. N'écris jamais : « fait tout à ta place », « 100 % hors ligne », « connaît toutes les applis », « le meilleur », « gratuit ».
