# Open Flow on iPhone and iPad

[Français](iphone.md) · [Back](../README.en.md)

I don't own an iPhone. A robot opens the app on a simulated one, but nobody had tried it on a real device yet: **your feedback matters**. [Write it here](https://github.com/joynix28/Open-Flow/issues), with your model and iOS version.

## What it does, and doesn't

- You speak, the text is written and **copied**: all that's left is to paste it. Apple doesn't let an app write inside others or float above them.
- Apple's voice listens, without a key. The other engines take over if needed, and you can add your keys.
- "Dictate" can go on the **Action button**, **Back Tap** and **Siri**, through the Shortcuts app.

## Which way to choose?

| | The app (IPA) | The web file |
|---|---|---|
| To install | AltStore or SideStore | Nothing |
| To renew | Every 7 days, often by itself | Never |
| Apple's voice, no key | Yes | In Safari only |
| Siri, Action button | Yes | No |

## The app, with SideStore or AltStore Classic

You need **iOS 16 or later** and a free Apple Account. A free account allows three apps of this kind at a time, and each expires after **7 days** unless renewed.

1. Install [SideStore](https://sidestore.io) or [AltStore Classic](https://altstore.io), following their guide. A computer is needed the first time. After that, SideStore renews from the iPhone; AltStore needs the computer on, on the same Wi-Fi.
2. In *Settings*, *General*, *VPN & Device Management*, trust your account. Also turn on *Settings*, *Privacy & Security*, *Developer Mode*.
3. In SideStore or AltStore, open *Sources*, tap **+** and paste this address:

   ```
   https://raw.githubusercontent.com/joynix28/Open-Flow/gh-pages/altstore.json
   ```

   Open Flow appears: tap *Get*. Updates will arrive in the same place.
4. Another way: download `iphone.ipa` from the [latest release page](https://github.com/joynix28/Open-Flow/releases/latest), then *My Apps*, **+**, and pick the file.
5. Before seven days are up, open SideStore or AltStore and tap *Refresh All*. If the app has expired, refresh it: nothing is lost. Don't delete it, or your settings go with it.

### What about the European store, AltStore PAL?

In the European Union, AltStore PAL installs apps with no time limit. But it only accepts apps Apple has checked, sent from a paid developer account. Open Flow has none: take **AltStore Classic**, not PAL.

## The web file

1. Download `web.html` from the [latest release page](https://github.com/joynix28/Open-Flow/releases/latest).
2. On a computer or an Android phone, open it in Chrome or Edge.
3. On iPhone, the Files app only previews it. It needs an https address: put the contents of `web.zip` on any free page host, open the address in Safari, then *Share*, *Add to Home Screen*.

## If it gets stuck

| What you see | What to do |
|---|---|
| "Untrusted developer" | Step 2 |
| The app no longer opens | The 7 days are over: refresh it |
| "Allow the microphone" | *Settings*, *Open Flow*, *Microphone* and *Speech Recognition* |
| Nothing is written | *Engines*, then check "Apple" comes first |

## What would be useful to try

- [ ] The app installs and opens.
- [ ] Text appears while you speak, then pastes elsewhere.
- [ ] A dictation longer than a minute, with pauses.
- [ ] Bluetooth earphones.
- [ ] "Dictate" from the Action button or Siri.
- [ ] Dark theme, and iPad.
