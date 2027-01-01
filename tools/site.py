#!/usr/bin/env python3
"""Assemble le site : la page de présentation à la racine, la dictée en ligne dans app/. Usage : site.py <dossier>"""
import json, re, shutil, subprocess, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent; OUT = Path(sys.argv[1]); OUT.mkdir(parents=True, exist_ok=True)
subprocess.run([sys.executable, ROOT / "tools/web.py", OUT / "app"], check=True)
version = re.search(r'versionName = "([^"]+)"', (ROOT / "app/build.gradle.kts").read_text())[1]
langs = "fr en es pt de ru ar hi zh".split()
texts = {l: {} for l in langs}
for row in (ROOT / "site/texts.txt").read_text("utf-8").strip().split("\n"):
    key, *said = row.split("|"); assert len(said) == 9, key
    for l, v in zip(langs, said): texts[l][key] = v
# Les mots que le site partage avec l'application ne sont écrits qu'une fois, chez elle.
app = json.loads(re.search(r"window\.I18N = (.*);", (ROOT / "desktop/src/i18n.js").read_text("utf-8"), re.S)[1])
for l in langs: texts[l].update({k: v for k, v in app[l].items() if re.match(r"(motif|shape)(_|$)|(colors|random|flow_speed|flow_stop|studio|tab_home|tab_providers|tab_settings|correct|correct_why|translate|translate_why|mixed|mixed_why|share_audio|share_audio_text|share_rewrite|share_rewrite_text|gain_hop|gain_hop_text|bubble_capture|bubble_capture_why|app_styles|app_styles_why|dictionary|dictionary_why|hush|hush_text|send_after|send_after_text|set_widgets_text|widgets_why)$", k)})
(OUT / "texts.js").write_text(f"const VERSION = {json.dumps(version)}, TEXTS = {json.dumps(texts, ensure_ascii=False, separators=(',', ':'))};\n", "utf-8")
for n in ("index.html", "site.css", "site.js", "sw.js"): shutil.copy(ROOT / "site" / n, OUT / n)
for n in ("shade.js", "liquid.js", "icon.svg", "icons.svg"): shutil.copy(ROOT / "desktop/src" / n, OUT / n)
shutil.copytree(ROOT / "site/img", OUT / "img", dirs_exist_ok=True)
for l in ("fr", "en"): shutil.copy(ROOT / f"docs/images/{l}/widgets.webp", OUT / "img" / l / "widgets.webp")
print("site", version, sum(p.stat().st_size for p in OUT.rglob("*") if p.is_file()) // 1024, "Ko")
