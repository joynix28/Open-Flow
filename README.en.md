<div align="center">
  <img src="docs/images/icon.svg" width="112" alt="Open Flow icon">
  <h1>Open Flow</h1>
  <p><b>Speak. It's written.</b><br>Your voice becomes text, in any app.<br>Android, Windows, macOS and Linux. Open, free, no ads and no account.</p>
  <p>
    <a href="https://github.com/joynix28/joynixscribe/releases"><img src="https://img.shields.io/github/v/release/joynix28/joynixscribe?include_prereleases&label=version&color=C52F14" alt="Latest version"></a>
    <img src="https://img.shields.io/badge/Android-9%20to%2017-0E9A63" alt="Android 9 to 17">
    <img src="https://img.shields.io/badge/Windows%20%C2%B7%20macOS%20%C2%B7%20Linux-1E5FB0" alt="Windows, macOS, Linux">
  </p>
  <p><a href="https://github.com/joynix28/joynixscribe/releases"><b>Download</b></a> · <a href="#install">Install</a> · <a href="#engines">Engines</a> · <a href="#your-data">Your data</a> · <a href="README.md">Français</a></p>
</div>

<img src="docs/images/en/android.webp" alt="Open Flow on Android: home, engines, appearance, the dictation pad and languages">

Open Flow follows JoynixScribe. It installs over the old Android app and keeps your settings and keys.

## Dictate without opening anything

- **The bubble** floats above everything. Tap, speak, tap, and the text is written at the cursor. It stays small: no panel to close. Or hold it, like a walkie-talkie.
- **It does not show in your screenshots.** You see it, the picture does not (Android 12 and later, Windows, macOS).
- **The dictation pad** is a keyboard made for speaking: one big button, your punctuation, space, delete, undo. It works where bubbles are hidden, such as banking apps.
- **23 widgets**, two tiles and a notification with its three buttons.
- **On a computer**, one shortcut works in every program.

## The way you speak

- Say which **languages** you speak. With only one, the engine stops guessing. English words in the middle stay English.
- **Fix my mistakes** repairs conjugation, agreement and punctuation without changing your tone.
- **Styles**: faithful, email, notes, message, technical, or your own. One can apply by itself in a given app.
- **Write in another language**: speak yours, the text arrives translated.
- **A voice message** shared to Open Flow, or a file dropped on the window, becomes text.

<img src="docs/images/en/desktop.webp" alt="Open Flow on a computer: dictation, engines and history">

## Engines

Sort them by dragging the handle. The first one writes; if it is slow or refuses, the next takes over.

| Engine | Price | Key |
|---|---|---|
| **Groq** (Whisper) | Free, with limits | [Create](https://console.groq.com/keys) |
| **Google Gemini** | Free, with limits | [Create](https://aistudio.google.com/app/apikey) |
| Cloudflare Workers AI | Free every day, within its quota | [Create](https://dash.cloudflare.com/profile/api-tokens) |
| Microsoft Azure Speech | Free hours every month | [Create](https://portal.azure.com/#create/Microsoft.CognitiveServicesSpeechServices) |
| ElevenLabs, Speechmatics, Gladia | Free share | From the app |
| Deepgram, AssemblyAI | Starting credit | From the app |
| Mistral, OpenAI | Paid | From the app |
| **Hugging Face, Aperture Science** | Free | **None** |
| **The phone's own recognition** (Android 13+) | Free | **None** |
| **Whisper on the phone** (Android) | Free, offline | **None** |
| Your own OpenAI-compatible server | Yours | Optional |

Offers change: each service's own page is right. The app opens that page, and **Paste my key** puts the key with its engine.

## The system link (Android)

Optional. It lends Open Flow rights that Android keeps for debugging, through the [Phone](https://github.com/joynix28/yet-another-dialer) app, through [Shizuku](https://shizuku.rikka.app), or through Open Flow itself. It gives you:

- every permission at once, "restricted settings" included;
- writing in apps that refuse it;
- a shared microphone, to dictate while another app uses it;
- keyboard switching in one tap.

Two widgets tell whether it is active and bring it back when it is not. Dictation always stays off in a password.

## Install

Everything is on the [releases page](https://github.com/joynix28/joynixscribe/releases).

| Device | File |
|---|---|
| Android 12 to 17 | `android-12-17.apk` |
| Android 9 to 11 | `android-9-11.apk` |
| Android, if unsure | `android-universal.apk` |
| Windows | `windows-universal.exe`, or x64, x86, arm64 |
| Mac | `macos-universal.dmg`, or Apple Silicon, Intel |
| Linux | `.AppImage` or `.deb`, x64 and arm64 |

**Android** may grey out accessibility for an app installed by hand. Open Open Flow's app info, then ⋮, then *Allow restricted settings*.

**Windows and macOS** warn about an unknown publisher: the files carry no paid signature. On Windows, *More info*, then *Run anyway*. On a Mac, *Settings*, *Privacy & Security*, then *Open Anyway*.

## Your data

- Your voice goes to the engine you chose and to it alone, or to the next ones if it fails. With Whisper on the phone, it never leaves.
- Hugging Face and Aperture Science receive your voice without an account. Turn them off if you do not want that.
- Keys are encrypted on Android. On a computer they are in your account's settings folder.
- History stays on the device. No account, no analytics, no server of ours.

## Made with an AI, openly

I made Open Flow with [Claude](https://claude.com), Anthropic's AI, and I am not hiding it. It wrote the code; the ideas, the choices, the demands and the rants are mine.

For every version, a robot installs the app on two versions of Android, visits its screens, taps the bubble, types on the pad and compares screenshots. If something is still wrong, [tell me](https://github.com/joynix28/joynixscribe/issues).

And to those who come crying because there is AI in it: get stuffed.

## Build

Android: JDK 21 and the Android SDK, then `./gradlew :app:assembleUniversalRelease`. Computer: Rust and [Tauri](https://tauri.app), then `cargo tauri build` in `desktop/`. The texts of every language are in `tools/i18n`; `python3 tools/generate.py` puts them everywhere.

[NOTICE](NOTICE) credits other people's code.
