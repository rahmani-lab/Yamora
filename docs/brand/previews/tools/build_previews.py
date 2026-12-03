#!/usr/bin/env python3
"""
Builds the Yamora brand assets and the visual review sheet from the approved wordmark outlines.

  python3 docs/brand/previews/tools/build_previews.py   # SVG masters, Android drawables, export manifest, review-sheet.html
  node    docs/brand/previews/tools/render.js           # PNG exports + review PNGs (needs Playwright + Chromium)
  python3 docs/brand/previews/tools/finalize_pngs.py    # strips alpha from the store masters, writes favicon.ico

Standard library only. Geometry lives in brand_core.py (the symbol is the wordmark's own `y` and `.`
outlines; no font or text is used).
"""
import json
import math
import os

import brand_core as B
from brand_core import (A, CONCEPTS, INDIGO, INDIGO_DARK, INDIGO_END, TAG_DARK, TAG_LIGHT, BG_DARK, BG_LIGHT,
                        SURF_DARK, SURF_LIGHT, f)

ASSETS, BRAND = B.ASSETS, B.BRAND
PREVIEWS = os.path.join(BRAND, "previews")
SYM = os.path.join(ASSETS, "symbol")
AND = os.path.join(ASSETS, "android")
HIST = os.path.join(ASSETS, "historical")
STORE = os.path.join(ASSETS, "store")
FAV = os.path.join(ASSETS, "favicon")

_uid = [0]


def uid(p):
    _uid[0] += 1
    return "%s%d" % (p, _uid[0])


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(text)


# ----------------------------------------------------------------------------- SVG builders
def tile_svg(c, lay, size=None, rx=0, title=None):
    gid = uid("g")
    body = '<rect width="108" height="108" fill="url(#%s)"/>' % gid
    dot = B.MINT_DARK if c["accent"] else "#FFFFFF"
    body += B.svg_group(c, lay, "#FFFFFF", dot)
    defs = B.gradient_def(gid)
    if rx:
        cid = uid("c")
        defs += '<clipPath id="%s"><rect width="108" height="108" rx="%s"/></clipPath>' % (cid, f(rx * 108 / 100))
        body = '<g clip-path="url(#%s)">%s</g>' % (cid, body)
    return B.svg_doc("0 0 108 108", body, title, size, defs)


def glyph_svg(c, fill_y, fill_dot, size=None, pad=0.14, title=None, bg=None):
    x0, y0, x1, y1 = c["bbox"]
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    lay = dict(k=1.0, cpt=(cx, cy), center=(cx, cy))
    side = max(x1 - x0, y1 - y0) * (1 + 2 * pad)
    vb = "%s %s %s %s" % (f(cx - side / 2), f(cy - side / 2), f(side), f(side))
    b = '<rect x="%s" y="%s" width="%s" height="%s" fill="%s"/>' % (f(cx - side / 2), f(cy - side / 2), f(side), f(side), bg) if bg else ""
    return B.svg_doc(vb, b + B.svg_group(c, lay, fill_y, fill_dot), title, size)


def layer_svg(c, lay, fill, canvas, title):
    return B.svg_doc("0 0 %d %d" % (canvas, canvas), B.svg_group(c, lay, fill, fill), title)


def background_svg():
    gid = uid("g")
    return B.svg_doc("0 0 108 108", '<rect width="108" height="108" fill="url(#%s)"/>' % gid, "Yamora launcher background", None, B.gradient_def(gid))


def splash_svg(size=None, guides=False):
    gid = uid("g")
    sl = B.splash_layout()
    defs = B.gradient_def(gid, 68, 68, 220, 220)
    body = '<circle cx="144" cy="144" r="76" fill="url(#%s)"/>' % gid + B.svg_group(A, sl, "#FFFFFF", "#FFFFFF")
    if guides:
        body += ('<circle cx="144" cy="144" r="80" fill="none" stroke="#FF3B6B" stroke-width="1.2" stroke-dasharray="4 3"/>'
                 '<circle cx="144" cy="144" r="96" fill="none" stroke="#FF9F1C" stroke-width="1" stroke-dasharray="3 3"/>')
    return B.svg_doc("0 0 288 288", body, "Yamora system splash icon", size, defs)


