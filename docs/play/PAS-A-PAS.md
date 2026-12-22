# Mettre Daniel sur Google Play, pas à pas

Relevé du 22 décembre 2026. Les liens vont vers les pages de Google.

**Combien de temps ?** Compte trois à quatre semaines au moins avec un nouveau compte personnel : la vérification de ton identité, puis 12 testeurs pendant 14 jours de suite, puis l'accord de Google (souvent en 7 jours ou moins), puis l'examen de l'appli (jusqu'à 7 jours, parfois plus). Personne ne peut raccourcir les 14 jours.

**Combien ça coûte ?** 25 dollars, une seule fois.

## Ce que toi seul peux faire

| Étape | Pourquoi toi |
|---|---|
| Créer le compte et payer les 25 dollars | Il faut ta pièce d'identité, ta carte et ton téléphone |
| Choisir l'adresse e-mail de contact | Elle sera publique |
| Trouver 12 testeurs | De vraies personnes, avec un compte Google |
| Filmer deux courtes vidéos | Google veut voir l'appli sur un vrai téléphone |
| Toucher « Envoyer pour examen » | C'est ta signature |

Tout le reste est prêt ou peut être préparé pour toi : le fichier de l'appli, les textes, les images, les réponses aux questionnaires.

## 1. Avant le compte

1. **Une adresse e-mail pour Daniel**, différente de ton adresse personnelle : elle sera affichée sur la fiche.
2. **Un formulaire pour les signalements.** Google demande que l'on puisse signaler une réponse de l'IA sans quitter l'appli.
   - Va sur [forms.google.com](https://forms.google.com), crée un formulaire « Daniel : réponse à signaler » avec **une seule question**, de type « Paragraphe ».
   - Dans les réglages du formulaire, ne demande pas l'adresse e-mail et ne limite pas à une réponse par personne.
   - Dans le menu à trois points, choisis « Obtenir le lien prérempli », écris un mot, puis copie le lien.
   - Donne ce lien : les trois lignes `daniel.contact`, `daniel.reportUrl` et `daniel.reportField` sont remplies dans `local.properties`. Ce fichier n'est jamais publié.
3. **La politique de confidentialité en ligne.** Elle s'ouvre à l'adresse que l'appli utilise dès que la demande de fusion du dépôt est acceptée (branche `main`). Relis-la avant : elle engage ta parole. Elle promet par exemple d'effacer les signalements au bout d'un an.

## 2. Le compte

1. Va sur [play.google.com/console/signup](https://play.google.com/console/signup).
2. Choisis **Personnel**, sauf si tu as une société. Un compte d'organisation évite les 12 testeurs, mais demande un numéro D-U-N-S ([types de compte](https://support.google.com/googleplay/android-developer/answer/13634885)).
3. Google affichera ton nom légal, ton pays et l'adresse e-mail de contact. **Si tu vends quelque chose, ton adresse postale complète et ton téléphone seront publics aussi** ([ce qui est affiché](https://support.google.com/googleplay/android-developer/answer/13628312), [statut de commerçant](https://support.google.com/googleplay/android-developer/answer/17594752)). C'est une raison de commencer par une version gratuite.

## 3. L'appli

1. **Créer une application** : nom `Daniel : assistant vocal`, langue français (France), application, gratuite. Une appli gratuite ne peut plus devenir payante, mais elle peut vendre une option plus tard.
2. **La clé de signature.** Dans la signature d'application, garde la clé actuelle de Daniel plutôt que d'en laisser créer une : la même signature vaudra pour le Play Store et pour GitHub ([page de Google](https://support.google.com/googleplay/android-developer/answer/9842756)). Ne montre jamais cette clé ni ses mots de passe à personne.
3. **Le fichier de l'appli** (AAB) : c'est l'édition `play`, faite avec `./gradlew bundlePlayRelease`.
4. **La fiche** : textes dans [FICHE.md](FICHE.md), images faites par [visuels/generer.mjs](visuels/generer.mjs).
5. **Les questionnaires** : réponses prêtes à copier dans [DECLARATIONS.md](DECLARATIONS.md).
6. **Les deux vidéos** : le déroulé est dans [DECLARATIONS.md](DECLARATIONS.md), parties 2 et 3. Mets-les sur YouTube en « non répertoriée ».

## 4. Le test fermé

1. Crée un test fermé et une liste de 12 adresses Google au moins. Prends-en 15 à 20 : si quelqu'un part, le compte de 14 jours peut être remis en cause.
2. Envoie le lien d'inscription. Chaque testeur doit **accepter**, installer Daniel, et rester inscrit 14 jours de suite ([règle](https://support.google.com/googleplay/android-developer/answer/14151465)).
3. Demande-leur de s'en servir vraiment, et note leurs retours : Google pose des questions dessus quand tu demandes l'accès à la production.
4. Choisis des gens différents : une personne âgée, quelqu'un qui n'aime pas la technique, un téléphone Samsung, un Xiaomi, un Pixel.

Qui a déjà l'APK de GitHub doit savoir que l'édition du Play Store fait moins de choses : pas de missions, l'IA montre au lieu de toucher.

## 5. La demande de production

Au bout de 14 jours, le bouton « Demander l'accès à la production » apparaît. Google demande comment s'est passé le test, ce que tu as corrigé et à qui sert l'appli. Réponds avec des faits tirés des retours.

## 6. Si Google refuse

Un refus dit toujours quelle règle est en cause. Le point le plus délicat est le **service d'accessibilité** : Google interdit à une IA de lancer, de prévoir et de faire des gestes toute seule ([règle](https://support.google.com/googleplay/android-developer/answer/10964491)). L'édition `play` a été faite pour ça, mais Google n'a pas écrit noir sur blanc que montrer où toucher est permis. Ne renvoie pas la même version : corrige, explique, puis renvoie.

## 7. Et l'APK de GitHub ?

À partir de janvier 2027, Google étend peu à peu à tous les pays le contrôle des développeurs, aussi pour les applis installées sans le Play Store. Le compte Play Console suffit pour y enregistrer `com.daniel.voice` et sa clé ([page de Google](https://support.google.com/googleplay/android-developer/answer/16762301)). Fais-le dès que le compte est ouvert : sinon l'APK de GitHub deviendra pénible à installer et à mettre à jour.

## Dates à retenir

| Date | Ce qui change |
|---|---|
| Janvier 2027 | Début mondial du contrôle des développeurs, aussi hors du Play Store |
| 15 février 2027 | Les applis de plus de 10 Mo de code doivent être optimisées. Daniel en a 22,7 : à faire avant ([annonce](https://support.google.com/googleplay/android-developer/answer/19029379?hl=en)) |
