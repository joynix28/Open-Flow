# Nouveautés

## 4.1.1

- **Android** : l'application et l'atelier s'ouvrent sans attendre, même sur un téléphone lent. Seule l'animation choisie est préparée.
- **La liaison avec votre Téléphone** (Yet Another Dialer) se demande toute seule, à chaque ouverture, comme Protector. Il faut une version de Téléphone qui connaît Open Flow ; en attendant, Shizuku et le jumelage marchent toujours.
- **Le site** prend chaque fichier dans la version la plus récente qui le propose.

## 4.1.0

**L'atelier**, dans les réglages, avec le résultat toujours sous les yeux.
- **Huit animations** : encre, vagues qui montent avec la voix, lave, aurore, ondes, spirale, étincelles, ou rien qui bouge. La vitesse et l'ondulation se règlent, jusqu'à l'arrêt complet.
- **Huit formes** : rond, carré doux, goutte, hexagone, fleur, biscuit, losange, galet.
- **Toutes les couleurs**, avec leur code hexadécimal, et un bouton pour tirer une allure au hasard.
- Sur Android : plus de 1 400 symboles, des emoji ou votre image au milieu de la pastille, sa taille, celle du bouton et celle du clavier.
- Sur Android : **vos propres icônes sur l'écran d'accueil**, une pour chaque geste, et vos couleurs pour les widgets.
- Les mêmes animations d'Android 9 à Android 17, sur ordinateur, sur iPhone et sur le web.

**Sur ordinateur**
- **Maintenez le raccourci pour parler, lâchez pour écrire.** Ou un appui pour commencer, un pour finir. À vous de choisir.
- **Open Flow attend près de l'horloge**, prêt à écouter. Son icône rougit quand le micro est ouvert, et son menu allume la pastille, le raccourci ou le démarrage automatique.
- **La pastille vient pendant la dictée**, puis s'en va. Elle peut aussi rester.
- **Une notification** quand le texte est copié ou que quelque chose manque.
- **Une page Autorisations** pour le micro et l'écriture dans les autres logiciels. Sur Mac, le micro est maintenant bien demandé.
- Linux : des paquets **.rpm** pour Fedora et openSUSE, et une commande, `open-flow --dictate`, pour les bureaux Wayland.
- La fenêtre tient sur les petits écrans, et sa barre suit le thème.

**Le site** : https://joynix28.github.io/Open-Flow/ reconnaît votre appareil et propose la bonne version. La dictée en ligne est à côté.

**Le micro de la version web**
- Le guide demande l'autorisation dès le début, et la page la redemande si elle manque.
- Micro refusé, ou page ouverte depuis un fichier du téléphone : elle dit pourquoi, et propose d'enregistrer avec le téléphone. Le texte s'écrit ensuite normalement.
- Le fichier ouvert sur un ordinateur ne redemande plus le micro à chaque dictée.

## 4.0.0

JoynixScribe devient **Open Flow**. Tout est refait, sur Android, Windows, macOS et Linux, et il y a maintenant une version pour iPhone et une pour le web. L'application s'installe par-dessus l'ancienne et garde vos réglages et vos clés.

**Dicter sans clé ni compte**
- **La voix de Google**, comme dans un navigateur : par le moteur vocal du téléphone sur Android (13 et plus), par Chrome sur ordinateur. Celle de **Microsoft** par Edge, celle d'**Apple** sur iPhone. Le texte s'écrit pendant que vous parlez.
- **Cohere**, **Qwen3** et **Whisper** en ligne, sans clé non plus, et Whisper dans le téléphone.
- Plus de quinze moteurs en tout. Si l'un tarde ou refuse, le suivant prend le relais.

**Neuf clés par moteur**
- Collez-en plusieurs d'un coup : chacune est vérifiée, et elles se relaient quand l'une atteint sa limite. Sur toutes les plateformes.

**Android**
- **La pastille** écrit au curseur sans rien ouvrir, reste hors des captures, et revient si Android la ferme.
- **La liaison système se fait toute seule** : au lancement, au démarrage, après une mise à jour. Elle pose les autorisations, partage le micro, écrit là où c'est refusé, appuie sur Entrée. Shizuku ne sert qu'une fois.
- **Le pavé de dictée**, pour les applications bancaires et protégées.
- **27 widgets** peints en verre, avec une onde qui s'anime pendant l'écoute.
- La musique se met en pause pendant la dictée.

**Windows, macOS et Linux**
- La même interface et les mêmes moteurs, un raccourci clavier qui marche partout, et une pastille hors des captures (Windows et macOS).

**iPhone et web**
- Une application à installer avec AltStore ou SideStore, avec la voix d'Apple et un raccourci « Dicter » pour Siri et le bouton Action.
- Une version web qui s'installe sur l'écran d'accueil, et une autre en un seul fichier.

**Partout**
- Un bouton liquide où la couleur coule, et votre voix en couronne.
- Neuf langues : français, anglais, espagnol, portugais, allemand, russe, arabe, hindi, chinois.
- Styles, correction des fautes, plusieurs langues mêlées, traduction, réécriture, historique, et mises à jour dans l'application.

## 4.0.0-beta.5

