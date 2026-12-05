#!/usr/bin/env python3
"""
Phase B1 layout reconsideration: builds the conceptual layout alternatives for the Home screen.

  python3 docs/design/previews/tools/build_home_layouts.py     # writes docs/design/previews/home-layouts/*.html (+ meta.json)
  node    docs/design/previews/tools/render_home_layouts.js    # renders PNGs and measures "Add a card" visibility

CONCEPTUAL MOCKUPS drawn in HTML/CSS at true dp scale (1 CSS px = 1 dp) from tokens.json: NOT Compose renders and NOT
app screenshots. Every complete screen includes the status bar, Home content, the existing bottom navigation and the
system navigation area, so the Home viewport is what is really left. System-bar sizes come from `viewports.json`, which
holds values measured on the API 36 emulator (see docs/design/HOME_LAYOUT_ALTERNATIVES.md); the counts are illustrative.
"""
import html
import importlib.util
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("bp", os.path.join(HERE, "build_previews.py"))
bp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bp)
spec2 = importlib.util.spec_from_file_location("bh", os.path.join(HERE, "build_home_previews.py"))
bh = importlib.util.module_from_spec(spec2)
spec2.loader.exec_module(bh)
theme, wordmark, lockup, icon, IC = bp.theme, bp.wordmark, bp.lockup, bh.icon, bh.IC

OUT = os.path.normpath(os.path.join(HERE, "..", "home-layouts"))
CFG = json.load(open(os.path.join(HERE, "viewports.json"), encoding="utf-8"))

FONT = "Roboto,'Noto Sans','Noto Sans Arabic',Vazirmatn,'Segoe UI',Arial,sans-serif"
# Typography tokens (size, line height, weight) from tokens.json primitive.typography
TY = {"headlineLarge": (32, 44, 700), "headlineMedium": (28, 40, 700), "titleMedium": (16, 26, 600), "titleSmall": (14, 22, 600),
      "bodyMedium": (14, 22, 400), "bodySmall": (12, 18, 400), "labelLarge": (14, 22, 600), "labelMedium": (12, 18, 500)}

S = {
    "en": dict(dir="ltr", lang="en", due="Due", new="New", start="Start review", add="Add a card", reading="Reading", practice="Smart Practice",
               reading_d="Read and save new words", practice_d="Drills from your own words", nothing="Nothing to review right now",
               welcome="Add your first card to start building your vocabulary.",
               ws="Persian → German", ws_long="Persian (Farsi) → Brazilian Portuguese · Medical vocabulary", ws_gen="Biology 101",
               ws_mode="Language learning", head_due="You have cards to review", head_caught="You're all caught up!", head_new="Welcome to Yamora",
               nav=["Home", "Decks", "Browse", "Stats", "Settings"]),
    "fa": dict(dir="rtl", lang="fa", due="سررسید", new="جدید", start="شروع مرور", add="افزودن کارت", reading="مطالعه", practice="تمرین هوشمند",
               reading_d="خواندن متن و ذخیرهٔ واژه‌ها", practice_d="تمرین با واژه‌های شما", nothing="فعلاً کارتی برای مرور ندارید",
               welcome="برای شروع ساخت واژگان خود، اولین کارت را اضافه کنید.",
               ws="فارسی → آلمانی", ws_long="فارسی (ایرانی) → پرتغالی برزیلی · واژگان تخصصی پزشکی", ws_gen="زیست‌شناسی",
               ws_mode="یادگیری زبان", head_due="کارت‌هایی برای مرور دارید", head_caught="همه‌چیز مرور شد!", head_new="به Yamora خوش آمدید",
               nav=["خانه", "دسته‌ها", "مرور آزاد", "آمار", "تنظیمات"]),
}


class Ctx:
    def __init__(self, t, s, scale, lang):
        self.t, self.s, self.scale, self.lang = t, s, scale, lang

    def tx(self, role, color, extra=""):
        size, lh, w = TY[role]
        return "font-size:%.2fpx;line-height:%.2fpx;font-weight:%d;color:%s;%s" % (size * self.scale, lh * self.scale, w, color, extra)


def ic(c, name, color, size=24):
    return icon(name, color, size)


def flip(c):
    return "transform:scaleX(-1);" if c.s["dir"] == "rtl" else ""


# ---------------------------------------------------------------- shared pieces

