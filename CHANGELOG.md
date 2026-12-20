# Notes de version

Toutes les évolutions de Daniel, de la plus récente à la plus ancienne.
Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/). Chaque version renvoie au commit qui la publie.

[Télécharger la dernière version](https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk) — ou mets à jour directement depuis l'appli (carte en haut de l'écran principal).

## [1.7] - 2026-12-20

### Ajouté
- **Visionneuse caméra** : bouton « Visionneuse : traduire, scanner en PDF, QR codes » sur l'écran principal.
- **Traduction en direct** : le texte filmé (panneau, menu, notice) apparaît en français à la place du texte d'origine, sur l'image. Hors ligne après un premier téléchargement par langue (environ 30 Mo) ; alphabets latin, chinois, japonais, coréen et devanagari. Boutons Pause, Lire et Copier.
- **Scanner en PDF organisé** (tableau de cours, pages, feuilles) : pages redressées et nettoyées, texte lu, mise en forme par l'IA (Gemma 4 ou Gemini, sinon mise en forme simple), PDF enregistré dans Téléchargements › Daniel, à ouvrir ou partager.
- **QR codes et codes-barres** : ouvrir un lien, appeler un numéro, récupérer le mot de passe Wi-Fi.
- **Lampe, zoom et mise au point** dans la visionneuse.
- Nouvelles commandes vocales : « traduis ce que je vois », « ouvre la visionneuse », « scanne ce tableau en PDF », « fais un PDF », « scanne le QR code ».

### Amélioré
- Nouvelle définition de Daniel partout (appli, guide, GitHub) : « L'assistant Android qui écoute, voit et agit pour toi. »

## [1.6] - 2026-12-20

### Ajouté
- **Commande par les yeux et la tête** : option dans les réglages (« Commande par les yeux et la tête »), désactivée par défaut. Les images de la caméra avant sont analysées sur le téléphone, rien n'est enregistré ni envoyé.
- **Clavier discret** : 5 clignements rapides sur l'écran du visage l'ouvrent ; on vise les touches en bougeant légèrement la tête (2 secondes ou un clignement long pour appuyer), avec mots proposés et phrases rapides (Oui, Non, J'arrive…).
- **Lecture mains libres** dans toutes les applis : clin d'œil droit pour descendre, gauche pour remonter, deux clignements longs pour arrêter.
- **Oui / non et pause** par clignements longs sur l'écran du visage.
- Nouvelles commandes vocales : « ouvre le clavier des yeux », « lecture mains libres », « arrête la lecture mains libres ».

### Amélioré
- Plus aucun émoji : de vraies icônes dans l'appli et sur GitHub.
- Exemple de numéro de téléphone raccourci (« appelle le 06… »).

## [1.5] - 2026-12-20

### Amélioré
- « Démarrer Daniel » suffit : Daniel démarre et t'écoute tout de suite, plus besoin de toucher la bulle.
- Un seul bouton « Démarrer Daniel » à l'écran.
- Les notes de mise à jour s'affichent en entier, avec un bouton « Toutes les notes de version ».

## [1.4] — 2026-12-20

Le visage futuriste, un regard qui te suit vraiment, et beaucoup plus de vitesse.

### Ajouté
- **Nouveau visage holographique** : visière, orbites lumineuses, sol en perspective.
- **Carte des étapes** : Daniel écrit ce qu'il fait (« J'ouvre WhatsApp », « Je touche Paul »…) avec le **temps restant estimé**, aussi affiché dans la bulle.
- **Raccourcis personnels** : « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe », « liste mes raccourcis », « supprime le raccourci… ».
- **Enchaînements** avec « puis » / « ensuite » : « ouvre YouTube puis monte le son ».
- **« refais »** / « encore une fois » pour répéter la dernière commande.
- **Guide « Tout ce que Daniel sait faire »** : toutes les fonctions expliquées, avec recherche et exemples à essayer d'un toucher.
- **Raccourcis sur l'icône** (appui long) : Parler, Visage, Décrire.
- Bouton **« Empêcher qu'Android l'arrête »** : démarrage automatique et batterie sans restriction.

### Amélioré
- **Le regard suit vraiment** : pupilles et parallaxe de la tête, détecteur de secours sur les téléphones sans ML Kit, pastille « Je te vois ».
- **Vitesse** : Daniel attend que l'écran soit prêt au lieu de délais fixes ; les **tâches apprises sont rejouées sans IA** ; réflexion minimale pour Gemini ; moins de captures d'écran.
- **Mises à jour** : version, recherche et installation sont réunies en haut de l'écran principal.

### Corrigé
- Le bouton d'accessibilité essaie plusieurs écrans pour trouver le bon réglage (Xiaomi / MIUI).

## [1.3] — 2026-12-20

Daniel a un visage et des yeux.

### Ajouté
- **Écran du visage vivant**.
- **Caméra avant** : Daniel te suit du regard, réagit quand tu souris, et t'écoute quand tu le regardes (sans dire « Daniel »).
- **Caméra arrière** : décrire ce qu'il voit, lire un texte à voix haute sans internet, trouver un objet.
- Nouvelles commandes : « montre-toi », « qu'est-ce que tu vois », « lis ce texte », « où sont mes clés ».

## [1.2] — 2026-12-20

Une installation guidée, et des réglages qui restent en place.

### Ajouté
- **Carte de configuration guidée** : une seule chose à la fois, expliquée, avec un bouton qui ouvre exactement le bon réglage.
- **Autorisations revérifiées après chaque mise à jour**, avec une notification s'il en manque une.
- **Redémarrage automatique** de Daniel après une mise à jour.

### Amélioré
- Écran principal simplifié.

## [1.1] — 2026-12-20

Le mot « Daniel » écouté hors ligne.

### Ajouté
- **Mot d'activation hors ligne** (Vosk) : plus de bips à répétition.
- « **Daniel, <commande>** » d'une seule traite, avec une petite vibration.
- **Mises à jour dans l'appli**.
- **Identité visuelle** : logo, emblème, illustration.

### Amélioré
- APK plus léger.

## [1.0] — 2026-12-20

Première version.

### Ajouté
- Contrôle du téléphone à la voix grâce au service d'accessibilité.
- Commandes en français.
- Bulle flottante et tuile des réglages rapides.
- IA locale et Gemini (facultatif) pour les demandes libres.

[1.7]: https://github.com/roginsquat290/daniel-voice/commits/main
[1.6]: https://github.com/roginsquat290/daniel-voice/commit/90ce37c
[1.5]: https://github.com/roginsquat290/daniel-voice/commit/7d3c61d
[1.4]: https://github.com/roginsquat290/daniel-voice/commit/1697919
[1.3]: https://github.com/roginsquat290/daniel-voice/commit/3fbd8c1
[1.2]: https://github.com/roginsquat290/daniel-voice/commit/32df921
[1.1]: https://github.com/roginsquat290/daniel-voice/commit/52887ba
[1.0]: https://github.com/roginsquat290/daniel-voice/commits/main