def build_masters():
    title = "Yamora brand symbol (Concept A, y.)"
    il = B.icon_layout()
    write(os.path.join(SYM, "yamora-symbol-tile.svg"), tile_svg(A, il, title=title + " — app-icon tile"))
    write(os.path.join(SYM, "yamora-symbol-glyph-light.svg"), glyph_svg(A, INDIGO, INDIGO, title=title))
    write(os.path.join(SYM, "yamora-symbol-glyph-dark.svg"), glyph_svg(A, INDIGO_DARK, INDIGO_DARK, title=title))
    write(os.path.join(SYM, "yamora-symbol-mono.svg"), glyph_svg(A, "#000000", "#000000", title=title + " — one colour"))
    # Android art masters
    write(os.path.join(AND, "yamora-launcher-foreground.svg"), layer_svg(A, il, "#FFFFFF", 108, "Yamora launcher foreground (108 dp, white symbol)"))
    write(os.path.join(AND, "yamora-launcher-background.svg"), background_svg())
    write(os.path.join(AND, "yamora-launcher-monochrome.svg"), layer_svg(A, il, "#000000", 108, "Yamora themed (monochrome) launcher layer"))
    write(os.path.join(AND, "yamora-splash-icon.svg"), splash_svg())
    write(os.path.join(AND, "yamora-notification-icon.svg"), layer_svg(A, B.notification_layout(), "#000000", 24, "Yamora notification icon (24 dp alpha silhouette)"))
    # tight wordmark crops (the original masters are NOT modified)
    write(os.path.join(ASSETS, "yamora-wordmark-cropped-light.svg"), B.wordmark_svg(INDIGO, cropped=True).replace('role="img" aria-label="Yamora"', 'role="img" aria-label="Yamora"') + "\n")
    write(os.path.join(ASSETS, "yamora-wordmark-cropped-dark.svg"), B.wordmark_svg(INDIGO_DARK, cropped=True) + "\n")
    # website favicon masters
    write(os.path.join(FAV, "favicon.svg"), tile_svg(A, B.favicon_layout(), rx=22, title="Yamora favicon"))
    # historical alternatives (NOT selected)
    for key in ("b", "c"):
        c = CONCEPTS[key]
        base = "historical-concept-%s-%s" % (key, c["name"].lower())
        t = "Historical design alternative %s (%s) - not selected" % (key.upper(), c["name"])
        lay = B.layout(c, 108, 31.5)
        dl = B.MINT_LIGHT if c["accent"] else INDIGO
        dd = B.MINT_DARK if c["accent"] else INDIGO_DARK
        write(os.path.join(HIST, base + "-tile.svg"), tile_svg(c, lay, title=t))
        write(os.path.join(HIST, base + "-glyph-light.svg"), glyph_svg(c, INDIGO, dl, title=t))
        write(os.path.join(HIST, base + "-glyph-dark.svg"), glyph_svg(c, INDIGO_DARK, dd, title=t))
        write(os.path.join(HIST, base + "-mono.svg"), glyph_svg(c, "#000000", "#000000", title=t))
    write(os.path.join(HIST, "README.md"),
          "# Historical design alternatives (not selected)\n\nConcepts B (Spark) and C (Tucked) were explored before **Concept A — Baseline** was approved as the Yamora brand symbol. "
          "They are kept for the design record only and must not be used in the product, store listings or marketing.\n")


