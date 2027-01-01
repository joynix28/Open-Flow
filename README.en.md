<div align="center">
  <h1><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/en/ouverture-nuit.webp"><img src="docs/images/en/ouverture.webp" width="760" alt="Open Flow: speak, it's written."></picture></h1>
  <p><b>Your voice becomes text, in any app.</b><br>Android, Windows, macOS, Linux, iPhone and web. Open source, free, no ads, no account, no key needed.</p>
  <p>
    <a href="https://github.com/joynix28/Open-Flow/releases/latest"><img src="https://img.shields.io/github/v/release/joynix28/Open-Flow?label=version&color=F2452F" alt="Latest version"></a>
    <a href="https://github.com/joynix28/Open-Flow/releases"><img src="https://img.shields.io/github/downloads/joynix28/Open-Flow/total?label=downloads&color=C52F14" alt="Downloads"></a>
    <a href="https://hits.sh/github.com/joynix28/Open-Flow/"><img src="https://hits.sh/github.com/joynix28/Open-Flow.svg?label=views&color=8E1246" alt="Views"></a>
    <img src="https://img.shields.io/badge/languages-9-8B2FA8" alt="Nine languages">
    <img src="https://img.shields.io/badge/Android-9%20to%2017-0E9A63" alt="Android 9 to 17">
    <img src="https://img.shields.io/badge/Windows%20%C2%B7%20macOS%20%C2%B7%20Linux%20%C2%B7%20iPhone-1E5FB0" alt="Windows, macOS, Linux and iPhone">
  </p>
  <p><a href="https://joynix28.github.io/Open-Flow/"><b>The website, with the right version for your device</b></a> · <a href="https://joynix28.github.io/Open-Flow/app/"><b>Dictate in the browser</b></a> · <a href="https://github.com/joynix28/Open-Flow/releases/latest"><b>Download</b></a> · <a href="#install">Install</a> · <a href="#engines">Engines</a> · <a href="docs/iphone.en.md">iPhone</a> · <a href="#your-data">Your data</a> · <a href="README.md">Français</a></p>
</div>

<img src="docs/images/en/android.webp" alt="Open Flow on Android: dictation, the studio, the big button and the engines">

Open Flow is the successor to JoynixScribe. It installs over the old Android app and keeps your settings and keys.

## Open it, speak

Nothing to create, nothing to pay. From the first launch, Open Flow uses the speech recognition your device already has, the way a website does:

| Where | Who listens |
|---|---|
| Android 13 and later | The phone's own, usually **Google** |
| Windows, macOS, Linux | **Google** through Chrome, or **Microsoft** through Edge |
| iPhone and iPad | **Apple** |
| Elsewhere, or if it doesn't answer | **Cohere**, **Qwen3** and **Whisper**, online and keyless |

The text appears as you speak. With a free Groq key, it often arrives in under a second.

## Dictate without opening anything

- **The bubble** floats above everything. Tap, speak, tap, and the text is written at the cursor. No panel to close. Or hold it, like a walkie-talkie.
- **It stays out of your screenshots.** You see it, the picture doesn't (Android 12 and later, Windows, macOS).
- **The dictation pad** is a keyboard made for speaking: one big button, your punctuation, space, delete, undo dictation. It works where bubbles are hidden, such as banking apps.
- **On a computer**, hold the shortcut to talk and let go to write, in every program. Or press once to start, once to finish. Open Flow waits next to the clock, and its icon turns red while it listens.
- **The music goes quiet** while you speak, then resumes.

<img src="docs/images/en/widgets.webp" alt="Widgets and their look, appearance, languages, and the dictation pad">

**27 glass widgets**, in the app's colours or your wallpaper's: a big button, a dashboard, your week in bars, your engines by speed. A wave moves while it listens. Opacity and roundness are yours to set. Plus two tiles and a notification with three buttons.

## Made yours

