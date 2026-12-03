"""
Shared geometry for the Yamora brand assets (standard library only).

The brand symbol is derived from the EXACT vector outlines of the approved wordmark
(docs/brand/assets/yamora-wordmark-light.svg: outlined Inter Display Bold). No text, no system font
and no re-drawn letterforms are involved: the `y` and the `.` are the wordmark's own <path> data,
moved and scaled only.
"""
import math
import os
import re
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
BRAND = os.path.normpath(os.path.join(HERE, "..", ".."))
ASSETS = os.path.join(BRAND, "assets")
REPO = os.path.normpath(os.path.join(BRAND, "..", ".."))
RES_DRAWABLE = os.path.join(REPO, "app", "src", "main", "res", "drawable")
NS = "{http://www.w3.org/2000/svg}"

# ----------------------------------------------------------------------------- source outlines
_root = ET.parse(os.path.join(ASSETS, "yamora-wordmark-light.svg")).getroot()
_group = _root.find(NS + "g")
WM_TRANSLATE = tuple(float(v) for v in re.match(r"translate\(([-\d.]+) ([-\d.]+)\)", _group.get("transform")).groups())
WM_PATHS = [p.get("d") for p in _group.findall(NS + "path")]  # y a m o r a .
Y_D, DOT_D = WM_PATHS[0], WM_PATHS[6]
Y_BOX = (0.527, -46.406, 49.351, 18.369)        # exact outline bounds, wordmark units, baseline y=0
DOT_BOX = (297.250, -14.150, 312.150, 0.791)
DOT_W = DOT_BOX[2] - DOT_BOX[0]

# ----------------------------------------------------------------------------- brand colours
INDIGO = "#3B5BDB"        # primary brand colour (light)
INDIGO_DARK = "#748FFC"   # dark-mode brand colour
INDIGO_END = "#5C7CFA"    # end of the launcher-background gradient (unchanged)
TAG_LIGHT, TAG_DARK = "#475569", "#A9AFBD"
MINT_LIGHT, MINT_DARK = "#0CA678", "#38D9A9"   # only used by historical concept B
BG_LIGHT, SURF_LIGHT = "#F8F9FC", "#FFFFFF"
BG_DARK, SURF_DARK = "#111318", "#1B1E26"


def f(v, nd=3):
    return (("%." + str(nd) + "f") % v).rstrip("0").rstrip(".")


# ----------------------------------------------------------------------------- path flattening (M L H V C Z only)
def flatten(d, steps=20):
    toks = re.findall(r"[MLHVCZ]|-?\d*\.?\d+", d)
    polys, cur, x, y, i, cmd = [], [], 0.0, 0.0, 0, None
    while i < len(toks):
        t = toks[i]
        if t.isalpha():
            cmd = t
            i += 1
            if cmd == "Z":
                if cur:
                    polys.append(cur)
                cur = []
            continue
        if cmd == "M":
            if cur:
                polys.append(cur)
            x, y = float(toks[i]), float(toks[i + 1]); i += 2; cur = [(x, y)]; cmd = "L"
        elif cmd == "L":
            x, y = float(toks[i]), float(toks[i + 1]); i += 2; cur.append((x, y))
        elif cmd == "H":
            x = float(toks[i]); i += 1; cur.append((x, y))
        elif cmd == "V":
            y = float(toks[i]); i += 1; cur.append((x, y))
        elif cmd == "C":
            x1, y1, x2, y2, x3, y3 = (float(v) for v in toks[i:i + 6]); i += 6
            for s in range(1, steps + 1):
                u = s / steps
                a, b, c, e = (1 - u) ** 3, 3 * (1 - u) ** 2 * u, 3 * (1 - u) * u * u, u ** 3
                cur.append((a * x + b * x1 + c * x2 + e * x3, a * y + b * y1 + c * y2 + e * y3))
            x, y = x3, y3
        else:
            raise ValueError("unsupported path command %r" % cmd)
    if cur:
        polys.append(cur)
    return polys


def poly_area_centroid(poly):
    a = cx = cy = 0.0
    n = len(poly)
    for k in range(n):
        x0, y0 = poly[k]; x1, y1 = poly[(k + 1) % n]
        cr = x0 * y1 - x1 * y0
        a += cr; cx += (x0 + x1) * cr; cy += (y0 + y1) * cr
    a *= 0.5
    if abs(a) < 1e-9:
        return 0.0, 0.0, 0.0
    return a, cx / (6 * a), cy / (6 * a)