def build_exports():
    """Manifest consumed by render.js / finalize_pngs.py."""
    rel = lambda p: os.path.relpath(p, BRAND).replace(os.sep, "/")
    tile = rel(os.path.join(SYM, "yamora-symbol-tile.svg"))
    fav = rel(os.path.join(FAV, "favicon.svg"))
    items = [
        dict(src=tile, out="assets/store/yamora-google-play-512.png", w=512, h=512, opaque=True),
        dict(src=tile, out="assets/store/yamora-app-store-1024.png", w=1024, h=1024, opaque=True),
        dict(src=tile, out="assets/favicon/apple-touch-icon.png", w=180, h=180, opaque=True),
        dict(src=tile, out="assets/favicon/icon-192.png", w=192, h=192, opaque=True),
        dict(src=tile, out="assets/favicon/icon-512.png", w=512, h=512, opaque=True),
        dict(src=fav, out="assets/favicon/favicon-16.png", w=16, h=16, opaque=False),
        dict(src=fav, out="assets/favicon/favicon-32.png", w=32, h=32, opaque=False),
        dict(src=fav, out="assets/favicon/favicon-48.png", w=48, h=48, opaque=False),
        dict(src="previews/tools/social-preview.html", out="assets/yamora-social-preview.png", w=1280, h=640, opaque=True),
    ]
    write(os.path.join(PREVIEWS, "tools", "export-manifest.json"), json.dumps(items, indent=2) + "\n")
    lock = B.wordmark_svg(INDIGO, lockup=True, tag=TAG_LIGHT).replace('viewBox', 'width="760" viewBox', 1)
    write(os.path.join(PREVIEWS, "tools", "social-preview.html"),
          '<!doctype html><html><body style="margin:0;width:1280px;height:640px;background:%s;display:flex;align-items:center;justify-content:center">%s</body></html>\n' % (BG_LIGHT, lock))


# ----------------------------------------------------------------------------- masks (72 dp visible area of the 108 dp canvas)
def superellipse(n=4.0, r=36.0, cx=54.0, cy=54.0, steps=96):
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        ct, st = math.cos(t), math.sin(t)
        pts.append("%s,%s" % (f(cx + r * math.copysign(abs(ct) ** (2 / n), ct)), f(cy + r * math.copysign(abs(st) ** (2 / n), st))))
    return "M" + " L".join(pts) + " Z"


MASKS = {
    "Circle": "M18 54 A36 36 0 1 1 90 54 A36 36 0 1 1 18 54 Z",
    "Squircle": superellipse(4.0),
    "Rounded square": "M34 18 H74 A16 16 0 0 1 90 34 V74 A16 16 0 0 1 74 90 H34 A16 16 0 0 1 18 74 V34 A16 16 0 0 1 34 18 Z",
    "Teardrop": "M18 54 A36 36 0 0 1 54 18 L84 18 Q90 18 90 24 L90 54 A36 36 0 0 1 54 90 A36 36 0 0 1 18 54 Z",
}


def masked_svg(mask_d, size=120, guides=False, mono=None):
    gid, cid = uid("g"), uid("m")
    il = B.icon_layout()
    if mono:
        art = '<rect width="108" height="108" fill="%s"/>' % mono["bg"] + B.svg_group(A, il, mono["fg"], mono["fg"])
    else:
        art = '<rect width="108" height="108" fill="url(#%s)"/>' % gid + B.svg_group(A, il, "#FFFFFF", "#FFFFFF")
    g = ""
    if guides:
        g = ('<circle cx="54" cy="54" r="33" fill="none" stroke="#FF3B6B" stroke-width="0.7" stroke-dasharray="2 2"/>'
             '<path d="%s" fill="none" stroke="#FF3B6B" stroke-width="0.5" opacity="0.8"/>' % mask_d)
    return ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="%s" height="%s"><defs>%s<clipPath id="%s"><path d="%s"/></clipPath></defs>'
            '<g clip-path="url(#%s)">%s</g>%s</svg>' % (size, size, B.gradient_def(gid), cid, mask_d, cid, art, g))


# ----------------------------------------------------------------------------- review sheet
def lerp_hex(a, b, t):
    pa = [int(a[i:i + 2], 16) for i in (1, 3, 5)]
    pb = [int(b[i:i + 2], 16) for i in (1, 3, 5)]
    return "#%02X%02X%02X" % tuple(round(x + (y - x) * t) for x, y in zip(pa, pb))


def tokens():
    return dict(
        light=dict(bg=BG_LIGHT, surf=SURF_LIGHT, low=lerp_hex(SURF_LIGHT, "#EFF2F7", 0.35), on="#0F172A", var="#5A6272", primary=INDIGO),
        dark=dict(bg=BG_DARK, surf=SURF_DARK, low=lerp_hex(SURF_DARK, "#252A36", 0.35), on="#E6E8EE", var="#A9AFBD", primary=INDIGO_DARK))


