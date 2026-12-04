#!/usr/bin/env python3
"""
Builds the Phase B1 Home Screen concept sheet from docs/design/tokens/tokens.json (standard library only).

  python3 docs/design/previews/tools/build_home_previews.py   # writes docs/design/previews/home/home-b1-concept.html
  node    docs/design/previews/tools/render_home.js          # renders the PNGs (Playwright + Chromium)

CONCEPTUAL MOCKUPS drawn in HTML/CSS from the token values: not Compose renders, not app screenshots.
Every number shown is ILLUSTRATIVE (to show layout); the app shows its real counts.
"""
import html
import importlib.util
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("bp", os.path.join(HERE, "build_previews.py"))
bp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bp)
theme, wordmark, svg_icon, T, P, SZ, RAD = bp.theme, bp.wordmark, bp.svg_icon, bp.T, bp.P, bp.SZ, bp.RAD

OUT = os.path.normpath(os.path.join(HERE, "..", "home"))

# 24x24 Material-style filled paths (the icons already used by the app are Material Filled).
IC = {
    "play": "M8 5v14l11-7z",
    "book": "M21 5c-1.11-.35-2.33-.5-3.5-.5-1.95 0-4.05.4-5.5 1.5-1.45-1.1-3.55-1.5-5.5-1.5S2.45 4.9 1 6v14.65c0 .25.25.5.5.5.1 0 .15-.05.25-.05C3.1 20.45 5.05 20 6.5 20c1.95 0 4.05.4 5.5 1.5 1.35-.85 3.8-1.5 5.5-1.5 1.65 0 3.35.3 4.75 1.05.1.05.15.05.25.05.25 0 .5-.25.5-.5V6c-.6-.45-1.25-.75-2-1zm0 13.5c-1.1-.35-2.3-.5-3.5-.5-1.7 0-4.15.65-5.5 1.5V8c1.35-.85 3.8-1.5 5.5-1.5 1.2 0 2.4.15 3.5.5v11.5z",
    "spark": "M19 9l1.25-2.75L23 5l-2.75-1.25L19 1l-1.25 2.75L15 5l2.75 1.25L19 9zm-7.5.5L9 4 6.5 9.5 1 12l5.5 2.5L9 20l2.5-5.5L17 12l-5.5-2.5zM19 15l-1.25 2.75L15 19l2.75 1.25L19 23l1.25-2.75L23 19l-2.75-1.25L19 15z",
    "add": "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    "fire": "M13.5.67s.74 2.65.74 4.8c0 2.06-1.35 3.73-3.41 3.73-2.07 0-3.63-1.67-3.63-3.73l.03-.36C5.21 7.51 4 10.62 4 14c0 4.42 3.58 8 8 8s8-3.58 8-8C20 8.61 17.41 3.8 13.5.67zM11.71 19c-1.78 0-3.22-1.4-3.22-3.14 0-1.62 1.05-2.76 2.81-3.12 1.77-.36 3.6-1.21 4.62-2.58.39 1.29.59 2.65.59 4.04 0 2.65-2.15 4.8-4.8 4.8z",
    "check": "M9 16.2L4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4z",
    "globe": "M12 2a10 10 0 100 20 10 10 0 000-20zm6.9 6h-2.95a15.7 15.7 0 00-1.38-3.56A8.03 8.03 0 0118.9 8zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3.82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14a8.2 8.2 0 010-4h3.38a16.5 16.5 0 000 4H4.26zm.82 2h2.95c.32 1.25.78 2.45 1.38 3.56A7.99 7.99 0 015.08 16zm2.95-8H5.08a7.99 7.99 0 014.33-3.56A15.7 15.7 0 008.03 8zM12 19.96A14.7 14.7 0 0110.09 16h3.82A14.7 14.7 0 0112 19.96zM14.34 14H9.66a14.7 14.7 0 010-4h4.68a14.7 14.7 0 010 4zm.25 5.56c.6-1.11 1.06-2.31 1.38-3.56h2.95a8.03 8.03 0 01-4.33 3.56zM16.36 14a16.5 16.5 0 000-4h3.38a8.2 8.2 0 010 4h-3.38z",
    "home": "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z",
    "decks": "M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-1 9H9V9h10v2zm-4 4H9v-2h6v2zm4-8H9V5h10v2z",
    "search": "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0016 9.5 6.5 6.5 0 109.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
    "chart": "M5 9.2h3V19H5V9.2zM10.6 5h2.8v14h-2.8V5zm5.6 8H19v6h-2.8v-6z",
    "gear": "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 00.12-.61l-1.92-3.32a.49.49 0 00-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.484.484 0 00-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.48.48 0 00-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 00-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6a3.6 3.6 0 110-7.2 3.6 3.6 0 010 7.2z",
    "swap": "M6.99 11L3 15l3.99 4v-3H14v-2H6.99v-3zM21 9l-3.99-4v3H10v2h7.01v3L21 9z",
}


