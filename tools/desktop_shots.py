#!/usr/bin/env python3
"""Photographie l'interface ordinateur dans Chrome, avec un moteur simulé. Usage : desktop_shots.py <dossier> [langue]"""
import json, sys
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent / "desktop/src"
OUT, LANG = Path(sys.argv[1]), (sys.argv[2:] or ["fr"])[0]
SAID = {"fr": ["On se retrouve à 18 h devant la gare, j'apporte les billets.", "Penser à rappeler le garage avant vendredi."],
        "en": ["Let's meet at 6 in front of the station, I'll bring the tickets.", "Remember to call the garage before Friday."]}
S = dict(order=["groq", "gemini", "mistral", "cloudflare", "deepgram", "elevenlabs", "openai", "custom", "aperture"], disabled=["deepgram"], keys={"groq": "gsk_demo", "gemini": "demo"},
         models={}, relay="hedge", custom_url="", vocabulary=["joynix28", "Open Flow"], ui_language=LANG, palette="persimmon", glass=True, motion=True, check_updates=False, theme="light",
         hotkey="Ctrl+Alt+Space", hotkey_enabled=True, bubble_enabled=True, insert_enabled=True, insert_mode="type", streaming=True, autostart=False, close_to_tray=True, language="auto",
         prompt="Transcris fidèlement la dictée." if LANG == "fr" else "Transcribe faithfully.", mic_device="", onboarding_done=True)
said = SAID.get(LANG, SAID["en"])
MOCK = """window.L={};window.__TAURI__={event:{listen:(n,f)=>{L[n]=f}},window:{getCurrentWindow:()=>({show:async()=>{},startDragging:async()=>{}})},core:{invoke:async(c,a)=>{
 if(c==='save_settings'){return window.S={...a.settings}} if(c==='load_settings')return window.S; if(c==='app_info')return{version:'4.0.0',os:'windows'};
 if(c==='history_list')return{history:%s.map((text,i)=>({id:i,text,provider:'Groq',created_at:Date.UTC(2026,11,31,17-i,24)}))}; if(c==='mic_list')return[{name:'USB Microphone'}];
 if(c==='record_status'){window.n=(window.n||0)+1;return{running:true,level:.09+.13*Math.abs(Math.sin(n*.9)),seconds:n*.08}} if(c==='record_snapshot')return{wav_b64:''}; return null}}};window.S=%s;""" % (json.dumps(said), json.dumps(S))
OUT.mkdir(parents=True, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--allow-file-access-from-files", "--no-sandbox"])
    page = b.new_page(viewport={"width": 1000, "height": 720}, device_scale_factor=2)
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e))); page.on("console", lambda m: m.type == "error" and errors.append(m.text))
    page.add_init_script(MOCK)
    page.goto((ROOT / "index.html").as_uri()); page.wait_for_timeout(700)
    page.screenshot(path=OUT / "1-dicter.png")
    page.click("#orb"); page.wait_for_timeout(1100); page.screenshot(path=OUT / "2-ecoute.png"); page.keyboard.press("Escape")
    for i, name in enumerate(["engines", "text", "settings"]): page.click(f"nav [data-page={name}]"); page.wait_for_timeout(600); page.screenshot(path=OUT / f"{3 + i}-{name}.png")
    page.evaluate("set({theme:'dark',palette:'ocean'},true)"); page.wait_for_timeout(500); page.screenshot(path=OUT / "6-sombre.png")
    page.set_viewport_size({"width": 640, "height": 720}); page.click("nav [data-page=home]"); page.wait_for_timeout(500); page.screenshot(path=OUT / "7-etroit.png")
    wide = page.evaluate("document.documentElement.scrollWidth > innerWidth")
    pill = b.new_page(viewport={"width": 210, "height": 64}, device_scale_factor=3); pill.add_init_script(MOCK); pill.goto((ROOT / "bubble.html").as_uri())
    pill.evaluate("for(let i=0;i<12;i++)L['dictation-state']({payload:{phase:'recording',level:.05+.2*Math.abs(Math.sin(i)),seconds:7,words:{},palette:'persimmon',theme:'light'}})"); pill.wait_for_timeout(500); pill.screenshot(path=OUT / "8-pastille.png")
    b.close()
if errors or wide: sys.exit(f"ÉCHEC : {errors} débordement={wide}")