# ----------------------------------------------------------------------------- symbol concepts
def part(d, box, scale, place_x, place_y, role):
    """Glyph path scaled about its own origin; its bounding box bottom-left corner goes to (place_x, place_y)."""
    x0, y0, x1, y1 = box
    sx0, sy0, sx1, sy1 = x0 * scale, y0 * scale, x1 * scale, y1 * scale
    tx, ty = place_x - sx0, place_y - sy1
    return dict(d=d, role=role, scale=scale, tx=tx, ty=ty, bbox=(sx0 + tx, sy0 + ty, sx1 + tx, sy1 + ty))


def _finish(c):
    xs = [p["bbox"] for p in c["parts"]]
    c["bbox"] = (min(q[0] for q in xs), min(q[1] for q in xs), max(q[2] for q in xs), max(q[3] for q in xs))
    polys = []
    for p in c["parts"]:
        for poly in flatten(p["d"]):
            polys.append([(p["scale"] * px + p["tx"], p["scale"] * py + p["ty"]) for px, py in poly])
    c["ink"] = [pt for poly in polys for pt in poly]
    area = sx = sy = 0.0
    for poly in polys:
        a, cx, cy = poly_area_centroid(poly)
        a = abs(a)
        area += a; sx += a * cx; sy += a * cy
    c["centroid"] = (sx / area, sy / area)
    return c


def build_concepts():
    out = {}
    # A — Baseline (APPROVED): the wordmark's own y and period, set together on the baseline.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], "y")
    dot = part(DOT_D, DOT_BOX, 1.0, y["bbox"][2] + 8.0, 0.791, "dot")
    out["a"] = _finish(dict(name="Baseline", status="approved", accent=False, parts=[y, dot],
                            blurb="The wordmark's y and period, unchanged, set together on the baseline."))
    # B — Spark (historical): larger period in the accent colour.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], "y")
    dot = part(DOT_D, DOT_BOX, 1.45, y["bbox"][2] + 6.0, 0.791, "dot")
    out["b"] = _finish(dict(name="Spark", status="historical", accent=True, parts=[y, dot],
                            blurb="A larger period in the accent colour."))
    # C — Tucked (historical): period under the y's right arm.
    y = part(Y_D, Y_BOX, 1.0, 0, Y_BOX[3], "y")
    s = 1.15
    dot = part(DOT_D, DOT_BOX, s, y["bbox"][2] - DOT_W * s + 6.0, Y_BOX[3], "dot")
    out["c"] = _finish(dict(name="Tucked", status="historical", accent=False, parts=[y, dot],
                            blurb="The period tucked under the y's right arm."))
    return out


CONCEPTS = build_concepts()
A = CONCEPTS["a"]


# ----------------------------------------------------------------------------- layout
def optical_center(c, blend=0.5):
    """Optical centre: halfway between the bounding-box centre and the ink centroid.
    (The y's mass sits high-left and the period low-right; pure bbox centring looks low-left.)"""
    x0, y0, x1, y1 = c["bbox"]
    bx, by = (x0 + x1) / 2, (y0 + y1) / 2
    cx, cy = c["centroid"]
    return (bx + (cx - bx) * blend, by + (cy - by) * blend)


def layout(c, canvas, ink_radius, blend=0.5):
    """Scale k and centre so every ink point lies within `ink_radius` of the canvas centre."""
    ox, oy = optical_center(c, blend)
    r = max(math.hypot(px - ox, py - oy) for px, py in c["ink"])
    k = ink_radius / r
    return dict(k=k, cpt=(ox, oy), center=(canvas / 2, canvas / 2), canvas=canvas, ink_radius=ink_radius, max_ink=r * k)


def box_layout(c, canvas, width):
    """Bounding-box layout used for the notification glyph: ink width = `width`, bbox centred."""
    xs = [p[0] for p in c["ink"]]; ys = [p[1] for p in c["ink"]]
    x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)   # measured on the flattened ink, not the nominal box
    k = width / (x1 - x0)
    return dict(k=k, cpt=((x0 + x1) / 2, (y0 + y1) / 2), center=(canvas / 2, canvas / 2), canvas=canvas)


