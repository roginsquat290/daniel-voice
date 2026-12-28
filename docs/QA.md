# Suivi qualité

Ce qui a été vérifié, ce qui a été corrigé, et ce qui reste à essayer. Seuls les problèmes prouvés y figurent : un test qui échoue, une lecture du code ou la sortie d'un outil. Les outils et les commandes sont dans [Développer Daniel](DEVELOPPEMENT.md#tester).

Gravité : **bloquant**, l'application s'arrête ou des données sont perdues ; **majeur**, une fonction se trompe ou trompe ; **mineur**, un cas rare, un texte.

## Dernier passage : version 1.18, 28 décembre 2026

| Vérification | Résultat |
|---|---|
| Tests, édition complète | 661 tests, 0 échec |
| Tests, édition Google Play | 640 tests, 0 échec |
| Analyse Android (lint), deux éditions | 0 erreur |
| Écrans modifiés | Captures relues une à une |

Ces tests tournent sur un téléphone simulé. Il n'a ni micro, ni caméra, ni voix.

### Les questions fréquentes

| Essai | Résultat |
|---|---|
| Une question dite, écrite ou touchée | Une seule demande part à l'IA. La voix et la page suivent la même réponse |
| L'IA refuse, se tait, ou il n'y a pas d'internet | La réponse de secours arrive avec la raison, après 12 secondes de silence au plus avec une IA en ligne |
| Le numéro d'une personne dans une question | Il ne part pas |
| « Stop » pendant que l'IA prépare sa réponse | Elle s'arrête, et rien n'est dit ensuite |
| Façons de poser ces questions, telles qu'on les tape ou les dit | 172 sur 172 comprises |
| Phrases proches qui demandent autre chose, comme « supprimer une photo sur Instagram » | 60 sur 60 laissées à la bonne fonction |
| Les 12 débuts de numéro réservés aux appels automatiques en métropole, et leurs 12 voisins | 12 reconnus, aucun voisin confondu |
| Petit téléphone, grande écriture | Tout se lit, rien ne se chevauche |

### La vitesse de « Montre-moi comment »

Exemple : « montre-moi comment envoyer un message vocal sur WhatsApp ».

| | Version 1.15.1 | Version 1.16 |
|---|---|---|
| Première consigne, demande courante | Après la réponse de l'IA | 0,5 seconde après la demande, dont 0,4 pour que WhatsApp s'ouvre. Aucune IA |
| Première consigne, autre demande | L'IA est interrogée quand la phrase est finie et reconnue | Elle l'est dès que la phrase semble finie, sur une connexion déjà ouverte |
| Gemini tarde | On attend qu'il renonce avant d'essayer une autre IA | Son second modèle est interrogé au bout de 1,2 seconde |
| Gemini a atteint sa limite gratuite | Autre IA, sinon une erreur | Son second modèle répond aussitôt |
| Fin de la phrase, demande déjà comprise | 0,85 seconde de silence, puis le résultat définitif | 0,6 seconde de silence |
| Entre deux gestes | 0,4 seconde, dont 0,3 pour que l'écran change | Pareil |

Ces temps viennent du téléphone simulé. Un vrai téléphone ajoute le temps d'ouvrir l'appli et de lire son écran. La réponse de Gemini n'a pas été chronométrée, faute de clé ici : Daniel affiche le temps du dernier guidage dans Paramètres > Intelligence artificielle.

### La place de la consigne de « Montre-moi comment »

Sur des écrans dessinés comme les vrais, la consigne ne couvre jamais ce qu'il faut toucher, même quand Daniel ne l'a pas encore reconnu.

| Essai | Conditions |
|---|---|
| Message vocal sur WhatsApp, doigt posé sur le micro | Petit, moyen et grand téléphone, tablette, grande écriture, clavier ouvert |
| Message vocal qui s'enregistre sans le doigt | Téléphone moyen |
| Photo sur WhatsApp, du choix de la discussion à l'envoi | Petit et moyen téléphone, grande écriture |
| Chaque ligne d'une page de réglages, de haut en bas | Téléphone moyen |
| Bouton sans nom, ou que l'IA ne nomme pas | Téléphone moyen |

### Couper la parole à Daniel

Essais dans le vrai code, avec des voix de synthèse : Daniel lit un texte, quelqu'un lui donne un ordre par-dessus.

| Ce que le micro entend | Daniel se tait | Il suit le bon ordre |
|---|---|---|
| Ta voix nettement plus forte que la sienne (15 dB) | 75 fois sur 85 | 66 fois sur 85 |
| Ta voix un peu plus forte (10 dB) | 60 fois sur 85 | 45 fois sur 85 |
| Personne ne parle, 13 minutes de lecture | 4 fois à tort | |

Quand l'ordre n'est pas compris, Daniel se tait et t'écoute. Quand personne n'a parlé, il reprend sa lecture. Un appui sur la bulle ou sur **Arrêter la lecture** le coupe toujours.