**Liaison, sans rien faire**
- La liaison système se fait toute seule : au lancement, au démarrage du téléphone, après une mise à jour, et dès que Shizuku démarre. Les autorisations se posent en même temps. Plus de menu.
- Shizuku ne sert qu'une fois : la part système d'Open Flow reste ensuite, même si Shizuku s'arrête.
- Si Android ferme Open Flow, la liaison le rouvre. Un arrêt forcé reste un arrêt.
- Elle sait aussi écrire là où rien d'autre ne peut, et appuyer sur Entrée pour envoyer.

**La voix de Google, sans clé**
- Le moteur vocal du téléphone écoute pendant que vous parlez : le texte s'affiche au fil de la voix (Android 13 et plus).
- Deux moteurs de plus sans clé : Cohere Transcribe et Qwen3.

**Neuf clés par moteur**
- Elles se relaient quand l'une atteint sa limite. Collez-en plusieurs d'un coup : chacune est vérifiée.

**Plus beau**
- Un grand bouton liquide, avec votre voix en couronne. La couleur coule aussi dans la pastille.
- Tous les widgets sont repeints en verre : couleurs de l'application, opacité et arrondi au choix. Quatre de plus : grand bouton, tableau de bord, semaine, moteurs. L'onde s'anime pendant l'écoute.
- La musique se met en pause pendant la dictée.

## 4.0.0-beta.4

**Windows, macOS et Linux reçoivent tout ce qu'Android a gagné**
- Barre en goutte de verre qui suit la souris, lueurs du fond, teinte au choix, arrondi, taille du texte.
- Quatorze moteurs, rangés en tirant la poignée ou par vitesse mesurée ; « Coller ma clé » ; vos clés vérifiées ; modèles demandés au service.
- Styles, correction des fautes, plusieurs langues, mots mêlés, traduction, réécriture d'un texte.
- Un fichier son ou vidéo déposé dans la fenêtre devient du texte.
- Historique avec recherche, chiffres, vitesse des moteurs, recherche dans les réglages, guide que l'on peut revoir, arrêt après un silence.
- La pastille reste hors des captures et du partage d'écran (Windows et macOS).

**Android**
- **Pavé de dictée** : plus de lettres. Un grand bouton vivant, l'onde de votre voix derrière lui, votre ponctuation, espace, effacer, annuler la dictée, entrée, et le retour à votre clavier.
- **Vos clés** se voient d'abord, dans le guide comme dans les moteurs, chacune vérifiée.
- L'application Téléphone est reconnue à sa signature dès l'ouverture de la page, et l'on sait si sa version peut prêter sa liaison.

## 4.0.0-beta.2

**Android**
- **Barre en goutte de verre**, reprise de Yet Another Dialer : elle vient sous le doigt, le suit, s'étire et courbe ce qu'elle recouvre. Des lueurs colorées derrière les pages, des cartes translucides, une teinte au choix, l'arrondi et la taille du texte.
- **Clavier refait** : AZERTY, QWERTY, QWERTZ ou voix seule, accents en appui long, curseur sous la barre d'espace, touches en verre, pleines ou sans bord, hauteur et arrondi réglables, avec aperçu.
- **Pastille absente des captures** : Android la laisse hors de l'image, sans rien guetter ni faire clignoter (Android 12 et plus).
- **Écrire sans panneau** : la pastille reste petite, écoute, écrit au curseur, et ne demande plus rien à fermer.
- **Seize moteurs.** Nouveaux : Hugging Face (sans clé), Azure Speech, Speechmatics, Gladia, AssemblyAI. On les range en tirant la poignée, ou par vitesse mesurée. Le modèle se lit dans la liste, et les modèles récents sont demandés au service.
- **Coller ma clé** : un bouton, et la clé va d'elle-même au bon moteur.
- **Vos langues** : une ou plusieurs, mots étrangers mêlés, correction des fautes, traduction.
- **Liaison système** par l'application Téléphone, Shizuku ou Open Flow lui-même : micro partagé, écriture dans les applications qui la refusent, autorisations posées d'un coup. Deux widgets la vérifient et la refont.
- **Message vocal en texte** : partagez-le vers Open Flow. **Réécrire** : sélectionnez du texte n'importe où.
- Whisper local bien plus vif, et un modèle de 32 Mo.
- Notification avec trois boutons toujours visibles, historique avec recherche, chiffres, recherche dans les réglages, widgets avec aperçu, arrêt après un silence, guide en sept leçons que l'on peut revoir.

## 4.0.0-beta.1

JoynixScribe devient **Open Flow**. L'application s'installe par-dessus la 3.x : réglages, styles, dictionnaire et clés API sont repris.

**Corrigé**
- La pastille restait grande après « Annuler ». Sa taille découle maintenant de son état, et un essai automatique le vérifie à chaque version.
- Une dictée qui atteignait la durée maximale était perdue. Elle est maintenant transcrite.

**Nouveau**
- Application, pastille et clavier entièrement redessinés, avec verre liquide, sept palettes et animations à ressorts.
- Onze moteurs : Groq, Gemini, Mistral, Cloudflare, Deepgram, ElevenLabs, OpenAI, votre serveur, la reconnaissance du téléphone, Whisper sans Internet, Aperture Science.
- Relais entre moteurs : chacun son tour, sans attendre, ou course.
- 21 widgets, 2 tuiles, et une notification qui montre ou cache la pastille.
- Micros Bluetooth, USB et filaires, avec choix du préféré.
- Liaison système par Shizuku, ou sans Shizuku.
- Pastille absente des captures d'écran, pastille renforcée, démarrage avec le téléphone, administrateur.
- Mises à jour depuis l'application.
