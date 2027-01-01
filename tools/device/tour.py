#!/usr/bin/env python3
"""Installe l'APK sur un téléphone simulé, visite l'application et photographie chaque écran.

Échoue si l'application plante, si un écran manque, ou si la pastille ne reprend pas sa taille après « Annuler ».
Usage : tour.py <apk> <dossier>
"""
import re, subprocess, sys, time
from pathlib import Path

APK, OUT = sys.argv[1], Path(sys.argv[2])
PKG = "io.github.joynix28.phone.openflow" if "-v2" in sys.argv[1] else "com.botillon.flowscribe"
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, check=False, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    if check and r.returncode: sys.exit(r.stderr.decode() + r.stdout.decode())
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")
def sh(c): return adb("shell", c)

def dump():
    for _ in range(4):
        sh("uiautomator dump /sdcard/ui.xml")
        x = sh("cat /sdcard/ui.xml")
        if "<node" in x: return x
        time.sleep(1)
    return ""

def find(*words):
    for n in re.findall(r"<node [^>]*>", dump()):
        for w in words:
            if f'text="{w}"' in n or f'content-desc="{w}"' in n:
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
                return (a + c) // 2, (b + d) // 2
def tap(*words, tries=6, must=True):
    for _ in range(tries):
        p = find(*words)
        if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(1.2); return True
        time.sleep(1)
    if must: shot("echec"); fail(f"introuvable : {words}")
    return False
def tab(word):
    """L'onglet du bas : le même mot peut se trouver plus haut dans la page."""
    for _ in range(8):
        hits = [tuple(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())) for n in re.findall(r"<node [^>]*>", dump()) if f'text="{word}"' in n]
        if hits:
            a, b, c, d = max(hits, key=lambda h: h[1])
            if b > H * 0.75: sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(1.5); return
        time.sleep(1)
    shot("echec"); fail(f"onglet introuvable : {word}")
def seek(word):
    """Fait défiler jusqu'à un réglage, puis le touche."""
    for _ in range(9):
        p = find(word)
        if p and p[1] < H * 0.74: sh(f"input tap {p[0]} {p[1]}"); time.sleep(1.2); return
        if p or find("Colour", "Shape", "Icon", "Size", "Opacity", "Gesture", "Bubble on screen"): sh(f"input swipe {W // 2} {H * 3 // 5} {W // 2} {H * 2 // 5} 500")
        time.sleep(1)
    shot("echec"); fail(f"réglage introuvable : {word}")
def shot(name):
    # Une capture toute noire : le processeur graphique simulé n'a pas encore fini de dessiner.
    for n in range(6):
        png = adb("exec-out", "screencap", "-p", binary=True)
        if len(png) > 40_000: break
        print("capture noire :", name); time.sleep(3)
    (OUT / f"{name}.png").write_bytes(png)
def fail(why):
    (OUT / "logcat.txt").write_text(adb("logcat", "-d", "-t", "3000")); sys.exit("ÉCHEC : " + why)
def alive(where):
    if "isn't responding" in dump(): shot("echec"); print(sh("dumpsys activity lastanr | head -60")); fail("bloquée : " + where)
    log = adb("logcat", "-d", "-b", "crash")
    if PKG in log: print(log[-6000:]); fail("plantage : " + where)
def page(name): sh(f"am start -n {PKG}/.MainActivity --es page {name}"); time.sleep(2); shot(f"set-{name}"); alive(name)

