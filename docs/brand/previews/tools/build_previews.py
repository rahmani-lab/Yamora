#!/usr/bin/env python3
"""
Builds the PRELIMINARY Yamora brand symbol concepts and the visual review sheet.

  python3 docs/brand/previews/tools/build_previews.py   # writes assets/symbol/*.svg + previews/review-sheet.html
  node    docs/brand/previews/tools/render.js           # renders the PNGs (needs Playwright + Chromium)

Standard library only. The glyph outlines are read from docs/brand/assets/yamora-wordmark-light.svg
(outlined Inter Display Bold), so the symbol is derived from the wordmark and needs no font.
Everything produced here is a concept for review, not final artwork.
"""
import math
import os
import re
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
BRAND = os.path.normpath(os.path.join(HERE, "..", ".."))
ASSETS = os.path.join(BRAND, "assets")
SYMBOLS = os.path.join(ASSETS, "symbol")
PREVIEWS = os.path.join(BRAND, "previews")
NS = "{http://www.w3.org/2000/svg}"

# ----------------------------------------------------------------------------- source glyphs
_root = ET.parse(os.path.join(ASSETS, "yamora-wordmark-light.svg")).getroot()
_group = _root.find(NS + "g")
WM_TRANSLATE = tuple(float(v) for v in re.match(r"translate\(([-\d.]+) ([-\d.]+)\)", _group.get("transform")).groups())
WM_PATHS = [p.get("d") for p in _group.findall(NS + "path")]  # y a m o r a .
Y_D, DOT_D = WM_PATHS[0], WM_PATHS[6]
# Exact outline bounds (x0, y0, x1, y1) in wordmark units, baseline at y=0 (measured with fontTools).
Y_BOX = (0.527, -46.406, 49.351, 18.369)
DOT_BOX = (297.250, -14.150, 312.150, 0.791)
DOT_W = DOT_BOX[2] - DOT_BOX[0]

# ----------------------------------------------------------------------------- brand colours
INDIGO = "#3B5BDB"        # primary (light)
INDIGO_DARK = "#748FFC"   # primary (dark)
INDIGO_END = "#5C7CFA"    # end of the current launcher-background gradient
MINT_LIGHT = "#0CA678"    # Indigo palette secondary (light)
MINT_DARK = "#38D9A9"     # Indigo palette secondary (dark)
INK = "#0F172A"
BG_LIGHT, SURF_LIGHT = "#F8F9FC", "#FFFFFF"
BG_DARK, SURF_DARK = "#111318", "#1B1E26"


def lerp_hex(a, b, t):
    pa = [int(a[i:i + 2], 16) for i in (1, 3, 5)]
    pb = [int(b[i:i + 2], 16) for i in (1, 3, 5)]
    return "#%02X%02X%02X" % tuple(round(x + (y - x) * t) for x, y in zip(pa, pb))


# ----------------------------------------------------------------------------- symbol concepts
def part(d, box, scale, place_x=None, place_y=None, anchor="bl", role="y"):
    """A glyph path scaled by `scale` about its own origin, then translated.
    anchor 'bl' places the box's bottom-left corner at (place_x, place_y)."""
    x0, y0, x1, y1 = box
    sx0, sy0, sx1, sy1 = x0 * scale, y0 * scale, x1 * scale, y1 * scale
    tx = place_x - sx0
    ty = place_y - sy1
    return dict(d=d, role=role, scale=scale, tx=tx, ty=ty,
                bbox=(sx0 + tx, sy0 + ty, sx1 + tx, sy1 + ty))


