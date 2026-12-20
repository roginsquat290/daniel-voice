# Publier une nouvelle version de Daniel

Daniel ne passe pas par le Play Store ni par les GitHub Releases. Les mises à jour sont distribuées par la branche orpheline **`updates`** de ce dépôt :

| Fichier (branche `updates`) | Rôle |
|---|---|
| `Daniel.apk` | Le dernier APK signé. Lien de téléchargement public : <https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk> |
| `latest.json` | La fiche de la dernière version, lue par l'appli (`Updater`) pour savoir s'il y a une mise à jour |

Les notes de version complètes vivent dans [`CHANGELOG.md`](../CHANGELOG.md) et chaque version a un tag git `vX.Y`.

---

## 1. Préparer la version (branche `main`)

1. Dans `app/build.gradle.kts`, augmente :
   - `versionCode` (entier, **toujours +1** — Android refuse d'installer un `versionCode` inférieur ou égal) ;
   - `versionName` (ex. `"1.5"`), c'est lui que l'appli compare pour proposer la mise à jour.
2. Si un modèle d'IA locale change, mets à jour `LocalAi.CATALOG` (changer un `id`/`url` propose le nouveau modèle aux utilisateurs).
3. Si une fonction est ajoutée ou modifiée, mets à jour `Features.kt` (guide dans l'appli) et la section « Ce que Daniel sait faire » du [README](../README.md).
4. Ajoute la nouvelle version en haut de [`CHANGELOG.md`](../CHANGELOG.md) (sections Ajouté / Amélioré / Corrigé) et le lien de comparaison en bas du fichier.
5. Mets à jour le badge de version et le résumé « Notes de version » du README.

## 2. Compiler l'APK signé

```bash
# JDK 17, local.properties avec sdk.dir=…
./gradlew assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

⚠️ L'APK **doit être signé avec la clé de publication** `keystore/daniel.jks` (conservée hors du dépôt). Sans elle, Gradle signe avec la clé de debug et **la mise à jour échouera** chez tous les utilisateurs (« Application non installée »). Vérifie :

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Teste l'APK sur un vrai téléphone, idéalement par-dessus la version précédente (mise à jour), pas seulement en installation neuve.

## 3. Publier sur la branche `updates`

```bash
git switch updates
cp app/build/outputs/apk/release/app-release.apk Daniel.apk
# édite latest.json (voir le format ci-dessous)
git add Daniel.apk latest.json
git commit -m "Daniel 1.5"
git push origin updates
git switch main
```

Dès le push, l'appli des utilisateurs voit la nouvelle version (« Rechercher une mise à jour », et vérification automatique).

### Format de `latest.json`

```json
{
  "version": "1.5",
  "versionCode": 6,
  "apk": "https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk",
  "sizeMb": 64,
  "notes": "Nouveau : … Amélioré : …"
}
```

| Champ | Description |
|---|---|
| `version` | Identique à `versionName`. L'appli ne propose la mise à jour que si cette valeur est plus récente que la version installée. |
| `versionCode` | Identique à `versionCode` dans `build.gradle.kts`. |
| `apk` | URL de téléchargement de l'APK. |
| `sizeMb` | Taille approximative de l'APK en Mo (entier), affichée avant le téléchargement. |
| `notes` | Résumé affiché dans l'appli. |

> **Garde `notes` sous 300 caractères.** Les anciennes versions de l'appli coupent le texte à 400 caractères : un résumé court s'affiche entièrement partout. Le détail va dans `CHANGELOG.md`.

## 4. Taguer la version (branche `main`)

```bash
git tag -a v1.5 -m "Daniel 1.5"
git push origin main v1.5
```

## Liste de contrôle

- [ ] `versionCode` +1 et `versionName` mis à jour
- [ ] `CHANGELOG.md`, README (badge, résumé, fonctions) et `Features.kt` à jour
- [ ] APK compilé et **signé avec la clé de publication**
- [ ] Mise à jour testée sur un téléphone par-dessus la version précédente
- [ ] `Daniel.apk` et `latest.json` (notes < 300 caractères) poussés sur `updates`
- [ ] Tag `vX.Y` créé et poussé