def phone(inner, theme, rtl=False, w=300):
    t = tokens()[theme]
    d = ' dir="rtl" lang="fa"' if rtl else ""
    return '<div class="phone"%s style="width:%spx;background:%s;color:%s;border-color:%s">%s</div>' % (d, w, t["bg"], t["on"], "#C4C9D4" if theme == "light" else "#3A3F4D", inner)


def top_bar(theme, mark):
    t = tokens()[theme]
    globe = ('<svg viewBox="0 0 24 24" width="24" height="24"><circle cx="12" cy="12" r="9" fill="none" stroke="%s" stroke-width="1.8"/>'
             '<path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" stroke="%s" stroke-width="1.5"/></svg>' % (t["on"], t["on"]))
    return '<div class="bar" style="background:%s;color:%s"><div class="bar-title">%s</div><div>%s</div></div>' % (t["surf"], t["on"], mark, globe)


def card(theme, inner, pad=16):
    return '<div class="card" style="background:%s;box-shadow:0 1px 3px rgba(0,0,0,.18);padding:%spx">%s</div>' % (tokens()[theme]["low"], pad, inner)


def button(theme, text):
    t = tokens()[theme]
    return '<div class="btn" style="background:%s;color:%s">%s</div>' % (t["primary"], "#FFFFFF" if theme == "light" else "#0B0F1A", text)


def mock_home(theme, rtl=False):
    t = tokens()[theme]
    title = "به Yamora خوش آمدید" if rtl else "Welcome to Yamora"
    msg = "برای شروع ساخت واژگان خود، اولین کارت را اضافه کنید." if rtl else "Add your first card to start building your vocabulary."
    btn = "افزودن کارت" if rtl else "Add a card"
    ws = "فارسی → English · زبان" if rtl else "Persian → English · Language"
    lock = '<div style="display:flex;justify-content:center;margin-bottom:6px" dir="ltr">%s</div>' % B.wordmark_svg(t["primary"], 190, lockup=True, tag=t["var"])
    body = ('<div class="ws" style="color:%s">%s</div>' % (t["primary"], ws) +
            card(theme, lock + '<div class="ct" style="color:%s">%s</div><div class="cm" style="color:%s">%s</div>%s' % (t["on"], title, t["var"], msg, button(theme, btn))))
    bar = top_bar(theme, '<div dir="ltr">%s</div>' % B.wordmark_svg(t["primary"], 104, cropped=True))
    return phone(bar + '<div class="scr">%s</div>' % body, theme, rtl)


def mock_about(theme):
    t = tokens()[theme]
    lock = B.wordmark_svg(t["primary"], 190, lockup=True, tag=t["var"])
    chev = lambda up: '<svg viewBox="0 0 24 24" width="24" height="24" style="transform:rotate(%sdeg)"><path d="M7 10l5 5 5-5" fill="none" stroke="%s" stroke-width="2"/></svg>' % (180 if up else 0, t["var"])
    collapsed = card(theme, '<div style="display:flex;align-items:center"><div style="flex:1"><div class="sec" style="color:%s">Appearance</div><div class="sm" style="color:%s">Follow system</div></div>%s</div>' % (t["primary"], t["var"], chev(False)), 12)
    expanded = card(theme, '<div style="display:flex;align-items:center"><div style="flex:1" class="sec"><span style="color:%s">About</span></div>%s</div>'
                    '<div style="display:flex;justify-content:center;margin:10px 0">%s</div>'
                    '<div class="cm" style="color:%s">Yamora 1.0.0</div><div class="sm" style="color:%s">An offline flashcard app with spaced repetition.</div>'
                    % (t["primary"], chev(True), lock, t["on"], t["var"]), 12)
    bar = top_bar(theme, '<div class="plain" style="color:%s">Settings</div>' % t["on"])
    return phone(bar + '<div class="scr" style="display:flex;flex-direction:column;gap:12px">%s%s</div>' % (collapsed, expanded), theme)


