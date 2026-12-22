# Publier une nouvelle version de Daniel

Daniel ne passe pas par le Play Store ni par les GitHub Releases. Les mises à jour sont distribuées par la branche orpheline **`updates`** de ce dépôt :

| Fichier (branche `updates`) | Rôle |
|---|---|
| `Daniel.apk` | Le dernier APK signé. Lien de téléchargement public : <https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk> |
| `latest.json` | La fiche de la dernière version, lue par l'appli (`Updater`) pour savoir s'il y a une mise à jour |

Les notes de version complètes vivent dans [`CHANGELOG.md`](../CHANGELOG.md) ; chaque entrée renvoie au commit de la version.

---

## 1. Préparer la version (branche `main`)

1. Dans `app/build.gradle.kts`, augmente :
   - `versionCode` (entier, **toujours +1** — Android refuse d'installer un `versionCode` inférieur ou égal) ;
   - `versionName` (ex. `"1.8"`), c'est lui que l'appli compare pour proposer la mise à jour.
2. Si un modèle d'IA locale change, mets à jour `LocalAi.CATALOG` (changer un `id`/`url` propose le nouveau modèle aux utilisateurs). Si un modèle d'IA en ligne par défaut change (Gemini, Claude, OpenAI, Mistral), mets à jour `Prefs.DEFAULT_MODEL` ou `CloudAi.defaultModel`, et le tableau de la section IA du README.
3. Si une fonction est ajoutée ou modifiée, mets à jour `Features.kt` (guide dans l'appli) et la section « Ce que Daniel sait faire » du [README](../README.md).
4. Ajoute la nouvelle version en haut de [`CHANGELOG.md`](../CHANGELOG.md) (sections Ajouté / Amélioré / Corrigé) et le lien vers le commit de la version en bas du fichier.
5. Mets à jour le badge de version et le résumé « Notes de version » du README.

## 2. Compiler l'APK signé

Le même code donne deux éditions : `complet` (celle de la branche `updates`, décrite ici) et `play` (celle de Google Play).

```bash
# JDK 17, local.properties avec sdk.dir=…
./gradlew assembleCompletRelease
# → app/build/outputs/apk/complet/release/app-complet-release.apk

# Édition Google Play : un AAB, à envoyer dans la Play Console (jamais sur la branche updates)
./gradlew bundlePlayRelease
# → app/build/outputs/bundle/playRelease/app-play-release.aab
```

**Attention :** L'APK **doit être signé avec la clé de publication** `keystore/daniel.jks` (conservée hors du dépôt). Sans elle, Gradle signe avec la clé de debug et **la mise à jour échouera** chez tous les utilisateurs (« Application non installée »). Vérifie :

```bash
apksigner verify --print-certs app/build/outputs/apk/complet/release/app-complet-release.apk
```

Les mots de passe de signature **ne sont pas dans `build.gradle.kts`**. Gradle les lit dans `local.properties` (non suivi par git) :

```properties
daniel.storePassword=…
daniel.keyPassword=…
daniel.keyAlias=daniel   # facultatif, « daniel » par défaut
```

ou, à défaut, dans les variables d'environnement `DANIEL_STORE_PASSWORD` et `DANIEL_KEY_PASSWORD`. **Ne les commite jamais** (ni dans `build.gradle.kts`, ni dans un autre fichier suivi).

Teste l'APK sur un vrai téléphone, idéalement par-dessus la version précédente (mise à jour), pas seulement en installation neuve.

## 3. Publier sur la branche `updates`

```bash
git switch updates
cp app/build/outputs/apk/complet/release/app-complet-release.apk Daniel.apk
# édite latest.json (voir le format ci-dessous)
git add Daniel.apk latest.json
git commit -m "Daniel 1.8"
git push origin updates
git switch main
```

Dès le push, l'appli des utilisateurs voit la nouvelle version (« Rechercher une mise à jour », et vérification automatique).

### Format de `latest.json`

```json
{
  "version": "1.8",
  "versionCode": 9,
  "apk": "https://raw.githubusercontent.com/roginsquat290/daniel-voice/updates/Daniel.apk",
  "sizeMb": 77,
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

## 4. Taguer la version (branche `main`, facultatif)

Si l'hébergeur le permet, crée et pousse un tag pour la version :

```bash
git push origin main
git tag v1.8
git push origin v1.8
```

## Liste de contrôle

- [ ] `versionCode` +1 et `versionName` mis à jour
- [ ] `CHANGELOG.md`, README (badge, résumé, fonctions) et `Features.kt` à jour
- [ ] APK compilé et **signé avec la clé de publication**
- [ ] Mise à jour testée sur un téléphone par-dessus la version précédente
- [ ] `Daniel.apk` et `latest.json` (notes < 300 caractères) poussés sur `updates`
- [ ] Tag `vX.Y` créé et poussé (facultatif, si l'hébergeur le permet)
