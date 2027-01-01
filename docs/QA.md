# Qualité

Ce qui a été vérifié sur la version 2.1, et ce qui reste à essayer. Rien n'y figure sans preuve : un test, une mesure ou une capture.

## Vérifié

| Quoi | Résultat |
| --- | --- |
| Tests de l'édition complète | 357, aucun échec |
| Tests de l'édition Google Play | 354, aucun échec |
| Lint, les deux éditions | aucune erreur |
| Poids de l'APK | 1.1 Mo |
| Exemples de la documentation | tous compris, sans IA |
| Écrans | relus un par un sur des captures, dont les premiers pas, chaque bulle d'aide et les grandes lettres |
| Page web d'aide | essayée dans Chromium, sur un grand et un petit écran de téléphone et sur un ordinateur |

Les tests tournent sur un téléphone simulé. Ils vérifient entre autres que :

- la carte de guidage ne couvre jamais le bouton à toucher ;
- rien n'est envoyé à Gemini depuis un écran de banque, de santé ou de mot de passe reconnu ;
- un tour de main demande l'accord avant d'envoyer, de payer, de publier ou de supprimer ;
- dans l'édition Google Play, l'IA ne touche jamais l'écran, et rien n'est lu avant l'accord de la personne ;
- le lien ou le message d'un proche ne fait rien sans un « oui », et ce que demandent les escrocs est refusé ;
- chaque bulle d'aide montre un bouton qui existe, et aucun texte n'est coupé en grandes lettres.

## À essayer sur un vrai téléphone

**Guidoigt n'a encore été essayé sur aucun vrai téléphone.** À regarder en premier :

- Installer depuis la page web : les mots affichés par Android et par Play Protect sont-ils ceux du dessin ?
- Le lien d'un proche, envoyé par SMS puis par WhatsApp : Guidoigt retrouve-t-il les réglages à son premier lancement ?
- Le contrôle de l'écran : Guidoigt ramène-t-il bien la personne chez lui ?
- La dictée : s'ouvre-t-elle, et le texte arrive-t-il ?
- La page de Google où se crée la clé : l'anneau entoure-t-il les bons boutons ? Elle change souvent.
- Un message « Guidoigt : … » reçu par SMS et par WhatsApp, téléphone verrouillé puis déverrouillé.
- Une personne âgée, seule avec le téléphone : où s'arrête-t-elle ?
- La mise à jour depuis Daniel 1.18 et depuis Guidoigt 2.0 : la clé, les tâches et les règles sont-elles là ?
- Le nom des boutons sur un Xiaomi ou un Samsung : il change parfois d'une marque à l'autre.
- Le temps de réponse de Gemini : il n'a pas été mesuré.
- Un réflexe à heure fixe, écran éteint depuis plusieurs heures.

## Problèmes connus

Aucun à ce jour. Les corrections des versions 1.x restent dans l'historique de git.