**The studio** sets everything you see, with the result in front of you: eight animations, eight shapes, the speed, any colour with its hex code. On Android, also choose from more than 1,400 symbols, an emoji or your own picture, and put your own icons on the home screen, one per action. [Try it on the website](https://joynix28.github.io/Open-Flow/).

## The way you speak

- Say which **languages** you speak. Just one, and the engine stops guessing. English words in the middle stay in English.
- **Fix my mistakes** repairs grammar and punctuation without changing your tone.
- **Styles**: faithful dictation, email, notes, message, technical, or your own. One can apply by itself in a given app.
- **Write in another language**: speak yours, the text arrives translated.
- **A voice message** shared to Open Flow, or a file dropped in the window, becomes text.

Fixing, translating and styles need a key, free from Groq, Gemini or Cloudflare.

<img src="docs/images/en/desktop.webp" alt="Open Flow on a computer: live dictation and the studio">

## Engines

Sort them by dragging the handle, or by measured speed. The first one writes; if it is slow or refuses, the next takes over.

| Engine | Price | Key |
|---|---|---|
| **Google, Microsoft or Apple**, through your device | Free | None |
| **Cohere, Qwen3, Whisper** on Hugging Face | Free, sometimes busy | None |
| **Whisper on the phone** (Android) | Free, unlimited, offline | None |
| **Groq** | Free, with limits | [Create](https://console.groq.com/keys) |
| **Google Gemini** | Free, with limits | [Create](https://aistudio.google.com/app/apikey) |
| Cloudflare Workers AI | Free every day, within its quota | [Create](https://dash.cloudflare.com/profile/api-tokens) |
| Microsoft Azure Speech | Free hours every month | [Create](https://portal.azure.com/#create/Microsoft.CognitiveServicesSpeechServices) |
| ElevenLabs, Speechmatics, Gladia | Free share | From the app |
| Deepgram, AssemblyAI | Starting credit | From the app |
| Mistral, OpenAI | Paid | From the app |
| Your own OpenAI-compatible server | Yours | Optional |

**Up to nine keys per engine.** Paste several at once, one per line: each is checked and goes to the right engine from how it starts. When one reaches its limit, the next carries on.

## The system link, on Android

Optional, and automatic. These are rights Android keeps for debugging. With [Yet Another Dialer](https://github.com/joynix28/yet-another-dialer) 1.13.6 or later, Open Flow connects to it by itself, without a tap. Otherwise, [Shizuku](https://shizuku.rikka.app) lends them to Open Flow just once; Open Flow then stays connected even if Shizuku stops. Without Shizuku, Open Flow pairs with the phone by itself (Android 11 and later).

- All permissions are granted at once, Xiaomi's autostart included.
- Text is written where accessibility and the keyboard could not, and can be sent on its own: Open Flow presses Enter.
- The microphone is shared, so you can dictate while another app uses it.
- If Android closes Open Flow, the bubble comes back. A force stop stays a stop.

Dictation always stays off in a password.

## Install

[The website](https://joynix28.github.io/Open-Flow/) recognises your device and offers the right version. Everything is also on the [latest release page](https://github.com/joynix28/Open-Flow/releases/latest). After that, Open Flow updates from inside the app, on Android and computers.

| Device | File |
|---|---|
| Android 12 to 17 | `android-12-17.apk` |
| Android 9 to 11 | `android-9-11.apk` |
| Android, if unsure | `android-universal.apk` |
| Windows | `windows-universal.exe`, or x64, x86, arm64 |
| Mac | `macos-universal.dmg`, or Apple Silicon, Intel |
| Linux | `.AppImage` anywhere, `.deb` (Debian, Ubuntu) or `.rpm` (Fedora, openSUSE), x64 and arm64 |
| iPhone and iPad, iOS 16 and later | `iphone.ipa`, with [the guide](docs/iphone.en.md) |
| A browser | [The online version](https://joynix28.github.io/Open-Flow/app/), to add to your home screen. Or `web.html`, a single file |

**Android** may grey out accessibility for a manually installed app. Open Open Flow's app info, then ⋮, then *Allow restricted settings*.

**Windows and macOS** warn about an unknown publisher: the files carry no paid signature. On Windows, *More info*, then *Run anyway*. On a Mac, *Settings*, *Privacy & Security*, then *Open Anyway*.

**iPhone**: Apple doesn't let an app write inside others. The text is copied, ready to paste.

## Your data

- Your voice goes to the engine you chose, or to the next ones if it fails. With Whisper on the phone, it never leaves.
- Google's, Microsoft's or Apple's recognition usually sends your voice to them, as on any website. Hugging Face and Aperture Science receive it too, without an account. Turn off the ones you don't want.
- Keys are encrypted on Android. On a computer they sit in your account's settings folder; on the web, in your browser.
- History stays on the device. No account, no analytics, no server of ours.

## Made with an AI, openly

I made Open Flow with [Claude](https://claude.com), Anthropic's AI, and I don't hide it. It wrote the code; the ideas, choices, demands and outbursts are mine.

For every version, a robot installs the app on two Androids, visits its screens, taps the bubble, types on the pad and compares screenshots. Another one opens the iPhone app. If something is still wrong, [tell me](https://github.com/joynix28/Open-Flow/issues).

And to those who come crying because there's AI in it: screw them.

## Build

<details>
<summary><b>Android, computers, iPhone and web</b></summary>

- **Android**: JDK 21 and the Android SDK, then `./gradlew :app:assembleUniversalRelease`.
- **Computers**: Rust and [Tauri](https://tauri.app), then `cargo tauri build` in `desktop/`.
- **Web**: `python3 tools/web.py <folder>` builds the site and the single file.
- **iPhone**: a Mac, Xcode and [XcodeGen](https://github.com/yonaskolb/XcodeGen); the steps are in `.github/workflows/web.yml`.

The texts of all nine languages are in `tools/i18n`; `python3 tools/generate.py` puts them everywhere.

</details>

[NOTICE](NOTICE) credits other people's code.