CSS = """
*{box-sizing:border-box} body{margin:0;background:#EEF0F5;color:#0F172A;font:15px/1.45 Inter,Roboto,'Segoe UI',Arial,sans-serif}
.wrap{width:1480px;margin:0 auto;padding:32px 40px 60px}
h1{font-size:30px;margin:0 0 4px} h2{font-size:21px;margin:0 0 4px} h3{font-size:14px;margin:18px 0 8px;color:#475569;text-transform:uppercase;letter-spacing:.06em}
.sub{color:#475569;margin:0 0 14px;max-width:1100px}
section{background:#fff;border:1px solid #D5DAE4;border-radius:16px;padding:26px 28px;margin:26px 0}
.banner{display:inline-block;font-weight:700;font-size:12px;letter-spacing:.05em;padding:4px 10px;border-radius:999px;margin-bottom:12px}
.appr{background:#DDF5E8;color:#0B5D34}.mock{background:#E7ECFF;color:#162B87}.hist{background:#ECEEF3;color:#475569}
.row{display:flex;flex-wrap:wrap;gap:22px;align-items:flex-start}
.tile{border:1px solid #D5DAE4;border-radius:12px;padding:16px;display:flex;flex-direction:column;align-items:center;gap:10px}
.cap{font-size:12px;color:#475569;text-align:center;max-width:220px}
.light{background:#F8F9FC}.dark{background:#111318;border-color:#363C4B;color:#C9CED9}.dark .cap{color:#A9AFBD}
.white{background:#FFFFFF}.black{background:#000000;border-color:#333;color:#ddd}.black .cap{color:#bbb}
.phone{border:2px solid;border-radius:26px;overflow:hidden}
.bar{display:flex;align-items:center;justify-content:space-between;padding:10px 14px;min-height:56px}
.bar-title{display:flex;align-items:center}.plain{font-size:20px;font-weight:600}
.scr{padding:12px 14px 22px;display:flex;flex-direction:column;gap:12px}
.ws{font-size:13px;font-weight:600}.card{border-radius:16px}
.ct{font-size:16px;font-weight:600;margin-bottom:4px}.cm{font-size:14px;margin-bottom:10px}.sm{font-size:12.5px}.sec{font-size:16px;font-weight:600}
.btn{display:inline-block;padding:9px 20px;border-radius:999px;font-size:14px;font-weight:600}
[dir=rtl] .ct,[dir=rtl] .cm,[dir=rtl] .ws{text-align:right}
.statusbar{display:flex;gap:18px;align-items:center;padding:10px 14px;border-radius:8px}
.noti{border-radius:16px;padding:12px;display:flex;gap:12px;align-items:center;width:330px}
code{background:#EEF0F5;padding:1px 5px;border-radius:4px;font-size:12.5px}
"""


def tc(inner, cap, cls="light"):
    return '<div class="tile %s">%s<div class="cap">%s</div></div>' % (cls, inner, cap)


def sec(sid, title, cls, banner, desc, body):
    return '<section id="%s"><span class="banner %s">%s</span><h2>%s</h2><p class="sub">%s</p>%s</section>' % (sid, cls, banner, title, desc, body)


APPROVED, MOCK, HIST_B = "APPROVED ARTWORK", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT", "HISTORICAL ALTERNATIVE — NOT SELECTED"


