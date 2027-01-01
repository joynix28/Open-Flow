# Open Flow sur iPhone et iPad

[English](iphone.en.md) · [Retour](../README.md)

Je n'ai pas d'iPhone. Un robot ouvre l'application sur un iPhone simulé, mais personne ne l'avait encore essayée sur un vrai : **vos retours comptent**. [Écrivez-les ici](https://github.com/joynix28/Open-Flow/issues), avec votre modèle et votre version d'iOS.

## Ce qu'elle fait, et ne fait pas

- Vous parlez, le texte s'écrit et **se copie** : il reste à le coller. Apple interdit à une application d'écrire dans les autres ou de flotter au-dessus.
- La voix d'Apple écoute, sans clé. Les autres moteurs prennent le relais, et vous pouvez ajouter vos clés.
- « Dicter » s'ajoute au **bouton Action**, au **toucher au dos** de l'iPhone et à **Siri**, par l'application Raccourcis.

## Quelle façon choisir ?

| | L'application (IPA) | Le fichier web |
|---|---|---|
| À installer | AltStore ou SideStore | Rien |
| À renouveler | Tous les 7 jours, souvent tout seul | Jamais |
| Voix d'Apple, sans clé | Oui | Dans Safari seulement |
| Siri, bouton Action | Oui | Non |

## L'application, avec SideStore ou AltStore Classic

Il faut **iOS 16 ou plus récent** et un compte Apple gratuit. Un compte gratuit permet trois applications de ce genre à la fois, et chacune expire au bout de **7 jours** si elle n'est pas renouvelée.

1. Installez [SideStore](https://sidestore.io) ou [AltStore Classic](https://altstore.io), en suivant leur guide. Un ordinateur sert la première fois. Ensuite, SideStore renouvelle depuis l'iPhone ; AltStore demande que l'ordinateur soit allumé sur le même Wi-Fi.
2. Dans *Réglages*, *Général*, *VPN et gestion de l'appareil*, faites confiance à votre compte. Activez aussi *Réglages*, *Confidentialité et sécurité*, *Mode développeur*.
3. Dans SideStore ou AltStore, ouvrez *Sources*, touchez **+** et collez cette adresse :

   ```
   https://raw.githubusercontent.com/joynix28/Open-Flow/gh-pages/altstore.json
   ```

   Open Flow apparaît : touchez *Obtenir*. Les mises à jour arriveront au même endroit.
4. Autre chemin : téléchargez `iphone.ipa` sur la [page de la dernière version](https://github.com/joynix28/Open-Flow/releases/latest), puis *Mes apps*, **+**, et choisissez le fichier.
5. Avant sept jours, ouvrez SideStore ou AltStore et touchez *Renouveler tout*. Si l'application a expiré, renouvelez-la : rien n'est perdu. Ne la supprimez pas, vos réglages partiraient avec.

### Et la boutique européenne, AltStore PAL ?

Dans l'Union européenne, AltStore PAL installe des applications sans limite de durée. Mais il n'accepte que celles qu'Apple a contrôlées, envoyées depuis un compte développeur payant. Open Flow n'en a pas : prenez **AltStore Classic**, et non PAL.

## Le fichier web

1. Téléchargez `web.html` sur la [page de la dernière version](https://github.com/joynix28/Open-Flow/releases/latest).
2. Sur un ordinateur ou un téléphone Android, ouvrez-le dans Chrome ou Edge.
3. Sur iPhone, l'application Fichiers ne fait que le montrer. Il faut une adresse en https : placez le contenu de `web.zip` sur n'importe quel hébergement gratuit de pages, ouvrez l'adresse dans Safari, puis *Partager*, *Sur l'écran d'accueil*.

## Si ça coince

| Ce que vous voyez | À faire |
|---|---|
| « Développeur non approuvé » | Étape 2 |
| L'application ne s'ouvre plus | Les 7 jours sont passés : renouvelez-la |
| « Autorisez le micro » | *Réglages*, *Open Flow*, *Microphone* et *Reconnaissance vocale* |
| Rien ne s'écrit | *Moteurs*, puis vérifiez qu'« Apple » est le premier |

## Ce qu'il serait utile d'essayer

- [ ] L'application s'installe et s'ouvre.
- [ ] Le texte apparaît pendant que l'on parle, puis se colle ailleurs.
- [ ] Une dictée de plus d'une minute, avec des pauses.
- [ ] Des écouteurs Bluetooth.
- [ ] « Dicter » depuis le bouton Action ou Siri.
- [ ] Le thème sombre, et l'iPad.
