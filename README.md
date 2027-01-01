<div align="center">
  <img src="docs/images/icon.svg" width="112" alt="Icône d'Open Flow">
  <h1>Open Flow</h1>
  <p><b>Parlez, c'est écrit.</b><br>Votre voix devient du texte, dans n'importe quelle application.<br>Android, Windows, macOS et Linux. Libre, gratuit, sans publicité et sans compte.</p>
  <p>
    <a href="https://github.com/joynix28/joynixscribe/releases"><img src="https://img.shields.io/github/v/release/joynix28/joynixscribe?include_prereleases&label=version&color=C52F14" alt="Dernière version"></a>
    <img src="https://img.shields.io/badge/Android-9%20%C3%A0%2017-0E9A63" alt="Android 9 à 17">
    <img src="https://img.shields.io/badge/Windows%20%C2%B7%20macOS%20%C2%B7%20Linux-1E5FB0" alt="Windows, macOS, Linux">
  </p>
  <p><a href="https://github.com/joynix28/joynixscribe/releases"><b>Télécharger</b></a> · <a href="#installer">Installer</a> · <a href="#les-moteurs">Les moteurs</a> · <a href="#vos-données">Vos données</a> · <a href="README.en.md">English</a></p>
</div>

<img src="docs/images/fr/android.webp" alt="Open Flow sur Android : l'accueil, les moteurs, l'apparence, le pavé de dictée et les langues">

Open Flow est la suite de JoynixScribe. Il s'installe par-dessus l'ancienne application Android et garde vos réglages et vos clés.

## Dicter sans rien ouvrir

- **La pastille** flotte au-dessus de tout. Un toucher, vous parlez, un toucher, et le texte s'écrit au curseur. Elle reste petite : aucun panneau à fermer. Ou bien maintenez-la, comme un talkie-walkie.
- **Elle n'apparaît pas sur vos captures d'écran.** Vous la voyez, l'image non (Android 12 et plus, Windows, macOS).
- **Le pavé de dictée** est un clavier fait pour parler : un grand bouton, votre ponctuation, espace, effacer, annuler la dictée. Il marche là où les pastilles sont masquées, comme les applications bancaires.
- **23 widgets**, deux tuiles et une notification avec ses trois boutons.
- **Sur ordinateur**, un raccourci clavier marche dans tous les logiciels.

## Votre façon de parler

- Dites quelles **langues** vous parlez. Une seule, et le moteur ne devine plus. Des mots anglais au milieu restent en anglais.
- **Corriger mes fautes** répare conjugaisons, accords et ponctuation, sans changer votre ton.
- **Des styles** : dictée fidèle, e-mail, notes, message, technique, ou le vôtre. L'un peut s'appliquer seul dans une application donnée.
- **Écrire dans une autre langue** : parlez dans la vôtre, le texte arrive traduit.
- **Un message vocal** partagé vers Open Flow, ou un fichier déposé dans la fenêtre, devient du texte.

<img src="docs/images/fr/ordinateur.webp" alt="Open Flow sur ordinateur : la dictée, les moteurs et l'historique">

## Les moteurs

Rangez-les en tirant la poignée. Le premier écrit ; s'il tarde ou refuse, le suivant prend le relais.

| Moteur | Prix | Clé |
|---|---|---|
| **Groq** (Whisper) | Gratuit, avec des limites | [Créer](https://console.groq.com/keys) |
| **Google Gemini** | Gratuit, avec des limites | [Créer](https://aistudio.google.com/app/apikey) |
| Cloudflare Workers AI | Gratuit chaque jour, dans son quota | [Créer](https://dash.cloudflare.com/profile/api-tokens) |
| Microsoft Azure Speech | Heures gratuites chaque mois | [Créer](https://portal.azure.com/#create/Microsoft.CognitiveServicesSpeechServices) |
| ElevenLabs, Speechmatics, Gladia | Part gratuite | Depuis l'application |
| Deepgram, AssemblyAI | Crédit offert | Depuis l'application |
| Mistral, OpenAI | Payant | Depuis l'application |
| **Hugging Face, Aperture Science** | Gratuit | **Aucune** |
| **La reconnaissance du téléphone** (Android 13+) | Gratuit | **Aucune** |
| **Whisper dans le téléphone** (Android) | Gratuit, sans Internet | **Aucune** |
| Votre serveur, compatible OpenAI | À vous | Facultative |

Les offres changent : la page de chaque service fait foi. L'application ouvre la bonne page, et **Coller ma clé** range la clé chez son moteur.

## La liaison système (Android)

Facultative. Elle prête à Open Flow des droits qu'Android garde pour le débogage, par l'application [Téléphone](https://github.com/joynix28/yet-another-dialer), par [Shizuku](https://shizuku.rikka.app), ou par Open Flow lui-même. On y gagne :

- toutes les autorisations d'un coup, « paramètres restreints » compris ;
- l'écriture dans les applications qui la refusent ;
- le micro partagé, pour dicter pendant qu'une autre application l'utilise ;
- le clavier qui change d'un toucher.

Deux widgets disent si elle est active, et la refont sinon. La dictée reste toujours coupée dans un mot de passe.

## Installer

Tout est sur la [page des versions](https://github.com/joynix28/joynixscribe/releases).

| Appareil | Fichier |
|---|---|
| Android 12 à 17 | `android-12-17.apk` |
| Android 9 à 11 | `android-9-11.apk` |
| Android, dans le doute | `android-universal.apk` |
| Windows | `windows-universal.exe`, ou x64, x86, arm64 |
| Mac | `macos-universal.dmg`, ou Apple Silicon, Intel |
| Linux | `.AppImage` ou `.deb`, x64 et arm64 |

**Android** peut griser l'accessibilité d'une application installée à la main. Ouvrez les informations d'Open Flow, puis ⋮, puis *Autoriser les paramètres restreints*.

**Windows et macOS** préviennent que l'éditeur est inconnu : les fichiers ne portent pas de signature payante. Sous Windows, *Informations complémentaires*, puis *Exécuter quand même*. Sur Mac, *Réglages*, *Confidentialité et sécurité*, puis *Ouvrir quand même*.

## Vos données

- Votre voix va au moteur que vous avez choisi, et à lui seul, ou aux suivants s'il échoue. Avec Whisper dans le téléphone, elle ne sort pas.
- Hugging Face et Aperture Science reçoivent votre voix sans compte. Coupez-les si vous ne le voulez pas.
- Les clés sont chiffrées sur Android. Sur ordinateur, elles sont dans le dossier de réglages de votre compte.
- L'historique reste sur l'appareil. Ni compte, ni mesure d'audience, ni serveur à nous.

## Fait avec une IA, et assumé

J'ai fait Open Flow avec [Claude](https://claude.com), l'IA d'Anthropic, et je ne m'en cache pas. Elle a écrit le code ; les idées, les choix, les exigences et les coups de gueule sont de moi.

À chaque version, un robot installe l'application sur deux Android, en visite les écrans, touche la pastille, tape au pavé et compare les captures. Si quelque chose cloche quand même, [dites-le-moi](https://github.com/joynix28/joynixscribe/issues).

Et ceux qui viennent pleurer parce qu'il y a de l'IA dedans, je les emmerde.

## Compiler

Android : JDK 21 et le SDK Android, puis `./gradlew :app:assembleUniversalRelease`. Ordinateur : Rust et [Tauri](https://tauri.app), puis `cargo tauri build` dans `desktop/`. Les textes de toutes les langues sont dans `tools/i18n` ; `python3 tools/generate.py` les range partout.

[NOTICE](NOTICE) cite le code d'autrui.
