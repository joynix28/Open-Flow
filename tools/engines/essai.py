#!/usr/bin/env python3
"""Mesure, avec une phrase parlée, les moteurs sans clé : la voix de Google dans Chrome, et des espaces publics. Usage : essai.py <a.wav>"""
import json, subprocess, sys, tempfile, threading, time, urllib.error, urllib.request, uuid, os
from http.server import BaseHTTPRequestHandler, HTTPServer
WAV = os.path.abspath(sys.argv[1]); DATA = open(WAV, "rb").read()

def http(method, url, body=None, headers={}, timeout=50):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, body, {"User-Agent": "OpenFlow", **headers}, method=method), timeout=timeout) as a: return a.status, a.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e: return e.code, e.read().decode("utf-8", "replace")
    except Exception as e: return 0, repr(e)

def space(host):
    for base in (f"https://{host}.hf.space/gradio_api", f"https://{host}.hf.space"):
        code, info = http("GET", base + "/info", timeout=25)
        if code == 200: break
    else: print(f"ESPACE {host}: /info {code}"); return
    ends = json.loads(info)["named_endpoints"]
    for name, e in ends.items(): print(f"ESPACE {host} {name}", json.dumps([[p["parameter_name"], p.get("parameter_default"), p["python_type"]["type"][:60]] for p in e["parameters"]])[:600])
    b = uuid.uuid4().hex
    form = f'--{b}\r\nContent-Disposition: form-data; name="files"; filename="a.wav"\r\nContent-Type: audio/wav\r\n\r\n'.encode() + DATA + f"\r\n--{b}--\r\n".encode()
    code, out = http("POST", base + "/upload", form, {"Content-Type": f"multipart/form-data; boundary={b}"})
    if code != 200: print(f"ESPACE {host}: dépôt {code}"); return
    sound = {"path": json.loads(out)[0], "meta": {"_type": "gradio.FileData"}}
    for name, e in ends.items():
        ps = e["parameters"]
        if not any("filepath" in p["python_type"]["type"] for p in ps): continue
        args = [sound if "filepath" in p["python_type"]["type"] else p.get("parameter_default") for p in ps]
        t = time.time(); code, out = http("POST", f"{base}/call{name}", json.dumps({"data": args}).encode(), {"Content-Type": "application/json"})
        if code != 200: print(f"ESPACE {host}{name}: {code} {out[:150]!r}"); continue
        code, out = http("GET", f"{base}/call{name}/{json.loads(out)['event_id']}")
        print(f"ESPACE {host}{name}: {time.time() - t:.1f}s {out[-420:]!r}", flush=True)

PAGE = b"""<!doctype html><script>
const say=(k,v)=>fetch('/'+k,{method:'POST',body:String(v)});
const r=new webkitSpeechRecognition(); r.lang='fr-FR'; r.continuous=true; r.interimResults=true;
r.onstart=()=>say('debut',document.visibilityState); r.onerror=e=>say('erreur',e.error+' '+e.message); r.onend=()=>say('fin','');
r.onresult=e=>say('texte',[...e.results].map(x=>(x.isFinal?'[F]':'[p]')+x[0].transcript).join('|')); setTimeout(()=>r.start(),1500);
</script>"""
class H(BaseHTTPRequestHandler):
    t = time.time()
    def log_message(self, *a): pass
    def do_GET(self): self.send_response(200); self.send_header("Content-Type", "text/html"); self.end_headers(); self.wfile.write(PAGE)
    def do_POST(self): print(f"CHROME {time.time() - H.t:.1f}s {self.path} {self.rfile.read(int(self.headers['Content-Length'])).decode()}", flush=True); self.send_response(204); self.end_headers()
def chrome():
    s = HTTPServer(("127.0.0.1", 8123), H); threading.Thread(target=s.serve_forever, daemon=True).start()
    p = subprocess.Popen(["google-chrome", "--no-first-run", "--no-default-browser-check", f"--user-data-dir={tempfile.mkdtemp()}", "--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream", f"--use-file-for-fake-audio-capture={WAV}", "--app=http://127.0.0.1:8123/"], stderr=subprocess.DEVNULL)
    time.sleep(28); p.terminate()
chrome()
for h in ["nvidia-parakeet-tdt-0-6b-v3", "nvidia-canary-1b-v2", "nvidia-canary-1b-flash", "hf-audio-whisper-large-v3-turbo", "hf-audio-whisper-large-v3", "openai-whisper", "mistralai-voxtral", "coherelabs-cohere-transcribe-03-2026", "sanchit-gandhi-whisper-jax", "kyutai-stt", "qwen-qwen3-asr", "qwen-qwen3-asr-demo"]: space(h)
