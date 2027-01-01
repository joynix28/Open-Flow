#!/usr/bin/env python3
"""Essaie l'application installée, sur un vrai Windows, macOS ou Linux. Sur Linux, une vraie voix de synthèse est dictée en maintenant le raccourci. Usage : pc.py <sortie>"""
import json, os, pathlib, platform, subprocess, sys, time
OUT = pathlib.Path(sys.argv[1]); OUT.mkdir(exist_ok=True)
OS = platform.system(); HOME = pathlib.Path.home(); ID = "com.joynix.joynixscribe"
DATA = {"Windows": HOME / "AppData/Roaming" / ID, "Darwin": HOME / "Library/Application Support" / ID, "Linux": HOME / ".config" / ID}[OS]
EXE = {"Windows": str(HOME / "AppData/Local/Open Flow/open-flow.exe"), "Darwin": "/Applications/Open Flow.app/Contents/MacOS/open-flow", "Linux": "open-flow"}[OS]
DATA.mkdir(parents=True, exist_ok=True)
S = dict(onboarding_done=True, guide=2, ui_language="fr", theme="light", voice_on=False, check_updates=False, bubble_enabled=False, bubble_live=True, insert_enabled=True, insert_mode="type", streaming=False, close_to_tray=True, hotkey="Ctrl+Alt+Space", hotkey_enabled=True, language="en", languages=["en"])
def write(**more): (DATA / "settings.json").write_text(json.dumps({**S, **more}), "utf-8")
def run(c): return subprocess.run(c, shell=isinstance(c, str), capture_output=True, text=True, timeout=60).stdout
bad = []

def main():
    write()
    env = dict(os.environ)
    if OS == "Linux":
        env.update(DISPLAY=":9", WEBKIT_DISABLE_COMPOSITING_MODE="1"); os.environ.update(env)
        run("rm -f ~/.config/pulse/* 2>/dev/null; pulseaudio --start --exit-idle-time=-1; pactl load-module module-null-sink sink_name=voix; pactl set-default-sink voix; pactl set-default-source voix.monitor")
        subprocess.Popen(["Xvfb", ":9", "-screen", "0", "1280x860x24"]); time.sleep(2)
        for c in (["openbox"], ["dunst"], ["stalonetray", "--geometry", "3x1+1180+0"]): subprocess.Popen(c, stderr=subprocess.DEVNULL); time.sleep(0.5)
        run("espeak-ng -v en-us -s 140 -w /tmp/voix.wav 'Good morning everyone. We will meet tomorrow at six in front of the station.'")
    def shot(name):
        p = str(OUT / f"{name}.png")
        if OS == "Linux": run(["scrot", "-o", p])
        elif OS == "Darwin": run(["screencapture", "-x", p])
        else: run(["powershell", "-Command", f"Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $b=[System.Windows.Forms.Screen]::PrimaryScreen.Bounds; $i=New-Object System.Drawing.Bitmap $b.Width,$b.Height; [System.Drawing.Graphics]::FromImage($i).CopyFromScreen(0,0,0,0,$i.Size); $i.Save('{p}')"])
    log = open(OUT / "sortie.txt", "w")
    app = subprocess.Popen([EXE], stdout=log, stderr=log); time.sleep(14)
    if OS == "Linux": run("timeout 45 xdotool search --sync --onlyvisible --name 'Open Flow'"); time.sleep(3)
    shot("1-ouverte")
    if app.poll() is not None: bad.append(f"fermée au lancement ({app.returncode})"); return
    print("ouverte, mémoire :", run(f"ps -o rss= -p {app.pid}").strip() if OS != "Windows" else run(f'tasklist /FI "PID eq {app.pid}" /FO CSV /NH').strip())
    # Relancer ne crée pas une seconde application : la première répond.
    two = subprocess.Popen([EXE], stdout=log, stderr=log); time.sleep(4)
    print("une seule à la fois :", two.poll() is not None)
    if two.poll() is None: two.kill(); bad.append("deux applications ouvertes")
    if OS == "Linux":
        pad = pathlib.Path("/tmp/essai.txt"); pad.write_text("")
        subprocess.Popen(["mousepad", str(pad)], stderr=subprocess.DEVNULL); time.sleep(4)
        run("xdotool search --name essai.txt windowactivate --sync"); time.sleep(1)
        play = subprocess.Popen(["sh", "-c", "sleep 0.6; paplay /tmp/voix.wav"])
        run("xdotool keydown ctrl keydown alt keydown space"); time.sleep(3); shot("2-maintenu"); play.wait(); time.sleep(0.4)
        run("xdotool keyup space keyup alt keyup ctrl"); time.sleep(1.2); shot("3-lache")
        for _ in range(40):
            time.sleep(1)
            h = (DATA / "history.json").read_text("utf-8") if (DATA / "history.json").exists() else ""
            if "station" in h.lower() or "morning" in h.lower(): break
        time.sleep(3); shot("4-ecrit"); run("xdotool key ctrl+s"); time.sleep(1.5)
        typed = pad.read_text("utf-8"); print("historique :", h[:400]); print("écrit dans l'autre logiciel :", repr(typed))
        if "morning" not in typed.lower(): bad.append("rien d'écrit dans l'autre logiciel")
        # Appui bref : commence ; second appui : termine.
        subprocess.Popen(["paplay", "/tmp/voix.wav"]); run("xdotool key ctrl+alt+space"); time.sleep(3); shot("5-appui"); run("xdotool key ctrl+alt+space"); time.sleep(9); shot("6-fini")
        # Ce que fait un raccourci posé dans le bureau, sous Wayland.
        run([EXE, "--dictate"]); time.sleep(2); shot("7-commande"); run([EXE, "--dictate"]); time.sleep(5)
    if OS == "Windows":
        keys = "Add-Type -Name K -Namespace W -MemberDefinition '[DllImport(\"user32.dll\")] public static extern void keybd_event(byte b,byte s,int f,int e);'; "
        run(["powershell", "-Command", "Start-Process notepad.exe"]); time.sleep(4)
        run(["powershell", "-Command", keys + "foreach($k in 17,18,32){[W.K]::keybd_event($k,0,0,0)}; Start-Sleep 2; foreach($k in 32,18,17){[W.K]::keybd_event($k,0,2,0)}"]); time.sleep(2); shot("2-raccourci")
    app.terminate(); time.sleep(2)
    # Allure choisie dans l'atelier, en sombre, et le premier lancement.
    write(theme="dark", motif="lava", form="flower", colors=["#18b26b", "#0b4b33", "#b8f55a"], bubble_enabled=True); app = subprocess.Popen([EXE], stdout=log, stderr=log); time.sleep(10)
    if OS == "Linux": run("timeout 45 xdotool search --sync --onlyvisible --name 'Open Flow'"); time.sleep(3)
    shot("8-atelier"); app.terminate(); time.sleep(2)
    write(onboarding_done=False, guide=0); app = subprocess.Popen([EXE], stdout=log, stderr=log); time.sleep(10)
    if OS == "Linux": run("timeout 45 xdotool search --sync --onlyvisible --name 'Open Flow'"); time.sleep(3)
    shot("9-premier-lancement"); app.terminate()
main()
print("ÉCHEC : " + ", ".join(bad) if bad else "Tout va bien."); sys.exit(bool(bad))
