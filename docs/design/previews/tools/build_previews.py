#!/usr/bin/env python3
"""
Builds the Phase A design review sheet from docs/design/tokens/tokens.json (standard library only).

  python3 docs/design/previews/tools/build_previews.py   # writes docs/design/previews/review-sheet.html
  node    docs/design/previews/tools/render.js           # renders the PNGs (Playwright + Chromium)

Everything is drawn in HTML/CSS from the token values. These are CONCEPTUAL MOCKUPS, not Compose
renders and not app screenshots.
"""
import html
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
PREV = os.path.normpath(os.path.join(HERE, ".."))
DESIGN = os.path.normpath(os.path.join(PREV, ".."))
REPO = os.path.normpath(os.path.join(DESIGN, "..", ".."))
T = json.load(open(os.path.join(DESIGN, "tokens", "tokens.json"), encoding="utf-8"))
P, SEM = T["primitive"], T["semantic"]

PALETTES = [("indigoSlate", "Indigo Slate (default)"), ("indigo", "Indigo Modern"), ("teal", "Deep Teal"),
            ("terracotta", "Warm Terracotta"), ("indigoMist", "Indigo Mist (new, opt-in)")]
SURFACES = [("cleanLight", "Clean Light"), ("warmPaper", "Warm Paper"), ("materialDark", "Material Dark"), ("amoled", "AMOLED")]
DARK = {"cleanLight": False, "warmPaper": False, "materialDark": True, "amoled": True}
SP, RAD, SZ = P["spacing"], P["radius"], P["size"]

ICON = {  # 24x24 Material-style filled icons
    "success": "M12 2a10 10 0 100 20 10 10 0 000-20zm-2 15l-5-5 1.4-1.4L10 14.2l7.6-7.6L19 8l-9 9z",
    "warning": "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z",
    "error": "M12 2a10 10 0 100 20 10 10 0 000-20zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z",
    "info": "M12 2a10 10 0 100 20 10 10 0 000-20zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z",
}


def theme(palette, surface):
    s = SEM[palette][surface]
    dark = DARK[surface]
    status = P["color"]["status"]["dark" if dark else "light"]
    srs = P["color"]["srs"]["dark" if dark else "light"]
    return dict(s, dark=dark, status=status, srs=srs)


def svg_icon(kind, color, size=16):
    return '<svg viewBox="0 0 24 24" width="%d" height="%d" aria-hidden="true"><path d="%s" fill="%s"/></svg>' % (size, size, ICON[kind], color)


def chip(t, kind, text, icon=True):
    st = t["status"][kind if kind != "neutral" else "neutral"]
    ic = svg_icon(kind, st["content"], 16) if icon and kind != "neutral" else ""
    return ('<span class="chip" style="background:%s;color:%s;border-radius:%dpx;min-height:%dpx;padding:%dpx %dpx">%s%s</span>' % (
        st["container"], st["onContainer"], RAD["small"], SZ["chipHeight"], T["component"]["chip"]["verticalPadding"], T["component"]["chip"]["horizontalPadding"], ic, html.escape(text)))


def banner(t, kind, text, title=None):
    st = t["status"][kind]
    ic = svg_icon("info" if kind == "neutral" else kind, st["content"], 24)
    ttl = '<div style="font-weight:600">%s</div>' % html.escape(title) if title else ""
    return ('<div class="banner" style="background:%s;color:%s;border:1px solid %s66;border-radius:%dpx;padding:%dpx;gap:%dpx">%s<div>%s<div>%s</div></div></div>' % (
        st["container"], st["onContainer"], st["content"], T["component"]["banner"]["radius"], T["component"]["banner"]["padding"], T["component"]["banner"]["gap"], ic, ttl, html.escape(text)))


def btn_primary(t, text, state="default"):
    c = t
    if state == "disabled":
        style = "background:%s1F;color:%s61;" % (c["textPrimary"], c["textPrimary"])
    else:
        style = "background:%s;color:%s;" % (c["accent"], c["onAccent"])
    spin = '<span class="spin"></span>' if state == "loading" else ""
    return '<span class="btn" style="%sborder-radius:%dpx;min-height:%dpx;padding:%dpx %dpx">%s%s</span>' % (
        style, RAD["control"], SZ["buttonHeight"], T["component"]["button"]["verticalPadding"], T["component"]["button"]["horizontalPadding"], spin, html.escape(text))


