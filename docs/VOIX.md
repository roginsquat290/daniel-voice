# Les voix naturelles

Dix voix, cinq d'homme et cinq de femme, en français et en anglais. Ce sont des **voix de synthèse** : aucune personne ne parle, et les prénoms sont inventés par Guidâge.

## D'où elles viennent

| | |
|---|---|
| Modèle | [Supertonic 3](https://huggingface.co/Supertone/supertonic-3), de Supertone Inc. |
| Licence du modèle | [BigScience Open RAIL-M](licences/OpenRAIL-M.txt) |
| Nombres de 8 bits | [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), archive [`sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2`](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), empreinte SHA-256 `82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427` |
| Changements | Aucun, sauf le nom des fichiers. Les empreintes des six fichiers utilisés sont les mêmes que dans cette archive (comparées le 2 janvier 2027) |
| Calcul | [ONNX Runtime](https://github.com/microsoft/onnxruntime), de Microsoft, licence MIT |
| Fichiers | branche [`voix`](https://github.com/roginsquat290/guidage/tree/voix) de ce dépôt, 124 Mo |

## Conditions d'utilisation

En installant ces voix, tu acceptes les conditions d'usage de leur licence (annexe A, en anglais). En résumé, il est interdit de s'en servir pour :

- enfreindre la loi, ou nuire à quelqu'un, en particulier à un enfant ou à une personne fragile ;
- tromper : répandre de fausses informations pour nuire, se faire passer pour quelqu'un sans son accord, ou cacher que la voix vient d'une machine ;
- diffamer, harceler, ou discriminer ;
- diffuser des informations personnelles qui peuvent nuire à quelqu'un ;
- donner un avis médical, ou décider à la place d'une personne de ses droits.

Seul [le texte de la licence](licences/OpenRAIL-M.txt) fait foi.

## Comment elles marchent

- `VoicePack` télécharge les deux fichiers, compare chaque élément à son empreinte SHA-256, puis le range dans la mémoire privée de Guidâge. Un fichier modifié est refusé.
- `NaturalVoice` découpe le texte en phrases et calcule chacune pendant que l'on entend la précédente. Le modèle quitte la mémoire après trois minutes de silence.
- Elles sont proposées à partir de 3 Go de mémoire et d'un processeur de 64 bits. Dès les deux premières phrases, Guidâge mesure le temps de calcul : s'il dépasse la durée de la voix, il garde celle du téléphone.
- Si elles arrêtent l'application deux fois de suite, la voix du téléphone reprend.

Mesures sur un ordinateur (deux cœurs, 2,3 GHz) : 0,2 à 0,3 seconde de calcul pour une seconde de voix, 0,4 seconde de chargement, et jusqu'à 470 Mo de mémoire pour tout le programme d'essai. **Aucune mesure sur un vrai téléphone à ce jour.**

Pour essayer les vraies voix sur un ordinateur, ouvre les deux fichiers dans un même dossier, puis :

`./gradlew -Pvoix=/le/dossier -PvoixMoteur=/dossier/de/libonnxruntime.so :app:testCompletDebugUnitTest --tests '*NaturalVoiceTest'`

## In short

Ten computer-made voices, in French and English. The model is [Supertonic 3](https://huggingface.co/Supertone/supertonic-3) by Supertone Inc., under the [BigScience Open RAIL-M licence](licences/OpenRAIL-M.txt): by installing it, you agree to its use restrictions (Attachment A). In particular, do not use it to break the law, harm, deceive, impersonate, harass or discriminate, or to hide that the voice is machine-made. Everything runs on your phone, and nothing that is read leaves it.