def wordmark_row(c, h, gutter=16):
    return '<div style="height:%dpx;display:flex;align-items:center;padding:0 %dpx"><div dir="ltr" style="display:flex">%s</div></div>' % (h, gutter, wordmark(c.t["accent"], 104))


def switcher(c, name, border=True, margin=16, with_mode=False):
    t = c.t
    two = c.scale < 1.3
    clamp = "display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;" if two else ""
    mode = '<div style="%s">%s</div>' % (c.tx("labelMedium", t["accent"]), html.escape(c.s["ws_mode"])) if with_mode else ""
    return ('<div style="margin:0 %dpx;min-height:48px;display:flex;align-items:center;gap:12px;padding:6px 12px;background:%s;%sborder-radius:12px">'
            '%s<div style="flex:1;min-width:0"><div dir="auto" style="%s%s">%s</div>%s</div>%s</div>') % (
        margin, t["surfaceSoft"], ("box-shadow:inset 0 0 0 1px %s;" % t["border"]) if border else "",
        ic(c, "globe", t["accent"], 20), c.tx("titleSmall", t["textPrimary"]), clamp, html.escape(name), mode, ic(c, "swap", t["textSecondary"], 20))


def start_button(c):
    t = c.t
    return ('<div style="min-height:48px;border-radius:12px;background:%s;display:flex;align-items:center;justify-content:center;gap:8px;padding:12px 20px">%s<span style="%s">%s</span></div>' % (
        t["accent"], ic(c, "play", t["onAccent"], 20), c.tx("labelLarge", t["onAccent"]), html.escape(c.s["start"])))


def add_button(c, attr=True):
    t = c.t
    return ('<div %s style="min-height:48px;border-radius:12px;box-shadow:inset 0 0 0 1px %s;display:flex;align-items:center;justify-content:center;gap:8px;padding:12px 20px">%s<span style="%s">%s</span></div>' % (
        'data-add="1"' if attr else "", t["border"], ic(c, "add", t["accent"], 20), c.tx("labelLarge", t["accent"]), html.escape(c.s["add"])))


def counts_stacked(c, due, new, divider=True):
    t = c.t
    def col(n, label):
        return ('<div style="flex:1;display:flex;flex-direction:column;align-items:center"><span style="%s">%d</span><span style="%s">%s</span></div>' % (
            c.tx("headlineLarge", t["textPrimary"]), n, c.tx("labelLarge", t["textSecondary"], "font-weight:500;"), html.escape(label)))
    div = '<div style="width:1px;align-self:center;height:48px;background:%s"></div>' % t["border"] if divider else ""
    return '<div style="display:flex;align-items:center">%s%s%s</div>' % (col(due, c.s["due"]), div, col(new, c.s["new"]))


def counts_inline(c, due, new):
    t = c.t
    def col(n, label):
        return ('<div style="flex:1;display:flex;align-items:baseline;justify-content:center;gap:8px"><span style="%s">%d</span><span style="%s">%s</span></div>' % (
            c.tx("headlineMedium", t["textPrimary"]), n, c.tx("labelLarge", t["textSecondary"], "font-weight:500;"), html.escape(label)))
    return '<div style="display:flex;align-items:center">%s<div style="width:1px;align-self:center;height:32px;background:%s"></div>%s</div>' % (col(due, c.s["due"]), t["border"], col(new, c.s["new"]))


def caught_panel(c, pad=16, radius=16):
    ok = c.t["status"]["success"]
    return ('<div style="display:flex;align-items:center;gap:12px;background:%s;border-radius:%dpx;padding:%dpx">%s<span style="%s">%s</span></div>' % (
        ok["container"], radius, pad, ic(c, "check", ok["content"], 32), c.tx("titleMedium", ok["onContainer"]), html.escape(c.s["nothing"])))


def welcome_inner(c, add_attr=True):
    t = c.t
    return ('<div dir="ltr" style="display:flex;justify-content:center;padding-bottom:8px">%s</div><div style="%s">%s</div><div style="margin-top:12px">%s</div>' % (
        lockup(t["accent"], t["textSecondary"], 160), c.tx("bodyMedium", t["textSecondary"]), html.escape(c.s["welcome"]),
        ('<div data-add="1" style="min-height:48px;border-radius:12px;background:%s;display:flex;align-items:center;justify-content:center;gap:8px;padding:12px 20px">%s<span style="%s">%s</span></div>' % (
            t["accent"], ic(c, "add", t["onAccent"], 20), c.tx("labelLarge", t["onAccent"]), html.escape(c.s["add"])))))