def build_concepts():
    y_w = Y_BOX[2] - Y_BOX[0]
    out = {}
    # A — Baseline: the wordmark's own "y" and its period, set together on the baseline.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], role="y")
    gap = 8.0
    dot = part(DOT_D, DOT_BOX, 1.0, y["bbox"][2] + gap, 0.791, role="dot")
    out["a"] = dict(name="Baseline", blurb="The wordmark's y and period, unchanged, set together on the baseline.",
                    parts=[y, dot], accent=False)
    # B — Spark: slightly larger period (optically balances the heavy y) in the accent colour.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], role="y")
    s = 1.45
    dot = part(DOT_D, DOT_BOX, s, y["bbox"][2] + 6.0, 0.791, role="dot")
    out["b"] = dict(name="Spark", blurb="A larger period in the accent colour; the y keeps its Inter Display Bold shape.",
                    parts=[y, dot], accent=True)
    # C — Tucked: the period sits in the empty space under the y's right arm, so the mark is compact and near-square.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], role="y")
    s = 1.15
    dot_w = DOT_W * s
    dot = part(DOT_D, DOT_BOX, s, y["bbox"][2] - dot_w + 6.0, Y_BOX[3], role="dot")
    out["c"] = dict(name="Tucked", blurb="The period tucks under the y's right arm for a compact, near-square mark.",
                    parts=[y, dot], accent=False)
    for c in out.values():
        xs0 = min(p["bbox"][0] for p in c["parts"]); ys0 = min(p["bbox"][1] for p in c["parts"])
        xs1 = max(p["bbox"][2] for p in c["parts"]); ys1 = max(p["bbox"][3] for p in c["parts"])
        c["bbox"] = (xs0, ys0, xs1, ys1)
    return out


CONCEPTS = build_concepts()


def f(v):
    return ("%.3f" % v).rstrip("0").rstrip(".")


def glyph_group(c, fill_y, fill_dot, k=None, cx=54, cy=54):
    """Inline <g> for the concept. With k, the bbox centre is moved to (cx, cy) at scale k."""
    x0, y0, x1, y1 = c["bbox"]
    mx, my = (x0 + x1) / 2, (y0 + y1) / 2
    inner = "".join(
        '<path transform="translate(%s %s) scale(%s)" fill="%s" d="%s"/>' % (
            f(p["tx"]), f(p["ty"]), f(p["scale"]), fill_dot if p["role"] == "dot" else fill_y, p["d"])
        for p in c["parts"])
    if k is None:
        return "<g>%s</g>" % inner
    return '<g transform="translate(%s %s) scale(%s) translate(%s %s)">%s</g>' % (f(cx), f(cy), f(k), f(-mx), f(-my), inner)


def icon_scale(c, diag=58.0):
    x0, y0, x1, y1 = c["bbox"]
    return diag / math.hypot(x1 - x0, y1 - y0)


_uid = [0]


def uid(prefix):
    _uid[0] += 1
    return "%s%d" % (prefix, _uid[0])


def gradient_defs(gid):
    return ('<linearGradient id="%s" x1="0" y1="0" x2="108" y2="108" gradientUnits="userSpaceOnUse">'
            '<stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/></linearGradient>' % (gid, INDIGO, INDIGO_END))


def tile_inner(key, gid, glyph_scale=1.0):
    """108x108 icon art: brand gradient + white glyph (+ mint dot for the accent concept)."""
    c = CONCEPTS[key]
    k = icon_scale(c) * glyph_scale
    dot = MINT_DARK if c["accent"] else "#FFFFFF"
    return ('<rect width="108" height="108" fill="url(#%s)"/>' % gid) + glyph_group(c, "#FFFFFF", dot, k)


def svg_tile(key, size=108, rx=0, extra=""):
    gid = uid("g")
    r = ' rx="%s"' % f(rx * 108 / 100) if rx else ""
    clip = ""
    inner = tile_inner(key, gid)
    if rx:
        cid = uid("c")
        clip = '<clipPath id="%s"><rect width="108" height="108" rx="%s"/></clipPath>' % (cid, f(rx * 108 / 100))
        inner = '<g clip-path="url(#%s)">%s</g>' % (cid, inner)
    return ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="%s" height="%s">'
            '<defs>%s%s</defs>%s%s</svg>' % (size, size, gradient_defs(gid), clip, inner, extra))


def svg_glyph(key, fill_y, fill_dot, size=None, pad=0.14, bg=None, title=None):
    c = CONCEPTS[key]
    x0, y0, x1, y1 = c["bbox"]
    w, h = x1 - x0, y1 - y0
    side = max(w, h) * (1 + 2 * pad)
    vx = (x0 + x1) / 2 - side / 2
    vy = (y0 + y1) / 2 - side / 2
    wh = ' width="%s" height="%s"' % (size, size) if size else ""
    t = "<title>%s</title>" % title if title else ""
    b = '<rect x="%s" y="%s" width="%s" height="%s" fill="%s"/>' % (f(vx), f(vy), f(side), f(side), bg) if bg else ""
    return ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="%s %s %s %s"%s role="img">%s%s%s</svg>' % (
        f(vx), f(vy), f(side), f(side), wh, t, b, glyph_group(c, fill_y, fill_dot)))


