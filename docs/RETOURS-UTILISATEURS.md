# Retours du panel utilisateurs

## 2026-12-21 · version 1.8.2

Fonctions évaluées : gestionnaire de fichiers et historique des rangements, conseils de sécurité pour téléphone plus mis à jour, optimisations système et matériel, gestionnaire de réseau, outil Copier de la visionneuse, clavier au regard avec contacts et 3 clins d'œil droits, mémoire « À valider », description approfondie avec références. Lecture des textes affichés uniquement (aucun test technique).

| Profil | Écran | Constat | Proposition | Utilité |
|---|---|---|---|---|
| Jeanne, 74 ans | Réseau (NetworkActivity.kt) | « Latence et DNS », « Débit descendant », « Nom d'hôte du fournisseur », « 1.1.1.1 et 8.8.8.8 » : incompréhensible. | Un bouton principal « Est-ce que mon internet marche ? » avec une réponse en une phrase ; le reste dans « Détails techniques » replié. | Forte |
| Jeanne, 74 ans | Sécurité (SecurityAdvisor.kt) | Le paragraphe sur les « ROM personnalisées » (LineageOS, déverrouillage, perte des données) fait peur et n'est pas pour elle. | Le cacher derrière « Pour les experts », replié par défaut. | Moyenne |
| Jeanne, 74 ans | Historique des rangements (FileManagerActivity.kt) | « Remettre en place » et « Restaurable 30 jours » sont clairs et rassurants. | Garder ; afficher la date limite réelle (« jusqu'au 20 janvier ») plutôt que « 30 jours ». | Moyenne |
| Karim, 38 ans | Description approfondie (AiVision.kt) | Le résumé lu commence par la référence exacte : bien. Mais rien n'indique à l'oreille si la référence a été vérifiée ou devinée. | Dire « référence vérifiée » ou « probablement » au début, selon le champ EXACT, et proposer « Lire le détail » après le résumé. | Forte |
| Karim, 38 ans | Visionneuse › Copier (ViewerActivity.kt) | « Texte copié », « Traduction copiée » s'affichent seulement en bulle. | Les dire aussi à voix haute quand la lecture vocale est active. | Moyenne |
| Léa, 29 ans | Clavier au regard › Contacts (FaceActivity.kt) | Le choix d'un contact lance l'appel aussitôt (« J'appelle $name. ») : un mauvais regard appelle la mauvaise personne. | Compte à rebours de 3 s affiché et dit (« J'appelle Maman dans 3 s, cligne pour annuler »). | Forte |
| Léa, 29 ans | Clavier au regard (FaceActivity.kt) | « Aucun champ de texte n'est ouvert. Le message est copié » : avec « appelle maman », elle attendait un appel, pas un texte copié. | Reconnaître « appelle / appeler + nom » avant d'écrire et ouvrir directement la liste de contacts filtrée. | Forte |
| Léa, 29 ans | Lecture mains libres (FaceActivity.kt) | Le compteur « Clin d'œil droit : n/3 · je t'écoute » rassure ; la consigne droit/gauche/deux longs est longue à retenir. | Afficher un pictogramme permanent des trois gestes en bas de l'écran pendant la lecture. | Moyenne |
| Hugo, 17 ans | Visionneuse › Copier (ViewerActivity.kt) | « Copier la sélection (n) » et « Tout copier (texte d'origine) » répondent au besoin des cours. | Ajouter « Copier en PDF/Notes » ou partager directement la sélection. | Moyenne |
| Sophie, 45 ans | Description approfondie (AiVision.kt) | « Si tu peux chercher sur internet » : on ne sait pas si l'image (documents clients) part en ligne. | Une ligne avant l'analyse : « Image envoyée à Gemini, avec recherche web » ou « Analyse sur le téléphone ». | Forte |
| Sophie, 45 ans | Mémoire « À valider » (MemoryActivity.kt) | Le principe « seules les tâches validées sont rejouées » est clair et sûr. | Bouton « Tout valider » à côté de « Tout refuser », avec confirmation. | Moyenne |
| Marc, 52 ans | Optimisations (SystemOptimizer.kt) | Liste complète et prudente (« rien n'est changé sans toi »), mais longue sans ordre de priorité. | Trier par gain estimé et marquer chaque conseil « Sans risque » ou « Avancé » (options développeurs, processus en arrière-plan). | Forte |
| Marc, 52 ans | Réseau (NetworkActivity.kt) | « Débit estimé par Android » et test réel côte à côte : bien. « Le test télécharge environ 10 Mo » : bonne transparence. | Proposer un test de 3 Mo par défaut sur données mobiles. | Faible |
| Inès, 34 ans | Fichiers › Supprimer (FileManagerActivity.kt) | Deux sorts différents : corbeille 30 jours ou « supprimé définitivement, sans retour possible ». Sur un téléphone partagé, le risque est réel. | Toujours passer par la corbeille par défaut ; la suppression définitive seulement depuis la corbeille. | Forte |
| Inès, 34 ans | Réseau (NetworkActivity.kt) | « Daniel ne s'en sert pas pour te localiser et rien ne quitte le téléphone » rassure, mais le test de débit contacte des serveurs. | Dire lesquels (« serveurs de test publics, aucune donnée personnelle envoyée »). | Moyenne |

### Les 5 retours prioritaires
1. Clavier au regard : comprendre « appelle maman » et demander une annulation de 3 s avant l'appel (FaceActivity.kt).
2. Dire si l'image part en ligne pour la description approfondie, et si la référence est vérifiée (AiVision.kt).
3. Réseau : un bouton simple « Mon internet marche ? », détails techniques repliés (NetworkActivity.kt).
4. Suppression : corbeille par défaut, définitif seulement depuis la corbeille (FileManagerActivity.kt).
5. Optimisations triées par gain, étiquetées « Sans risque » / « Avancé » (SystemOptimizer.kt).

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

