#!/usr/bin/env python3
"""Photographie l'interface ordinateur dans Chrome, avec un moteur simulé. Usage : desktop_shots.py <dossier> [langue]"""
import json, sys
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent / "desktop/src"
OUT, LANG = Path(sys.argv[1]), (sys.argv[2:] or ["fr"])[0]
SAID = {"fr": ["On se retrouve à 18 h devant la gare, j'apporte les billets.", "Penser à rappeler le garage avant vendredi."],
        "en": ["Let's meet at 6 in front of the station, I'll bring the tickets.", "Remember to call the garage before Friday."]}
S = dict(order=["groq", "gemini", "azure", "mistral", "cloudflare", "deepgram", "elevenlabs", "openai", "speechmatics", "gladia", "assemblyai", "custom", "browser", "cohere", "qwen", "huggingface", "aperture"], voice_on=False, voice_browser="", disabled=["deepgram"], keys={"groq": "gsk_demo_0001\ngsk_demo_0002\ngsk_demo_0003", "gemini": "demo-0001"},
         models={}, relay="hedge", custom_url="", vocabulary=["joynix28", "Open Flow"], ui_language=LANG, palette="persimmon", glass=True, motion=True, check_updates=False, theme="light",
         hotkey="Ctrl+Alt+Space", hotkey_enabled=True, bubble_enabled=True, insert_enabled=True, insert_mode="type", streaming=True, autostart=False, close_to_tray=True, language="auto",
         prompt="Transcris fidèlement la dictée." if LANG == "fr" else "Transcribe faithfully.", mic_device="", onboarding_done=True, languages=[], mixed=True, correct=False, translate_to="", style="clean", styles=[], auto_stop=0, always_copy=False, hide_on_capture=True, ambient=True, hue=245, round=24, text_scale=1, guide=2, motif="ink", form="circle", flow_speed=1, flow_sway=1, colors=[], listen_color="#e6304a", hotkey_mode="auto", bubble_live=True, notify=True)
said = SAID.get(LANG, SAID["en"])
MOCK = """window.L={};window.__TAURI__={event:{listen:(n,f)=>{L[n]=f}},window:{getCurrentWindow:()=>({show:async()=>{},startDragging:async()=>{}})},core:{invoke:async(c,a)=>{
 if(c==='save_settings'){return window.S={...a.settings}} if(c==='load_settings')return window.S; if(c==='app_info')return{version:'4.1.0',os:'windows',session:'windows'};
 if(c==='access')return{typing:true,command:'open-flow --dictate'}; if(c==='history_list')return{history:%s.map((text,i)=>({id:i,text,provider:i?'Gemini':'Groq',latency_ms:i?2400:700,created_at:Date.now()-i*864e5}))}; if(c==='mic_list')return[{name:'USB Microphone'}];
 if(c==='record_status'){window.n=(window.n||0)+1;return{running:true,level:.09+.13*Math.abs(Math.sin(n*.9)),seconds:n*.08}} if(c==='transcribe')return{text:'Texte du fichier.',provider:'Groq',model:'',latency_ms:600}; if(c==='history_add')return{history:[]}; if(c==='list_models')return[]; if(c==='voice_state')return{browsers:[{id:'chrome',voice:'Google'},{id:'edge',voice:'Microsoft'}],open:S.voice_on,ready:S.voice_on,text:''}; if(c==='voice_start')return S.voice_on; if(c==='voice_partial')return S.ui_language==='fr'?'On se retrouve à 18 h devant la gare':'Let us meet at 6 in front of the station'; if(c==='record_snapshot')return{wav_b64:''}; return null}}};window.S=%s;""" % (json.dumps(said), json.dumps(S))
