# Qualité

Ce qui a été vérifié sur la version 2.3, et ce qui reste à essayer. Rien n'y figure sans preuve : un test, une mesure ou une capture.

## Vérifié

| Quoi | Résultat |
| --- | --- |
| Tests de l'édition complète | 631, aucun échec |
| Tests de l'édition Google Play | 627, aucun échec |
| Lint, les deux éditions | aucune erreur |
| Poids de l'APK | 8,9 Mo, dont le moteur des voix naturelles |
| Exemples de la documentation | tous compris, sans IA, en français et en anglais |
| Écrans | relus un par un sur des captures, en français et en anglais, dont les premiers pas, les dessins animés et les grandes lettres |
| Page web d'aide | essayée dans Chromium, en français et en anglais, sur un grand et un petit écran de téléphone et sur un ordinateur |

Les tests tournent sur un téléphone simulé. Ils vérifient entre autres que :

- la carte de guidage ne couvre jamais le bouton à toucher ;
- rien n'est envoyé à Gemini depuis un écran de banque, de santé ou de mot de passe reconnu ;
- un tour de main demande l'accord avant d'envoyer, de payer, de publier ou de supprimer ;
- dans l'édition Google Play, l'IA ne touche jamais l'écran, et rien n'est lu avant l'accord de la personne ;
- le lien ou le message d'un proche ne fait rien sans un « oui », et ce que demandent les escrocs est refusé ;
- dans une recherche sur internet, une fausse adresse ou une publicité n'est jamais entourée, et rien ne part vers l'IA sur les impôts, la santé, la banque, les papiers ou les colis ;
- un réflexe n'existe qu'une fois relu et activé, et n'affiche ni ne lit un code reçu ou une notification de banque ou de santé ;
- chaque bulle d'aide montre un bouton qui existe, et aucun texte n'est coupé en grandes lettres.

## Sur de vrais téléphones

Les versions 2.1 et 2.2 ont servi sur un Xiaomi, et un test automatique a essayé la 2.1 sur un Pixel 5 (Android 11). Ce qu'ils ont montré est corrigé : la liste est dans les [nouveautés](../CHANGELOG.md). La version 2.3, elle, attend encore son essai sur un vrai téléphone. À regarder en premier :

- Les résultats de Google dans Chrome, Samsung Internet et Firefox : le bon site est-il entouré ? À l'arrivée, Guidâge lit-il bien l'adresse dans la barre ?
- Un rappel de réflexe, téléphone verrouillé depuis plusieurs heures : à l'heure, en retard, ou manqué ?
- Un réflexe sur un message, avec les SMS puis WhatsApp.
- Installer depuis la page web : les messages d'Android, de Play Protect et de Xiaomi sont-ils ceux que Guidâge explique ?
- L'ancienne application : la carte de l'accueil ouvre-t-elle bien la page où l'enlever ?
- Une tâche montrée puis refaite, dans WhatsApp, Gmail et Chrome.
- La touche du clavier qui valide : elle est reconnue par son nom sur le clavier de Google. Sur les autres, l'anneau tombe-t-il juste ?
- Le lien d'un proche, envoyé par SMS puis par WhatsApp : Guidâge retrouve-t-il les réglages à son premier lancement ?
- Un message « Guidâge : … » reçu par SMS et par WhatsApp, téléphone verrouillé puis déverrouillé.
- Un téléphone réglé en anglais : les boutons cités sont-ils ceux de l'écran ?
- La page de Google où se crée la clé : l'anneau entoure-t-il les bons boutons ? Elle change souvent.
- Une personne âgée, seule avec le téléphone : où s'arrête-t-elle ?
- Le temps de réponse de Gemini : il n'a pas été mesuré.
- Les voix naturelles : combien de temps avant le premier mot, sur un téléphone d'entrée de gamme ? Le son est-il assez fort ? Le téléchargement passe-t-il chez Xiaomi ?
- Un PDF changé dans Word : l'anneau tombe-t-il sur les bons boutons, et Word demande-t-il un abonnement ?
- Une adresse mail créée avec un compte déjà connecté : Guidâge reprend-il après l'empreinte ?

## Problèmes connus

Aucun qui gêne l'usage à ce jour. Un point de sécurité se suit en privé, et n'est décrit ici qu'une fois corrigé ([comment le signaler](../.github/SECURITY.md)).