def btn_secondary(t, text, state="default"):
    col = t["accent"] if state != "disabled" else t["textPrimary"] + "61"
    border = "#7C8497" if False else t["border"]
    return '<span class="btn" style="background:transparent;color:%s;border:1px solid %s;border-radius:%dpx;min-height:%dpx;padding:%dpx %dpx">%s</span>' % (
        col, t["textSecondary"] + "88", RAD["control"], SZ["buttonHeight"], T["component"]["button"]["verticalPadding"] - 1, T["component"]["button"]["horizontalPadding"] - 1, html.escape(text))


def card(t, inner, tone="soft", selected=False, extra=""):
    bg = t["surfaceSoft"] if tone == "soft" else t["surface"]
    bw = SZ["borderEmphasis"] if selected else SZ["borderHairline"]
    bc = t["accent"] if selected else t["border"]
    return '<div class="card" style="background:%s;border:%dpx solid %s;border-radius:%dpx;padding:%dpx;%s">%s</div>' % (
        bg, bw, bc, RAD["card"], T["component"]["card"]["padding"], extra, inner)


def progress(t, value, label=None, vlabel=None):
    head = ""
    if label or vlabel:
        head = '<div class="plabels"><span style="color:%s">%s</span><span style="color:%s">%s</span></div>' % (t["textSecondary"], html.escape(label or ""), t["textPrimary"], html.escape(vlabel or ""))
    return '%s<div style="height:%dpx;border-radius:%dpx;background:%s;overflow:hidden"><div style="width:%d%%;height:100%%;background:%s;border-radius:%dpx"></div></div>' % (
        head, SZ["progressHeight"], SZ["progressHeight"] // 2, t["border"], value * 100, t["accent"], SZ["progressHeight"] // 2)


def wordmark(color, width):
    src = open(os.path.join(REPO, "docs", "brand", "assets", "yamora-wordmark-cropped-light.svg"), encoding="utf-8").read()
    src = src.replace("#3B5BDB", color)
    return re.sub(r'<svg ', '<svg width="%d" ' % width, src, count=1)


def lockup(color, tag, width):
    src = open(os.path.join(REPO, "docs", "brand", "assets", "yamora-lockup-light.svg"), encoding="utf-8").read()
    src = src.replace("#3B5BDB", color).replace("#475569", tag)
    return re.sub(r'<svg ', '<svg width="%d" ' % width, src, count=1)


def type_css():
    out = []
    for k, r in P["typography"].items():
        out.append(".t-%s{font-size:%spx;line-height:%spx;font-weight:%s;letter-spacing:%spx}" % (k, r["size"], r["lineHeight"], r["weight"], r["letterSpacing"]))
    return "\n".join(out)


CSS = """
*{box-sizing:border-box}body{margin:0;background:#EEF0F5;color:#0F172A;font:15px/1.45 Inter,Roboto,'Segoe UI',Arial,sans-serif}
.wrap{width:1500px;margin:0 auto;padding:32px 40px 60px}
h1{font-size:30px;margin:0 0 4px}h2{font-size:21px;margin:0 0 4px}h3{font-size:13px;margin:16px 0 8px;color:#475569;text-transform:uppercase;letter-spacing:.06em}
.sub{color:#475569;margin:0 0 14px;max-width:1150px}
section{background:#fff;border:1px solid #D5DAE4;border-radius:16px;padding:26px 28px;margin:26px 0}
.banner-tag{display:inline-block;font-weight:700;font-size:12px;letter-spacing:.05em;padding:4px 10px;border-radius:999px;margin-bottom:12px}
.mock{background:#E7ECFF;color:#162B87}.prelim{background:#FFF1D6;color:#8A4B00}.sup{background:#FDE2E2;color:#8A1C1C}
.row{display:flex;flex-wrap:wrap;gap:20px;align-items:flex-start}
.panel{padding:18px;border-radius:14px;border:1px solid #D5DAE4;display:flex;flex-direction:column;gap:12px}
.cap{font-size:12px;opacity:.8}
.chip{display:inline-flex;align-items:center;gap:4px;font-size:12px;font-weight:500}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;font-size:14px;font-weight:600}
.spin{width:18px;height:18px;border:2px solid currentColor;border-right-color:transparent;border-radius:50%;display:inline-block}
.banner{display:flex;align-items:flex-start;font-size:14px}
.card{display:flex;flex-direction:column;gap:8px}
.plabels{display:flex;justify-content:space-between;font-size:12px;margin-bottom:8px;font-weight:500}
.sw{display:inline-block;width:28px;height:28px;border-radius:8px;border:1px solid #0002;vertical-align:middle}
.phone{border:2px solid #C4C9D4;border-radius:26px;overflow:hidden;width:340px;display:flex;flex-direction:column}
.bar{display:flex;align-items:center;justify-content:space-between;padding:12px 16px;min-height:56px}
.scr{padding:12px 16px 16px;display:flex;flex-direction:column;gap:12px;flex:1}
.nav{display:flex;justify-content:space-around;padding:10px 0 12px;font-size:11px;border-top:1px solid}
.nav div{display:flex;flex-direction:column;align-items:center;gap:4px;min-width:56px}
.nav i{width:22px;height:22px;border-radius:7px;display:block}
.bar-big{font-size:34px;font-weight:700;line-height:1.1}
.spacebar{height:20px;background:#3B5BDB;border-radius:3px}
""" + type_css()


def tilepanel(t, inner, label, width=None):
    w = "width:%dpx;" % width if width else ""
    return '<div class="panel" style="%sbackground:%s;color:%s;border-color:%s">%s<div class="cap" style="color:%s">%s</div></div>' % (w, t["canvas"], t["textPrimary"], t["border"], inner, t["textSecondary"], html.escape(label))


def sample_card(t):
    return card(t, '<div style="font-size:16px;font-weight:600">Soft card</div><div style="font-size:13px;color:%s">Hairline border, no shadow.</div>%s<div style="display:flex;gap:8px;margin-top:6px">%s%s</div>' % (
        t["textSecondary"], progress(t, 0.6), btn_primary(t, "Primary"), btn_secondary(t, "Secondary")))


def section(sid, title, cls, banner_text, desc, body):
    return '<section id="%s"><span class="banner-tag %s">%s</span><h2>%s</h2><p class="sub">%s</p>%s</section>' % (sid, cls, banner_text, title, desc, body)


MOCK = "CONCEPTUAL MOCKUP — NOT AN APP SCREENSHOT"


def mock_home(t):
    nav_items = ["Home", "Decks", "Stats", "Browse", "Settings"]
    nav = "".join('<div style="color:%s"><i style="background:%s"></i>%s</div>' % (t["accent"] if n == "Home" else t["textSecondary"], t["accentContainer"] if n == "Home" else t["border"], n) for n in nav_items)
    bar = '<div class="bar" style="background:%s">%s<svg viewBox="0 0 24 24" width="24" height="24"><circle cx="12" cy="12" r="9" fill="none" stroke="%s" stroke-width="1.8"/><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" stroke="%s" stroke-width="1.5"/></svg></div>' % (
        t["surface"], wordmark(t["accent"], 104), t["textPrimary"], t["textPrimary"])
    hero = card(t, '<div style="display:flex;justify-content:space-between;align-items:center"><span style="font-size:12px;color:%s;font-weight:600">TODAY</span>%s</div>'
                '<div style="display:flex;align-items:baseline;gap:8px"><span class="bar-big">12</span><span style="font-size:14px;color:%s">cards due · 5 new</span></div>'
                '%s<div style="margin-top:4px">%s</div>' % (t["textSecondary"], chip(t, "neutral", "Persian → English"), t["textSecondary"], progress(t, 0.4, "Today's goal", "8 / 20"), btn_primary(t, "Start review")), tone="soft")
    pair = '<div style="display:flex;gap:12px">%s%s</div>' % (
        card(t, '<div style="font-weight:600">Reading</div><div style="font-size:12px;color:%s">Continue a chapter</div>' % t["textSecondary"], tone="elevated", extra="flex:1"),
        card(t, '<div style="font-weight:600">Smart Practice</div><div style="font-size:12px;color:%s">Weak words</div>' % t["textSecondary"], tone="elevated", extra="flex:1"))
    info = banner(t, "info", "Everything works offline. AI help is optional.")
    body = '<div class="scr" style="background:%s">%s%s%s</div>' % (t["canvas"], hero, pair, info)
    nav_html = '<div class="nav" style="background:%s;border-color:%s">%s</div>' % (t["surface"], t["border"], nav)
    return '<div class="phone" style="color:%s;border-color:%s">%s%s%s</div>' % (t["textPrimary"], t["border"], bar, body, nav_html)


def mock_about(t):
    chips = "".join(chip(t, "neutral", c, icon=False) for c in ("Free", "Open source (MIT)", "Offline-first"))
    bar = '<div class="bar" style="background:%s"><span style="font-size:20px;font-weight:600">About</span></div>' % t["surface"]
    body = card(t, '<div style="display:flex;justify-content:center;margin:4px 0 8px">%s</div>'
                '<div style="text-align:center;font-weight:600">Yamora 1.0.0</div>'
                '<div style="text-align:center;font-size:13px;color:%s">A free, open-source, offline-first learning app with intelligent spaced repetition, personalized practice and optional AI assistance.</div>'
                '<div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:center;margin-top:6px">%s</div>' % (lockup(t["accent"], t["textSecondary"], 200), t["textSecondary"], chips), tone="soft")
    links = card(t, '<div style="display:flex;justify-content:space-between"><span style="font-weight:600">Source code</span><span style="color:%s">MIT</span></div><div style="height:1px;background:%s"></div><div style="display:flex;justify-content:space-between"><span style="font-weight:600">Open-source licenses</span><span style="color:%s">›</span></div>' % (t["textSecondary"], t["border"], t["textSecondary"]), tone="elevated")
    return '<div class="phone" style="color:%s;border-color:%s">%s<div class="scr" style="background:%s">%s%s<div style="font-size:11px;color:%s;text-align:center">Maintained by Rahmani Lab</div></div></div>' % (
        t["textPrimary"], t["border"], bar, t["canvas"], body, links, t["textSecondary"])


def build():
    S = ['<h1>Yamora — Phase A design review sheet</h1><p class="sub">Design foundations: tokens, the Indigo Mist palette and the core components. '
         '<b>Every image here is a conceptual mockup drawn in HTML/CSS from <code>docs/design/tokens/tokens.json</code> — it is not a Compose render and not an app screenshot.</b> '
         'The Home and About mockups are proposals for approval before Phase B; the live screens are unchanged.</p>'
         '<span class="banner-tag mock">%s</span> <span class="banner-tag sup">SECTIONS 5 AND 6 SUPERSEDED — SEE PHASE B DIRECTION</span>' % MOCK]
    # 1 palettes
    pr = ""
    for pid, name in PALETTES:
        t = theme(pid, "cleanLight")
        pal = P["color"]["palette"][pid]
        sw = "".join('<span class="sw" style="background:%s"></span>' % c for c in (pal["light"]["primary"], pal["light"]["secondary"], pal["light"]["primaryContainer"], pal["dark"]["primary"]))
        pr += tilepanel(t, '<div style="font-weight:600">%s</div><div>%s</div>%s' % (name, sw, sample_card(t)), "Clean Light", 330)
    S.append(section("a1", "1 · All five palettes (Clean Light)", "mock", MOCK,
                     "Indigo Slate stays the default; Indigo Mist is the new opt-in palette. Swatches: light primary, light secondary, light container, dark primary.", '<div class="row">%s</div>' % pr))
    # 2 Mist x 4
    m = ""
    for sid, name in SURFACES:
        t = theme("indigoMist", sid)
        sw = "".join('<span style="display:inline-flex;flex-direction:column;align-items:center;font-size:10px;gap:2px"><span class="sw" style="background:%s"></span>%s</span>' % (t[k], k) for k in ("canvas", "surface", "surfaceSoft", "border", "accent"))
        chips = chip(t, "success", "Correct") + " " + chip(t, "warning", "Due soon") + " " + chip(t, "error", "Failed")
        m += tilepanel(t, '<div style="font-weight:600">Indigo Mist · %s</div><div style="display:flex;gap:6px">%s</div>%s<div>%s</div>%s' % (name, sw, sample_card(t), chips, card(t, '<div style="font-size:13px">Elevated, selected card</div>', tone="elevated", selected=True)), "canvas %s · soft %s · surface %s" % (t["canvas"], t["surfaceSoft"], t["surface"]), 330)
    S.append(section("a2", "2 · Indigo Mist across the four surface modes", "mock", MOCK,
                     "Clean Light carries the full signature hierarchy (Cloud canvas, Indigo Mist soft card, white elevated, Deep Ink / Slate text, #3B5BDB). Warm Paper keeps its warm canvas and surface; Material Dark and AMOLED keep their dark canvas and gain cool slate-indigo tiers and #748FFC. SYSTEM resolves to Clean Light or Material Dark.", '<div class="row">%s</div>' % m))
    # 3 type + spacing
    t = theme("indigoMist", "cleanLight")
    samples = "".join('<div style="display:flex;gap:16px;align-items:baseline;border-bottom:1px solid %s;padding:4px 0"><span style="width:130px;font-size:11px;color:%s">%s · %d/%d · %d</span><span class="t-%s" style="white-space:nowrap">Yamora — Languages and beyond.</span></div>' % (
        t["border"], t["textSecondary"], k, r["size"], r["lineHeight"], r["weight"], k) for k, r in P["typography"].items() if not k.startswith("display"))
    persian = '<div dir="rtl" class="t-bodyLarge" style="margin-top:8px;color:%s">یادگیری زبان، و فراتر از آن — متن فارسی با خط سیستم و جهت راست‌به‌چپ.</div>' % t["textSecondary"]
    cjk = '<div class="t-bodyLarge" style="color:%s">日本語・中文・한국어 — system-font fallback keeps native scripts crisp.</div>' % t["textSecondary"]
    spacing = "".join('<div style="display:flex;align-items:center;gap:12px"><span style="width:80px;font-size:12px">%s · %d</span><div class="spacebar" style="width:%dpx"></div></div>' % (k, v, v * 4) for k, v in SP.items())
    S.append(section("a3", "3 · Typography hierarchy and spacing scale", "mock", MOCK,
                     "System fonts (no font files bundled in Phase A). Spacing bars are drawn at 4× for legibility.",
                     '<div class="row"><div class="panel" style="width:820px;background:%s;color:%s">%s%s%s</div><div class="panel" style="width:480px">%s<div class="cap">Spacing scale in dp (bars at 4×)</div></div></div>' % (t["canvas"], t["textPrimary"], samples, persian, cjk, spacing)))
    # 4 components
    comp = ""
    for pid, sid in (("indigoMist", "cleanLight"), ("indigoMist", "materialDark")):
        t = theme(pid, sid)
        inner = ('<div style="font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:.05em">Cards</div>' +
                 card(t, '<div>Soft card (default)</div>') + card(t, '<div>Elevated card</div>', tone="elevated") + card(t, '<div>Selected card</div>', selected=True) +
                 '<div style="font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:.05em;margin-top:6px">Buttons</div>'
                 '<div style="display:flex;gap:8px;flex-wrap:wrap">%s%s</div><div style="display:flex;gap:8px;flex-wrap:wrap">%s%s%s</div>' % (btn_primary(t, "Primary"), btn_secondary(t, "Secondary"), btn_primary(t, "Disabled", "disabled"), btn_primary(t, "Loading", "loading"), btn_secondary(t, "Disabled", "disabled")) +
                 '<div style="font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:.05em;margin-top:6px">Status chips (icon + text)</div>'
                 '<div style="display:flex;gap:6px;flex-wrap:wrap">%s</div>' % "".join(chip(t, k, n) for k, n in (("success", "Correct"), ("warning", "Due soon"), ("error", "Failed"), ("info", "Offline"), ("neutral", "Draft"))) +
                 '<div style="font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:.05em;margin-top:6px">Progress</div>' + progress(t, 0.6, "Progress", "12 / 20") +
                 '<div style="font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:.05em;margin-top:6px">Feedback banners</div>' +
                 banner(t, "success", "Backup saved to your device.", "Done") + banner(t, "warning", "No API key is set, so AI auto-fill is off.") + banner(t, "error", "The file is not a valid backup.") + banner(t, "info", "Dictionary lookups work offline once downloaded."))
        comp += tilepanel(t, inner, "Indigo Mist · %s" % dict(SURFACES)[sid], 440)
    S.append(section("a4", "4 · Core foundation components", "mock", MOCK,
                     "Card, primary / secondary buttons, section header, status chip, feedback banner and progress indicator, in default, disabled, loading, selected and status states. Status never relies on colour alone: each has an icon (except neutral) and text.",
                     '<div class="row">%s</div>' % comp))
    # 5 home & about
    homes = '<div class="row">%s%s%s</div>' % (mock_home(theme("indigoMist", "cleanLight")), mock_home(theme("indigoMist", "materialDark")), mock_home(theme("indigoMist", "warmPaper")))
    S.append(section("a5", "5 · Conceptual Home screen — SUPERSEDED", "sup", "SUPERSEDED — NOT AN IMPLEMENTATION REFERENCE · " + MOCK,
                     "Not approved as a Phase B reference: too generic, placeholder squares instead of icons, an invented daily goal, a permanent offline banner. Phase B follows the direction in docs/design/UI_UX_ROADMAP.md §5.1. The live Home screen is unchanged.", homes))
    abouts = '<div class="row">%s%s</div>' % (mock_about(theme("indigoMist", "cleanLight")), mock_about(theme("indigoMist", "amoled")))
    S.append(section("a6", "6 · Conceptual About screen — SUPERSEDED", "sup", "SUPERSEDED — NOT AN IMPLEMENTATION REFERENCE · " + MOCK,
                     "Not approved as a Phase B reference. Phase B follows docs/design/UI_UX_ROADMAP.md §5.1 (open-source identity, resolved version, MIT, maintainer, GitHub button, dependency licences). The live About screen is unchanged.", abouts))
    return '<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Yamora Phase A design review (conceptual)</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (CSS, "".join(S))


if __name__ == "__main__":
    out = os.path.join(PREV, "review-sheet.html")
    open(out, "w", encoding="utf-8").write(build())
    print("wrote", out)