def build_sheet():
    il = B.icon_layout()
    gl = lambda fy, fd, size, c=A, pad=0.14: glyph_svg(c, fy, fd, size, pad)
    S = ['<h1>Yamora — brand review sheet</h1><p class="sub">Approved direction: wordmark <b>yamora.</b>, tagline <b>Languages and beyond.</b>, '
         'Brand Symbol <b>Concept A — Baseline</b>, Inter Display Bold / Medium, <code>#3B5BDB</code> / <code>#748FFC</code>. '
         'Artwork labelled <i>approved</i> is final; the screens and icon-under-mask images are <b>conceptual mockups, not application screenshots</b> '
         '(no device or emulator was available). Concepts B and C are historical alternatives.</p>'
         '<span class="banner appr">APPROVED ARTWORK</span> <span class="banner mock">CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT</span> <span class="banner hist">HISTORICAL ALTERNATIVE — NOT SELECTED</span>']
    # 1
    S.append(sec("s1", "1 · Wordmark, brand lockup and cropped wordmark", "appr", APPROVED,
                 "Outlined Inter Display Bold / Medium. The cropped wordmark is a tight-bounds variant for compact top bars; the master artwork is unchanged.",
                 '<div class="row">%s</div>' % "".join([
                     tc(B.wordmark_svg(INDIGO, 300), "Wordmark, light · #3B5BDB", "light"),
                     tc(B.wordmark_svg(INDIGO_DARK, 300), "Wordmark, dark · #748FFC", "dark"),
                     tc(B.wordmark_svg(INDIGO, 300, lockup=True, tag=TAG_LIGHT), "Brand lockup, light", "light"),
                     tc(B.wordmark_svg(INDIGO_DARK, 300, lockup=True, tag=TAG_DARK), "Brand lockup, dark", "dark"),
                     tc(B.wordmark_svg(INDIGO, 220, cropped=True), "Cropped wordmark (top bars), light", "white"),
                     tc(B.wordmark_svg(INDIGO_DARK, 220, cropped=True), "Cropped wordmark, dark", "dark")])))
    # 2
    r = '<div class="row">'
    r += tc(gl(INDIGO, INDIGO, 150), "Light background", "light") + tc(gl(INDIGO_DARK, INDIGO_DARK, 150), "Dark background", "dark")
    r += tc(gl("#000", "#000", 150), "Monochrome, black", "white") + tc(gl("#fff", "#fff", 150), "Monochrome, white", "black")
    r += tc(tile_svg(A, il, 150, rx=22), "App-icon tile (launcher gradient)", "light")
    r += tc("".join(gl(INDIGO, INDIGO, s) for s in (48, 32, 24, 16)), "Small sizes: 48 / 32 / 24 / 16 px", "light") + "</div>"
    hist = ""
    for key in ("b", "c"):
        c = CONCEPTS[key]
        dl = B.MINT_LIGHT if c["accent"] else INDIGO
        dd = B.MINT_DARK if c["accent"] else INDIGO_DARK
        hist += '<h3>Concept %s — %s (not selected)</h3><div class="row">' % (key.upper(), c["name"])
        hist += tc(gl(INDIGO, dl, 110, c), "Light", "light") + tc(gl(INDIGO_DARK, dd, 110, c), "Dark", "dark") + tc(gl("#000", "#000", 110, c), "Monochrome", "white")
        hist += tc(tile_svg(c, B.layout(c, 108, 31.5), 110, rx=22), "Tile", "light") + "</div>"
    S.append(sec("s2", "2 · Brand Symbol — Concept A (Baseline)", "appr", APPROVED,
                 "The wordmark's own <code>y</code> and period outlines (no text, no system font), set on the baseline with an 8-unit gap; centred optically (halfway between the bounding-box centre and the ink centroid).", r))
    S.append(sec("s2h", "Historical design alternatives", "hist", HIST_B,
                 "Explored before approval and kept only for the design record. Not for use in the product, stores or marketing.", hist))
    # 3
    m = '<div class="row">'
    for name, d in MASKS.items():
        m += tc(masked_svg(d, 120), name, "light")
    m += tc(masked_svg(MASKS["Circle"], 200, guides=True), "Circle with guides: 66 dp safe zone (dashed) and mask edge", "light")
    m += tc('<div style="display:flex;gap:8px">%s%s</div>' % (masked_svg(MASKS["Circle"], 120, mono=dict(bg="#E7ECFF", fg="#162B87")), masked_svg(MASKS["Circle"], 120, mono=dict(bg="#25346B", fg="#E7ECFF"))),
            "Themed (monochrome) icon, light / dark — approximated tones", "light") + "</div>"
    x0, y0, x1, y1, rmax = B.ink_extent(A, il)
    S.append(sec("s3", "3 · Android adaptive launcher and themed icon", "mock", MOCK,
                 "Rendered from the same geometry as the shipped drawables. Ink radius %s dp ≤ 33 dp (66 dp safe zone); ink box %s×%s dp." % (f(rmax), f(x1 - x0), f(y1 - y0)), m))
    # 4
    nl = B.notification_layout()
    sz = lambda col, s: layer_svg(A, nl, col, 24, "").replace('<svg ', '<svg width="%s" height="%s" ' % (s, s), 1)
    noti = '<div class="row">'
    noti += tc('<div class="statusbar" style="background:#1F1F1F">%s</div>' % "".join(sz("#FFFFFF", s) for s in (16, 24, 32, 48, 72)), "Status bar, white on dark — 16 / 24 / 32 / 48 / 72 px", "dark")
    noti += tc('<div class="statusbar" style="background:#F1F3F9">%s</div>' % "".join(sz("#1F1F1F", s) for s in (16, 24, 32, 48, 72)), "Status bar, dark on light", "light")
    circ = '<div style="width:40px;height:40px;border-radius:50%%;background:%s;display:flex;align-items:center;justify-content:center">%s</div>' % (INDIGO, sz("#FFFFFF", 24))
    noti += tc('<div class="noti" style="background:#2B2F3A;color:#E6E8EE">%s<div><b>Time to study</b><div style="font-size:13px;color:#B7BCC9">12 cards are ready to review.</div></div></div>' % circ, "Notification shade: small icon with the brand colour", "dark") + "</div>"
    S.append(sec("s4", "4 · Notification icon", "mock", MOCK, "A 24 dp monochrome alpha silhouette (20 dp ink width, 2 dp padding); Android supplies the tint. Sample text is illustrative.", noti))
    # 5
    sp = lambda bg, border: ('<div style="width:200px;height:380px;border-radius:22px;background:%s;display:flex;align-items:center;justify-content:center;border:2px solid %s">%s</div>' % (bg, border, splash_svg(144)))
    S.append(sec("s5", "5 · System splash screen", "mock", MOCK,
                 "288 dp canvas shown at half scale: the brand disc is 152 dp, inside the 160 dp safe circle. The splash only appears while the app starts (no custom delay).",
                 '<div class="row">%s%s%s</div>' % (tc(sp(BG_LIGHT, "#C4C9D4"), "Light splash on #F8F9FC", "white"), tc(sp(BG_DARK, "#3A3F4D"), "Dark splash on #111318", "dark"),
                                                      tc(splash_svg(288, guides=True), "Guides: 160 dp safe circle (red) and 192 dp mask (orange)", "light"))))
    # 6
    tile = lambda s, rx=0: tile_svg(A, il, s, rx=rx)
    fav = lambda s: tile_svg(A, B.favicon_layout(), s, rx=22)
    st = '<div class="row">' + tc(tile(128, 20), "Google Play icon, 512×512 full-bleed opaque square (Play applies its own mask; ≈20% shown)", "light")
    st += tc(tile(128, 22.37), "App Store icon master, 1024×1024 opaque, no pre-rounded corners (iOS mask ≈22% shown)", "light")
    st += tc(tile(128), "The exported masters: full-bleed square, no alpha channel", "light") + "</div>"
    st += '<h3>Website favicon set</h3><div class="row">' + tc('<div style="display:flex;gap:14px;align-items:flex-end">%s</div>' % "".join(fav(s) for s in (16, 32, 48, 96, 180)), "favicon.svg at 16 / 32 / 48 / 96 / 180 px (larger glyph, rounded tile)", "light") + "</div>"
    S.append(sec("s6", "6 · Google Play, App Store and favicon", "mock", MOCK, "Mask and corner radii are approximations for review; the exported PNG files are in <code>assets/store/</code> and <code>assets/favicon/</code>.", st))
    # 7
    xh = 48.2
    ink = (64.2, 15.0, 375.8, 80.8)
    cx0, cy0, cx1, cy1 = ink[0] - xh, ink[1] - xh, ink[2] + xh, ink[3] + xh
    ex = ('<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#FF3B6B" stroke-dasharray="4 3" stroke-width="1"/>' % (f(cx0), f(cy0), f(cx1 - cx0), f(cy1 - cy0)) +
          '<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#2F9E44" stroke-width="1"/>' % (f(ink[0]), f(ink[1]), f(ink[2] - ink[0]), f(ink[3] - ink[1])) +
          '<rect x="%s" y="%s" width="%s" height="%s" fill="#FF3B6B" opacity=".25"/>' % (f(cx0), f(ink[1]), f(xh), f(xh)))
    lk = (64.2, 15.0, 375.8, 133.6)
    lx0, ly0, lx1, ly1 = lk[0] - xh, lk[1] - xh, lk[2] + xh, lk[3] + xh
    ex2 = ('<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#FF3B6B" stroke-dasharray="4 3" stroke-width="1"/>' % (f(lx0), f(ly0), f(lx1 - lx0), f(ly1 - ly0)) +
           '<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#2F9E44" stroke-width="1"/>' % (f(lk[0]), f(lk[1]), f(lk[2] - lk[0]), f(lk[3] - lk[1])))
    pad = lambda a, b, c_, d: "%s %s %s %s" % (f(a - 6), f(b - 6), f(c_ - a + 12), f(d - b + 12))
    cs = tc(B.wordmark_svg(INDIGO, 380, extra=ex, viewbox=pad(cx0, cy0, cx1, cy1)), "Wordmark clear space: x = height of the “a” ≈ 48 units on every side, measured from the ink (green)", "white")
    cs += tc(B.wordmark_svg(INDIGO, 380, lockup=True, tag=TAG_LIGHT, extra=ex2, viewbox=pad(lx0, ly0, lx1, ly1)), "Lockup clear space (same x)", "white")
    sym_x = 0.5 * 71.7
    ms = "".join(tc(B.wordmark_svg(INDIGO, w), "Wordmark artwork width %d px%s" % (w, " — minimum" if w == 72 else ""), "white") for w in (72, 96, 160))
    ms += "".join(tc(B.wordmark_svg(INDIGO, w, lockup=True, tag=TAG_LIGHT), "Lockup artwork width %d px%s" % (w, " — minimum" if w == 192 else (" — too small" if w == 120 else "")), "white") for w in (120, 192, 260))
    ms += tc("".join(gl(INDIGO, INDIGO, s) for s in (16, 24, 32, 48)), "Brand Symbol: 16 px absolute minimum (favicon), 24 px preferred", "white")
    S.append(sec("s7", "7 · Clear space and minimum sizes", "appr", APPROVED,
                 "Shown at 1× CSS pixels. Minimum artwork width: wordmark 72 px, cropped wordmark 64 px, lockup 192 px, symbol 16 px (24 px preferred).",
                 '<div class="row">%s</div><h3>Minimum sizes</h3><div class="row">%s</div>' % (cs, ms)))
    S.append(sec("s8", "8 · GitHub social preview (1280×640)", "appr", APPROVED,
                 "<code>docs/brand/assets/yamora-social-preview.png</code>. Prepared only: it is not applied to the repository settings.",
                 '<img src="../assets/yamora-social-preview.png" style="width:640px;border:1px solid #D5DAE4;border-radius:8px"/>'))
    S.append(sec("s9", "9 · Home header (cropped wordmark in the top bar)", "mock", MOCK,
                 "Light, dark and right-to-left (Persian). The bar mirrors in RTL; the wordmark art stays left-to-right (its dot stays on the right). Drawn from the app's tokens; not a screenshot.",
                 '<div class="row">%s%s%s</div>' % (mock_home("light"), mock_home("dark"), mock_home("light", rtl=True))))
    S.append(sec("s10", "10 · Welcome and About (brand lockup)", "mock", MOCK,
                 "The lockup sits at the top of the existing Welcome card and of the expanded About section. Strings are the app's own; layout is approximate.",
                 '<div class="row">%s%s%s%s</div>' % (phone(top_bar("light", '<div class="plain" style="color:#0F172A">Settings</div>') + '<div class="scr">' + card("light", '<div style="display:flex;justify-content:center;margin:2px 0 10px">%s</div><div class="ct" style="color:#0F172A">Welcome to Yamora</div><div class="cm" style="color:#5A6272">Add your first card to start building your vocabulary.</div>%s' % (B.wordmark_svg(INDIGO, 190, lockup=True, tag="#5A6272"), button("light", "Add a card"))) + '</div>', "light"), "",
                                                           mock_about("light"), mock_about("dark"))))
    return '<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Yamora brand review sheet</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (CSS, "".join(S))


if __name__ == "__main__":
    build_masters()
    B.write_android_drawables()
    build_exports()
    write(os.path.join(PREVIEWS, "review-sheet.html"), build_sheet())
    print("masters, Android drawables, export manifest and review sheet written")
