#!/usr/bin/env python3
"""Écrit tout ce qui se répète : textes de chaque langue, widgets, icônes.

Source unique des textes : tools/i18n/<langue>.tsv, partagée par Android et les ordinateurs.
Usage : python3 tools/generate.py
"""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
I18N = ROOT / "tools/i18n"

def read(lang):
    rows = (l.split("\t", 1) for l in (I18N / f"{lang}.tsv").read_text("utf-8").splitlines() if "\t" in l)
    return dict(rows)

def holes(s): return sorted(re.findall(r"%(?:\d\$)?[sd]", s))
def xml(s): return s.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'").replace('"', '\\"')

def texts():
    base = read("en")
    langs = sorted(p.stem for p in I18N.glob("*.tsv"))
    for lang in langs:
        t = read(lang)
        extra, wrong = set(t) - set(base), [k for k in t if k in base and holes(t[k]) != holes(base[k])]
        if extra or wrong: sys.exit(f"{lang}: clés inconnues {extra}, emplacements différents {wrong}")
        missing = set(base) - set(t)
        if missing: print(f"{lang}: {len(missing)} textes en anglais faute de traduction")
        d = RES / ("values" if lang == "en" else f"values-{lang}")
        d.mkdir(exist_ok=True)
        body = "".join(f'    <string name="{k}">{xml(v)}</string>\n' for k, v in t.items())
        (d / "strings.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Écrit par tools/generate.py -->\n<resources>\n{body}</resources>\n', "utf-8")
    out = {l: {**base, **read(l)} for l in langs}
    liquid = (ROOT / "tools/liquid.glsl").read_text("utf-8")
    (ROOT / "app/src/main/java/com/botillon/flowscribe/ui/theme/LiquidCode.kt").write_text("package com.botillon.flowscribe.ui.theme\n\n// Écrit par tools/generate.py depuis tools/liquid.glsl\ninternal const val LIQUID_BODY = \"\"\"\n" + re.sub(r"\bvec([234])\b", r"float\1", liquid) + "\"\"\"\n", "utf-8")
    (ROOT / "desktop/src/shade.js").write_text("// Écrit par tools/generate.py depuis tools/liquid.glsl\nwindow.LIQUID = " + json.dumps(liquid, ensure_ascii=False) + ";\n", "utf-8")
    (ROOT / "desktop/src/i18n.js").write_text("// Écrit par tools/generate.py\nwindow.I18N = " + json.dumps(out, ensure_ascii=False, separators=(",", ":")) + ";\n", "utf-8")
    (RES / "resources.properties").write_text("unqualifiedResLocale=en\n")

# Classe, nom, mise en page, largeur et hauteur en cases
WIDGETS = [
    ("OrbWidget", "w_orb", "orb", 2, 2), ("HubWidget", "w_hub", "hub", 4, 3), ("WeekWidget", "w_week", "week", 3, 2), ("EnginesWidget", "tab_providers", "text", 3, 2),
    ("DictateWidget", "quick_dictate", "button", 1, 1), ("DictatePillWidget", "w_pill", "pill", 3, 1),
    ("BubbleWidget", "quick_bubble", "button", 1, 1), ("BubblePillWidget", "w_bubble_pill", "pill", 2, 1),
    ("ShowWidget", "quick_show", "button", 1, 1), ("HideWidget", "quick_hide", "button", 1, 1),
    ("ServiceWidget", "quick_service", "button", 1, 1), ("CopyWidget", "quick_copy", "button", 1, 1),
    ("StyleWidget", "quick_style", "pill", 2, 1), ("LanguageWidget", "quick_language", "pill", 2, 1),
    ("ProviderWidget", "quick_provider", "pill", 2, 1), ("GestureWidget", "quick_gesture", "pill", 2, 1),
    ("LiveWidget", "quick_live", "button", 1, 1), ("KeyboardWidget", "quick_keyboard", "button", 1, 1),
    ("CaptureWidget", "quick_capture", "button", 1, 1), ("BarWidget", "w_bar", "bar", 4, 1),
    ("TuneWidget", "w_tune", "bar", 4, 1), ("LastWidget", "widget_last", "text", 4, 2),
    ("HistoryWidget", "widget_history", "text", 4, 3), ("DayWidget", "widget_day", "text", 2, 2),
    ("HealthWidget", "widget_health", "text", 3, 2),
    ("LinkWidget", "w_link_pill", "pill", 3, 1), ("LinkButtonWidget", "quick_link", "button", 1, 1),
]

def widgets():
    NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
    HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Écrit par tools/generate.py -->\n'
    entries = ""
    for cls, name, layout, w, h in WIDGETS:
        dp = lambda n: 70 * n - 30
        tall = layout in ("text", "orb", "hub", "week")
        (RES / f"xml/{re.sub(r'(?<!^)(?=[A-Z])', '_', cls).lower()}.xml").write_text(
            f'{HEAD}<appwidget-provider {NS}\n    android:minWidth="{dp(w)}dp" android:minHeight="{dp(h)}dp"\n    android:minResizeWidth="{dp(1 if layout == "button" else 2)}dp" android:minResizeHeight="{dp(2 if tall else 1)}dp"\n'
            f'    android:maxResizeWidth="{530 if layout != "button" else 250}dp" android:maxResizeHeight="{530 if tall else 180}dp"\n    android:targetCellWidth="{w}" android:targetCellHeight="{h}"\n'
            f'    android:updatePeriodMillis="0" android:initialLayout="@layout/widget_{layout}" android:previewLayout="@layout/widget_{layout}"\n    android:previewImage="@drawable/ic_brand" android:resizeMode="horizontal|vertical" android:widgetCategory="home_screen" />\n', "utf-8")
        entries += (f'        <receiver android:name=".service.{cls}" android:exported="false" android:label="@string/{name}">\n'
                    f'            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>\n'
                    f'            <meta-data android:name="android.appwidget.provider" android:resource="@xml/{re.sub(r"(?<!^)(?=[A-Z])", "_", cls).lower()}" />\n        </receiver>\n')
    manifest = ROOT / "app/src/main/AndroidManifest.xml"
    m = manifest.read_text("utf-8")
    m = re.sub(r"( *<!-- widgets -->\n).*?( *<!-- /widgets -->)", lambda x: x[1] + entries + x[2], m, flags=re.S)
    manifest.write_text(m, "utf-8")

# Pictogrammes 24x24 : tracés simples, traits ronds.
ICONS = {
    "mic": "M12,3a3,3 0,0 1,3 3v5a3,3 0,0 1,-6 0V6a3,3 0,0 1,3 -3zM6,11a6,6 0,0 0,12 0M12,17v4",
    "stop": "M8,7h8a1,1 0,0 1,1 1v8a1,1 0,0 1,-1 1h-8a1,1 0,0 1,-1 -1v-8a1,1 0,0 1,1 -1z",
    "bubble": "M12,4a8,8 0,1 1,0 16a8,8 0,1 1,0 -16zM9.5,8.5a4,4 0,0 1,3 -1",
    "show": "M3,12c2.5,-4.5 5.5,-6.5 9,-6.5s6.5,2 9,6.5c-2.5,4.5 -5.5,6.5 -9,6.5s-6.5,-2 -9,-6.5zM12,9.5a2.5,2.5 0,1 1,0 5a2.5,2.5 0,1 1,0 -5z",
    "hide": "M4,4l16,16M6.5,7c-1.4,1.1 -2.5,2.8 -3.5,5c2.5,4.5 5.5,6.5 9,6.5c1.6,0 3,-0.4 4.4,-1.2M10,5.7c0.7,-0.1 1.3,-0.2 2,-0.2c3.5,0 6.5,2 9,6.5c-0.6,1.1 -1.3,2.1 -2,2.9",
    "power": "M12,4v7M7.5,7a7,7 0,1 0,9 0",
    "copy": "M9,8h9a1,1 0,0 1,1 1v10a1,1 0,0 1,-1 1h-9a1,1 0,0 1,-1 -1v-10a1,1 0,0 1,1 -1zM5,15v-10a1,1 0,0 1,1 -1h9",
    "style": "M12,3l1.8,5.2l5.2,1.8l-5.2,1.8l-1.8,5.2l-1.8,-5.2l-5.2,-1.8l5.2,-1.8zM18,16v4M16,18h4",
    "language": "M12,3a9,9 0,1 1,0 18a9,9 0,1 1,0 -18zM3,12h18M12,3c5,5 5,13 0,18c-5,-5 -5,-13 0,-18",
    "provider": "M12,3.5a2.3,2.3 0,1 1,0 4.6a2.3,2.3 0,1 1,0 -4.6zM5.5,15.5a2.3,2.3 0,1 1,0 4.6a2.3,2.3 0,1 1,0 -4.6zM18.5,15.5a2.3,2.3 0,1 1,0 4.6a2.3,2.3 0,1 1,0 -4.6zM10.8,8l-4.1,7.6M13.2,8l4.1,7.6M7.8,17.8h8.4",
    "gesture": "M9,11v-6a1.5,1.5 0,0 1,3 0v5l5,1.2a2,2 0,0 1,1.5 2.3l-1,5.5h-7l-4,-5.5a1.5,1.5 0,0 1,2.5 -1.5z",
    "live": "M4,10v4M8,7v10M12,4v16M16,8v8M20,10v4",
    "keyboard": "M4,6h16a1,1 0,0 1,1 1v10a1,1 0,0 1,-1 1h-16a1,1 0,0 1,-1 -1v-10a1,1 0,0 1,1 -1zM7,10h0.01M11,10h0.01M15,10h0.01M8,14h8",
    "capture": "M4,8v-3a1,1 0,0 1,1 -1h3M16,4h3a1,1 0,0 1,1 1v3M20,16v3a1,1 0,0 1,-1 1h-3M8,20h-3a1,1 0,0 1,-1 -1v-3M12,9a3,3 0,1 1,0 6a3,3 0,1 1,0 -6z",
    "link": "M10,14a4,4 0,0 0,5.7 0l3,-3a4,4 0,0 0,-5.7 -5.7l-1.2,1.2M14,10a4,4 0,0 0,-5.7 0l-3,3a4,4 0,0 0,5.7 5.7l1.2,-1.2",
    "settings": "M5,4h14a1,1 0,0 1,1 1v14a1,1 0,0 1,-1 1h-14a1,1 0,0 1,-1 -1v-14a1,1 0,0 1,1 -1zM9,15l6,-6M10,9h5v5",
}
# La marque : une voix (quatre barres) qui devient un curseur de texte.
BARS = [(26, 14), (38, 30), (50, 44), (62, 26)]
CURSOR = 80

def icons():
    NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
    HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Écrit par tools/generate.py -->\n'
    for name, d in ICONS.items():
        (RES / f"drawable/ic_w_{name}.xml").write_text(f'{HEAD}<vector {NS} android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n    <path android:pathData="{d}" android:strokeColor="#FFFFFFFF" android:strokeWidth="1.9" android:strokeLineCap="round" android:strokeLineJoin="round" />\n</vector>\n', "utf-8")
    S, OFF = 0.56, 54 - 0.56 * 53   # zone sûre des icônes adaptatives : 66 sur 108
    def bar(x, h, w=8.5): X, Y = OFF + S * x, S * h / 2; return f"M{X:.2f},{54 - Y:.2f}V{54 + Y:.2f}", S * w
    def paths(color="#FFFFFFFF"):
        out = ""
        for i, (x, h) in enumerate(BARS):
            d, w = bar(x, h); alpha = ["0.72", "0.86", "1", "0.92"][i]
            out += f'    <path android:pathData="{d}" android:strokeColor="{color}" android:strokeAlpha="{alpha}" android:strokeWidth="{w:.2f}" android:strokeLineCap="round" />\n'
        X = OFF + S * CURSOR; y0, y1, q = 54 - S * 31, 54 + S * 31, S * 7
        return out + f'    <path android:pathData="M{X - q:.2f},{y0:.2f}h{2 * q:.2f}M{X:.2f},{y0:.2f}V{y1:.2f}M{X - q:.2f},{y1:.2f}h{2 * q:.2f}" android:strokeColor="{color}" android:strokeWidth="{S * 6.5:.2f}" android:strokeLineCap="round" android:strokeLineJoin="round" />\n'
    V = f'{HEAD}<vector {NS} xmlns:aapt="http://schemas.android.com/aapt" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    grad = lambda shape: f'''    <path android:pathData="{shape}">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="10" android:startY="4" android:endX="98" android:endY="104">
                <item android:offset="0" android:color="#FFFF9A5A" /><item android:offset="0.5" android:color="#FFF2452F" /><item android:offset="1" android:color="#FF8E1246" />
            </gradient>
        </aapt:attr>
    </path>
'''
    glow = '    <path android:fillColor="#26FFFFFF" android:pathData="M54,-46a62,62 0,1 1,0 124a62,62 0,1 1,0 -124z" />\n'
    (RES / "drawable/ic_launcher_background.xml").write_text(V + grad("M0,0h108v108h-108z") + glow + "</vector>\n", "utf-8")
    (RES / "drawable/ic_launcher_foreground.xml").write_text(V + paths() + "</vector>\n", "utf-8")
    (RES / "drawable/ic_brand.xml").write_text(V + grad("M34,8h40a26,26 0,0 1,26 26v40a26,26 0,0 1,-26 26h-40a26,26 0,0 1,-26 -26v-40a26,26 0,0 1,26 -26z") + paths() + "</vector>\n", "utf-8")
    small = "".join(f"M{4 + i * 3.4:.1f},{12 - h / 2:.1f}v{h}" for i, h in enumerate([4, 9, 13, 8])) + "M17.8,4h4M19.8,4v16M17.8,20h4"
    (RES / "drawable/ic_stat_flow.xml").write_text(f'{HEAD}<vector {NS} android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n    <path android:pathData="{small}" android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineCap="round" />\n</vector>\n', "utf-8")
    for n in ("ic_launcher", "ic_launcher_round"):
        (RES / f"mipmap-anydpi-v26/{n}.xml").write_text(f'{HEAD}<adaptive-icon {NS}>\n    <background android:drawable="@drawable/ic_launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n    <monochrome android:drawable="@drawable/ic_launcher_foreground" />\n</adaptive-icon>\n', "utf-8")
    # Même dessin pour les ordinateurs et le README.
    s = 1024 / 108
    bars = "".join(f'<path d="M{60 + (x - 53) * 0.95 - 6:.1f},{54 - h * 0.475:.1f}V{54 + h * 0.475:.1f}" stroke-width="8" opacity="{[.72, .86, 1, .92][i]}"/>' for i, (x, h) in enumerate(BARS))
    c = 54 + (CURSOR - 53) * 0.95
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 108 108"><defs><linearGradient id="g" x1=".08" y1=".02" x2=".92" y2=".98"><stop stop-color="#ff9a5a"/><stop offset=".5" stop-color="#f2452f"/><stop offset="1" stop-color="#8e1246"/></linearGradient><linearGradient id="l" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#fff" stop-opacity=".55"/><stop offset=".5" stop-color="#fff" stop-opacity=".05"/></linearGradient><clipPath id="c"><rect x="6" y="6" width="96" height="96" rx="24"/></clipPath></defs><g clip-path="url(#c)"><rect width="108" height="108" fill="url(#g)"/><circle cx="54" cy="12" r="62" fill="#fff" opacity=".13"/></g><rect x="6.7" y="6.7" width="94.6" height="94.6" rx="23.4" fill="none" stroke="url(#l)" stroke-width="1.4"/><g stroke="#fff" stroke-linecap="round" fill="none">{bars}<path d="M{c - 6.5:.1f},25h13M{c:.1f},25V83M{c - 6.5:.1f},83h13" stroke-width="6"/></g></svg>'''
    (ROOT / "docs/images").mkdir(parents=True, exist_ok=True)
    (ROOT / "docs/images/icon.svg").write_text(svg)
    (ROOT / "desktop/src/icon.svg").write_text(svg)

if __name__ == "__main__":
    texts(); widgets(); icons()
