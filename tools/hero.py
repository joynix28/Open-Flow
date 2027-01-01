#!/usr/bin/env python3
"""Peint l'ouverture animée du README : la goutte de l'application, et une phrase qui s'écrit. Usage : hero.py <docs/images>"""
import io, json, re, sys
from pathlib import Path
from PIL import Image
from playwright.sync_api import sync_playwright
ROOT = Path(__file__).resolve().parent.parent; OUT = Path(sys.argv[1])
shader = re.search(r"g.FRAGMENT_SHADER, `(.*?)`", (ROOT / "desktop/src/liquid.js").read_text("utf-8"), re.S)[1].replace("${window.LIQUID}", (ROOT / "tools/liquid.glsl").read_text("utf-8"))
TEXT = {"fr": ("Parlez, c’est écrit.", "On se retrouve à 18 h devant la gare ?"), "en": ("Speak. It’s written.", "Shall we meet at 6 in front of the station?")}
PAGE = """<!doctype html><meta charset=utf-8><style>*{margin:0;box-sizing:border-box}body{width:920px;height:300px;font-family:Inter,sans-serif;background:%(bg)s;color:%(ink)s;overflow:hidden}
#b{position:absolute;inset:0;border-radius:36px;overflow:hidden;background:radial-gradient(60%% 120%% at 4%% 0,%(g1)s,transparent),radial-gradient(60%% 130%% at 100%% 100%%,%(g2)s,transparent),%(card)s;border:1.5px solid %(line)s}
canvas{position:absolute;left:18px;top:8px;width:284px;height:284px}h1{position:absolute;left:326px;top:58px;font-size:62px;letter-spacing:-2.6px;font-weight:750}p{position:absolute;left:329px;top:136px;font-size:27px;font-weight:600;opacity:.72}
div.f{position:absolute;left:326px;top:194px;width:556px;height:58px;border-radius:20px;background:%(field)s;border:1.5px solid %(line)s;padding:13px 20px;font-size:21.5px;white-space:nowrap}i{display:inline-block;width:2.5px;height:26px;background:#f2452f;vertical-align:-5px;margin-left:2px}</style>
<div id=b><canvas width=568 height=568></canvas><h1>Open Flow</h1><p>%(title)s</p><div class=f><span id=s></span><i></i></div></div><script>
const c=document.querySelector('canvas'),g=c.getContext('webgl',{premultipliedAlpha:true,preserveDrawingBuffer:true}),m=(t,x)=>{const s=g.createShader(t);g.shaderSource(s,x);g.compileShader(s);return s},p=g.createProgram();
g.attachShader(p,m(g.VERTEX_SHADER,'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}'));g.attachShader(p,m(g.FRAGMENT_SHADER,%(shader)s));g.linkProgram(p);g.useProgram(p);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);const l=g.getAttribLocation(p,'p');g.enableVertexAttribArray(l);g.vertexAttribPointer(l,2,g.FLOAT,false,0,0);
const u=n=>g.getUniformLocation(p,n),T=%(said)s;
window.at=(k,N)=>{const x=k/N,turn=2*Math.PI*x,talk=x<.62?1:0,voice=n=>talk*(.32+.30*Math.abs(Math.sin(n*1.7))+.25*Math.abs(Math.sin(n*.63+1)));
// Le temps va et revient : la dernière image rejoint la première sans saut.
g.viewport(0,0,568,568);g.clearColor(0,0,0,0);g.clear(g.COLOR_BUFFER_BIT);g.uniform2f(u('size'),568,568);g.uniform1f(u('time'),7+2.6*Math.sin(turn));g.uniform1f(u('level'),voice(k)*.55*Math.min(1,x*9)*Math.min(1,Math.max(0,(.66-x)*9)));g.uniform1f(u('energy'),x<.62?Math.min(1,x*10):Math.max(0,1-(x-.62)*10));
g.uniform1f(u('sway'),1);g.uniform3fv(u('a'),[.95,.27,.18]);g.uniform3fv(u('b'),[.56,.07,.42]);g.uniform3fv(u('k'),[1,.62,.38]);g.uniform1fv(u('heard'),[...Array(30)].map((_,i)=>voice(k-i*.9)));g.drawArrays(g.TRIANGLES,0,3);
document.getElementById('s').textContent=T.slice(0,Math.round(T.length*Math.min(1,Math.max(0,(x-.04)/.58))));document.querySelector('i').style.opacity=x<.62||k%%8<4?1:0};</script>"""
LOOK = {"": dict(bg="#ffffff", ink="#251310", card="#fff6f4", g1="#ffb59b88", g2="#d9a2cf77", line="#2513101a", field="#ffffffb0"), "-nuit": dict(bg="#0d1117", ink="#f6e6e2", card="#1a100e", g1="#8a2f1c77", g2="#5b1f5077", line="#ffffff1f", field="#ffffff12")}
N = 46
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--no-sandbox", "--use-gl=angle", "--use-angle=swiftshader", "--enable-unsafe-swiftshader"])
    for lang, (title, said) in TEXT.items():
        for night, look in LOOK.items():
            page = b.new_page(viewport={"width": 920, "height": 300}, device_scale_factor=1)
            page.set_content(PAGE % {**look, "title": title, "said": json.dumps(said), "shader": json.dumps(shader)})
            page.wait_for_timeout(250); frames = []
            for k in range(N):
                page.evaluate("([k,n])=>at(k,n)", [k, N]); frames.append(Image.open(io.BytesIO(page.screenshot())).convert("RGB"))
            (OUT / lang).mkdir(exist_ok=True)
            frames[0].save(OUT / lang / f"ouverture{night}.webp", save_all=True, append_images=frames[1:], duration=[90] * (N - 1) + [900], loop=0, quality=72, method=5)
            print(lang, night, (OUT / lang / f"ouverture{night}.webp").stat().st_size // 1024, "Ko"); page.close(); frames[20].save(f"/tmp/ds/hero{lang}{night}.png")
    b.close()