def action_row(c, ico, title, desc, vpad=8, box=True, border=True, pad_x=16):
    t = c.t
    chev = '<span style="flex:none;%s">%s</span>' % (flip(c), ic(c, "chev", t["textSecondary"], 20))
    body = ('<div style="width:40px;height:40px;border-radius:12px;background:%s;display:flex;align-items:center;justify-content:center;flex:none">%s</div>'
            '<div style="flex:1;min-width:0"><div style="%s">%s</div><div style="%s">%s</div></div>%s') % (
        t["accentContainer"], ic(c, ico, t["onAccentContainer"], 24), c.tx("titleMedium", t["textPrimary"]), html.escape(title),
        c.tx("bodyMedium", t["textSecondary"]), html.escape(desc), chev)
    st = "display:flex;align-items:center;gap:12px;padding:%dpx %dpx;" % (vpad, pad_x)
    if box:
        st += "background:%s;border-radius:16px;%s" % (t["surfaceSoft"], ("box-shadow:inset 0 0 0 1px %s;" % t["border"]) if border else "")
    return '<div style="%s">%s</div>' % (st, body)


def hair(c, inset=0):
    return '<div style="height:1px;background:%s;margin:0 %dpx"></div>' % (c.t["border"], inset)


def add_row(c):
    t = c.t
    return ('<div data-add="1" style="min-height:48px;display:flex;align-items:center;gap:12px;padding:8px 16px">'
            '<div style="width:40px;display:flex;justify-content:center;flex:none">%s</div><span style="%s">%s</span></div>') % (
        ic(c, "add", t["accent"], 24), c.tx("labelLarge", t["accent"]), html.escape(c.s["add"]))


def card(c, inner, pad=16, tone="surface", radius=16, border=True):
    t = c.t
    return '<div style="background:%s;%sborder-radius:%dpx;padding:%dpx">%s</div>' % (
        t[tone], ("box-shadow:inset 0 0 0 1px %s;" % t["border"]) if border else "", radius, pad, inner)


# ---------------------------------------------------------------- the layouts

def layout_current(c, state, name, general):
    """The refined version of PR #31 as it stands (baseline for calibration and comparison)."""
    t, s = c.t, c.s
    g = 16
    wm = '<div dir="ltr" style="display:flex">%s</div>' % wordmark(t["accent"], 104)
    chip = ('<div style="min-height:48px;display:flex;align-items:center;gap:8px;padding:4px 12px;background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:12px;flex:0 1 auto;max-width:100%%">'
            '%s<div style="min-width:0"><div dir="auto" style="%s">%s</div><div style="%s">%s</div></div>%s</div>') % (
        t["surfaceSoft"], t["border"], ic(c, "globe", t["accent"], 20), c.tx("titleSmall", t["textPrimary"]), html.escape(name),
        c.tx("labelMedium", t["accent"]), html.escape(s["ws_mode"]), ic(c, "swap", t["textSecondary"], 20))
    if c.scale >= 1.3:
        header = '<div style="display:flex;flex-direction:column;gap:8px"><div style="min-height:48px;display:flex;align-items:center">%s</div>%s</div>' % (wm, chip)
    else:
        header = '<div style="display:flex;align-items:center;justify-content:space-between;gap:12px">%s<div style="flex:1;display:flex;justify-content:flex-end;min-width:0">%s</div></div>' % (wm, chip)
    heading_text = s["head_new"] if state == "empty" else (s["head_caught"] if state == "caught" else s["head_due"])
    heading = '<div style="%s">%s</div>' % (c.tx("headlineMedium", t["textPrimary"]).replace("28.00", "24.00").replace("40.00", "36.00") if c.scale == 1 else c.tx("headlineMedium", t["textPrimary"]), html.escape(heading_text))
    heading = '<div style="font-size:%.2fpx;line-height:%.2fpx;font-weight:600;color:%s">%s</div>' % (24 * c.scale, 36 * c.scale, t["textPrimary"], html.escape(heading_text))
    def tile(n, label):
        return ('<div style="flex:1;background:%s;border-radius:12px;padding:6px 16px"><div style="%s">%d</div><div style="%s">%s</div></div>' % (
            t["surfaceSoft"], c.tx("headlineLarge", t["textPrimary"]), n, c.tx("labelLarge", t["textSecondary"], "font-weight:500;"), html.escape(label)))
    if state == "due":
        tiles_dir = "column" if c.scale >= 1.6 else "row"
        primary = card(c, '<div style="display:flex;flex-direction:%s;gap:12px">%s%s</div><div style="margin-top:12px">%s</div>' % (tiles_dir, tile(18, s["due"]), tile(6, s["new"]), start_button(c)))
    elif state == "caught":
        primary = caught_panel(c)
    else:
        primary = card(c, welcome_inner(c))
    rows = action_row(c, "book", s["reading"], s["reading_d"], vpad=12) + ("" if general else action_row(c, "spark", s["practice"], s["practice_d"], vpad=12))
    add = add_button(c) if state != "empty" else ""
    return '<div style="padding:4px %dpx 12px;display:flex;flex-direction:column;gap:12px">%s%s%s<div style="display:flex;flex-direction:column;gap:12px">%s</div>%s</div>' % (g, header, heading, primary, rows, add)