## À essayer sur un vrai téléphone

- « Montre-moi comment » : le temps de la première consigne, le nom des boutons des demandes connues d'avance (WhatsApp, Messages, Contacts, Gmail…), la place de la consigne.
- Une question à voix haute : le temps avant la réponse de l'IA, et si Daniel en dit bien l'essentiel.
- « À qui est ce numéro ? » : coller un numéro copié dans ses appels, l'ajouter aux numéros bloqués, le SMS préparé pour le 33700.
- Un appel masqué, chez chaque opérateur.
- Les boutons des questions fréquentes : Google Drive pour un PDF, l'ajout d'une adresse Gmail, les pages d'Instagram et de Facebook.
- « Daniel, stop » pendant une longue lecture, avec le son fort et du bruit autour.
- Le mot « Daniel » : la distance, le bruit autour, le temps de réponse.
- La photo guidée : le rythme des conseils, le moment où la photo part, les petites lettres.
- La réponse à la voix quand Daniel pose une question.
- « Partager » puis « Vérifier avec Daniel », depuis l'application de messages.
- Le contrôle de l'écran et le démarrage automatique sur Xiaomi (MIUI, HyperOS).
- L'écoute après un redémarrage du téléphone.
- Les fenêtres d'Android qui confirment une suppression ou un déplacement de photos.
- L'installation d'une mise à jour par-dessus la version précédente.

## Problèmes ouverts

Aucun problème connu dans cette version.

## Problèmes corrigés

| N° | Version | Gravité | Constat |
|---|---|---|---|
| QA-47 | 1.18 | mineur | « Stop » n'arrêtait pas une réponse que l'IA préparait. |
| QA-46 | 1.18 | mineur | Le numéro d'une personne, dit dans une question que Daniel ne reconnaît pas, partait à l'IA. |
| QA-45 | 1.18 | majeur | Avec une IA, les questions les plus posées recevaient une réponse écrite d'avance au lieu de la sienne. Signalé à l'usage. |
| QA-44 | 1.17 | mineur | Le signalement au 33700 était annoncé gratuit chez tous les opérateurs. |
| QA-43 | 1.17 | mineur | « Capture d'écran », sans le contrôle de l'écran, ne disait pas comment la faire soi-même. |
| QA-42 | 1.17 | majeur | Édition Google Play : certaines réponses de l'IA n'avaient pas le lien pour les signaler, que Google demande. |
| QA-41 | 1.17 | majeur | Avec une IA, « comment faire… » lançait une tâche à l'écran au lieu de donner une réponse. |
| QA-40 | 1.17 | majeur | Sans IA, Daniel ne répondait à aucune des questions les plus posées sur un téléphone, comme « comment faire une capture d'écran ». |
| QA-39 | 1.16 | mineur | « Montre-moi comment activer le partage de connexion » partait à l'IA, alors que Daniel sait ouvrir ce réglage. |
| QA-38 | 1.16 | mineur | Les mots avec « œ », comme « sœur », étaient coupés en deux. |
| QA-37 | 1.16 | majeur | « Montre-moi comment » attendait l'IA avant la première consigne, même pour les demandes les plus courantes. Signalé lent sur un vrai téléphone. |
| QA-36 | 1.15.1 | mineur | Avec une grande taille d'écriture, le numéro de l'étape était coupé. |
| QA-35 | 1.15.1 | majeur | Un écran lu vide pendant qu'il se redessinait passait pour un geste terminé. |
| QA-34 | 1.15.1 | majeur | Message vocal : le guidage passait à la suite pendant qu'on parlait, et la voix de Daniel pouvait s'entendre dans l'enregistrement. |
| QA-33 | 1.15.1 | majeur | La consigne de « Montre-moi comment » couvrait le micro de WhatsApp. Signalé sur un vrai téléphone. |
| QA-32 | 1.15 | majeur | « Montre-moi comment » interrogeait l'IA à chaque geste et faisait des pauses fixes : trop lent sur un vrai téléphone. |
| QA-31 | 1.15 | majeur | Dans les applis qui ne signalent pas les touchers, le guidage attendait jusqu'à 90 secondes avant l'étape suivante. |
| QA-30 | 1.15 | majeur | « Regarde-moi faire » prenait les Paramètres pour l'écran d'accueil à partir d'Android 11. Ce qu'on y touchait n'était pas retenu. |
| QA-29 | 1.15 | majeur | Sur un téléphone sans synthèse vocale, le micro restait fermé après la première réponse. |
| QA-28 | 1.15 | mineur | « Supprime les dossiers vides » n'était pas compris à la voix sans IA. |
| QA-27 | 1.15 | majeur | La question du rappel coupait l'explication d'un courrier, ou l'effaçait de l'écran quand Daniel était arrêté. |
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
