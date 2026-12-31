#!/usr/bin/env python3
"""Installe l'APK sur un téléphone simulé, visite l'application et photographie chaque écran.

Échoue si l'application plante, si un écran manque, ou si la pastille ne reprend pas sa taille après « Annuler ».
Usage : tour.py <apk> <dossier>
"""
import re, subprocess, sys, time
from pathlib import Path

APK, OUT = sys.argv[1], Path(sys.argv[2])
PKG = "com.botillon.flowscribe"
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
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))
def fail(why):
    (OUT / "logcat.txt").write_text(adb("logcat", "-d", "-t", "3000")); sys.exit("ÉCHEC : " + why)
def alive(where):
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
DP = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
def touch(x, y): sh(f"input tap {int(x)} {int(y)}")

adb("logcat", "-c"); adb("logcat", "-b", "crash", "-c")
sh("settings put system screen_off_timeout 1800000"); sh("cmd uimode night no")
print(adb("install", "-r", APK, check=True))
sdk = int(sh("getprop ro.build.version.sdk"))
sh(f"pm grant {PKG} android.permission.RECORD_AUDIO"); sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
if sdk >= 33: sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(4); alive("ouverture")
shot("01-bienvenue")
for i in range(3): tap("Continue"); shot(f"02-accueil-{i + 1}")
tap("Let’s go", "Let's go"); time.sleep(1); alive("premier lancement"); shot("03-dicter")
tap("Engines"); shot("04-moteurs"); tap("Styles"); shot("05-styles"); tap("Settings"); shot("06-reglages")
for p in ("look", "bubble", "voice", "text", "keyboard", "background", "link", "widgets", "updates", "about"): page(p)

# La pastille : écouter, annuler, et retrouver exactement la taille de départ.
sh(f"am start-foreground-service -n {PKG}/.service.FloatingBubbleService"); time.sleep(3)
if bubble() is None:
    sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2); tap("Dictate"); time.sleep(1)
    if not tap("Floating bubble", must=False): fail("interrupteur de la pastille")
    time.sleep(2)
before = bubble(); print("pastille :", before)
if before is None: shot("echec"); print(sh("dumpsys window windows | grep -i flowscribe")); fail("pas de pastille")
sh("input keyevent HOME"); time.sleep(2); shot("07-pastille")
for n in range(3):
    x0, y0, x1, y1 = frame(); touch((x0 + x1) / 2, (y0 + y1) / 2)
    time.sleep(1.5); during = bubble(); shot(f"08-ecoute-{n + 1}")
    if not during or during <= before: fail(f"le panneau ne s'ouvre pas : {during}")
    # Annuler : moitié droite de la dernière rangée du panneau.
    x0, y0, x1, y1 = frame(); touch(x0 + (x1 - x0) * 0.75, y1 - 46 * DP)
    time.sleep(1); after = bubble()
    print(f"essai {n + 1} : {before} -> {during} -> {after}")
    if after != before: shot("echec"); fail("la pastille est restée grande")
shot("09-apres-annulation")

sh("cmd uimode night yes"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(3); shot("10-sombre-reglages")
tap("Dictate"); shot("11-sombre-dicter"); page("look")

# Le clavier de dictée, dans le premier champ venu.
sh(f"ime enable {PKG}/.service.JoynixKeyboardService"); sh(f"ime set {PKG}/.service.JoynixKeyboardService")
tap("Styles"); tap("Styles", must=False); tap("New style"); time.sleep(1.5); tap("Name"); time.sleep(2); shot("12-clavier"); alive("clavier")
sh("input keyevent BACK"); sh("input keyevent BACK")

# Une langue latine, une langue écrite de droite à gauche.
if sdk >= 33:
    sh("cmd uimode night no")
    for lang in ("fr-FR", "ar"):
        sh(f"cmd locale set-app-locales {PKG} --locales {lang}"); sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3)
        shot(f"13-{lang[:2]}"); page("bubble"); shot(f"14-{lang[:2]}"); alive(lang)
print("Tout va bien.")