def icon(name, color, size=24):
    return '<svg viewBox="0 0 24 24" width="%d" height="%d" aria-hidden="true" style="flex:none"><path d="%s" fill="%s"/></svg>' % (size, size, IC[name], color)


def ring(t, fraction, size, stroke, center_html, empty_note=False):
    r = (size - stroke) / 2
    c = 2 * 3.14159265 * r
    dash = c * max(0.0, min(1.0, fraction))
    return ('<div style="position:relative;width:%dpx;height:%dpx;flex:none">'
            '<svg width="%d" height="%d" viewBox="0 0 %d %d" style="transform:rotate(-90deg)">'
            '<circle cx="%f" cy="%f" r="%f" fill="none" stroke="%s" stroke-width="%d"/>'
            '%s</svg>'
            '<div style="position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center">%s</div></div>') % (
        size, size, size, size, size, size, size / 2, size / 2, r, t["border"], stroke,
        ('<circle cx="%f" cy="%f" r="%f" fill="none" stroke="%s" stroke-width="%d" stroke-linecap="round" stroke-dasharray="%f %f"/>' % (size / 2, size / 2, r, t["accent"], stroke, dash, c)) if dash > 0 else "", center_html)


STR = {
    "en": dict(dir="ltr", lang="en", due="Due", new="New", start="Start review", add="Add a card", reading="Reading", practice="Smart Practice",
               reading_d="Read texts and save new words", practice_d="Adaptive drills from your own words",
               today="Today's progress", done="Reviews done", still="Still due", streak="Day streak",
               head_due="You have cards to review", head_caught="You're all caught up!", head_new="Welcome to Yamora",
               welcome="Add your first card to start building your vocabulary.", general_welcome="Add your first card to start learning anything you want.",
               nothing_due="Nothing is due today", ws="Persian → German", ws_mode="Language learning", ws_gen="Biology 101", ws_gen_mode="General study",
               nav=["Home", "Decks", "Browse", "Stats", "Settings"], ws_label="Workspace", of="of"),
    "fa": dict(dir="rtl", lang="fa", due="سررسید", new="جدید", start="شروع مرور", add="افزودن کارت", reading="مطالعه", practice="تمرین هوشمند",
               reading_d="متن بخوانید و واژه‌های تازه را ذخیره کنید", practice_d="تمرین‌های تطبیقی از واژه‌های خودتان",
               today="پیشرفت امروز", done="مرور انجام‌شده", still="مانده", streak="روزهای پیاپی",
               head_due="کارت‌هایی برای مرور دارید", head_caught="همه‌چیز مرور شد!", head_new="به Yamora خوش آمدید",
               welcome="برای شروع ساخت واژگان خود، اولین کارت را اضافه کنید.", general_welcome="اولین کارت خود را اضافه کنید.",
               nothing_due="امروز چیزی سررسید نیست", ws="فارسی → آلمانی", ws_mode="یادگیری زبان", ws_gen="زیست‌شناسی", ws_gen_mode="مطالعهٔ عمومی",
               nav=["خانه", "دسته‌ها", "مرور آزاد", "آمار", "تنظیمات"], ws_label="فضای کار", of="از"),
}
DRAFT_FA = "پیشرفت امروز، مرور انجام‌شده، مانده، توضیح کارت‌های مطالعه و تمرین"  # strings flagged as drafts in the sheet

FONT = "Inter,Roboto,'Segoe UI','Noto Sans Arabic','Vazirmatn',Tahoma,Arial,sans-serif"