def layout_a(c, state, name, general):
    """A, calm stack: elevated primary card (Due | divider | New + Start review), two separate compact rows, outlined Add a card."""
    s = c.s
    if state == "due":
        primary = card(c, counts_stacked(c, 18, 6) + '<div style="margin-top:12px">%s</div>' % start_button(c), radius=20)
    elif state == "caught":
        primary = caught_panel(c, radius=20)
    else:
        primary = card(c, welcome_inner(c), radius=20)
    rows = action_row(c, "book", s["reading"], s["reading_d"]) + ("" if general else action_row(c, "spark", s["practice"], s["practice_d"]))
    add = add_button(c) if state != "empty" else ""
    return ('%s<div style="height:4px"></div>%s<div style="padding:12px 16px 12px;display:flex;flex-direction:column;gap:12px">%s'
            '<div style="display:flex;flex-direction:column;gap:8px">%s</div>%s</div>') % (wordmark_row(c, 40), switcher(c, name), primary, rows, add)


def layout_b(c, state, name, general):
    """B, flat hero + grouped list: counts and Start review sit on the page (no card), Reading and Smart Practice share one grouped card."""
    t, s = c.t, c.s
    if state == "due":
        primary = '<div style="display:flex;flex-direction:column;gap:12px;padding:4px 0">%s%s</div>' % (counts_stacked(c, 18, 6), start_button(c))
    elif state == "caught":
        primary = caught_panel(c)
    else:
        primary = card(c, welcome_inner(c))
    rows = action_row(c, "book", s["reading"], s["reading_d"], box=False)
    if not general:
        rows += hair(c, 68) + action_row(c, "spark", s["practice"], s["practice_d"], box=False)
    grouped = '<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (t["surfaceSoft"], t["border"], rows)
    add = add_button(c) if state != "empty" else ""
    return ('%s<div style="height:4px"></div>%s<div style="padding:16px 16px 12px;display:flex;flex-direction:column;gap:16px">%s%s%s</div>') % (
        wordmark_row(c, 40), switcher(c, name), primary, grouped, add)


def layout_c(c, state, name, general):
    """C, single surface: one card holds the counts, Start review and the Reading / Smart Practice / Add a card list rows."""
    s = c.s
    if state == "due":
        top = counts_inline(c, 18, 6) + '<div style="margin-top:12px">%s</div>' % start_button(c)
    elif state == "caught":
        top = caught_panel(c, pad=12, radius=12)
    else:
        top = welcome_inner(c)
    rows = hair(c) + action_row(c, "book", s["reading"], s["reading_d"], box=False, vpad=8, pad_x=0)
    if not general:
        rows += hair(c) + action_row(c, "spark", s["practice"], s["practice_d"], box=False, vpad=8, pad_x=0)
    if state != "empty":
        rows += hair(c) + add_row(c).replace("padding:8px 16px", "padding:4px 0")
    body = '<div style="padding:0 0 4px">%s</div><div style="margin-top:12px;display:flex;flex-direction:column">%s</div>' % (top, rows)
    return '%s<div style="height:4px"></div>%s<div style="padding:12px 16px 12px">%s</div>' % (
        wordmark_row(c, 36), switcher(c, name), card(c, body, radius=20, pad=16))


LAYOUTS = {"current": layout_current, "A": layout_a, "B": layout_b, "C": layout_c}


# ---------------------------------------------------------------- device frame