# ----------------------------------------------------------------------------- masks (72dp visible area of a 108dp icon)
def superellipse(n=4.0, r=36.0, cx=54.0, cy=54.0, steps=96):
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        ct, st = math.cos(t), math.sin(t)
        x = cx + r * math.copysign(abs(ct) ** (2 / n), ct)
        y = cy + r * math.copysign(abs(st) ** (2 / n), st)
        pts.append("%s,%s" % (f(x), f(y)))
    return "M" + " L".join(pts) + " Z"


MASKS = {
    "Circle": "M18 54 A36 36 0 1 1 90 54 A36 36 0 1 1 18 54 Z",
    "Squircle": superellipse(4.0),
    "Rounded square": "M34 18 H74 A16 16 0 0 1 90 34 V74 A16 16 0 0 1 74 90 H34 A16 16 0 0 1 18 74 V34 A16 16 0 0 1 34 18 Z",
    "Teardrop": "M18 54 A36 36 0 0 1 54 18 L84 18 Q90 18 90 24 L90 54 A36 36 0 0 1 54 90 A36 36 0 0 1 18 54 Z",
}


def svg_masked(key, mask_d, guides=True, size=120, mono=None, bg_hex=None):
    """Adaptive-icon preview: 108dp layers cropped by a launcher mask (shown on a neutral wallpaper)."""
    gid, cid = uid("g"), uid("m")
    c = CONCEPTS[key]
    k = icon_scale(c)
    if mono:
        art = '<rect width="108" height="108" fill="%s"/>' % mono["bg"] + glyph_group(c, mono["fg"], mono["fg"], k)
    else:
        art = tile_inner(key, gid)
    g = ""
    if guides:
        g = ('<circle cx="54" cy="54" r="33" fill="none" stroke="#FF3B6B" stroke-width="0.7" stroke-dasharray="2 2"/>'
             '<path d="%s" fill="none" stroke="#FF3B6B" stroke-width="0.5" opacity="0.8"/>' % mask_d)
    return ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="%s" height="%s">'
            '<defs>%s<clipPath id="%s"><path d="%s"/></clipPath></defs>'
            '<g clip-path="url(#%s)">%s</g>%s</svg>' % (size, size, gradient_defs(gid), cid, mask_d, cid, art, g))


# ----------------------------------------------------------------------------- wordmark helpers
def wordmark_inner(fill):
    return '<g fill="%s" transform="translate(%s %s)">%s</g>' % (
        fill, f(WM_TRANSLATE[0]), f(WM_TRANSLATE[1]), "".join('<path d="%s"/>' % d for d in WM_PATHS))


def tagline_inner(fill):
    r = ET.parse(os.path.join(ASSETS, "yamora-lockup-light.svg")).getroot()
    g = r.findall(NS + "g")[1]
    tr = re.match(r"translate\(([-\d.]+) ([-\d.]+)\)", g.get("transform")).groups()
    return '<g fill="%s" transform="translate(%s %s)">%s</g>' % (
        fill, tr[0], tr[1], "".join('<path d="%s"/>' % p.get("d") for p in g.findall(NS + "path")))


def wordmark_svg(fill, width, extra="", viewbox="0 0 440 112", lockup=False, tag=None):
    vb = viewbox if not lockup else "0 0 440 155"
    body = wordmark_inner(fill) + (tagline_inner(tag or fill) if lockup else "")
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="%s" width="%s" role="img" aria-label="Yamora">%s%s</svg>' % (vb, width, body, extra)


# ----------------------------------------------------------------------------- the review sheet
def build_files():
    os.makedirs(SYMBOLS, exist_ok=True)
    for key, c in CONCEPTS.items():
        base = "yamora-symbol-%s-%s" % (key, c["name"].lower())
        title = "Yamora symbol concept %s (%s) - preliminary" % (key.upper(), c["name"])
        dot_light = MINT_LIGHT if c["accent"] else INDIGO
        dot_dark = MINT_DARK if c["accent"] else INDIGO_DARK
        files = {
            base + "-tile.svg": svg_tile(key, size=None).replace(' width="None" height="None"', ""),
            base + "-glyph-light.svg": svg_glyph(key, INDIGO, dot_light, title=title),
            base + "-glyph-dark.svg": svg_glyph(key, INDIGO_DARK, dot_dark, title=title),
            base + "-mono.svg": svg_glyph(key, "#000000", "#000000", title=title),
        }
        for name, content in files.items():
            with open(os.path.join(SYMBOLS, name), "w", encoding="utf-8") as fh:
                fh.write(content + "\n")


