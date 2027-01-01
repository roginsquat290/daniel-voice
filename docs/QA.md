# Qualité

Ce qui a été vérifié sur la version 2.0, et ce qui reste à essayer. Rien n'y figure sans preuve : un test, une mesure ou une capture.

## Vérifié

| Quoi | Résultat |
| --- | --- |
| Tests de l'édition complète | 304, aucun échec |
| Tests de l'édition Google Play | 302, aucun échec |
| Lint, les deux éditions | aucune erreur |
| Poids de l'APK | 1 Mo |
| Exemples de la documentation | tous compris, sans IA |
| Écrans | relus un par un sur des captures, dont le premier lancement et le texte agrandi |

Les tests tournent sur un téléphone simulé. Ils vérifient entre autres que :

- la carte de guidage ne couvre jamais le bouton à toucher ;
- rien n'est envoyé à Gemini depuis un écran de banque, de santé ou de mot de passe reconnu ;
- un tour de main demande l'accord avant d'envoyer, de payer, de publier ou de supprimer ;
- dans l'édition Google Play, l'IA ne touche jamais l'écran.

## À essayer sur un vrai téléphone

**La version 2.0 n'a encore été essayée sur aucun vrai téléphone.** À regarder en premier :

- La mise à jour depuis Daniel 1.18 : le contrôle de l'écran est-il toujours actif ? La clé, les tâches et les règles sont-elles là ?
- Un pas à pas dans WhatsApp, du début à la fin : le bon bouton est-il entouré, la carte reste-t-elle à l'écart ?
- Le nom des boutons sur un Xiaomi ou un Samsung : il change parfois d'une marque à l'autre.
- Le temps de réponse de Gemini : il n'a pas été mesuré.
- Un tour de main refait dans une appli lente.
- Un réflexe à heure fixe, écran éteint depuis plusieurs heures.

## Problèmes connus

Aucun à ce jour. Les corrections des versions 1.x restent dans l'historique de git.