def status_bar(c, h):
    t = c.t
    return ('<div dir="ltr" style="height:%dpx;display:flex;align-items:center;justify-content:space-between;padding:0 16px;color:%s;font:500 12px %s">'
            '<span>9:41</span><span style="display:flex;gap:6px;align-items:center">%s%s%s</span></div>') % (
        h, t["textPrimary"], FONT,
        '<svg width="14" height="12" viewBox="0 0 14 12"><path d="M7 11L0 3a10 10 0 0114 0z" fill="%s"/></svg>' % t["textPrimary"],
        '<svg width="12" height="12" viewBox="0 0 12 12"><path d="M12 0v12H0z" fill="%s"/></svg>' % t["textPrimary"],
        '<svg width="8" height="13" viewBox="0 0 8 13"><rect width="8" height="13" rx="1.5" fill="%s"/></svg>' % t["textPrimary"])


def bottom_nav(c, nav_h, inset, mode):
    t, s = c.t, c.s
    icons = ["home", "decks", "search", "chart", "gear"]
    items = "".join(
        '<div style="width:64px;display:flex;flex-direction:column;align-items:center;gap:4px;color:%s;font:500 12px/16px %s"><div style="width:64px;height:32px;border-radius:16px;background:%s;display:flex;align-items:center;justify-content:center">%s</div><span>%s</span></div>' % (
            t["textPrimary"] if i == 0 else t["textSecondary"], FONT, t["accentContainer"] if i == 0 else "transparent",
            ic(c, icons[i], t["onAccentContainer"] if i == 0 else t["textSecondary"], 24), html.escape(n)) for i, n in enumerate(s["nav"]))
    bar = '<div style="height:%dpx;display:flex;justify-content:space-around;align-items:flex-start;padding-top:12px">%s</div>' % (nav_h, items)
    if mode == "gesture":
        sysnav = '<div style="height:%dpx;display:flex;align-items:center;justify-content:center"><div style="width:108px;height:4px;border-radius:2px;background:%s"></div></div>' % (inset, t["textPrimary"])
    else:
        glyphs = ('<svg width="20" height="20" viewBox="0 0 20 20"><path d="M14 3L5 10l9 7z" fill="%s"/></svg><svg width="20" height="20" viewBox="0 0 20 20"><circle cx="10" cy="10" r="7" fill="none" stroke="%s" stroke-width="2"/></svg>'
                  '<svg width="20" height="20" viewBox="0 0 20 20"><rect x="3" y="3" width="14" height="14" rx="2" fill="none" stroke="%s" stroke-width="2"/></svg>') % (t["textPrimary"], t["textPrimary"], t["textPrimary"])
        sysnav = '<div dir="ltr" style="height:%dpx;display:flex;align-items:center;justify-content:space-around">%s</div>' % (inset, glyphs)
    return '<div style="background:%s">%s%s</div>' % (t["surfaceSoft"], bar, sysnav)


def device(c, layout, vp, nav_mode, state, name, general):
    t = c.t
    w, h = vp["w"], vp["h"]
    status = vp["status"]
    inset = CFG["navInset"][nav_mode]
    nav = CFG["bottomNavHeight"]
    content = LAYOUTS[layout](c, state, name, general)
    # The app shell today applies the system-bar insets twice (outer Scaffold padding + the Home Scaffold's own
    # insets), so Home's viewport loses another status-bar height at the top and navigation-inset at the bottom.
    # "current" models that; the alternatives assume a Home-local fix (contentWindowInsets = 0).
    double = layout == "current"
    if double:
        content = '<div style="height:%.1fpx"></div>%s' % (status, content)
    vp_margin = "margin-bottom:%dpx;" % inset if double else ""
    return ('<div class="device" data-layout="%s" data-vp="%s" data-nav="%s" data-state="%s" data-status="%.1f" data-inset="%d" data-double="%d" dir="%s" lang="%s" '
            'style="width:%dpx;height:%dpx;display:flex;flex-direction:column;background:%s;color:%s;font-family:%s;overflow:hidden;position:relative">'
            '%s<div class="vp" style="flex:1;min-height:0;overflow:hidden;position:relative;%s"><div class="content">%s</div></div>%s</div>') % (
        layout, vp["id"], nav_mode, state, status, inset, 1 if double else 0, c.s["dir"], c.s["lang"], w, h, t["canvas"], t["textPrimary"], FONT,
        status_bar(c, status), vp_margin, content, bottom_nav(c, nav, inset, nav_mode))