def placed(c, lay):
    """[(role, d, scale, tx, ty)] in canvas coordinates: P = k*(a*q + t - cpt) + centre."""
    k = lay["k"]; ox, oy = lay["cpt"]; cx, cy = lay["center"]
    return [(p["role"], p["d"], k * p["scale"], k * (p["tx"] - ox) + cx, k * (p["ty"] - oy) + cy) for p in c["parts"]]


def ink_extent(c, lay):
    k = lay["k"]; ox, oy = lay["cpt"]; cx, cy = lay["center"]
    pts = [(k * (px - ox) + cx, k * (py - oy) + cy) for px, py in c["ink"]]
    return (min(p[0] for p in pts), min(p[1] for p in pts), max(p[0] for p in pts), max(p[1] for p in pts),
            max(math.hypot(p[0] - cx, p[1] - cy) for p in pts))


# ----------------------------------------------------------------------------- SVG
def svg_group(c, lay, fill_y, fill_dot):
    return "<g>%s</g>" % "".join(
        '<path transform="translate(%s %s) scale(%s)" fill="%s" d="%s"/>' % (f(tx, 4), f(ty, 4), f(s, 6), fill_dot if role == "dot" else fill_y, d)
        for role, d, s, tx, ty in placed(c, lay))


def gradient_def(gid, x1=0, y1=0, x2=108, y2=108):
    return ('<linearGradient id="%s" x1="%s" y1="%s" x2="%s" y2="%s" gradientUnits="userSpaceOnUse">'
            '<stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/></linearGradient>' % (gid, x1, y1, x2, y2, INDIGO, INDIGO_END))


def svg_doc(viewbox, body, title=None, size=None, defs=""):
    wh = ' width="%s" height="%s"' % (size, size) if size else ""
    t = "<title>%s</title>" % title if title else ""
    d = "<defs>%s</defs>" % defs if defs else ""
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="%s"%s role="img">%s%s%s</svg>\n' % (viewbox, wh, t, d, body)


def icon_layout(c=None):
    """Adaptive-icon layout: ink inside a 31.5 dp radius (66 dp safe zone = 33 dp radius, 1.5 dp margin)."""
    return layout(c or A, 108, 31.5)


def splash_layout(c=None):
    """Splash layout on the 288 dp canvas: disc radius 76 dp (152 dp, inside the 160 dp safe circle); ink within 47 dp."""
    return layout(c or A, 288, 47.0)


def notification_layout(c=None):
    """24 dp notification glyph: 20 dp ink width (2 dp padding), bbox centred."""
    return box_layout(c or A, 24, 20.0)


def favicon_layout(c=None):
    """Favicon tile: the glyph may be larger than in a launcher icon (no safe-zone masking)."""
    return layout(c or A, 108, 40.0)


# ----------------------------------------------------------------------------- wordmark / tagline
def wordmark_group(fill):
    return '<g fill="%s" transform="translate(%s %s)">%s</g>' % (
        fill, f(WM_TRANSLATE[0]), f(WM_TRANSLATE[1]), "".join('<path d="%s"/>' % d for d in WM_PATHS))


def tagline_group(fill):
    r = ET.parse(os.path.join(ASSETS, "yamora-lockup-light.svg")).getroot()
    g = r.findall(NS + "g")[1]
    tr = re.match(r"translate\(([-\d.]+) ([-\d.]+)\)", g.get("transform")).groups()
    return '<g fill="%s" transform="translate(%s %s)">%s</g>' % (
        fill, tr[0], tr[1], "".join('<path d="%s"/>' % p.get("d") for p in g.findall(NS + "path")))


# Tight crop of the wordmark ink (0.6 / 0.5 unit margins): x 63.6..376.4, y 14.5..81.3.
CROP = (63.6, 14.5, 312.8, 66.8)


def wordmark_svg(fill, width=None, lockup=False, tag=None, cropped=False, extra="", viewbox=None):
    if cropped:
        vb = "%s %s %s %s" % tuple(f(v) for v in CROP)
    else:
        vb = viewbox or ("0 0 440 155" if lockup else "0 0 440 112")
    body = wordmark_group(fill) + (tagline_group(tag or fill) if lockup else "") + extra
    wh = ' width="%s"' % width if width else ""
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="%s"%s role="img" aria-label="Yamora">%s</svg>' % (vb, wh, body)


