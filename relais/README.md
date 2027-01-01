# Le relais de Guidoigt

Le relais permet d'inclure l'IA dans Guidoigt, sans compte ni clé à créer pour la personne qui s'en sert. Son téléphone envoie la demande au relais. Le relais y ajoute ta clé Gemini, et rend la réponse pendant qu'elle s'écrit. Ta clé n'est jamais dans l'application.

Tu l'installes une seule fois, depuis un téléphone ou un ordinateur. Il tient dans l'offre gratuite de Cloudflare : seule l'IA de Google se paie.

- [1. Créer une clé Gemini payante](#1-créer-une-clé-gemini-payante)
- [2. Installer le relais](#2-installer-le-relais)
- [3. Vérifier](#3-vérifier)
- [Ce que ça coûte, et ce qui t'en protège](#ce-que-ça-coûte-et-ce-qui-ten-protège)
- [Ce que le relais voit et garde](#ce-que-le-relais-voit-et-garde)
- [Changer la clé, ou tout arrêter](#changer-la-clé-ou-tout-arrêter)
- [Pour les développeurs](#pour-les-développeurs)

## 1. Créer une clé Gemini payante

La clé gratuite ne convient pas ici : Google demande une offre payante pour proposer son IA à d'autres personnes en Europe ([conditions](https://ai.google.dev/gemini-api/terms)).

1. Ouvre [Google AI Studio](https://aistudio.google.com/apikey) et crée une clé.
2. Touche « Set up billing » (configurer la facturation). Google demande ton pays, ton adresse et une carte, puis un premier crédit de 5 $ au moins.
3. N'active pas la recharge automatique (« auto-reload »). Quand le crédit est vide, l'IA incluse s'arrête, et Google ne prélève rien de plus.
4. Copie la clé. Garde-la pour toi : ne l'envoie à personne, et ne l'écris nulle part ailleurs qu'à l'étape suivante.

## 2. Installer le relais

[![Installer le relais sur Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/roginsquat290/guidoigt/tree/main/relais)

1. Touche ce bouton. Cloudflare te demande de te connecter, ou de créer un compte gratuit, puis de relier ton compte GitHub : il y range une copie du relais.
2. Colle ta clé dans la case « GEMINI_KEY ». Ne change rien d'autre.
3. Valide en bas de la page, et attends la fin de l'installation.

## 3. Vérifier

Cloudflare affiche l'adresse du relais. Elle finit par `workers.dev`. Ouvre-la : la page doit dire « Tout est prêt : la clé Gemini marche. »

Il reste à donner cette adresse à l'application, au moment de compiler ([Publier une version](../docs/RELEASING.md#lia-incluse)). L'adresse n'est pas un secret. La clé, si.

## Ce que ça coûte, et ce qui t'en protège

Une demande envoie un millier de mots au plus, et en reçoit cent à deux cents. Au [prix de Google](https://ai.google.dev/gemini-api/docs/pricing) relevé le 1er janvier 2027, mille demandes coûtent entre 1 et 3 $.

| Protection | Au départ |
|---|---|
| Demandes par téléphone et par jour | 60 |
| Demandes par connexion à internet et par jour | 200 |
| Demandes par jour, tous téléphones réunis | 500 |
| Longueur d'une réponse | 2 000 jetons au plus |
| Ton crédit chez Google | s'arrête à zéro, si tu n'as pas activé la recharge |

La limite par téléphone partage l'IA entre les personnes. Ce sont les limites par connexion et par jour, et ton crédit, qui arrêtent un abus.

Pour changer les trois premières lignes, modifie `wrangler.jsonc` dans ta copie du relais, sur GitHub : Cloudflare réinstalle le relais tout seul. Sur la page « Spend » de Google AI Studio, tu peux aussi fixer une dépense maximale par mois (« Monthly spend cap »).

La page du relais affiche le nombre de demandes du jour. Quand une limite est atteinte, Guidoigt le dit à la personne, lui donne sa réponse de secours, et lui propose d'ajouter sa propre clé gratuite.

## Ce que le relais voit et garde

- Il lit la demande pour la vérifier, puis la transmet à Google. **Il ne garde ni la demande, ni la réponse**, et n'écrit aucun journal.
- Pour compter, il garde une empreinte du numéro envoyé par le téléphone, tiré au hasard et changé chaque jour, et une empreinte de l'adresse internet. Elles sont faites avec un secret du jour et avec ta clé, qui n'est jamais dans cette petite base. À minuit (heure universelle), tout est effacé. Cloudflare garde encore de quoi restaurer la base pendant [30 jours](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/) au plus ; le relais ne s'en sert pas, et cette copie seule ne permet pas de retrouver une adresse.
- Les personnes qui se servent de l'IA incluse te font confiance : si tu modifies le relais pour garder quelque chose, mets à jour la [politique de confidentialité](../docs/CONFIDENTIALITE.md) avant.

## Changer la clé, ou tout arrêter

Dans [Cloudflare](https://dash.cloudflare.com), ouvre le relais « guidoigt-relais », puis ses réglages (« Settings ») :

- **Changer la clé** : remplace « GEMINI_KEY » dans « Variables and Secrets ».
- **Tout arrêter** : supprime le relais. Guidoigt revient à ce qu'il sait par cœur, et le dit à la personne.

Si tu penses que ta clé a été vue, supprime-la d'abord sur Google AI Studio.

## Pour les développeurs

Un seul Worker, sans dépendance, et un objet durable (SQLite) qui compte. `npm test` lance les essais avec Node 22 ou plus.

| Fichier | Rôle |
|---|---|
| `src/relais.js` | vérifie la demande, la refait avec ce qui est permis, l'envoie à Gemini |
| `src/compteur.js` | les limites du jour, et leur effacement à minuit |
| `src/index.js` | le lien avec Cloudflare |

| Adresse | Réponse |
|---|---|
| `GET /` | la page qui dit si la clé marche |
| `POST /ia/<modèle>` | la réponse de Gemini, morceau par morceau. En-tête `x-guidoigt` : le numéro du jour |

Un refus porte sa raison dans `error.status` : `personne`, `adresse` ou `jour` (429, une limite), `relais` (502 ou 503, la clé ou Google), `demande` (400, 404, 405 ou 413). `IncludedAi`, dans l'application, les traduit en phrases : change les deux ensemble.