def cell(title, inner, sub=""):
    return '<div class="cell"><div class="ct">%s</div><div class="cs">%s</div>%s</div>' % (html.escape(title), html.escape(sub), inner)


def page(title, cells):
    css = """*{box-sizing:border-box}body{margin:0;background:#D9DDE6;font:13px Roboto,'Segoe UI',Arial,sans-serif;color:#0F172A}
.wrap{padding:16px;display:flex;gap:16px;align-items:flex-start}.cell{display:flex;flex-direction:column;gap:6px}
.ct{font-weight:700;font-size:13px}.cs{font-size:12px;color:#334155;min-height:16px}.device{border:1px solid #8892A6;border-radius:12px}
.fade{position:absolute;left:0;right:0;bottom:0;height:28px;background:linear-gradient(transparent,rgba(120,130,150,.35));pointer-events:none}
.badge{font-size:12px;font-weight:700;padding:3px 8px;border-radius:8px;display:inline-block}
.ok{background:#CFF5D8;color:#0A4A1F}.no{background:#FFD9D4;color:#6B1410}"""
    return '<!doctype html><html><head><meta charset="utf-8"><title>%s</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (html.escape(title), css, "".join(cells))


def build():
    os.makedirs(OUT, exist_ok=True)
    th = {"light": theme("indigoSlate", "cleanLight"), "mist": theme("indigoMist", "cleanLight"), "dark": theme("indigoMist", "materialDark")}
    VP = {v["id"]: v for v in CFG["viewports"]}
    sheets = []
    # 1) viewport sheets: every layout on the representative viewports, due-and-new state
    plan = [("411x914", "gesture"), ("393x851", "threebutton"), ("360x800", "gesture"), ("360x800", "threebutton"), ("360x800t", "threebutton"), ("360x640", "threebutton")]
    for L in ["current", "A", "B", "C"]:
        cells = []
        for vid, nav in plan:
            c = Ctx(th["mist"], S["en"], 1.0, "en")
            cells.append(cell("%s dp · %s navigation" % (vid.replace("x", " × ").replace("t", ""), "gesture" if nav == "gesture" else "3-button"), device(c, L, VP[vid], nav, "due", S["en"]["ws"], False), "status bar %.1f dp · %s" % (VP[vid]["status"], VP[vid]["note"])))
        sheets.append(("viewports-%s" % L, page("Home layout %s, viewports" % L, cells)))
    # 2) state sheets on 360x800 (3-button navigation = the tighter, common case)
    vp = VP["360x800"]
    for L in ["current", "A", "B", "C"]:
        cells = []
        cases = [("Due and New", "en", 1.0, "due", S["en"]["ws"], False), ("Caught up", "en", 1.0, "caught", S["en"]["ws"], False),
                 ("Empty workspace", "en", 1.0, "empty", S["en"]["ws"], False), ("General study", "en", 1.0, "due", S["en"]["ws_gen"], True),
                 ("Long workspace name", "en", 1.0, "due", S["en"]["ws_long"], False), ("Persian (RTL)", "fa", 1.0, "due", S["fa"]["ws"], False),
                 ("Persian, long name", "fa", 1.0, "due", S["fa"]["ws_long"], False), ("Font scale 130 %", "en", 1.3, "due", S["en"]["ws"], False),
                 ("Font scale 200 %", "en", 2.0, "due", S["en"]["ws"], False)]
        for label, lang, scale, state, name, general in cases:
            c = Ctx(th["mist"], S[lang], scale, lang)
            cells.append(cell(label, device(c, L, vp, "threebutton", state, name, general), "360 × 800 dp · 3-button"))
        sheets.append(("states-%s" % L, page("Home layout %s, states" % L, cells)))
    # 3) a dark surface check for each layout
    for L in ["A", "B", "C"]:
        c = Ctx(th["dark"], S["en"], 1.0, "en")
        sheets.append(("dark-%s" % L, page("Home layout %s dark" % L, [cell("Material Dark", device(c, L, VP["360x800"], "gesture", "due", S["en"]["ws"], False), "360 × 800 dp · gesture")])))
    for name, doc in sheets:
        open(os.path.join(OUT, name + ".html"), "w", encoding="utf-8").write(doc)
    json.dump([n for n, _ in sheets], open(os.path.join(OUT, "meta.json"), "w"))
    print("wrote", len(sheets), "pages to", OUT)


if __name__ == "__main__":
    build()