# ----------------------------------------------------------------------------- Android VectorDrawables
def _vd_group(scale, tx, ty, d, fill):
    return ('    <group\n        android:translateX="%s"\n        android:translateY="%s"\n        android:scaleX="%s"\n        android:scaleY="%s">\n'
            '        <path\n            android:fillColor="%s"\n            android:pathData="%s" />\n    </group>\n' % (f(tx, 5), f(ty, 5), f(scale, 6), f(scale, 6), fill, d))


def vd(width, height, vw, vh, body, comment, extra_ns=""):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"%s\n'
            '    android:width="%sdp"\n    android:height="%sdp"\n    android:viewportWidth="%s"\n    android:viewportHeight="%s"\n'
            '    android:autoMirrored="false">\n    <!-- %s -->\n%s</vector>\n' % (extra_ns, f(width), f(height), f(vw), f(vh), comment, body))


def android_drawables():
    """{filename: xml} for the production Android drawables derived from Concept A."""
    out = {}
    il = icon_layout()
    fg = "".join(_vd_group(s, tx, ty, d, "#FFFFFF") for role, d, s, tx, ty in placed(A, il))
    out["ic_launcher_foreground.xml"] = vd(108, 108, 108, 108, fg,
        "Yamora brand symbol (Concept A, y.) from the wordmark outlines. Ink radius %s dp, inside the 66 dp safe zone (33 dp radius); generated by docs/brand/previews/tools/build_previews.py." % f(il["max_ink"]))
    mono = "".join(_vd_group(s, tx, ty, d, "#FF000000") for role, d, s, tx, ty in placed(A, il))
    out["ic_launcher_monochrome.xml"] = vd(108, 108, 108, 108, mono,
        "Themed (monochrome) layer: the same symbol as a single-colour alpha silhouette; the launcher applies the tint.")
    sl = splash_layout()
    disc = ('    <path\n        android:pathData="M144,144 m-76,0 a76,76 0 1,0 152,0 a76,76 0 1,0 -152,0">\n'
            '        <aapt:attr name="android:fillColor">\n            <gradient\n                android:type="linear"\n'
            '                android:startX="68"\n                android:startY="68"\n                android:endX="220"\n                android:endY="220"\n'
            '                android:startColor="#3B5BDB"\n                android:endColor="#5C7CFA" />\n        </aapt:attr>\n    </path>\n')
    glyph = "".join(_vd_group(s, tx, ty, d, "#FFFFFF") for role, d, s, tx, ty in placed(A, sl))
    out["ic_splash_icon.xml"] = vd(288, 288, 288, 288, disc + glyph,
        "System splash icon on a 288 dp canvas. The brand disc is 152 dp, inside the 160 dp safe circle, so no launcher/splash mask can clip it; no custom delay is involved.",
        extra_ns='\n    xmlns:aapt="http://schemas.android.com/aapt"')
    nl = notification_layout()
    noti = "".join(_vd_group(s, tx, ty, d, "#FFFFFF") for role, d, s, tx, ty in placed(A, nl))
    out["ic_stat_notification.xml"] = vd(24, 24, 24, 24, noti,
        "Notification small icon: monochrome alpha silhouette of the symbol (20 dp wide, 2 dp padding). Android applies its own tint.")
    # tightly cropped wordmark for compact top bars
    cw, ch = CROP[2], CROP[3]
    gx, gy = WM_TRANSLATE[0] - CROP[0], WM_TRANSLATE[1] - CROP[1]
    paths = "".join('        <path\n            android:fillColor="#FF000000"\n            android:pathData="%s" />\n' % d for d in WM_PATHS)
    body = '    <group android:translateX="%s" android:translateY="%s">\n%s    </group>\n' % (f(gx), f(gy), paths)
    out["yamora_wordmark_cropped.xml"] = vd(cw / 2, ch / 2, cw, ch, body,
        "Tightly cropped wordmark (viewport = ink bounds + 0.5 unit) for compact top bars; the master wordmark is unchanged. Black fill is a mask: tint it from code. Left-to-right art, never mirrored.")
    return out


def write_android_drawables():
    for name, xml in android_drawables().items():
        with open(os.path.join(RES_DRAWABLE, name), "w", encoding="utf-8") as fh:
            fh.write(xml)
