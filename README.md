![Daniel](brand/daniel-illustration.png)

# Daniel – contrôle vocal d'Android

Application Android (Android 8 et plus) pour piloter tout le téléphone à la voix, en français.

## Installer
1. Téléchargez le fichier `.apk` de la [dernière version](https://github.com/roginsquat290/daniel-voice/releases/latest) sur le téléphone et ouvrez-le. Autorisez l'installation depuis cette source si Android le demande.
2. Ouvrez Daniel et suivez l'assistant (une étape à la fois) :
   micro → service d'accessibilité → IA intégrée (facultatif) → batterie → Démarrer.
3. Dites « Daniel, ouvre YouTube », ou touchez la bulle flottante pour parler.

Android 13+ : si le service d'accessibilité est grisé (« paramètre restreint »), ouvrez
Paramètres > Applications > Daniel > ⋮ > « Autoriser les paramètres restreints ».

## Comment ça marche
- `VoiceService` : écoute permanente (reconnaissance vocale d'Android), mot d'activation « Daniel », bulle flottante.
- `ControlService` : service d'accessibilité qui lit l'écran et agit (appuyer, défiler, écrire, retour, accueil…).
- `CommandProcessor` : commandes fixes en français, fonctionnent sans internet.
- `AiAgent` : demandes libres. Il voit l'écran et enchaîne les actions avec
  - l'IA intégrée (`LocalAi`, LiteRT-LM) : Qwen3 0.6B (≈ 330 Mo) ou Gemma 4 E2B (≈ 2,6 Go, 8 Go de RAM), téléchargée depuis l'appli ;
  - ou Gemini en ligne (clé gratuite Google AI Studio, facultative).
- Le catalogue de modèles est dans `LocalAi.CATALOG` : changer un `id`/`url` dans une nouvelle version propose la mise à jour.

## Compiler
```
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleRelease   # → app/build/outputs/apk/release/app-release.apk
```
Les mises à jour doivent être signées avec la même clé (`keystore/daniel.jks`, conservée hors du dépôt).
L'appli vérifie elle-même les nouvelles versions publiées dans les Releases de ce dépôt.

## Identité visuelle
Emblème, logos et illustration : dossier [`brand/`](brand/) (SVG et PNG). Police : Outfit (SIL Open Font License).