def surface_colors():
    # ElevatedCard in the app uses surfaceContainerLow = lerp(surface, surfaceVariant, 0.35).
    return dict(
        light=dict(bg=BG_LIGHT, surf=SURF_LIGHT, low=lerp_hex(SURF_LIGHT, "#EFF2F7", 0.35), on="#0F172A", var="#5A6272", primary=INDIGO, outline="#D5DAE4", container="#E7ECFF", oncont="#162B87"),
        dark=dict(bg=BG_DARK, surf=SURF_DARK, low=lerp_hex(SURF_DARK, "#252A36", 0.35), on="#E6E8EE", var="#A9AFBD", primary=INDIGO_DARK, outline="#363C4B", container="#25346B", oncont="#E7ECFF"),
    )


def phone(inner, theme, rtl=False, w=300, h=None, label=""):
    t = surface_colors()[theme]
    d = ' dir="rtl" lang="fa"' if rtl else ""
    hh = "min-height:%spx;" % h if h else ""
    return ('<div class="phone"%s style="width:%spx;%sbackground:%s;color:%s;border-color:%s">%s</div>' % (
        d, w, hh, t["bg"], t["on"], "#C4C9D4" if theme == "light" else "#3A3F4D", inner))


def top_bar(theme, mark_html, rtl=False):
    t = surface_colors()[theme]
    globe = ('<svg viewBox="0 0 24 24" width="24" height="24"><circle cx="12" cy="12" r="9" fill="none" stroke="%s" stroke-width="1.8"/>'
             '<path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" stroke="%s" stroke-width="1.5"/></svg>' % (t["on"], t["on"]))
    return ('<div class="bar" style="background:%s;color:%s"><div class="bar-title">%s</div><div class="bar-act">%s</div></div>' % (t["surf"], t["on"], mark_html, globe))


def card(theme, inner, pad=16):
    t = surface_colors()[theme]
    return '<div class="card" style="background:%s;box-shadow:0 1px 3px rgba(0,0,0,.18);padding:%spx">%s</div>' % (t["low"], pad, inner)


def button(theme, text):
    t = surface_colors()[theme]
    fg = "#FFFFFF" if theme == "light" else "#0B0F1A"
    return '<div class="btn" style="background:%s;color:%s">%s</div>' % (t["primary"], fg, text)


def mock_home(theme, rtl=False):
    t = surface_colors()[theme]
    wm = wordmark_svg(t["primary"], 104)
    title = "به Yamora خوش آمدید" if rtl else "Welcome to Yamora"
    msg = "برای شروع ساخت واژگان خود، اولین کارت را اضافه کنید." if rtl else "Add your first card to start building your vocabulary."
    btn = "افزودن کارت" if rtl else "Add a card"
    ws = "فارسی → English · زبان" if rtl else "Persian → English · Language"
    body = ('<div class="ws" style="color:%s">%s</div>' % (t["primary"], ws) +
            card(theme, '<div class="ct" style="color:%s">%s</div><div class="cm" style="color:%s">%s</div>%s' % (t["on"], title, t["var"], msg, button(theme, btn))))
    # The wordmark art is always left-to-right; the bar itself mirrors in RTL.
    bar = top_bar(theme, '<div dir="ltr">%s</div>' % wm, rtl)
    return phone(bar + '<div class="scr">%s</div>' % body, theme, rtl)


def mock_welcome(theme):
    t = surface_colors()[theme]
    lock = wordmark_svg(t["primary"], 200, lockup=True, tag=t["var"])
    inner = ('<div style="display:flex;justify-content:center;margin-bottom:6px">%s</div>'
             '<div class="ct" style="color:%s">Welcome to Yamora</div><div class="cm" style="color:%s">Add your first card to start building your vocabulary.</div>%s'
             % (lock, t["on"], t["var"], button(theme, "Add a card")))
    return phone(top_bar(theme, '<div class="plain" style="color:%s">Home</div>' % t["on"]) + '<div class="scr">%s</div>' % card(theme, inner), theme)