def phone(t, s, state, mode="language", scale=1.0, label=None):
    """state: due | new_workspace | caught_up_quiet | completed ; mode: language | general"""
    D = s["dir"] == "rtl"
    fs = lambda px: "%.1fpx" % (px * scale)
    due, new, done, streak = {"due": (18, 5, 12, 9), "new_workspace": (0, 0, 0, 0), "caught_up_quiet": (0, 0, 0, 0), "completed": (0, 0, 21, 9)}[state]
    has_cards = state != "new_workspace"
    total = due + new
    # --- top bar: wordmark only (art stays LTR); workspace access is the chip below ---
    bar = '<div style="display:flex;align-items:center;height:%dpx;padding:0 16px;background:%s;justify-content:flex-start">%s</div>' % (
        56, t["canvas"], '<div dir="ltr" style="display:flex">%s</div>' % wordmark(t["accent"], 104))
    ws_title = s["ws"] if mode == "language" else s["ws_gen"]
    ws_mode = s["ws_mode"] if mode == "language" else s["ws_gen_mode"]
    chip = ('<div style="display:flex;align-items:center;gap:8px;min-height:48px">'
            '<div style="display:inline-flex;align-items:center;gap:8px;min-height:40px;padding:0 12px;border-radius:12px;background:%s;border:1px solid %s;color:%s;font-size:%s;font-weight:600">'
            '%s<span>%s · <span style="font-weight:500;color:%s">%s</span></span>%s</div></div>') % (
        t["surfaceSoft"], t["border"], t["textPrimary"], fs(13), icon("globe", t["accent"], 18), html.escape(ws_title),
        t["textSecondary"], html.escape(ws_mode), icon("swap", t["textSecondary"], 18))
    # --- context heading ---
    heading = s["head_new"] if state == "new_workspace" else (s["head_due"] if total > 0 else s["head_caught"])
    head = '<div style="font-size:%s;line-height:1.3;font-weight:600;color:%s;padding:4px 0">%s</div>' % (fs(24), t["textPrimary"], html.escape(heading))
    # --- primary card ---
    def btn(label, ic, enabled=True):
        bg, fg = (t["accent"], t["onAccent"]) if enabled else (t["border"], t["textSecondary"])
        return ('<div style="display:flex;align-items:center;justify-content:center;gap:8px;min-height:48px;border-radius:12px;background:%s;color:%s;font-weight:600;font-size:%s;opacity:%s;padding:8px 16px;text-align:center">%s<span>%s</span></div>' % (
            bg, fg, fs(14), "1" if enabled else ".6", icon(ic, fg, 20), html.escape(label)))
    def count(n, label, strong):
        col = t["textPrimary"] if strong else t["textSecondary"]
        return ('<div style="flex:1;background:%s;border-radius:12px;padding:12px;display:flex;flex-direction:column;gap:2px">'
                '<span style="font-size:%s;line-height:1.1;font-weight:700;color:%s">%d</span><span style="font-size:%s;color:%s;font-weight:500">%s</span></div>') % (
            t["surfaceSoft"], fs(36), col, n, fs(12), t["textSecondary"], html.escape(label))
    if state == "new_workspace":
        primary = ('<div style="background:%s;border:1px solid %s;border-radius:20px;padding:20px;display:flex;flex-direction:column;gap:12px;align-items:stretch">'
                   '<div dir="ltr" style="align-self:center">%s</div><div style="font-size:%s;color:%s;text-align:center">%s</div>%s</div>') % (
            t["surface"], t["border"], bp.lockup(t["accent"], t["textSecondary"], 180), fs(14), t["textSecondary"],
            html.escape(s["welcome"] if mode == "language" else s["general_welcome"]), btn(s["add"], "add"))
    else:
        primary = ('<div style="background:%s;border:1px solid %s;border-radius:20px;padding:20px;display:flex;flex-direction:column;gap:16px">'
                   '<div style="display:flex;gap:12px">%s%s</div>%s</div>') % (
            t["surface"], t["border"], count(due, s["due"], due > 0), count(new, s["new"], new > 0), btn(s["start"], "play", total > 0))
    # --- reading / practice ---
    def action(ic, title, desc):
        return ('<div style="flex:1;min-width:%dpx;background:%s;border:1px solid %s;border-radius:16px;padding:16px;display:flex;flex-direction:column;gap:8px;min-height:48px">'
                '<div style="width:40px;height:40px;border-radius:12px;background:%s;display:flex;align-items:center;justify-content:center">%s</div>'
                '<div style="font-size:%s;font-weight:600;color:%s">%s</div><div style="font-size:%s;color:%s;line-height:1.35">%s</div></div>') % (
            120 if scale < 1.4 else 0, t["surfaceSoft"], t["border"], t["accentContainer"], icon(ic, t["onAccentContainer"], 22),
            fs(14), t["textPrimary"], html.escape(title), fs(12), t["textSecondary"], html.escape(desc))
    stacked = scale >= 1.4
    acts = action("book", s["reading"], s["reading_d"]) + (action("spark", s["practice"], s["practice_d"]) if mode == "language" else "")
    actions = '<div style="display:flex;gap:12px;flex-direction:%s">%s</div>' % ("column" if stacked else "row", acts)
    # --- today's progress ---
    total_day = done + due
    frac = (done / total_day) if total_day > 0 else 0.0
    if total_day == 0:
        center = '<span style="font-size:%s;font-weight:700;color:%s">0</span>' % (fs(24), t["textSecondary"])
        note = s["nothing_due"]
    elif due == 0:
        center = icon("check", t["accent"], 30)
        note = s["head_caught"]
    else:
        center = '<span style="font-size:%s;font-weight:700;color:%s">%d</span><span style="font-size:%s;color:%s">%s %d</span>' % (fs(26), t["textPrimary"], done, fs(11), t["textSecondary"], s["of"], total_day)
        note = None
    rsize = int(96 * min(scale, 1.75))  # the ring diameter scales with the font size (capped)
    stat = lambda ic, n, lab: ('<div style="display:flex;align-items:center;gap:10px;min-height:32px">%s<div><span style="font-size:%s;font-weight:700;color:%s">%d</span> <span style="font-size:%s;color:%s">%s</span></div></div>' % (
        icon(ic, t["accent"], 20), fs(16), t["textPrimary"], n, fs(12), t["textSecondary"], html.escape(lab)))
    stats = ('<div style="display:flex;flex-direction:column;gap:6px;flex:1;min-width:0">%s%s%s</div>' % (
        stat("check", done, s["done"]), stat("play", due, s["still"]), stat("fire", streak, s["streak"])))
    note_html = ('<div style="font-size:%s;color:%s">%s</div>' % (fs(12), t["textSecondary"], html.escape(note))) if note else ""
    progress = ('<div style="background:%s;border:1px solid %s;border-radius:16px;padding:16px;display:flex;flex-direction:column;gap:12px">'
                '<div style="font-size:%s;font-weight:600;color:%s">%s</div>'
                '<div style="display:flex;gap:16px;align-items:center;flex-direction:%s">%s%s</div>%s</div>') % (
        t["surfaceSoft"], t["border"], fs(14), t["textSecondary"], html.escape(s["today"]), "column" if stacked else "row",
        ring(t, frac, rsize, int(10 * min(scale, 1.5)), center), stats, note_html)
    addb = ('<div style="display:flex;align-items:center;justify-content:center;gap:8px;min-height:48px;border-radius:12px;border:1px solid %s;color:%s;font-weight:600;font-size:%s;background:transparent">%s<span>%s</span></div>' % (
        t["border"], t["accent"], fs(14), icon("add", t["accent"], 20), html.escape(s["add"])))
    body_parts = [chip, head, primary, actions, progress] + ([] if state == "new_workspace" and False else [addb if state != "new_workspace" else ""])
    body = '<div style="flex:1;display:flex;flex-direction:column;gap:16px;padding:0 16px 16px;background:%s;overflow:hidden">%s</div>' % (t["canvas"], "".join(body_parts))
    nav_icons = ["home", "decks", "search", "chart", "gear"]
    nav = "".join('<div style="display:flex;flex-direction:column;align-items:center;gap:2px;min-width:56px;color:%s;font-size:11px">%s<span>%s</span></div>' % (
        t["accent"] if i == 0 else t["textSecondary"], '<div style="width:56px;height:30px;border-radius:15px;background:%s;display:flex;align-items:center;justify-content:center">%s</div>' % (t["accentContainer"] if i == 0 else "transparent", icon(nav_icons[i], t["onAccentContainer"] if i == 0 else t["textSecondary"], 22)), html.escape(n)) for i, n in enumerate(s["nav"]))
    navbar = '<div style="display:flex;justify-content:space-around;padding:10px 0 12px;background:%s;border-top:1px solid %s">%s</div>' % (t["surface"], t["border"], nav)
    return ('<div dir="%s" lang="%s" style="width:360px;border:2px solid %s;border-radius:28px;overflow:hidden;display:flex;flex-direction:column;background:%s;color:%s;font-family:%s">%s%s%s</div>' % (
        s["dir"], s["lang"], t["border"], t["canvas"], t["textPrimary"], FONT, bar, body, navbar))


