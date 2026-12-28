# Choisir une IA

Daniel marche sans intelligence artificielle (IA). En ajouter une lui permet de comprendre les demandes libres. Aucune IA payante n'est nécessaire.

- [Ce qui change avec une IA](#ce-qui-change-avec-une-ia)
- [Laquelle choisir](#laquelle-choisir)
- [Obtenir une clé Gemini gratuite](#obtenir-une-clé-gemini-gratuite)
- [Installer l'IA du téléphone](#installer-lia-du-téléphone)
- [Ajouter une IA payante](#ajouter-une-ia-payante)
- [Ce qui est envoyé, et ce qui ne l'est pas](#ce-qui-est-envoyé-et-ce-qui-ne-lest-pas)
- [Avoir plusieurs IA](#avoir-plusieurs-ia)

## Ce qui change avec une IA

Sans IA, Daniel sait déjà :

- ouvrir une appli, chercher dedans, appeler, envoyer un SMS, régler le téléphone
- lire un texte à voix haute, traduire une photo, scanner en PDF
- dire d'où vient un numéro, et donner une réponse de secours aux [questions les plus posées](COMMANDES.md#questions-fréquentes) sur un téléphone
- vérifier un message, dépanner, analyser la santé du téléphone
- suivre tes règles « Quand… alors… » et refaire une tâche que tu lui as montrée
- te montrer une cinquantaine de gestes courants, et ceux qu'il t'a déjà montrés

Avec une IA, il sait aussi :

- répondre à toutes tes questions, posées avec tes mots
- expliquer un courrier
- décrire une photo et chercher un objet dans la pièce
- trouver le chemin d'un geste plus rare, puis te montrer où toucher
- mener une tâche compliquée du début à la fin

## Laquelle choisir

| | Gemini | IA du téléphone | IA payante |
|---|---|---|---|
| Prix | Gratuit | Gratuit | À l'usage |
| Internet | Oui | Non | Oui |
| Vitesse | Rapide | Dépend du téléphone | Rapide |
| Pour qui | Le meilleur choix pour commencer | Garder ce qui est privé sur le téléphone | Plus de précision, ou en renfort |

Le mieux est d'avoir les deux gratuites : Gemini pour la vitesse, l'IA du téléphone pour ce qui est privé.

## Obtenir une clé Gemini gratuite

Gemini est l'IA de Google. Pour que Daniel s'en serve, il lui faut une « clé » : une longue suite de lettres et de chiffres, gratuite et sans carte bancaire. Il faut un compte Google et avoir 18 ans ou plus.

Dans Daniel, ouvre **Paramètres** > **Intelligence artificielle** et touche **Obtenir ma clé Gemini gratuite**. Puis :

1. Touche **Ouvrir Google AI Studio**, ou va sur [aistudio.google.com/apikey](https://aistudio.google.com/apikey).
2. Connecte-toi avec ton compte Google. La première fois, accepte les conditions d'utilisation.
3. Touche « Create API key » (« Créer une clé API »). Si on te demande un projet, garde celui qui est proposé.
4. Copie la clé entière avec l'icône de copie.
5. Reviens dans Daniel : il te propose la clé copiée. Sinon, touche **Coller ma clé**.
6. Daniel la vérifie auprès de Google. Quand tu lis « Clé valide », c'est fini.

<p align="center"><img src="images/ecrans/cle-gemini.png" width="320" alt="Le guide de la clé Gemini dans Daniel, avec les six étapes et le bouton Coller ma clé."></p>

Garde ta clé pour toi. Elle reste sur ton téléphone et n'est envoyée qu'à Google. Si quelqu'un d'autre l'a vue, supprime-la dans Google AI Studio et crées-en une autre.

L'offre gratuite a une limite d'utilisation pour chaque modèle de Gemini. Quand elle est atteinte, Daniel passe à un second modèle, gratuit lui aussi. S'il est épuisé à son tour, il te le dit : la limite se remet à zéro, en général le lendemain.

## Installer l'IA du téléphone

Elle marche sans internet : rien ne sort du téléphone. Elle est plus lente que Gemini. Dans **Paramètres** > **Intelligence artificielle**, Daniel te propose celle qui convient à ton téléphone :

- **Qwen3 0.6B**, environ 330 Mo, pour la plupart des téléphones
- **Gemma 4 E2B**, environ 2,6 Go, pour les téléphones récents qui ont 8 Go de mémoire. Elle comprend aussi les images

Il faut un téléphone 64 bits, comme presque tous les modèles récents. Télécharge-la de préférence en Wi-Fi.

## Ajouter une IA payante

C'est facultatif. Daniel accepte Claude, ChatGPT et Mistral, avec une clé créée chez eux :

- Claude : [console.anthropic.com](https://console.anthropic.com/settings/keys)
- ChatGPT : [platform.openai.com](https://platform.openai.com/api-keys)
- Mistral : [console.mistral.ai](https://console.mistral.ai/api-keys)

Tu paies ce que tu utilises, directement au fournisseur. Un abonnement Claude Pro ou ChatGPT Plus ne marche pas ici : il faut une clé.

## Ce qui est envoyé, et ce qui ne l'est pas

<p align="center"><img src="images/ia.png" width="100%" alt="Daniel connaît la phrase : il le fait tout de suite, sans IA. Banque, santé, mots de passe : l'IA du téléphone, ou rien ne part. Tout le reste : l'IA que tu as choisie."></p>

Une IA en ligne reçoit ce qu'il lui faut pour ta demande :

- une question, où Daniel cache le numéro de téléphone d'une personne
- une photo à décrire, le texte d'un courrier ou d'une traduction
- pour « montre-moi comment », ta demande, le nom des boutons, des titres et des personnes à l'écran, et le nom de tes applications. Le texte de tes messages n'y est pas. Une seule demande suffit en général pour tout le chemin, et rien ne part pour les gestes courants que Daniel connaît d'avance
- pendant une tâche ou une mission, le texte et l'image de l'écran à chaque étape, avec le nom de tes applications

« montre-moi comment » n'envoie une image de l'écran que si les boutons n'ont pas de nom. Ces images peuvent être coupées dans **Paramètres** > **Confidentialité et sécurité**.

Pour te répondre plus vite, Daniel envoie une demande « montre-moi comment » dès que ta phrase semble finie. Pour elle, et pour tes questions sur ton téléphone, si l'IA tarde, il interroge aussi la suivante dans l'ordre que tu as choisi : d'abord le second modèle de Gemini, puis ton IA payante si tu en as une.

Daniel repère ce qui est privé : applis de banque et de santé, champs de mot de passe, numéros de carte et d'IBAN, mots comme « code secret » ou « virement ». Il le confie à l'IA du téléphone, ou s'arrête. Pour un courrier, il te demande d'abord. Tu peux ajouter tes propres mots dans **À protéger aussi**.

Cette protection peut se tromper. Avant de montrer un papier privé, demande-toi si tu acceptes de l'envoyer. Le détail complet est dans la [politique de confidentialité](CONFIDENTIALITE.md).

En France et dans l'Union européenne, Google n'utilise pas tes échanges avec l'offre gratuite pour améliorer ses produits. Ailleurs, il peut le faire, et des personnes peuvent les relire.

## Avoir plusieurs IA

Dès que tu en as deux, Daniel te laisse choisir dans **Laquelle utiliser ?** :

- **Automatique (conseillé)** : ce qui est privé reste sur le téléphone, le reste va vers Gemini. S'il ne répond pas, une autre IA prend le relais.
- **IA du téléphone seulement** : rien ne part sur internet, mais c'est plus lent.
- **Gemini seulement** : l'IA du téléphone ne sert que pour ce qui est privé, ou si Gemini ne répond pas.
- **IA payante d'abord** : puis Gemini, puis l'IA du téléphone.

**Réglages avancés** permet de choisir une IA différente pour chaque usage : l'écran, la caméra, le scan et les questions.