def frame():
    """Place de la fenêtre flottante, lue chez Android lui-même : elle n'est pas dans l'arbre de l'application ouverte."""
    for block in sh("dumpsys window windows").split("Window #")[1:]:
        if PKG in block and "APPLICATION_OVERLAY" in block:
            m = re.search(r"(?:mFrame|\bframe)=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
            if m: return tuple(map(int, m.groups()))
def bubble():
    f = frame()
    return f and f[2] - f[0]
adb("wait-for-device")
CAPTURE = next(l.split("\t")[1].strip() for l in open("tools/i18n/en.tsv", encoding="utf-8") if l.startswith("bubble_capture\t"))
DP = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
W, H = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
def touch(x, y): sh(f"input tap {int(x)} {int(y)}")

adb("logcat", "-c"); adb("logcat", "-b", "crash", "-c")
sh("settings put system screen_off_timeout 1800000"); sh("cmd uimode night no")
print(adb("install", "-r", APK, check=True))
sdk = int(sh("getprop ro.build.version.sdk"))
sh(f"pm grant {PKG} android.permission.RECORD_AUDIO"); sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
if sdk >= 33: sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(4); alive("ouverture")
shot("01-bienvenue")
for i in range(6): tap("Continue"); time.sleep(1); shot(f"02-guide-{i + 2}"); alive("guide")
tap("Let’s go", "Let's go"); time.sleep(1); alive("premier lancement"); shot("03-dicter")
tab("Engines"); shot("04-moteurs"); tab("Styles"); shot("05-styles"); tab("Settings"); shot("06-reglages")
sh("settings put global sysui_demo_allowed 1"); [sh(f"am broadcast -a com.android.systemui.demo -e command {c}") for c in ("enter", "clock -e hhmm 0930", "notifications -e visible false", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4")]
for p in ("look", "bubble", "languages", "voice", "text", "keyboard", "notification", "guarded", "background", "link", "widgets", "updates", "history", "stats", "about"): page(p)
# L'atelier : chaque établi, une allure au hasard, une icône dessinée puis posée sur l'écran d'accueil.
# Android 9 n'arrive pas à lire un écran qui bouge : les animations y sont coupées le temps de la visite.
if sdk < 31: sh("settings put global animator_duration_scale 0"); sh(f"am force-stop {PKG}")
page("studio"); time.sleep(3); shot("st-1-pastille")
if "FATAL liquide" in adb("logcat", "-d", "-s", "OpenFlowLiquid"): print(adb("logcat", "-d", "-s", "OpenFlowLiquid")); fail("le liquide ne se compile pas")
for n in range(2): tap("Surprise me"); time.sleep(1.5); shot(f"st-2-hasard-{n + 1}"); alive("hasard")
for _ in range(3): sh(f"input swipe {W // 2} {H * 4 // 5} {W // 2} {H * 2 // 5} 300"); time.sleep(0.8)
shot("st-3-bas"); tap("Button"); time.sleep(1.5); shot("st-4-bouton"); alive("bouton")
tap("Shortcuts"); tap("New icon"); tap("Surprise me"); time.sleep(1.5); shot("st-5-icone"); tap("Put on the home screen"); time.sleep(2.5); shot("st-6-pose"); alive("icône")
tap("Add to home screen", "Add automatically", "Add to Home screen", "ADD AUTOMATICALLY", "Add", must=False); time.sleep(1.5)
page("studio"); tap("Widgets"); time.sleep(2); shot("st-7-widgets"); alive("atelier"); tap("Back to the original look"); tap("Floating bubble"); tap("Back to the original look")
if sdk < 31: sh("settings put global animator_duration_scale 1"); sh(f"am force-stop {PKG}"); page("look")
# Le doigt posé sur la barre et tiré : la goutte doit suivre.
drag = subprocess.Popen(["adb", "shell", f"input swipe {W // 8} {H - int(70 * DP)} {W * 7 // 8} {H - int(70 * DP)} 3200"])
time.sleep(1.9); shot("06-goutte"); drag.wait(); time.sleep(1); alive("goutte")

# D'abord le panneau : « Écrire sans ouvrir de panneau » est coupé pour cet essai.
page("bubble"); time.sleep(2); seek("Write without opening a panel")
# La pastille : écouter, annuler, et retrouver exactement la taille de départ.
sh(f"am start-foreground-service -n {PKG}/.service.FloatingBubbleService"); time.sleep(3)
if bubble() is None:
    sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2); tap("Dictate"); time.sleep(1)
    if not tap("Floating bubble", must=False): fail("interrupteur de la pastille")
    time.sleep(2)
before = bubble(); print("pastille :", before)
if before is None: shot("echec"); print(sh("dumpsys window windows | grep -i flowscribe")); fail("pas de pastille")
sh("input keyevent HOME"); time.sleep(2)
if sdk >= 31:
    # La pastille est à l'écran, mais la capture doit être la même que sans elle.
    from PIL import Image, ImageChops
    import io
    def look(): x0, y0, x1, y1 = frame_kept; return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binary=True))).convert("RGB").crop((x0, y0, x1, y1))
    frame_kept = frame(); hidden = look()
    page("bubble"); time.sleep(2); seek(CAPTURE)
    sh("input keyevent HOME"); time.sleep(2); shown = look()
    gap = max(v for _, v in ImageChops.difference(hidden, shown).getextrema())
    print("pastille exclue des captures :", gap > 40, gap)
    if gap <= 40: hidden.save(OUT / "echec-cachee.png"); shown.save(OUT / "echec-visible.png"); fail("la capture montre la même chose avec et sans l'exclusion")
