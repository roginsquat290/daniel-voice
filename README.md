<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="brand/daniel-logo-sombre.png">
  <img src="brand/daniel-logo.png" alt="Daniel" width="420">
</picture>

### L'assistant Android qui écoute, voit et agit pour toi.

Daniel est un assistant pour Android qui fait les choses à ta place : à la voix, d'un regard ou d'un clin d'œil, il pilote tout ton téléphone. Il voit aussi à travers la caméra pour lire, traduire et décrire ce qui t'entoure, et son IA peut fonctionner sans internet.

![Version 1.7](https://img.shields.io/badge/version-1.7-5B5BF7)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-22D3EE?logo=android&logoColor=white)
![Langue : français](https://img.shields.io/badge/langue-fran%C3%A7ais-0E1133)

[![Télécharger Daniel](https://img.shields.io/badge/T%C3%A9l%C3%A9charger%20Daniel-APK%201.7-5B5BF7?style=for-the-badge&logo=android&logoColor=white)](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk)

**[Télécharger Daniel (APK)](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk)** · [Installation](#installation) · [Ce que Daniel sait faire](#ce-que-daniel-sait-faire) · [FAQ](#faq--dépannage) · [Notes de version](CHANGELOG.md)

<img src="docs/images/visage.jpg" alt="Le visage holographique de Daniel" width="720">

</div>

---

## Sommaire

- [Ce que Daniel sait faire](#ce-que-daniel-sait-faire)
- [Installation](#installation)
- [Mises à jour](#mises-à-jour)
- [Premiers pas](#premiers-pas)
- [IA : locale ou Gemini](#ia--locale-ou-gemini)
- [Confidentialité](#confidentialité)
- [Téléphones compatibles et astuces](#téléphones-compatibles-et-astuces)
- [FAQ / Dépannage](#faq--dépannage)
- [Notes de version](#notes-de-version)
- [Pour les développeurs](#pour-les-développeurs)
- [Identité visuelle](#identité-visuelle)

---

## Ce que Daniel sait faire

> Tout est aussi expliqué **dans l'appli**, sur l'écran « Tout ce que Daniel sait faire » : tu peux y chercher une fonction et toucher un exemple pour l'essayer.

Légende des besoins : **Accessibilité** = contrôle de l'écran (service d'accessibilité) · **IA** = IA locale ou clé Gemini gratuite · **IA visuelle** = Gemma 4 (IA locale) ou clé Gemini gratuite · **Caméra** = caméra du téléphone

### Parler à Daniel

| Comment lui parler | Ce qu'il faut faire |
|---|---|
| Dire « Daniel » | Dis « Daniel », attends la petite vibration, puis ta demande. Ou tout d'une traite : « Daniel, retour ». L'écoute du mot « Daniel » se fait sans internet et sans bip. |
| Toucher la bulle | La bulle flottante reste au bord de l'écran : touche-la pour parler, appui long pour ouvrir l'appli, glisse-la pour la déplacer. |
| Regarder le visage | Ouvre le visage de Daniel et regarde-le : il t'écoute sans que tu dises son nom. |
| Gestes rapides | Appui long sur l'icône → « Parler », « Visage » ou « Décrire ». Ou la tuile Daniel dans les réglages rapides, ou Daniel comme assistant (appui long sur Accueil). |
| Annuler | « stop » ou « annule » pendant qu'il travaille. |

### Le visage

Un visage holographique vivant qui te regarde par la caméra avant. **Rien n'est enregistré ni envoyé.**

- **L'ouvrir** : bouton « Voir le visage de Daniel », ou dis « montre-toi », « regarde-moi ».
- **Il te suit du regard** (caméra) : ses pupilles et sa tête suivent ton visage, « Je te vois » s'allume quand il te repère. Il cligne des yeux, sourit quand tu souris, s'étonne quand tu reviens et s'endort quand personne n'est là.
- **Regarder pour parler** (caméra) : regarde-le en face plus d'une seconde (« Je t'écoute » s'affiche) et dis ta demande, sans « Daniel ».
- **Il écrit ce qu'il fait** : pendant une tâche, une carte montre chaque étape (« J'ouvre WhatsApp », « Je touche Paul »…), le type de commande (directe, raccourci, IA, caméra) et le **temps restant estimé**.

### Commande par les yeux et la tête

Pour tout faire **sans les mains**, avec la caméra avant. C'est une option : active-la dans **Réglages › « Commande par les yeux et la tête »** (désactivée par défaut). **Rien n'est enregistré ni envoyé** : les images de la caméra sont analysées sur le téléphone.

| Quoi | Comment | Exemples | Besoin |
|---|---|---|---|
| **Clavier discret** | Sur l'écran du visage, **cligne 5 fois rapidement** : un clavier s'ouvre. Bouge légèrement la tête pour viser une touche, puis **reste 2 secondes dessus** ou **ferme les yeux longtemps** pour appuyer. Les lettres sont regroupées et des **mots sont proposés**. Des **phrases toutes faites** sont prêtes : Oui, Non, D'accord, Merci, J'arrive, Rappelle-moi, Je ne peux pas parler, J'ai besoin d'aide. **Valider** écrit le texte dans l'appli que tu utilisais, **Lire** le dit à voix haute, **Copier** se trouve sur la page Phrases. **Deux clignements longs** ferment le clavier. | « ouvre le clavier des yeux » | Caméra |
| **Lecture mains libres** | Fais défiler n'importe quelle page, dans n'importe quelle appli (recette, livre, site) : **clin d'œil droit** pour descendre, **clin d'œil gauche** pour remonter, **deux clignements longs** pour arrêter. S'arrête tout seul après 3 minutes sans te voir, ou au bout de 30 minutes. Une notification avec **Arrêter** reste affichée pendant la lecture. | « lecture mains libres », « arrête la lecture mains libres » | Accessibilité, Caméra |
| **Répondre oui ou non** | Quand Daniel te pose une question (écran du visage ouvert) : **un clignement long** pour oui, **deux** pour non. | | Caméra |
| **Pause** | Sur l'écran du visage, un clignement long met Daniel en pause, un autre le relance. | | Caméra |

> **Pourquoi la tête et pas le regard ?** La caméra d'un téléphone ne sait pas dire précisément où tu regardes sur l'écran : viser une touche avec les yeux seuls serait imprécis et fatigant. Les petits mouvements de tête, eux, sont suivis de façon fiable ; les yeux servent à appuyer (clignement long) et aux clins d'œil.

### Les yeux de Daniel (caméra arrière)

| Quoi | Exemples | Besoin |
|---|---|---|
| Décrire ce qu'il voit | « qu'est-ce que tu vois », « décris ce qu'il y a devant moi » | IA visuelle |
| Lire un texte à voix haute (courrier, panneau, menu) — **sans internet** | « lis ce texte », « lis ce panneau » | Caméra |
| Trouver un objet (il cherche pendant une minute) | « où sont mes clés », « aide-moi à trouver mes lunettes » | IA visuelle |

Daniel ne cherche **jamais** à reconnaître qui sont les personnes qu'il voit.

### La visionneuse

Regarde à travers la caméra de Daniel : il **traduit**, **scanne en PDF** et **lit les codes**. Pour l'ouvrir : bouton **« Visionneuse : traduire, scanner en PDF, QR codes »** sur l'écran principal, ou à la voix.

| Quoi | Comment | Exemples | Besoin |
|---|---|---|---|
| **Traduction en direct** | Vise un panneau, un menu ou une notice dans une autre langue : le texte apparaît **en français, à sa place**, sur l'image. Tout se fait **sur le téléphone, sans internet** : le traducteur de chaque langue se télécharge une seule fois (environ 30 Mo). Alphabets latin, chinois, japonais, coréen et devanagari. **Pause** fige l'image pour lire tranquillement, **Lire** la dit à voix haute, **Copier** garde le texte traduit. | « traduis ce que je vois », « ouvre la visionneuse » | Caméra |
| **Scanner en PDF organisé** | Photographie un tableau de cours (par exemple le cours de maths), des pages ou une feuille : Daniel **redresse et nettoie** chaque page (scanner de documents de Google), **lit le texte**, le **met en forme** (titre, parties, listes, formules) et crée un PDF dans **Téléchargements › Daniel**, que tu peux ouvrir ou partager. La mise en forme est meilleure avec **Gemma 4** ou **Gemini** ; sans IA, une mise en forme simple est appliquée. | « scanne ce tableau en PDF », « fais un PDF » | Caméra (IA conseillée) |
| **QR codes et codes-barres** | Ouvre un lien, appelle un numéro ou récupère le mot de passe Wi-Fi d'un QR code. | « scanne le QR code » | Caméra |
| **Lampe, zoom et mise au point** | Lampe pour lire dans le noir, pince pour zoomer, touche l'écran pour faire la mise au point. | | Caméra |

### Raccourcis et vitesse

| Quoi | Exemples |
|---|---|
| **Commandes directes** : ouvrir une appli, appeler, le son, la lampe… tout de suite, sans internet ni IA | « ouvre YouTube », « allume la lampe » |
| **Tâches apprises** (IA) : quand l'IA réussit une tâche, Daniel retient les gestes et les rejoue en quelques secondes la fois suivante | (la même phrase qu'avant) |
| **Enchaîner** avec « puis » ou « ensuite » | « ouvre YouTube puis monte le son » |
| **Tes raccourcis** | « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe », « liste mes raccourcis », « supprime le raccourci bonne nuit » |
| **Refaire** la dernière commande | « refais », « encore une fois » |

### Contrôler l'écran (accessibilité)

| Quoi | Exemples |
|---|---|
| Naviguer | « retour », « accueil », « applications récentes », « notifications », « réglages rapides » |
| Faire défiler | « descends », « monte », « glisse à gauche », « tout en haut » |
| Toucher un bouton par son nom | « clique sur Envoyer », « appuie sur Paramètres » |
| Numéros sur l'écran | « montre les numéros », « appuie sur 4 », « cache les numéros » |
| Écrire (dans le champ sélectionné) | « écris bonjour à tous », « efface », « valide » |
| Lire l'écran | « lis l'écran », « lis les notifications » |
| Sans les mains (option à activer, voir [Commande par les yeux et la tête](#commande-par-les-yeux-et-la-tête)) | « ouvre le clavier des yeux », « lecture mains libres », « arrête la lecture mains libres » |
| Écran et téléphone | « capture d'écran », « verrouille l'écran », « écran partagé » |

### Appels et messages

Les contacts sont cherchés sur ton téléphone, rien n'est envoyé ailleurs.

- « appelle Marie », « appelle le 06… » (en disant le numéro)
- « envoie un SMS à Paul disant j'arrive » (sans le texte, Daniel te demande quoi écrire)
- « décroche », « raccroche »

### Son, écran et connexions

- **Son** : « monte le son », « baisse le son », « volume à 50 », « coupe le son », « remets le son »
- **Modes** : « mode vibreur », « mode normal », « active ne pas déranger »
- **Lampe et luminosité** : « allume la lampe », « éteins la lampe », « luminosité à 30 », « luminosité automatique »
- **Connexions** (ouvre le bon réglage) : « wifi », « bluetooth », « mode avion », « données mobiles »

### Musique et vidéos

- « pause », « lecture », « chanson suivante », « chanson précédente »
- « joue Daft Punk », « cherche chats drôles sur YouTube »

### Heure, réveil et infos

- « quelle heure est-il », « quel jour sommes-nous », « batterie »
- « réveil à 7 heures 30 », « minuteur de 10 minutes », « montre les alarmes »

### Web, cartes et applis

- « ouvre WhatsApp », « ouvre les paramètres », « ouvre l'appareil photo »
- « recherche recette de crêpes », « qui est Victor Hugo »
- « itinéraire vers la gare », « où est la tour Eiffel »

### Le mode IA

Pour tout le reste, l'IA regarde l'écran et enchaîne les gestes toute seule :
« ouvre Gmail et lis-moi le dernier mail », « réponds à Paul sur WhatsApp que j'arrive », « active le mode sombre ».

**Prudence** : avant un paiement, un achat ou une suppression définitive, Daniel s'arrête et te demande confirmation.

### Mises à jour et réglages

- La version, la recherche de mise à jour et l'installation sont réunies **en haut** de l'écran principal.
- Après chaque mise à jour, Daniel revérifie ses autorisations et t'emmène au bon réglage s'il en manque une.
- « arrête d'écouter » met l'écoute en pause.

---

## Installation

Daniel n'est pas sur le Play Store : tu l'installes à partir de son fichier APK.

1. **Télécharge l'APK** sur ton téléphone : [Daniel.apk](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk) (environ 77 Mo).
2. **Ouvre le fichier** (depuis la notification de téléchargement ou l'appli Fichiers).
3. Si Android bloque : autorise **« Installer des applis inconnues »** pour ton navigateur (ou l'appli Fichiers), puis reviens en arrière.
4. Si **Play Protect** affiche un avertissement : touche **« Plus de détails » → « Installer quand même »**. C'est normal pour une appli qui ne vient pas du Play Store.
5. **Ouvre Daniel** et suis la carte de configuration : elle te propose **une seule chose à la fois** et le bouton ouvre directement le bon réglage :
   - **Micro** — pour t'entendre ;
   - **Contrôle de l'écran** (service d'accessibilité) — pour toucher l'écran à ta place ;
   - **Notifications** — pour l'écoute en continu et les alertes.

> **Android 13 et plus** : si le service d'accessibilité est grisé avec « **Paramètre restreint** », va dans
> **Paramètres › Applications › Daniel (Infos sur l'appli) › ⋮ (en haut à droite) › Autoriser les paramètres restreints**, puis réessaie.

Téléphone **Xiaomi / Redmi / POCO** ? Lis aussi [les astuces Xiaomi](#xiaomi--redmi--poco-miui--hyperos).

---

## Mises à jour

Pas besoin de revenir ici : **Daniel se met à jour tout seul**.

- En haut de l'écran principal, une carte affiche **ta version**, le bouton **« Rechercher une mise à jour »** et, quand une nouvelle version existe, le bouton pour **l'installer**.
- Après la mise à jour, Daniel **redémarre tout seul** et **revérifie ses autorisations** (Android en retire parfois une) : s'il en manque une, il te le dit et t'emmène au bon endroit.
- Les mises à jour doivent être signées avec la même clé : si tu as installé une version compilée par quelqu'un d'autre, désinstalle-la d'abord.

---

## Premiers pas

1. **Termine la carte de configuration** (micro, contrôle de l'écran, notifications). Elle disparaît quand tout est prêt.
2. **Dis « Daniel, ouvre YouTube »** — ou touche la bulle flottante et dis « ouvre YouTube ».
3. **Explore** : touche « Tout ce que Daniel sait faire » pour voir toutes les fonctions et essayer les exemples d'un toucher. Ouvre aussi le visage (« Daniel, montre-toi ») et regarde-le : il te suit du regard.

Envie d'aller plus loin ? Active une [IA](#ia--locale-ou-gemini) pour les demandes libres.

---

## IA : locale ou Gemini

Les **commandes fixes** (ouvrir une appli, appeler, le son, la lampe, faire défiler…) marchent **sans internet et sans IA**.
Pour les demandes libres (« réponds à Paul sur WhatsApp que j'arrive »), Daniel a besoin d'une IA. Tu as le choix — **aucune clé payante n'est jamais nécessaire**.

| | IA locale | Gemini (en ligne) |
|---|---|---|
| Prix | Gratuit | Gratuit (clé gratuite) |
| Internet | Non, tout reste sur le téléphone | Oui |
| Installation | Téléchargée dans l'appli (moteur LiteRT-LM) | Clé à créer sur [Google AI Studio](https://aistudio.google.com/apikey) et à coller dans les réglages |
| Modèles | **Qwen3 0.6B** (≈ 330 Mo, pour les petits téléphones) ou **Gemma 4 E2B** (≈ 2,6 Go, voit aussi les images) | `gemini-3.5-flash-lite` par défaut |
| Vitesse / intelligence | Correcte, dépend du téléphone | Plus rapide et plus intelligent |
| Téléphones | **64 bits uniquement** (Gemma 4 : idéalement 8 Go de RAM) | Tous |

> **À savoir sur Gemini gratuit** : avec l'offre gratuite, Google peut utiliser les données envoyées pour améliorer ses produits. Évite Gemini pour les données sensibles (banque, santé) — l'IA locale est là pour ça.

Pour décrire ce que voit la caméra ou trouver un objet, il faut une IA qui voit : **Gemma 4** ou **Gemini**. La lecture de texte et la traduction de la visionneuse, elles, marchent sans IA et sans internet. Pour mettre en forme un PDF scanné, Daniel utilise l'IA choisie (Gemma 4 ou Gemini), sinon une mise en forme simple.

---

## Confidentialité

- **Pas de compte, pas de publicité, pas de statistiques.** Daniel n'a pas de serveur.
- **Le mot « Daniel » est écouté sur le téléphone**, sans internet (Vosk).
- **Tes commandes** passent par la reconnaissance vocale d'Android, qui peut utiliser les services de Google selon ton téléphone.
- **Le visage** analyse la caméra avant sur le téléphone, image par image : rien n'est enregistré ni envoyé. Daniel ne reconnaît pas l'identité des personnes.
- **La commande par les yeux et la tête** (option désactivée par défaut) fonctionne de la même façon : les images de la caméra avant sont analysées sur le téléphone, rien n'est enregistré ni envoyé.
- **Rien ne part sur internet sauf si tu actives Gemini** : dans ce cas, le contenu de l'écran (texte et captures) pour les demandes libres, et les photos de la caméra pour « décris » / « trouve », sont envoyés à Google.
- **La visionneuse** traduit et lit le texte (OCR) **sur le téléphone** : les modèles de traduction et de lecture sont téléchargés une seule fois depuis Google, puis tout marche sans internet. Les codes QR sont lus sur le téléphone.
- **Le PDF scanné** est mis en forme par l'IA que tu as choisie : avec l'IA locale, rien ne sort du téléphone ; **avec Gemini, les images des pages sont envoyées à Google**. Le PDF est enregistré sur le téléphone, dans Téléchargements › Daniel.
- **Les contacts** sont cherchés sur le téléphone pour appeler ou envoyer un SMS.

<details>
<summary>Pourquoi autant d'autorisations ?</summary>

| Autorisation | À quoi elle sert |
|---|---|
| Micro, service au premier plan | Entendre « Daniel » et tes commandes |
| Accessibilité | Lire l'écran, toucher, défiler, écrire, faire des captures |
| Caméra | Le visage et la commande par les yeux et la tête (caméra avant), les yeux de Daniel et la visionneuse (caméra arrière) |
| Service caméra au premier plan | La lecture mains libres dans les autres applis, avec une notification « Arrêter » tant qu'elle tourne |
| Notifications | Notification d'écoute, alertes après une mise à jour |
| Superposition | La bulle flottante et la carte des étapes |
| Appels, contacts, SMS | « appelle Marie », « envoie un SMS à Paul » |
| Son, Ne pas déranger, réglages système | Volume, modes, luminosité |
| Réveil | « réveil à 7 heures 30 », minuteurs |
| Internet, installation d'applis | Télécharger l'IA locale et les mises à jour, utiliser Gemini |
| Démarrage, batterie | Redémarrer après le démarrage du téléphone et rester actif |

</details>

---

## Téléphones compatibles et astuces

- **Android 8.0 ou plus** (API 26).
- IA locale : téléphones **64 bits** (presque tous les téléphones récents). Sur les anciens téléphones 32 bits, tout le reste fonctionne, avec Gemini pour l'IA.

### Xiaomi / Redmi / POCO (MIUI / HyperOS)

MIUI est le plus strict avec les applis installées hors Play Store :

- **Accessibilité** : **Paramètres › Paramètres supplémentaires › Accessibilité › Applications téléchargées › Daniel** (le bouton de Daniel essaie plusieurs écrans pour t'y emmener).
- **Démarrage automatique** : active-le pour Daniel.
- **Batterie** : choisis **« Aucune restriction »**.
- Sans ces deux réglages, MIUI endort le service d'accessibilité et Daniel ne peut plus toucher l'écran. Le bouton **« Empêcher qu'Android l'arrête »** de l'appli t'y emmène.

### Samsung (One UI)

- **Paramètres › Accessibilité › Applications installées › Daniel**.
- **Paramètres › Applications › Daniel › Batterie › Non restreinte**, et vérifie que Daniel n'est pas dans les « applis en veille ».

### Android 13 et plus

- « **Paramètre restreint** » sur l'accessibilité : **Infos sur l'appli › ⋮ › Autoriser les paramètres restreints**.
- Autorise les notifications quand Daniel le demande (nécessaire pour l'écoute en continu).

---

## FAQ / Dépannage

<details>
<summary><b>Daniel ne réagit pas quand je dis « Daniel »</b></summary>

Vérifie que l'écoute est lancée (notification permanente « Daniel »), que le micro est autorisé et qu'une autre appli n'utilise pas le micro (appel, enregistrement). Parle normalement, à une distance raisonnable. Tu peux toujours toucher la bulle pour parler.
</details>

<details>
<summary><b>Il comprend mais ne touche pas l'écran</b></summary>

Le contrôle de l'écran (accessibilité) est coupé. Android le désactive parfois après une mise à jour ou pour économiser la batterie. Ouvre Daniel : la carte de configuration te ramène au bon réglage. Sur Xiaomi, active aussi le démarrage automatique et la batterie « Aucune restriction ».
</details>

<details>
<summary><b>Le service d'accessibilité est grisé (« paramètre restreint »)</b></summary>

Android 13+ : Infos sur l'appli › ⋮ › Autoriser les paramètres restreints, puis réactive Daniel dans l'accessibilité.
</details>

<details>
<summary><b>« Application non installée » pendant une mise à jour</b></summary>

La version installée a été signée avec une autre clé (par exemple compilée par toi-même). Désinstalle Daniel puis installe l'APK officiel.
</details>

<details>
<summary><b>Le téléchargement de l'IA locale n'est pas proposé</b></summary>

Ton téléphone est en 32 bits : l'IA locale n'y fonctionne pas. Utilise une clé Gemini gratuite.
</details>

<details>
<summary><b>L'IA est lente</b></summary>

Le premier essai d'une tâche prend du temps ; ensuite Daniel la rejoue sans IA en quelques secondes. Utilise des commandes directes quand c'est possible, crée tes raccourcis (« quand je dis… fais… ») ou passe à Gemini, plus rapide.
</details>

<details>
<summary><b>Le visage ne me suit pas du regard</b></summary>

Autorise la caméra, mets-toi face au téléphone avec assez de lumière. « Je te vois » s'allume en haut quand il te repère.
</details>

<details>
<summary><b>J'ai trouvé un bug / j'ai une idée</b></summary>

Ouvre une [issue](../../issues/new/choose) : indique le modèle de ton téléphone, la version d'Android, la version de Daniel, ce que tu as dit et ce qui s'est passé.
</details>

---

## Notes de version

Toutes les versions sont détaillées dans **[CHANGELOG.md](CHANGELOG.md)**.

**Daniel 1.7** — la visionneuse :

- **Traduction en direct** : le texte filmé apparaît en français à sa place, sans internet après un premier téléchargement par langue.
- **Scanner en PDF organisé** : tableau de cours ou pages, mis en forme par l'IA, enregistré dans Téléchargements › Daniel.
- **QR codes et codes-barres**, lampe, zoom et mise au point.
- Nouvelles commandes : « traduis ce que je vois », « scanne ce tableau en PDF », « scanne le QR code ».
- La définition de Daniel partout, dans l'appli aussi : « L'assistant Android qui écoute, voit et agit pour toi. »
- APK d'environ 77 Mo.

---

## Pour les développeurs

### Technologies

| | |
|---|---|
| Langage | Kotlin 2.4.21 |
| Build | Gradle 8.14.3, Android Gradle Plugin 8.13.2, JDK 17 |
| SDK | compileSdk 36, targetSdk 35, minSdk 26 |
| Caméra | CameraX 1.7.0 |
| Vision | ML Kit (Play services) : détection de visage, reconnaissance de texte (latin, chinois, japonais, coréen, devanagari), traduction sur l'appareil, scanner de documents, lecture de codes-barres |
| IA locale | LiteRT-LM 0.21.0 |
| Mot d'activation | vosk-android 0.3.75, modèle `vosk-model-small-fr-0.22` (inclus) |
| Reconnaissance vocale | `SpeechRecognizer` d'Android |

### Compiler

```bash
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleRelease   # → app/build/outputs/apk/release/app-release.apk
```

La clé de signature de publication (`keystore/daniel.jks`) **n'est pas dans le dépôt** : sans elle, l'APK est signé avec la clé de debug. Il s'installe, mais ne peut pas mettre à jour l'APK officiel (et inversement).

### Architecture

Code dans [`app/src/main/java/com/daniel/voice/`](app/src/main/java/com/daniel/voice/) :

| Fichier | Rôle |
|---|---|
| `VoiceService` | Service au premier plan : micro, mot d'activation, reconnaissance des commandes |
| `WakeWordEngine` | Détection hors ligne de « Daniel » avec Vosk |
| `CommandProcessor` | Règles en français, enchaînements (« puis »), alias |
| `AiAgent` | Boucle d'agent (Gemini ou IA locale), rejeu des tâches apprises |
| `LocalAi` | IA locale LiteRT-LM et catalogue de modèles |
| `AiVision` | Description d'images et recherche d'objets |
| `ControlService` | Service d'accessibilité : gestes, clics, texte, captures d'écran |
| `Shortcuts` | Raccourcis personnels et tâches apprises |
| `TaskStatus` | Étapes en cours et temps restant estimé |
| `FaceActivity`, `FaceView` | Écran et dessin du visage, suivi du regard |
| `GuideActivity`, `Features` | Guide « Tout ce que Daniel sait faire » (`Features` = liste des fonctions) |
| `MainActivity` | Écran principal, carte de configuration, carte de mise à jour |
| `Permissions` | Vérification et ouverture des bons réglages |
| `Updater` | Vérification, téléchargement et installation des mises à jour |
| `Bubble` | Bulle flottante |
| `PhoneActions` | Appels, SMS, son, lampe, réveil… |
| `AppLauncher` | Recherche et lancement des applis |
| `Speaker` | Synthèse vocale |
| `DanielTileService` | Tuile des réglages rapides |
| `BootReceiver`, `UpdateReceiver` | Redémarrage après démarrage du téléphone et après mise à jour |

### Publier une version (résumé)

1. Augmente `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Compile l'APK **signé avec la clé de publication**.
3. Sur la branche `updates`, remplace `Daniel.apk` et `latest.json`.
4. Ajoute la version dans [CHANGELOG.md](CHANGELOG.md) (avec le lien vers le commit).

Procédure détaillée et format de `latest.json` : **[docs/RELEASING.md](docs/RELEASING.md)**.

---

## Identité visuelle

<p align="center"><img src="brand/daniel-illustration.png" alt="Illustration Daniel" width="560"></p>

| | |
|---|---|
| Signature | « L'assistant Android qui écoute, voit et agit pour toi. » |
| Dégradé | indigo `#5B5BF7` → cyan `#22D3EE` |
| Fond | bleu nuit `#0E1133` |
| Police | [Outfit](https://fonts.google.com/specimen/Outfit) (SIL Open Font License) |
| Fichiers | [`brand/`](brand/) : logo clair et sombre, emblème, icône, illustration (SVG et PNG) |

<p align="center">
  <img src="brand/daniel-embleme.png" alt="Emblème" height="96">
  &nbsp;&nbsp;
  <img src="brand/daniel-icone.png" alt="Icône" height="96">
</p>
