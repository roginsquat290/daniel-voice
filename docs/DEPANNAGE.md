# Aide et dépannage

- [Daniel ne répond pas](#daniel-ne-répond-pas)
- [Il répond, mais ne fait rien](#il-répond-mais-ne-fait-rien)
- [La caméra](#la-caméra)
- [L'IA](#lia)
- [Installation et mises à jour](#installation-et-mises-à-jour)
- [Autre problème](#autre-problème)

## Daniel ne répond pas

### Il ne réagit pas quand je dis « Daniel »

1. Regarde si la notification « Daniel » est là. Sinon, ouvre Daniel et touche **Démarrer Daniel**.
2. Si elle propose **Reprendre**, l'écoute est en pause : touche ce bouton.
3. Dans **Paramètres** > **Autorisations**, vérifie que le micro est autorisé.
4. Ferme l'appli qui se sert du micro : un appel ou un enregistrement le garde pour elle.

En attendant, touche la bulle pour parler, ou écris ta demande sur l'accueil.

### Il s'arrête au bout d'un moment

Android l'a coupé pour économiser la batterie. Suis les [réglages par marque](INSTALLATION.md#réglages-par-marque) : c'est surtout nécessaire sur Xiaomi et Samsung.

### Il ne revient pas après un redémarrage du téléphone

Dans **Paramètres** > **Écoute et voix**, active **Démarrer Daniel avec le téléphone**. Il lui faut aussi le contrôle de l'écran. L'écoute reprend une fois le téléphone déverrouillé.

### Il me comprend mal

- Attends la petite vibration après « Daniel », ou dis tout d'une traite.
- Baisse la musique ou la télévision.
- Vérifie la langue dans **Écoute et voix** > **Changer le mot ou la langue**.

## Il répond, mais ne fait rien

### Il ne touche pas l'écran

Le contrôle de l'écran est coupé. Android le désactive parfois après une mise à jour. Ouvre Daniel : la carte de l'accueil te ramène au bon réglage. Si elle dit qu'il est bloqué, désactive-le puis réactive-le.

### Android affiche « Paramètre restreint »

C'est une protection d'Android 13 et des versions suivantes. Voici [comment débloquer le réglage](INSTALLATION.md#paramètre-restreint-sur-android-13-et-plus).

### Il me demande toujours mon accord

C'est voulu, et cela ne se coupe pas : avant de payer, de publier, de supprimer ou d'envoyer un message qu'il a écrit lui-même, Daniel attend ton « oui ».

## La caméra

### Il ne voit pas de texte

Pose la feuille bien à plat, à la lumière, et recule jusqu'à la voir en entier.

### La traduction n'apparaît pas tout de suite

La première fois, Daniel télécharge la langue, environ 30 Mo. Ensuite, elle marche sans internet.

## L'IA

### « Ceci touche des données sensibles : je ne les envoie pas sur internet »

Daniel a repéré quelque chose de privé et tu n'as pas d'IA sur le téléphone. Installe-la dans **Paramètres** > **Intelligence artificielle**, ou fais la demande autrement, avec une [phrase qu'il connaît](COMMANDES.md).

### Ma clé Gemini est refusée

Touche **Vérifier ma clé** dans **Paramètres** > **Intelligence artificielle** : Daniel te dit pourquoi.

- La clé n'est pas entière : recopie-la avec l'icône de copie de [Google AI Studio](https://aistudio.google.com/apikey), puis touche **Coller ma clé**.
- La clé date d'avant juin 2026 : Google a changé ses clés, crées-en une nouvelle.
- La limite gratuite est atteinte : elle se remet à zéro, en général le lendemain.

### Mon abonnement Claude Pro ou ChatGPT Plus ne marche pas

Ces abonnements ne donnent pas accès à leur IA depuis une autre appli. Il faut une clé payée à l'usage, ou utiliser Gemini, gratuit : voir [Choisir une IA](IA.md).

### L'IA du téléphone n'est pas proposée

Il faut un téléphone 64 bits. Sur un modèle plus ancien, utilise Gemini.

### Elle est lente

La première fois qu'elle fait une tâche, l'IA regarde chaque écran et réfléchit. Accepte que Daniel retienne la tâche : la fois suivante, il la refait en quelques secondes. Pour les gestes courants, dis une [phrase qu'il connaît](COMMANDES.md) : il n'a pas besoin d'IA.

## Installation et mises à jour

### « Application non installée »

La version présente sur ton téléphone ne vient pas de cette page : Android refuse de la remplacer. Désinstalle-la, puis installe Daniel depuis [cette page](INSTALLATION.md#télécharger).

### Play Protect affiche un avertissement

Il le fait souvent pour une appli qui ne vient pas du Play Store. Si tu as bien téléchargé Daniel depuis cette page, touche « Plus de détails », puis « Installer quand même ».

## Autre problème

[Écris-nous ici](https://github.com/roginsquat290/daniel-voice/issues/new/choose). Dis-nous :

- le modèle du téléphone et la version d'Android
- la version de Daniel, en haut de ses **Paramètres**
- ce que tu as dit ou touché, et ce qui s'est passé

Les messages sont publics : n'y mets ni nom, ni numéro, ni capture d'un message privé.