def mock_about(theme):
    t = surface_colors()[theme]
    lock = wordmark_svg(t["primary"], 200, lockup=True, tag=t["var"])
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
.prelim{background:#FFF1D6;color:#8A4B00} .mock{background:#E7ECFF;color:#162B87} .real{background:#DDF5E8;color:#0B5D34}
.row{display:flex;flex-wrap:wrap;gap:22px;align-items:flex-start}
.tile{border:1px solid #D5DAE4;border-radius:12px;padding:16px;display:flex;flex-direction:column;align-items:center;gap:10px}
.cap{font-size:12px;color:#475569;text-align:center;max-width:220px}
.light{background:#F8F9FC}.dark{background:#111318;border-color:#363C4B;color:#C9CED9}.dark .cap{color:#A9AFBD}
.white{background:#FFFFFF}.black{background:#000000;border-color:#333;color:#ddd}.black .cap{color:#bbb}
.phone{border:2px solid;border-radius:26px;overflow:hidden;position:relative}
.bar{display:flex;align-items:center;justify-content:space-between;padding:10px 14px;min-height:56px}
.bar-title{display:flex;align-items:center}.plain{font-size:20px;font-weight:600}
.scr{padding:12px 14px 22px;display:flex;flex-direction:column;gap:12px}
.ws{font-size:13px;font-weight:600}.card{border-radius:16px}
.ct{font-size:16px;font-weight:600;margin-bottom:4px}.cm{font-size:14px;margin-bottom:10px}.sm{font-size:12.5px}.sec{font-size:16px;font-weight:600}
.btn{display:inline-block;padding:9px 20px;border-radius:999px;font-size:14px;font-weight:600}
[dir=rtl] .ct,[dir=rtl] .cm,[dir=rtl] .ws{text-align:right}
table{border-collapse:collapse;font-size:13px}td,th{border:1px solid #D5DAE4;padding:5px 9px;text-align:left}
.swatch{display:inline-block;width:12px;height:12px;border-radius:3px;vertical-align:-1px;margin-right:6px;border:1px solid #0003}
.clear{background:repeating-conic-gradient(#f3f4f8 0 25%,#fff 0 50%) 0 0/16px 16px}
.statusbar{display:flex;gap:18px;align-items:center;padding:10px 14px;border-radius:8px}
.noti{border-radius:16px;padding:12px;display:flex;gap:12px;align-items:center;width:330px}
code{background:#EEF0F5;padding:1px 5px;border-radius:4px;font-size:12.5px}
"""


def tilecard(inner, cap, cls="light"):
    return '<div class="tile %s">%s<div class="cap">%s</div></div>' % (cls, inner, cap)


def section(sid, title, banner_cls, banner, desc, body):
    return ('<section id="%s"><span class="banner %s">%s</span><h2>%s</h2><p class="sub">%s</p>%s</section>' % (sid, banner_cls, banner, title, desc, body))


def build_sheet():
    S = []
    S.append('<h1>Yamora — brand review sheet</h1><p class="sub"><b>Preliminary — pending final approval.</b> '
             'Everything here is a concept: wordmark and lockup are the supplied drafts, the symbols are new concepts derived from the wordmark, '
             'and the screens are <b>conceptual mockups drawn from the app\'s design tokens, not screenshots of the application</b>. '
             'No live icon or screen has been changed.</p>'
             '<span class="banner prelim">PRELIMINARY CONCEPTS</span> <span class="banner mock">CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT</span> '
             '<span class="banner real">SUPPLIED DRAFT ARTWORK</span>')

    # 1 wordmarks + lockups
    def on(cls, inner, cap):
        return tilecard(inner, cap, cls)
    wm = "".join([
        on("light", wordmark_svg(INDIGO, 300), "Wordmark, light · #3B5BDB"),
        on("dark", wordmark_svg(INDIGO_DARK, 300), "Wordmark, dark · #748FFC"),
        on("light", wordmark_svg(INDIGO, 300, lockup=True, tag="#475569"), "Brand lockup, light · #3B5BDB / #475569"),
        on("dark", wordmark_svg(INDIGO_DARK, 300, lockup=True, tag="#A9AFBD"), "Brand lockup, dark · #748FFC / #A9AFBD"),
    ])
    S.append(section("s1", "1 · Wordmark and brand lockup", "real", "SUPPLIED DRAFT ARTWORK",
                     "Outlined Inter Display Bold (wordmark) and Medium (tagline); the trailing dot is on the right in every locale.", '<div class="row">%s</div>' % wm))

    # 2 symbol concepts on light / dark / mono
    rows = ""
    for key, c in CONCEPTS.items():
        dl = MINT_LIGHT if c["accent"] else INDIGO
        dd = MINT_DARK if c["accent"] else INDIGO_DARK
        rows += '<h3>Concept %s — %s</h3><p class="sub">%s</p><div class="row">' % (key.upper(), c["name"], c["blurb"])
        rows += on("light", svg_glyph(key, INDIGO, dl, 150), "Light background")
        rows += on("dark", svg_glyph(key, INDIGO_DARK, dd, 150), "Dark background")
        rows += on("white", svg_glyph(key, "#000", "#000", 150), "Monochrome, black on white")
        rows += on("black", svg_glyph(key, "#fff", "#fff", 150), "Monochrome, white on black")
        rows += on("light", svg_tile(key, 150, rx=22), "App-icon tile (indigo gradient)")
        rows += on("light", "".join(svg_glyph(key, INDIGO, dl, s) for s in (48, 32, 24, 16)), "Small sizes: 48 / 32 / 24 / 16 px")
        rows += "</div>"
    S.append(section("s2", "2 · Brand symbol concepts (lowercase y.)", "prelim", "PRELIMINARY CONCEPTS",
                     "Three refinements of the lettermark, all built from the wordmark's own Inter Display Bold <code>y</code> and period; none refers to a learning subject. "
                     "A and C are single-colour; B uses the existing Indigo-palette accent (#0CA678 light / #38D9A9 dark) for the period.", rows))

    # 3 adaptive icon masks
    masks = ""
    for key, c in CONCEPTS.items():
        masks += '<h3>Concept %s — %s</h3><div class="row">' % (key.upper(), c["name"])
        for mname, md in MASKS.items():
            masks += tilecard(svg_masked(key, md, guides=False, size=120), "%s" % mname, "light")
        masks += tilecard(svg_masked(key, MASKS["Circle"], guides=True, size=190), "Circle with guides: 66dp safe zone (dashed) and mask edge", "light")
        masks += tilecard(
            '<div style="display:flex;gap:8px">' +
            svg_masked(key, MASKS["Circle"], guides=False, size=120, mono=dict(bg="#E7ECFF", fg="#162B87")) +
            svg_masked(key, MASKS["Circle"], guides=False, size=120, mono=dict(bg="#25346B", fg="#E7ECFF")) + '</div>',
            "Themed (monochrome) icon, light / dark theming — approximated tones", "light")
        masks += "</div>"
    S.append(section("s3", "3 · Android adaptive icon masks and themed icon", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "108dp layers cropped by four common launcher masks; the artwork stays inside the 66dp safe zone. The themed icon uses the symbol alone, single-colour, on a tinted disc (tones approximated from the existing indigo container colours; real tones come from the user's wallpaper).", masks))

    # 4 notification, splash, stores, favicon
    notif = splash = stores = fav = ""
    for key, c in CONCEPTS.items():
        sizes = "".join(svg_glyph(key, "#FFFFFF", "#FFFFFF", s, pad=0.08) for s in (16, 24, 32, 48, 72))
        sizes_l = "".join(svg_glyph(key, "#1F1F1F", "#1F1F1F", s, pad=0.08) for s in (16, 24, 32, 48, 72))
        dot = "#FFFFFF"
        circ = ('<div style="width:40px;height:40px;border-radius:50%%;background:%s;display:flex;align-items:center;justify-content:center">%s</div>' % (INDIGO, svg_glyph(key, "#fff", "#fff", 24, pad=0.05)))
        notif += ('<h3>Concept %s — %s</h3><div class="row">' % (key.upper(), c["name"]) +
                  tilecard('<div class="statusbar" style="background:#1F1F1F">%s</div>' % sizes, "Status bar, white glyph on dark — 16 / 24 / 32 / 48 / 72 px", "dark") +
                  tilecard('<div class="statusbar" style="background:#F1F3F9">%s</div>' % sizes_l, "Status bar, dark glyph on light", "light") +
                  tilecard('<div class="noti" style="background:#2B2F3A;color:#E6E8EE">%s<div><b>Time to study</b><div style="font-size:13px;color:#B7BCC9">12 cards are ready to review.</div></div></div>' % circ, "Notification shade, 24dp small icon on the brand circle", "dark") + "</div>")
        sp_l = ('<div style="width:200px;height:380px;border-radius:22px;background:%s;display:flex;align-items:center;justify-content:center;border:2px solid #C4C9D4">%s</div>' % (BG_LIGHT, svg_masked(key, MASKS["Circle"], guides=False, size=112)))
        sp_d = ('<div style="width:200px;height:380px;border-radius:22px;background:%s;display:flex;align-items:center;justify-content:center;border:2px solid #3A3F4D">%s</div>' % (BG_DARK, svg_masked(key, MASKS["Circle"], guides=False, size=112)))
        splash += '<h3>Concept %s — %s</h3><div class="row">%s%s</div>' % (key.upper(), c["name"], tilecard(sp_l, "System splash (light): symbol in the splash icon circle on #F8F9FC. No custom delay.", "white"), tilecard(sp_d, "System splash (dark) on #111318", "dark"))
        stores += ('<h3>Concept %s — %s</h3><div class="row">' % (key.upper(), c["name"]) +
                   tilecard(svg_tile(key, 128, rx=20), "Google Play icon 512×512 (Play applies its own rounded mask; ≈20% shown)", "light") +
                   tilecard(svg_tile(key, 128, rx=22.37), "App Store icon 1024×1024 — opaque, square art; iOS applies its own mask (≈22% shown)", "light") +
                   tilecard('<div style="width:128px;height:128px;background:%s;overflow:hidden">%s</div>' % ("#000", svg_tile(key, 128, rx=0)), "App Store source art: full-bleed square, no transparency, no pre-rounded corners", "light") +
                   "</div>")
        tab = lambda theme, bg, fg: ('<div style="background:%s;color:%s;border-radius:8px 8px 0 0;padding:6px 12px;display:flex;gap:8px;align-items:center;width:220px;font-size:12px">%s<span>Yamora</span></div>' % (bg, fg, svg_tile(key, 16, rx=22)))
        fav += ('<h3>Concept %s — %s</h3><div class="row">' % (key.upper(), c["name"]) +
                tilecard('<div style="display:flex;gap:14px;align-items:flex-end">%s</div>' % "".join(svg_tile(key, s, rx=22) for s in (16, 32, 48, 96, 180)), "Favicon / touch icon at 16 / 32 / 48 / 96 / 180 px (tile)", "light") +
                tilecard('<div style="display:flex;gap:14px;align-items:flex-end">%s</div>' % "".join(svg_glyph(key, INDIGO, MINT_LIGHT if c["accent"] else INDIGO, s, pad=0.04) for s in (16, 32, 48)), "Glyph-only favicon on light (more legible at 16 px)", "white") +
                tilecard(tab("l", "#E8EAF0", "#1F1F1F") + '<div style="height:6px;background:#E8EAF0;width:220px"></div>', "Browser tab mock, light", "light") +
                tilecard(tab("d", "#35363A", "#E8EAED"), "Browser tab mock, dark", "dark") + "</div>")
    S.append(section("s4", "4 · Notification icon at small sizes", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "Android draws a status-bar small icon as a single-colour alpha mask: the symbol is shown flat, white (or dark on light), with no gradient or accent. Detail below ≈ 2px disappears; the concepts use only two heavy shapes.", notif))
    S.append(section("s5", "5 · System splash screen", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "Android 12+ shows the app icon in a circular mask on a solid colour; the colour pair stays #F8F9FC / #111318 as today.", splash))
    S.append(section("s6", "6 · Google Play icon, App Store icon and favicon", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "One source artwork feeds every store size. Final exports (512×512 Play, 1024×1024 App Store, ICO/PNG favicons) wait for symbol approval.", stores + fav))

    # 7 clear space + minimum size
    xh = 48.2
    ink = (64.2, 15.0, 375.8, 80.8)
    cx0, cy0, cx1, cy1 = ink[0] - xh, ink[1] - xh, ink[2] + xh, ink[3] + xh
    clear_extra = ('<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#FF3B6B" stroke-dasharray="4 3" stroke-width="1"/>' % (f(cx0), f(cy0), f(cx1 - cx0), f(cy1 - cy0)) +
                   '<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#2F9E44" stroke-width="1"/>' % (f(ink[0]), f(ink[1]), f(ink[2] - ink[0]), f(ink[3] - ink[1])) +
                   '<rect x="%s" y="%s" width="%s" height="%s" fill="#FF3B6B" opacity=".25"/>' % (f(cx0), f(ink[1]), f(xh), f(xh)) +
                   '<text x="%s" y="%s" font-size="22" fill="#FF3B6B" text-anchor="middle" font-family="Arial">x</text>' % (f(cx0 + xh / 2), f(ink[1] + xh / 2 + 7)))
    lk_ink = (64.2, 15.0, 375.8, 133.6)
    lcx0, lcy0, lcx1, lcy1 = lk_ink[0] - xh, lk_ink[1] - xh, lk_ink[2] + xh, lk_ink[3] + xh
    lk_extra = ('<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#FF3B6B" stroke-dasharray="4 3" stroke-width="1"/>' % (f(lcx0), f(lcy0), f(lcx1 - lcx0), f(lcy1 - lcy0)) +
                '<rect x="%s" y="%s" width="%s" height="%s" fill="none" stroke="#2F9E44" stroke-width="1"/>' % (f(lk_ink[0]), f(lk_ink[1]), f(lk_ink[2] - lk_ink[0]), f(lk_ink[3] - lk_ink[1])))
    cs = "".join([
        tilecard(wordmark_svg(INDIGO, 380, extra=clear_extra, viewbox="%s %s %s %s" % (f(cx0 - 6), f(cy0 - 6), f(cx1 - cx0 + 12), f(cy1 - cy0 + 12))),
                 "Wordmark clear space (proposed): x = height of the “a” ≈ 48 units on every side, measured from the ink (green)", "white"),
        tilecard(wordmark_svg(INDIGO, 380, lockup=True, tag="#475569", extra=lk_extra).replace('viewBox="0 0 440 155"', 'viewBox="%s %s %s %s"' % (f(lcx0 - 6), f(lcy0 - 6), f(lcx1 - lcx0 + 12), f(lcy1 - lcy0 + 12))),
                 "Lockup clear space (same x)", "white"),
    ])
    ms = "".join(tilecard(wordmark_svg(INDIGO, w), "Wordmark artwork width %d px%s" % (w, " — proposed minimum" if w == 72 else ""), "white") for w in (72, 96, 160))
    ms += "".join(tilecard(wordmark_svg(INDIGO, w, lockup=True, tag="#475569"), "Lockup artwork width %d px%s" % (w, " — proposed minimum" if w == 192 else (" — too small: tagline illegible" if w == 120 else "")), "white") for w in (120, 192, 260))
    S.append(section("s7", "7 · Clear space and minimum sizes (proposed)", "prelim", "PRELIMINARY CONCEPTS",
                     "Shown at 1× CSS pixels. Minimum artwork width: wordmark 72 px, lockup 192 px (the tagline's capital height stays ≥ 7 px).",
                     '<div class="row">%s</div><h3>Minimum sizes</h3><div class="row">%s</div>' % (cs, ms)))

    # 8 GitHub social preview
    S.append(section("s8", "8 · GitHub social preview (1280×640)", "prelim", "PRELIMINARY CONCEPTS",
                     "Proposed file <code>docs/brand/assets/yamora-social-preview-draft.png</code>. Not applied to the repository.",
                     '<img src="../assets/yamora-social-preview-draft.png" style="width:640px;border:1px solid #D5DAE4;border-radius:8px"/>'))

    # 9 Home / Welcome / About mockups
    home = '<div class="row">%s%s%s</div>' % (mock_home("light"), mock_home("dark"), mock_home("light", rtl=True))
    S.append(section("s9", "9 · Proposed Home header (wordmark in the top bar)", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "Light, dark and right-to-left (Persian). In RTL the bar mirrors but the wordmark stays left-to-right: its dot stays on the right. Built from the app's tokens (Indigo Slate, Clean Light / Material Dark).", home))
    wa = '<div class="row">%s%s%s%s</div>' % (mock_welcome("light"), mock_welcome("dark"), mock_about("light"), mock_about("dark"))
    S.append(section("s10", "10 · Proposed Welcome and About usage (brand lockup)", "mock", "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT",
                     "The lockup sits at the top of the Welcome card (shown when a workspace has no cards) and at the top of the expanded About section. Real strings from the app are used; layout is approximate.", wa))
    return '<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Yamora brand review sheet (preliminary)</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (CSS, "".join(S))


if __name__ == "__main__":
    build_files()
    with open(os.path.join(PREVIEWS, "review-sheet.html"), "w", encoding="utf-8") as fh:
        fh.write(build_sheet())
    print("symbols ->", SYMBOLS)
    print("sheet   ->", os.path.join(PREVIEWS, "review-sheet.html"))
