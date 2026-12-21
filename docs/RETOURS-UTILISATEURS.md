# Retours du panel utilisateurs

## 2026-12-21 · version 1.8

Fonctions évaluées : IA mixte et réglages par usage, accueil séparé des Paramètres, mémoire sélective, santé du téléphone, raccourcis de l'écran du visage, choix de la voix, visionneuse. Lecture des textes affichés uniquement (aucun test technique).

| Profil | Écran | Constat | Proposition | Utilité |
|---|---|---|---|---|
| Jeanne, 74 ans | Paramètres › Intelligence artificielle | Les textes des modes sont longs et techniques (« clé API », « saturé », « facturée à l'usage »), avant même le choix. | Une ligne courte par mode (« Automatique : le privé reste sur le téléphone ») et le détail derrière un lien « En savoir plus ». | Forte |
| Jeanne, 74 ans | Santé du téléphone › Animations | « Touche 7 fois « Numéro de build » » pour activer les options développeurs est déroutant et risqué. | Classer cette optimisation dans un groupe « Réglages avancés » replié par défaut. | Moyenne |
| Jeanne, 74 ans | Fiche détaillée santé | Termes comme « Seuil critique Android », « Marge thermique », « Niveau d'API », « OpenGL ES » sans explication. | Ajouter un sous-texte simple (« Le téléphone ralentit s'il chauffe trop ») ou les réserver à une section « Détails techniques ». | Faible |
| Karim, 38 ans | Écran du visage › Lire le texte | Daniel passe au vouvoiement : « Visez le texte… », « Rapprochez le téléphone et réessayez », « montrez-moi les alentours ». Ailleurs il tutoie. | Tout passer au tutoiement (« Vise le texte… », « Rapproche le téléphone et réessaie », « montre-moi »). | Forte |
| Karim, 38 ans | Paramètres › Voix de Daniel | « Choisis une voix d'homme (souvent la voix 2 ou 4 dans Google) » : impossible à suivre sans voir l'écran. | Bouton « Écouter » à côté de chaque voix de la liste, et la voix lue à voix haute quand on la sélectionne. | Forte |
| Karim, 38 ans | Visionneuse › Première traduction | Le temps restant (« environ 30 s restantes, 30 Mo, une seule fois ») est clair. | Le dire aussi à voix haute une fois au début et « Langue prête » à la fin. | Moyenne |
| Léa, 29 ans | Écran du visage › Raccourcis | Un raccourci absent affiche « … : bientôt disponible », frustrant quand on a visé longtemps avec la tête. | Ne pas afficher un raccourci dont l'écran n'existe pas ; sinon expliquer à voix haute. | Moyenne |
| Léa, 29 ans | Écran du visage › Clavier des yeux | Le compteur « Clignements : n/5 » rassure. | Le garder ; ajouter le même compteur pour les clignements longs (oui / non / pause). | Faible |
| Hugo, 17 ans | Visionneuse | Le bouton « Arrêter la lecture » répond à un vrai besoin. | Garder ce libellé ; même bouton Stop sur l'écran du visage pendant « Je lis… ». | Moyenne |
| Sophie, 45 ans | Mémoire › Guidage par l'IA | On ne sait pas si la liste des tâches (noms d'applis, contacts) part vers Gemini pour le tri. | Une ligne sous le champ : « Le tri se fait avec l'IA locale » ou « Envoie les titres à Gemini », selon le mode réel. | Forte |
| Sophie, 45 ans | Paramètres › Données sensibles | La détection automatique est bien expliquée, la liste perso aussi. | Proposer des exemples cliquables (nom de sa banque, appli de compta) pour remplir la liste plus vite. | Moyenne |
| Marc, 52 ans | Guide (Features.kt) › Le mode IA | Le guide n'a pas suivi la 1.8 : pas de mode Automatique, pas d'IA payante, et « Gemini : évite-le pour des données sensibles » contredit la détection automatique. | Réécrire la section : modes, bascule vers l'IA locale, IA payantes facultatives, réglage par usage. | Forte |
| Marc, 52 ans | Guide (Features.kt) | Aucune section pour la mémoire sélective, le choix de la voix ni les raccourcis du visage. « Mises à jour : en haut de l'écran principal » est peut-être devenu faux avec la page Paramètres à part. | Ajouter ces trois sections et vérifier l'emplacement réel du bouton de mise à jour. | Forte |
| Marc, 52 ans | Paramètres › Voix de Daniel | « Vitesse de parole : 1.00 x » risque d'utiliser le point anglais. | Utiliser le format français (« 1,00 x » ou « Normale / Rapide »). | Faible |
| Inès, 34 ans | Mémoire sélective | « Oublier la sélection », « Gardé », oubli automatique : clair, avec confirmation. | Indiquer après un oubli « Supprimé du téléphone, rien n'était en ligne » pour rassurer. | Moyenne |
| Inès, 34 ans | Santé › Ranger mon stockage | « Toute l'analyse se fait sur le téléphone » est rassurant, mais les demandes libres passent par l'IA. | Préciser à côté du champ quelle IA comprend la demande (locale ou en ligne) et que les fichiers ne sont jamais envoyés. | Moyenne |

### Les 5 retours prioritaires
1. Mettre à jour le guide (Features.kt) : mode IA de la 1.8, mémoire, voix, raccourcis du visage.
2. Tutoiement partout dans l'écran du visage.
3. Écouter chaque voix avant de la choisir.
4. Dire quelle IA trie la mémoire et comprend « Ranger mon stockage ».
5. Textes courts pour les modes IA, détail repliable.

