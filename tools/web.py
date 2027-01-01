#!/usr/bin/env python3
"""Assemble la version web (et le contenu de l'application iPhone) à partir de l'interface ordinateur. Usage : web.py <dossier>"""
import base64, json, re, shutil, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = Path(sys.argv[1]); SRC = ROOT / "desktop/src"
OUT.mkdir(parents=True, exist_ok=True)
version = re.search(r'versionName = "([^"]+)"', (ROOT / "app/build.gradle.kts").read_text())[1]
rust = (ROOT / "desktop/src-tauri/src/settings.rs").read_text("utf-8")
styles = dict(re.findall(r'^    \("(\w+)", "((?:[^"\\]|\\.)*)"\),$', rust, re.M)); assert len(styles) == 4, styles
for n in ("styles.css", "app.js", "i18n.js", "shade.js", "liquid.js", "icons.svg", "icon.svg"): shutil.copy(SRC / n, OUT / n)
for n in ("icon-192.png", "icon-512.png", "icon-180.png", "icon-mask.png"): shutil.copy(ROOT / "web" / n, OUT / n)
(OUT / "bridge.js").write_text((ROOT / "web/bridge.js").read_text("utf-8").replace("/*STYLES*/{}", json.dumps(styles, ensure_ascii=False)).replace("/*VERSION*/", version), "utf-8")
page = (SRC / "index.html").read_text("utf-8")
page = page.replace("width=device-width, initial-scale=1.0", "width=device-width, initial-scale=1, viewport-fit=cover").replace("  <link rel=\"stylesheet\"", '''  <meta name="description" content="Open Flow : parlez, c'est écrit. Dictée vocale libre et gratuite." />
  <meta name="theme-color" media="(prefers-color-scheme: light)" content="#fdeeea" /><meta name="theme-color" media="(prefers-color-scheme: dark)" content="#170e0c" />
  <meta name="apple-mobile-web-app-capable" content="yes" /><meta name="mobile-web-app-capable" content="yes" /><meta name="apple-mobile-web-app-title" content="Open Flow" /><meta name="apple-mobile-web-app-status-bar-style" content="black-translucent" />
  <link rel="manifest" href="manifest.webmanifest" /><link rel="apple-touch-icon" href="icon-180.png" /><link rel="icon" href="icon.svg" />
  <link rel="stylesheet"''', 1).replace('  <script src="app.js">', '  <script src="bridge.js"></script>\n  <script src="app.js">')
(OUT / "index.html").write_text(page, "utf-8")
(OUT / "manifest.webmanifest").write_text(json.dumps({
    "name": "Open Flow", "short_name": "Open Flow", "description": "Parlez, c'est écrit.", "id": "./", "start_url": "./", "scope": "./", "display": "standalone", "background_color": "#fff6f4", "theme_color": "#f2452f", "categories": ["productivity", "utilities"],
    "icons": [{"src": "icon-192.png", "sizes": "192x192", "type": "image/png"}, {"src": "icon-512.png", "sizes": "512x512", "type": "image/png"}, {"src": "icon-mask.png", "sizes": "512x512", "type": "image/png", "purpose": "maskable"}],
    "shortcuts": [{"name": "Dicter", "url": "./?dictate", "icons": [{"src": "icon-192.png", "sizes": "192x192"}]}],
}, ensure_ascii=False, indent=1), "utf-8")
files = ["./"] + sorted(p.name for p in OUT.iterdir() if p.name not in ("sw.js", "index.html", "open-flow.html") and p.is_file())
(OUT / "sw.js").write_text((ROOT / "web/sw.js").read_text("utf-8").replace("/*VERSION*/", version).replace("/*FILES*/[]", json.dumps(files)), "utf-8")

# Tout en un seul fichier, à garder où l'on veut : une page ouverte du disque n'a pas le droit de lire ses voisines.
icons = (OUT / "icons.svg").read_text("utf-8")
one = page.replace('<link rel="stylesheet" href="styles.css" />', f"<style>{(OUT / 'styles.css').read_text('utf-8')}</style>").replace('<link rel="manifest" href="manifest.webmanifest" />', "")
for n in ("i18n.js", "shade.js", "liquid.js", "bridge.js", "app.js"): one = one.replace(f'<script src="{n}"></script>', "<script>" + (OUT / n).read_text("utf-8").replace("icons.svg#", "#").replace("</script", "<\\/script") + "</script>")
logo = "data:image/svg+xml;base64," + base64.b64encode((OUT / "icon.svg").read_bytes()).decode()
one = one.replace("icons.svg#", "#").replace("icon.svg", logo).replace('href="icon-180.png"', f'href="{logo}"').replace("<body>", "<body>\n" + re.sub(r"<svg ", '<svg style="display:none" ', re.sub(r"<\?xml.*?\?>", "", icons), count=1), 1)
(OUT / "open-flow.html").write_text(one, "utf-8")
print(version, sum(p.stat().st_size for p in OUT.iterdir()) // 1024, "Ko")