shot("07-pastille")
for n in range(3):
    x0, y0, x1, y1 = frame(); touch((x0 + x1) / 2, (y0 + y1) / 2)
    time.sleep(1.5); during = bubble(); shot(f"08-ecoute-{n + 1}")
    if sdk < 31 and during == before:
        # Ici la pastille écrit sans panneau : un second toucher termine, et elle garde sa taille.
        x0, y0, x1, y1 = frame(); touch((x0 + x1) / 2, (y0 + y1) / 2); time.sleep(2); print(f"essai {n + 1} : sans panneau, {before} -> {bubble()}"); alive("dictée"); time.sleep(8); continue
    if not during or during <= before: fail(f"le panneau ne s'ouvre pas : {during}")
    # Annuler : moitié droite de la dernière rangée du panneau.
    x0, y0, x1, y1 = frame(); touch(x0 + (x1 - x0) * 0.75, y1 - 46 * DP)
    time.sleep(1); after = bubble()
    print(f"essai {n + 1} : {before} -> {during} -> {after}")
    if after != before: shot("echec"); fail("la pastille est restée grande")
shot("09-apres-annulation")

sh("cmd uimode night yes"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(3); shot("10-sombre-reglages")
page("look")

# La liaison système : lancée comme le ferait le Téléphone, elle doit se présenter à l'application.
if sdk >= 31:
    word = "a" * 40
    sh(f"am start -n {PKG}/.MainActivity --es page link"); time.sleep(2)
    adb("shell", f"export CLASSPATH=$(pm path {PKG} | head -n 1 | cut -d: -f2); setsid nohup app_process /system/bin --nice-name={PKG}:link dev.lyo.callrec.userservice.RootMain {PKG} essai stay 49333 {word} </dev/null >/data/local/tmp/of.log 2>&1 &")
    time.sleep(5); print("liaison :", sh("cat /data/local/tmp/of.log")); shot("15-liaison"); alive("liaison")
    if not find("Link active"): fail("la liaison ne se présente pas")

# Le clavier de dictée, dans le premier champ venu.
sh(f"ime enable {PKG}/.service.JoynixKeyboardService"); sh(f"ime set {PKG}/.service.JoynixKeyboardService")
sh("settings put secure show_ime_with_hard_keyboard 1")
tab("Styles"); tap("New style"); time.sleep(1.5); tap("Name"); time.sleep(3); shot("12-clavier"); alive("clavier")
# De vraies touches, dans un vrai champ : virgule, espace, point, effacement.
inset = 24 if sdk >= 31 else 48
base = H - (inset + 12) * DP
space, marks, orb = base - 23 * DP, base - (46 + 10 + 23) * DP, base - (46 * 2 + 20 + 69) * DP
def mark(n): touch(12 * DP + (W - 24 * DP) * (n + 0.5) / 11, marks); time.sleep(0.4)
mark(0); touch(W / 2, space); time.sleep(0.4); mark(2); mark(3); touch(W - 40 * DP, orb - 32 * DP); time.sleep(1); shot("12-frappe")
texts = [t for t in re.findall(r'text="([^"]*)"', dump()) if t]
if ", ?" not in texts and sdk >= 31: print("textes :", texts[:30]); fail("le pavé n'a pas écrit « , ? »")
print("pavé : écrit et efface")
sh("input keyevent BACK"); time.sleep(1)
sh("input keyevent BACK"); sh("input keyevent BACK")

# Une langue latine, une langue écrite de droite à gauche.
if sdk >= 33:
    sh("cmd uimode night no")
    for lang in ("fr-FR", "ar", "hi", "zh", "ru"):
        sh(f"cmd locale set-app-locales {PKG} --locales {lang}"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3)
        n = lang[:2]; shot(f"{n}-accueil")
        for p in ("bubble",) if n != "fr" else ("look", "bubble", "keyboard", "languages", "link", "guarded", "widgets"): page(p); (OUT / f"set-{p}.png").rename(OUT / f"{n}-{p}.png")
        if n == "fr":
            tab("Moteurs"); shot("fr-moteurs"); tap("Groq Whisper"); time.sleep(1); shot("fr-groq")
            for t, k in (("yes", "nuit"),): sh(f"cmd uimode night {t}"); time.sleep(2); shot(f"fr-moteurs-{k}"); page("look"); (OUT / "set-look.png").rename(OUT / f"fr-look-{k}.png"); sh("cmd uimode night no")
        alive(lang)
    # Les écrans du site : quatre pages, clair et sombre, français et anglais.
    for lang, engines, settings in (("fr", "Moteurs", "Réglages"), ("en", "Engines", "Settings")):
        sh(f"cmd locale set-app-locales {PKG} --locales {lang}")
        for night in ("", "-nuit"):
            sh(f"cmd uimode night {'yes' if night else 'no'}"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(4); shot(f"site-{lang}-1{night}")
            tab(engines); shot(f"site-{lang}-2{night}"); tab(settings); shot(f"site-{lang}-4{night}"); page("studio"); time.sleep(2); (OUT / "set-studio.png").unlink(); shot(f"site-{lang}-3{night}"); alive("site")
print("Tout va bien.")
