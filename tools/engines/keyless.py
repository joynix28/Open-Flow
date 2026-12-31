#!/usr/bin/env python3
"""Envoie une phrase parlée aux moteurs sans clé et mesure leur réponse. Usage : keyless.py <fichier.wav>"""
import json, sys, time, urllib.request, urllib.error, uuid

WAV = open(sys.argv[1], "rb").read()

def http(method, url, body=None, headers={}, timeout=60):
    r = urllib.request.Request(url, body, {"User-Agent": "OpenFlow", **headers}, method=method)
    try:
        with urllib.request.urlopen(r, timeout=timeout) as a: return a.status, a.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e: return e.code, e.read().decode("utf-8", "replace")
    except Exception as e: return 0, repr(e)

def form(field, **more):
    b = uuid.uuid4().hex
    parts = [f'--{b}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode() for k, v in more.items()]
    parts.append(f'--{b}\r\nContent-Disposition: form-data; name="{field}"; filename="a.wav"\r\nContent-Type: audio/wav\r\n\r\n'.encode() + WAV + f'\r\n--{b}--\r\n'.encode())
    return b"".join(parts), {"Content-Type": f"multipart/form-data; boundary={b}"}

def aperture():
    return http("POST", "https://aperture-sciences.com/api/audio/transcribe", *form("file", language="fr"))

def space(host, extra):
    """Application publique Hugging Face, par l'interface documentée de Gradio."""
    base = f"https://{host}.hf.space/gradio_api"
    code, out = http("POST", base + "/upload", *form("files"))
    if code != 200: return code, "upload " + out[:300]
    path = json.loads(out)[0]
    code, info = http("GET", base + "/info")
    if code == 200:
        for name, e in json.loads(info)["named_endpoints"].items(): print("   ", name, [(p["parameter_name"], p.get("parameter_default"), p["type"].get("enum")) for p in e["parameters"]])
    code, out = http("POST", base + "/call/predict", json.dumps({"data": [{"path": path, "meta": {"_type": "gradio.FileData"}}, *extra]}).encode(), {"Content-Type": "application/json"})
    if code != 200: return code, "call " + out[:300]
    return http("GET", f"{base}/call/predict/{json.loads(out)['event_id']}")

for name, call in {
    "Aperture": aperture,
    "HF hf-audio turbo": lambda: space("hf-audio-whisper-large-v3-turbo", ["transcribe"]),
    "HF hf-audio large": lambda: space("hf-audio-whisper-large-v3", ["transcribe"]),
    "HF openai whisper": lambda: space("openai-whisper", ["transcribe"]),
}.items():
    for n in range(2):
        t = time.time(); code, out = call()
        print(f"{name} #{n + 1}: {code} {time.time() - t:.1f}s {out[:400]!r}", flush=True)
