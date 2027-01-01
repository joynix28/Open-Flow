#!/usr/bin/env python3
"""Le Téléphone est déjà relié dans l'émulateur. Open Flow, qui a sa propre signature et figure parmi ses amis, doit se relier sans un seul toucher. Usage : family.py <openflow.apk> <sortie>"""
import pathlib, subprocess, sys, time
PKG, PHONE = "com.botillon.flowscribe", "io.github.joynix28.phone"
OUT = pathlib.Path(sys.argv[2]); OUT.mkdir(exist_ok=True)
def adb(*a, **k): return subprocess.run(["adb", *a], capture_output=True, timeout=180, **k).stdout
def sh(c): return adb("shell", c).decode("utf-8", "replace")
def shot(n): (OUT / f"{n}.png").write_bytes(adb("exec-out", "screencap", "-p"))
def granted(): return "WRITE_SECURE_SETTINGS: granted=true" in sh(f"dumpsys package {PKG}")
def part(): return [l for l in sh("ps -A -o USER,PID,NAME,ARGS").splitlines() if f"{PKG}:" in l and l.split()[0] in ("shell", "root")]
bad = []
print("parts du Téléphone :", [l for l in sh("ps -A -o USER,PID,NAME").splitlines() if PHONE in l])
print(adb("install", "-r", sys.argv[1]).decode().strip()); adb("logcat", "-c")
print("avant :", granted(), part())
sh(f"am start -W -n {PKG}/com.botillon.flowscribe.MainActivity")
for n in range(50):
    if granted() and part(): break
    time.sleep(1)
print(f"après {n} s, sans un toucher : droits {granted()} | part système {part()}")
if not (granted() and part()): bad.append("pas relié")
time.sleep(12); shot("1-accueil")
log = sh("logcat -d | grep -E 'OpenFlow|LinkShare|lend' | tail -30"); print(log)
for op in ("SYSTEM_ALERT_WINDOW", "RUN_ANY_IN_BACKGROUND"): print(op, sh(f"appops get {PKG} {op}").strip())
print("micro :", "RECORD_AUDIO: granted=true" in sh(f"dumpsys package {PKG}"), "| accessibilité :", PKG in sh("settings get secure enabled_accessibility_services"))
# Page de la liaison, sans passer par un menu.
sh(f"am start -n {PKG}/com.botillon.flowscribe.MainActivity --es page link"); time.sleep(6); shot("2-liaison")
# Tout tombe : Open Flow se relie encore tout seul au lancement suivant.
sh(f"am force-stop {PKG}"); [sh("kill -9 " + l.split()[1]) for l in part()]; time.sleep(3); print("coupé :", part())
sh(f"am start -W -n {PKG}/com.botillon.flowscribe.MainActivity")
for n in range(50):
    if part(): break
    time.sleep(1)
print(f"relié à nouveau après {n} s :", part())
if not part(): bad.append("pas relié la seconde fois")
(OUT / "logcat.txt").write_text(sh("logcat -d | tail -4000"))
print("ÉCHEC : " + ", ".join(bad) if bad else "Relié par le Téléphone, tout seul."); sys.exit(bool(bad))
