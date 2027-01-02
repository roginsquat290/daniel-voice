# Publier une version

Guidâge se met à jour tout seul, sans magasin d'applications. La branche `updates` de ce dépôt contient deux fichiers, et rien d'autre :

| Fichier | Rôle |
|---|---|
| `Guidage.apk` | La dernière version signée. C'est elle que [ce lien](https://raw.githubusercontent.com/roginsquat290/guidage/updates/Guidage.apk) télécharge. |
| `guidage.json` | Son numéro, son résumé et l'adresse de l'APK. L'application le lit pour savoir si une mise à jour existe. |

- [1. Préparer](#1-préparer)
- [2. Tester](#2-tester)
- [3. Compiler et signer](#3-compiler-et-signer)
- [4. Mettre la documentation en ligne](#4-mettre-la-documentation-en-ligne)
- [5. Envoyer la mise à jour](#5-envoyer-la-mise-à-jour)

## 1. Préparer

1. Dans `app/build.gradle.kts`, augmente `versionCode` d'une unité et change `versionName`. Android refuse une version dont le code n'est pas plus grand.
2. Ajoute la version en haut de [`CHANGELOG.md`](../CHANGELOG.md), avec des mots que tout le monde comprend. L'application ouvre cette page.
3. Change la ligne « Version » du [`README.md`](../README.md).
4. Si une fonction change, mets à jour [les exemples](EXEMPLES.md) et [le guide](UTILISATION.md).
5. Si un écran change, [refais les images](DEVELOPPEMENT.md#les-images).
6. Si Guidâge lit, garde ou envoie quelque chose de plus, mets à jour la [politique de confidentialité](CONFIDENTIALITE.md) et [les déclarations pour Google Play](play/DECLARATIONS.md).

## 2. Tester

```bash
./gradlew -Probolectric=true -PtestForks=3 testCompletDebugUnitTest testPlayDebugUnitTest
./gradlew lintCompletDebug lintPlayDebug
```

Rien ne se publie avec un test en échec. `DocsTest` et `DocsPhrasesTest` relisent la documentation : numéro de version, liens, images, boutons cités, exemples.

## 3. Compiler et signer

```bash
./gradlew assembleCompletRelease
# app/build/outputs/apk/complet/release/app-complet-release.apk

apksigner verify --print-certs app/build/outputs/apk/complet/release/app-complet-release.apk
```

L'APK doit être signé avec la clé de publication, `keystore/guidage/guidage.jks`, conservée hors du dépôt. Signé avec une autre clé, il ne s'installe pas par-dessus la version précédente.
Son empreinte SHA-256, qui est publique, permet à chacun de vérifier un APK :

```text
a3621ff74c619cc4809f352958419b0678d64c424740db23ac690731e8d90458
```

Gradle lit les mots de passe dans `local.properties`, que git ignore :

```properties
guidage.storePassword=…
guidage.keyPassword=…
```

À défaut, il lit les variables d'environnement `GUIDAGE_STORE_PASSWORD` et `GUIDAGE_KEY_PASSWORD`. **Ne commite jamais ni la clé, ni ces mots de passe.**

### L'IA incluse

Elle a besoin [du relais](../relais/README.md). Une fois installé, ajoute son adresse dans `local.properties`, sans rien après `workers.dev` :

```properties
guidage.relayUrl=https://guidage-relais.….workers.dev
```

- Sans cette ligne, l'application ne propose que la clé Gemini de la personne.
- Avec elle, mets aussi `const AI = true;` dans [`docs/aide/aide.js`](aide/aide.js) : la page d'aide d'un proche propose alors l'IA. `DocsTest` le rappelle.
- Ouvre l'adresse du relais avant de publier : elle doit dire que la clé marche.
- Relis la [politique de confidentialité](CONFIDENTIALITE.md), [les déclarations](play/DECLARATIONS.md) et [la fiche](play/FICHE.md) : elles doivent parler du relais.

Installe l'APK sur un vrai téléphone, par-dessus la version précédente, avant de l'envoyer.

## 4. Mettre la documentation en ligne

La page publique du dépôt est la branche `main`. Ouvre une pull request vers `main` et fusionne-la une fois les tests passés, à chaque version : le bouton « Toutes les notes de version », la politique de confidentialité et la page d'aide (`docs/aide`, servie par GitHub Pages) viennent de cette branche.

## 5. Envoyer la mise à jour

Chaque version ajoute un commit à la branche `updates`. Elle est protégée sur GitHub, comme `main` : on ne peut ni la supprimer, ni réécrire son historique.

```bash
git clone --branch updates --single-branch https://github.com/roginsquat290/guidage.git ../guidage-updates
cp app/build/outputs/apk/complet/release/app-complet-release.apk ../guidage-updates/Guidage.apk
cd ../guidage-updates
# modifie guidage.json
git add Guidage.apk guidage.json
git commit -m "Guidâge 2.3"
git push origin updates
```

```json
{
  "version": "2.3",
  "versionCode": 34,
  "apk": "https://raw.githubusercontent.com/roginsquat290/guidage/updates/Guidage.apk",
  "sizeMb": 9,
  "notes": "Ce qui change, en moins de 300 caractères."
}
```

- `version` et `versionCode` sont ceux de `app/build.gradle.kts`. L'application propose la mise à jour quand `version` est plus récente que la sienne.
- `sizeMb` est la taille du fichier divisée par 1 048 576, arrondie.
- `notes` s'affiche dans l'application. Les anciennes versions coupent ce texte à 400 caractères.

L'application cherche une mise à jour quand on l'ouvre, deux fois par jour au plus. **Rechercher une mise à jour**, sur l'accueil, cherche tout de suite.

Le dépôt a changé de nom. GitHub renvoie ses anciennes adresses vers celle-ci : ne crée jamais un dépôt qui reprend l'un de ses anciens noms, car ces adresses y mèneraient. La version 2.2 a aussi changé d'identifiant et de clé : elle s'installe à côté de l'application d'avant, et propose de l'enlever.

## L'édition Google Play

Elle n'est pas encore publiée. Elle se compile avec `./gradlew bundlePlayRelease` et ne va jamais sur la branche `updates`. La fiche, les déclarations et la marche à suivre sont dans [`docs/play`](play).