OUT.mkdir(parents=True, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--allow-file-access-from-files", "--no-sandbox", "--use-gl=angle", "--use-angle=swiftshader", "--enable-unsafe-swiftshader"])
    page = b.new_page(viewport={"width": 1000, "height": 720}, device_scale_factor=2)
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e))); page.on("console", lambda m: m.type == "error" and errors.append(m.text))
    page.add_init_script(MOCK)
    page.goto((ROOT / "index.html").as_uri()); page.wait_for_timeout(700)
    page.screenshot(path=OUT / "1-dicter.png")
    page.click("#orb"); page.wait_for_timeout(1100); page.screenshot(path=OUT / "2-ecoute.png"); page.keyboard.press("Escape")
    for i, name in enumerate(["engines", "text", "history", "settings"]): page.click(f"nav [data-page={name}]"); page.wait_for_timeout(700); page.screenshot(path=OUT / f"{3 + i}-{name}.png")
    # Tirer Gemini au-dessus de Groq : l'ordre enregistré doit changer.
    page.click("nav [data-page=engines]"); page.wait_for_timeout(300)
    g = page.locator('[data-id=gemini] .grip'); g.scroll_into_view_if_needed(); box = g.bounding_box(); page.mouse.move(box["x"] + 8, box["y"] + 20); page.mouse.down()
    for n in range(12): page.mouse.move(box["x"] + 8, box["y"] + 20 - n * 10); page.wait_for_timeout(16)
    page.screenshot(path=OUT / "7-tirer.png"); page.mouse.up(); page.wait_for_timeout(300)
    order = page.evaluate("settings.order.slice(0,2)"); assert order == ["gemini", "groq"], order
    # Une clé Groq collée chez Mistral va chez Groq.
    page.evaluate("takeKey('mistral','gsk_new_key_123')"); page.wait_for_timeout(200); assert page.evaluate("settings.keys.groq").endswith("gsk_new_key_123") and not page.evaluate("settings.keys.mistral")
    # Cinq clés d'un coup, une par ligne ; les mêmes ne comptent qu'une fois.
    page.evaluate("takeKey('deepgram','aaaaaaaa1\\naaaaaaaa2\\naaaaaaaa3\\naaaaaaaa4\\naaaaaaaa5\\naaaaaaaa5')"); page.wait_for_timeout(200); assert page.evaluate("keysOf('deepgram').length") == 5
    page.evaluate("opened.add('groq'), opened.add('browser'), wantVoice(true,'chrome')"); page.wait_for_timeout(900); page.locator('[data-id=browser]').scroll_into_view_if_needed(); page.screenshot(path=OUT / "7-voix.png"); page.locator('[data-id=groq]').scroll_into_view_if_needed(); page.screenshot(path=OUT / "7-cles.png")
    page.click("nav [data-page=home]"); page.click("#orb"); page.wait_for_timeout(700); assert page.input_value("#transcript"), "texte au fil de la voix"; page.screenshot(path=OUT / "7-direct.png"); page.keyboard.press("Escape")
    # La goutte suit la souris tenue, et ouvre la page où on la lâche.
    a, z = page.locator("nav [data-page=home]").bounding_box(), page.locator("nav [data-page=history]").bounding_box()
    page.mouse.move(a["x"] + 60, a["y"] + 20); page.mouse.down()
    for n in range(10): page.mouse.move(a["x"] + 60, a["y"] + 20 + (z["y"] - a["y"]) * n / 9); page.wait_for_timeout(16)
    page.screenshot(path=OUT / "8-goutte.png"); page.mouse.up(); page.wait_for_timeout(400); assert page.evaluate("current") == "history"
    # Un vrai fichier son traverse le décodage.
    page.evaluate("""() => { const n = 8000, s = new Float32Array(n).map((_, i) => Math.sin(i / 9)); const bytes = Uint8Array.from(atob(wav(s)), c => c.charCodeAt(0)); return readFile(new File([bytes], 'essai.wav')); }"""); page.wait_for_timeout(300)
    assert page.input_value("#transcript") == "Texte du fichier.", page.input_value("#transcript")
    # Le raccourci : maintenu, lâcher termine ; appuyé, il faut un second appui. La répétition du clavier ne compte pas.
    hold = page.evaluate("""async () => { const w = (ms) => new Promise(r => setTimeout(r, ms)), out = [];
      L['hotkey-down'](); await w(300); L['hotkey-up'](); await w(10); L['hotkey-down'](); await w(500); out.push(dictation.phase); L['hotkey-up'](); await w(900); out.push(dictation.phase);
      L['hotkey-down'](); await w(120); L['hotkey-up'](); await w(600); out.push(dictation.phase); L['hotkey-down'](); await w(120); L['hotkey-up'](); await w(900); out.push(dictation.phase); return out; }""")
    assert hold == ["recording", "idle", "recording", "idle"], hold
    page.evaluate("set({theme:'dark',palette:'ocean'},true)"); page.wait_for_timeout(500); page.screenshot(path=OUT / "9-sombre.png")
    page.evaluate("guide()"); page.wait_for_timeout(500); page.screenshot(path=OUT / "10-guide.png")
    for n in range(9):
        page.click("dialog .end .main"); page.wait_for_timeout(450)
        if not page.locator("dialog.guide").count(): break
        page.screenshot(path=OUT / f"10-guide-{n + 2}.png")
    page.set_viewport_size({"width": 640, "height": 720}); page.click("nav [data-page=home]"); page.wait_for_timeout(500); page.screenshot(path=OUT / "11-etroit.png")
    wide = page.evaluate("document.documentElement.scrollWidth > innerWidth")
    pill = b.new_page(viewport={"width": 210, "height": 64}, device_scale_factor=3); pill.add_init_script(MOCK); pill.goto((ROOT / "bubble.html").as_uri())
    pill.evaluate("for(let i=0;i<12;i++)L['dictation-state']({payload:{phase:'recording',level:.05+.2*Math.abs(Math.sin(i)),seconds:7,words:{},palette:'persimmon',theme:'light'}})"); pill.wait_for_timeout(500); pill.screenshot(path=OUT / "12-pastille.png")
    b.close()
if errors or wide: sys.exit(f"ÉCHEC : {errors} débordement={wide}")
