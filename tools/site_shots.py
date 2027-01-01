#!/usr/bin/env python3
"""Photographie l'interface ordinateur pour le site : quatre pages, clair et sombre, français et anglais. Usage : site_shots.py"""
import importlib.util, io, re, sys
from pathlib import Path
from PIL import Image
from playwright.sync_api import sync_playwright
ROOT = Path(__file__).resolve().parent.parent
source = (ROOT / "tools/desktop_shots.py").read_text("utf-8").split("OUT.mkdir(")[0]
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--allow-file-access-from-files", "--no-sandbox", "--use-gl=angle", "--use-angle=swiftshader", "--enable-unsafe-swiftshader"])
    for lang in ("fr", "en"):
        sys.argv = ["x", "/tmp", lang]; space = {"__file__": str(ROOT / "tools/desktop_shots.py")}; exec(source, space)
        out = ROOT / "site/img" / lang; out.mkdir(parents=True, exist_ok=True)
        for theme, end in (("light", ""), ("dark", "-nuit")):
            page = b.new_page(viewport={"width": 1000, "height": 720}, device_scale_factor=1.6, locale=lang); page.add_init_script(space["MOCK"]); page.goto((ROOT / "desktop/src/index.html").as_uri()); page.wait_for_timeout(500)
            page.evaluate("(t) => set({ theme: t }, true)", theme); page.wait_for_timeout(300)
            def shot(n): Image.open(io.BytesIO(page.screenshot())).convert("RGB").save(out / f"pc-{n}{end}.webp", quality=80, method=6)
            page.click("#orb"); page.wait_for_timeout(1300); shot(1); page.keyboard.press("Escape"); page.evaluate("cancel()")
            page.click("nav [data-page=engines]"); page.wait_for_timeout(700); shot(2)
            page.click("nav [data-page=settings]"); page.wait_for_timeout(800); shot(4)
            page.evaluate("(async () => { await set({ motif: 'aurora', form: 'squircle' }, true); })()"); page.wait_for_timeout(600); page.evaluate("document.querySelector('.swatches').closest('.group').scrollIntoView()"); page.wait_for_timeout(500); shot(3); page.close()
    b.close()