def panel(title, inner, note=None, wide=False):
    n = '<div class="note">%s</div>' % html.escape(note) if note else ""
    return '<div class="pcell"><div class="ptitle">%s</div>%s%s</div>' % (html.escape(title), inner, n)


def build():
    S = []
    en, fa = STR["en"], STR["fa"]
    th = lambda pal, surf: theme(pal, surf)
    # 1. Four surfaces
    row = "".join(panel(n, phone(th("indigoMist", k), en, "due"), "Indigo Mist · illustrative numbers") for k, n in [("cleanLight", "Clean Light"), ("warmPaper", "Warm Paper"), ("materialDark", "Material Dark"), ("amoled", "AMOLED")])
    S.append(("home-01-surfaces", "1 · Indigo Mist on the four surfaces (due and new cards available)", row))
    # 2. States
    cl = th("indigoMist", "cleanLight")
    row = "".join([
        panel("A · Cards due and new", phone(cl, en, "due"), "Primary action enabled; ring partially filled"),
        panel("B · New workspace, no cards", phone(cl, en, "new_workspace"), "Welcome card is the primary card; ring shows 'nothing due'"),
        panel("C · Nothing due, none done", phone(cl, en, "caught_up_quiet"), "Start review disabled; heading explains why; ring empty, no division by zero"),
        panel("D · Today's reviews done, none left", phone(cl, en, "completed"), "Full ring with a check mark; calm, no streak pressure"),
        panel("E · General-study workspace", phone(cl, en, "due", mode="general"), "No Smart Practice (language workspaces only); Reading fills the row"),
    ])
    S.append(("home-02-states", "2 · Home states (Indigo Mist, Clean Light)", row))
    # 3. RTL
    row = "".join([
        panel("Persian, Clean Light", phone(th("indigoMist", "cleanLight"), fa, "due"), "Layout mirrors; wordmark art stays LTR; numerals shown as in the app today"),
        panel("Persian, AMOLED", phone(th("indigoMist", "amoled"), fa, "due"), "Same hierarchy in RTL"),
        panel("Persian, Warm Paper, new workspace", phone(th("indigoMist", "warmPaper"), fa, "new_workspace"), "Welcome state in RTL"),
    ])
    S.append(("home-03-rtl-persian", "3 · Persian (RTL)", row))
    # 4. Font scale
    row = "".join([panel("Font scale 100 %", phone(cl, en, "due", scale=1.0)), panel("Font scale 150 %", phone(cl, en, "due", scale=1.5), "Cards stack, ring above the values"), panel("Font scale 200 %", phone(cl, en, "due", scale=2.0), "Scrolls; nothing clipped")])
    S.append(("home-04-font-scale", "4 · Font scaling (long content scrolls; two-column cards stack)", row))
    # 5. Default palette
    row = "".join([panel("Indigo Slate (default), Clean Light", phone(th("indigoSlate", "cleanLight"), en, "due")), panel("Indigo Slate, Material Dark", phone(th("indigoSlate", "materialDark"), en, "due")),
                   panel("Teal, Warm Paper", phone(th("teal", "warmPaper"), en, "due"), "Small accent text on soft cards needs the approved accentText role"), panel("Terracotta, AMOLED", phone(th("terracotta", "amoled"), en, "due"))])
    S.append(("home-05-other-palettes", "5 · Existing palettes still work (default Indigo Slate unchanged)", row))
    css = """*{box-sizing:border-box}body{margin:0;background:#EEF0F5;color:#0F172A;font:15px/1.45 Inter,Roboto,'Segoe UI',Arial,sans-serif}
.wrap{width:1700px;margin:0 auto;padding:28px 36px 60px}h1{font-size:28px;margin:0 0 6px}h2{font-size:20px;margin:0 0 10px}
.banner{background:#FFF1D6;color:#7A4300;font-weight:700;padding:10px 14px;border-radius:12px;margin:10px 0 18px;font-size:14px}
section{background:#fff;border:1px solid #D5DAE4;border-radius:16px;padding:22px 24px;margin:22px 0}
.row{display:flex;flex-wrap:wrap;gap:22px;align-items:flex-start}.pcell{display:flex;flex-direction:column;gap:8px}
.ptitle{font-weight:700;font-size:13px;color:#334155}.note{font-size:12px;color:#475569;max-width:360px}"""
    parts = ['<h1>Yamora · Phase B1 · Home screen concept sheet</h1><div class="banner">CONCEPTUAL MOCKUPS, NOT APP SCREENSHOTS. Drawn in HTML/CSS from tokens.json. All numbers are ILLUSTRATIVE layout values; the app shows its real counts. Persian text reuses the existing app strings where they exist; new strings are drafts for native review.</div>']
    for sid, title, row in S:
        parts.append('<section id="%s"><h2>%s</h2><div class="row">%s</div></section>' % (sid, html.escape(title), row))
    return '<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Yamora Phase B1 Home concept</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (css, "".join(parts)), [s[0] for s in S]


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    page, ids = build()
    open(os.path.join(OUT, "home-b1-concept.html"), "w", encoding="utf-8").write(page)
    json.dump(ids, open(os.path.join(OUT, "sections.json"), "w"))
    print("wrote", os.path.join(OUT, "home-b1-concept.html"))
