#!/usr/bin/env python3
"""Écrit la source AltStore et SideStore : l'application s'ajoute et se met à jour depuis une adresse. Usage : altstore.py <version> <ipa> <sortie>"""
import datetime, json, os, re, sys
version, ipa, out = sys.argv[1:]
notes = re.search(rf"^## {re.escape(version)}\n(.*?)(?=^## |\Z)", open("CHANGELOG.md", encoding="utf-8").read(), re.S | re.M)
raw = "https://raw.githubusercontent.com/joynix28/Open-Flow"
json.dump({
    "name": "Open Flow", "identifier": "com.botillon.openflow.source", "subtitle": "Parlez, c'est écrit.", "website": "https://github.com/joynix28/Open-Flow", "iconURL": f"{raw}/gh-pages/icon-512.png", "tintColor": "F2452F",
    "apps": [{
        "name": "Open Flow", "bundleIdentifier": "com.botillon.openflow", "developerName": "joynix28", "subtitle": "Parlez, c'est écrit.", "category": "utilities", "tintColor": "F2452F", "iconURL": f"{raw}/gh-pages/icon-512.png",
        "localizedDescription": "Votre voix devient du texte, prêt à coller. Libre, gratuit, sans publicité, sans compte et sans clé.\n\nYour voice becomes text, ready to paste. Free and open source, no ads, no account, no key needed.",
        "versions": [{"version": version, "date": datetime.date.today().isoformat(), "size": os.path.getsize(ipa), "minOSVersion": "16.0", "downloadURL": f"https://github.com/joynix28/Open-Flow/releases/download/v{version}/{os.path.basename(ipa)}", "localizedDescription": re.sub(r"\*\*", "", notes[1].strip())[:3000] if notes else ""}],
        "appPermissions": {"entitlements": [], "privacy": {"NSMicrophoneUsageDescription": "Écouter votre dictée.", "NSSpeechRecognitionUsageDescription": "Reconnaissance vocale d'Apple, sans clé."}},
    }], "news": [],
}, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
