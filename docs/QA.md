# Suivi qualité

Ce qui a été vérifié, ce qui a été corrigé, et ce qui reste à essayer. Seuls les problèmes prouvés y figurent : un test qui échoue, une lecture du code ou la sortie d'un outil. Les outils et les commandes sont dans [Développer Daniel](DEVELOPPEMENT.md#tester).

Gravité : **bloquant**, l'application s'arrête ou des données sont perdues ; **majeur**, une fonction se trompe ou trompe ; **mineur**, un cas rare, un texte.

## Dernier passage : version 1.14.1, 23 décembre 2026

| Vérification | Résultat |
|---|---|
| Tests, édition complète | 464 tests, 0 échec |
| Tests, édition Google Play | 474 tests, 0 échec |
| Analyse Android (lint), deux éditions | 0 erreur |
| Écrans modifiés, deux éditions | Captures relues une à une |

Ces tests tournent sur un téléphone simulé. Il n'a ni micro, ni caméra, ni voix.

## À essayer sur un vrai téléphone

- Le mot « Daniel » : la distance, le bruit autour, le temps de réponse.
- La photo guidée : le rythme des conseils, le moment où la photo part, les petites lettres.
- La réponse à la voix quand Daniel pose une question.
- « Partager » puis « Vérifier avec Daniel », depuis l'application de messages.
- Le contrôle de l'écran et le démarrage automatique sur Xiaomi (MIUI, HyperOS).
- L'écoute après un redémarrage du téléphone.
- Les fenêtres d'Android qui confirment une suppression ou un déplacement de photos.
- L'installation d'une mise à jour par-dessus la version précédente.

## Problèmes ouverts

| N° | Gravité | Constat |
|---|---|---|
| QA-27 | mineur | Courrier expliqué quand Daniel est arrêté : la question du rappel remplace l'explication à l'écran. Correction prévue dans la prochaine version. |
| QA-28 | mineur | « Supprime les dossiers vides » n'est pas compris à la voix sans IA. La demande marche quand elle est écrite dans la page **Ranger mes fichiers**. Correction prévue dans la prochaine version. |

## Problèmes corrigés

| N° | Version | Gravité | Constat |
|---|---|---|---|
| QA-26 | 1.14.1 | mineur | La page Autorisations ne s'ouvrait pas quand aucun stockage n'était monté. |
| QA-25 | 1.14.1 | mineur | Le bilan affichait « Bonne santé » avec un point important ouvert. |
| QA-24 | 1.14.1 | majeur | La photo était trop petite pour lire les petites lettres d'une page A4. |
| QA-23 | 1.14.1 | majeur | L'application s'arrêtait si le téléphone interdisait la caméra, et l'écran restait noir après l'avoir autorisée. |
| QA-22 | 1.14.1 | majeur | La clé copiée dans Google AI Studio n'était pas proposée au retour. |
| QA-21 | 1.14.1 | majeur | Après deux refus d'une autorisation, le bouton pour l'accorder ne faisait plus rien. |
| QA-20 | 1.14 | mineur | Le journal ne montrait pas l'avancement d'une mission en cours. |
| QA-19 | 1.14 | mineur | Une icône de réglages accompagnait le bouton qui efface le journal. |
| QA-18 | 1.14 | mineur | L'exemple d'automatisation était coupé dans son champ. |
| QA-17 | 1.14 | mineur | La carte d'étape de l'accueil vouvoyait. |
| QA-16 | 1.8.2 | mineur | Le Wi-Fi 802.11ad était affiché « Wi-Fi 6 ». |
| QA-15 | 1.8.2 | mineur | Tourner le téléphone annulait le test de débit. |
| QA-14 | 1.8.2 | majeur | Une carte bancaire ou une ordonnance filmée pouvait partir vers une IA en ligne. |
| QA-13 | 1.8.2 | majeur | L'écran de la connexion pouvait s'arrêter sur Android 9. |
| QA-12 | 1.8.2 | bloquant | Quitter la recherche des réseaux Wi-Fi arrêtait l'application. |
| QA-08 | 1.8.1 | mineur | Sur Android 8 et 9, Daniel annonçait un mauvais dossier pour le PDF. |
| QA-06 | 1.8.1 | mineur | Fermer le bilan de santé au mauvais moment pouvait arrêter l'application. |
| QA-05 | 1.8.1 | mineur | « Coupe le son » était annulé à l'écoute suivante. |
| QA-04 | 1.8.1 | majeur | Installer une mise à jour figeait l'écran. |
| QA-03 | 1.8.1 | majeur | Daniel annonçait des fichiers supprimés sans attendre le résultat. |
| QA-01, QA-02 | 1.8.1 | mineur | « Diagnostic du téléphone » ou un code-barres étaient pris pour des données privées. |
