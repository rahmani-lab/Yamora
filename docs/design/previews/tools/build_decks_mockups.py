#!/usr/bin/env python3
"""
Phase B2 (Decks screen) conceptual mockups, drawn in HTML/CSS at true dp scale (1 CSS px = 1 dp) from tokens.json.

  python3 docs/design/previews/tools/build_decks_mockups.py     # writes docs/design/previews/decks/*.html + meta.json
  node    docs/design/previews/tools/render_decks_mockups.js    # renders one PNG per device frame

CONCEPTUAL MOCKUPS: NOT Compose renders and NOT app screenshots. Every frame is a complete screen (status bar, Decks
content, the existing bottom navigation, the system navigation area). Deck names and counts mirror the sample data that was
written into the real app for the audit screenshots, so a mockup can be compared with the real screenshot of the same data.
System-bar sizes come from `viewports.json` (measured on the API 36 emulator).
"""
import html
import importlib.util
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, os.path.join(HERE, file))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


bl = load("bl", "build_home_layouts.py")      # theme, icons, status bar, frame helpers
IC, ic, theme, TY, FONT, CFG = bl.IC, bl.ic, bl.theme, bl.TY, bl.FONT, bl.CFG
OUT = os.path.normpath(os.path.join(HERE, "..", "decks"))
RES = os.path.normpath(os.path.join(HERE, "..", "..", "..", "..", "app", "src", "main", "res"))

IC.update({
    "more": "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    "expand": "M16.59 8.59L12 13.17 7.41 8.59 6 10l6 6 6-6z",
    "collapse": "M12 8l-6 6 1.41 1.41L12 10.83l4.59 4.58L18 14z",
    "back": "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z",
    "style": "M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-1 9H9V9h10v2zm-4 4H9v-2h6v2zm4-8H9V5h10v2z",
})


def strings(locale):
    p = os.path.join(RES, "values-%s" % locale if locale else "values", "strings.xml")
    out = {}
    for m in re.finditer(r'<string name="([^"]+)"[^>]*>(.*?)</string>', open(p, encoding="utf-8").read(), re.S):
        out[m.group(1)] = m.group(2).replace("\\'", "'")
    return out


ST = {"en": strings(""), "fa": strings("fa")}
NAV = {"en": ["Home", "Decks", "Browse", "Stats", "Settings"], "fa": ["خانه", "دسته‌ها", "مرور آزاد", "آمار", "تنظیمات"]}


def fmt(s, *a):
    out = s
    for i, v in enumerate(a, 1):
        out = out.replace("%%%d$d" % i, str(v)).replace("%%%d$s" % i, str(v))
    return out.replace("%d", str(a[0]) if a else "%d").replace("%%", "%")


# ---- sample data (mirrors the audit capture); (name, description, total, due, new, children)
LES = lambda n, t, d, nw: dict(name=n, total=t, due=d, new=nw)
DATA = {
    "en": dict(
        german=dict(name="German A1", desc="Textbook units 1 to 4", own=6, lessons=[
            LES("Lektion 1 — Begrüßung", 24, 3, 2), LES("Lektion 2 — Zahlen", 30, 0, 4),
            LES("Lektion 3 — Essen und Trinken", 28, 6, 0), LES("Lektion 4 — Familie", 22, 0, 0)], own_due=1, own_new=0),
        mywords=dict(name="My Words", desc="", total=120, due=14, new=8),
        long=dict(name="Persian (Farsi) → Brazilian Portuguese · Medical vocabulary — advanced clinical terms and abbreviations",
                  desc="Cardiology, neurology and pharmacology terms collected from lectures and textbooks, sorted by chapter", total=210, due=31, new=9),
        spanish=dict(name="Spanish Grammar", desc="", own=0, own_due=0, own_new=0, lessons=[
            LES("Lesson %d — %s" % (i + 1, t), 11 + i, (i + 1) % 4, (i + 1) % 3) for i, t in enumerate(
                ["Present tense", "Past tense", "Future", "Ser and estar", "Pronouns", "Articles", "Questions", "Negation", "Commands", "Subjunctive", "Conditionals", "Reported speech"])]),
        biology=dict(name="Biology 101", desc="Cell structure, genetics and evolution for the autumn semester", total=64, due=5, new=12),
        travel=dict(name="Travel phrases", desc="", total=0, due=0, new=0),
    ),
    "fa": dict(
        german=dict(name="آلمانی A1", desc="واحدهای ۱ تا ۴ کتاب درسی", own=6, lessons=[
            LES("درس ۱ — احوال‌پرسی", 24, 3, 2), LES("درس ۲ — اعداد", 30, 0, 4), LES("درس ۳ — خوردن و نوشیدن", 28, 6, 0), LES("درس ۴ — خانواده", 22, 0, 0)], own_due=1, own_new=0),
        mywords=dict(name="واژه‌های من", desc="", total=120, due=14, new=8),
        long=dict(name="فارسی (ایرانی) → پرتغالی برزیلی · واژگان تخصصی پزشکی — اصطلاحات و مخفف‌های بالینی پیشرفته",
                  desc="اصطلاحات قلب، مغز و اعصاب و داروشناسی که از سخنرانی‌ها و کتاب‌ها گردآوری شده و بر اساس فصل مرتب شده است", total=210, due=31, new=9),
        spanish=dict(name="دستور زبان اسپانیایی", desc="", own=0, own_due=0, own_new=0, lessons=[LES("درس %d" % (i + 1), 11 + i, (i + 1) % 4, (i + 1) % 3) for i in range(12)]),
        biology=dict(name="زیست‌شناسی ۱۰۱", desc="ساختار سلول، ژنتیک و تکامل برای ترم پاییز", total=64, due=5, new=12),
        travel=dict(name="عبارت‌های سفر", desc="", total=0, due=0, new=0),
    ),
}


class C:
    def __init__(self, t, lang, scale=1.0):
        self.t, self.lang, self.scale, self.s = t, lang, scale, ST[lang]
        self.rtl = lang == "fa"

    def tx(self, role, color, extra=""):
        size, lh, w = TY[role]
        return "font-size:%.2fpx;line-height:%.2fpx;font-weight:%d;color:%s;%s" % (size * self.scale, lh * self.scale, w, color, extra)

    def flip(self):
        return "transform:scaleX(-1);" if self.rtl else ""


def meta_line(c, total, due, new, extra=None):
    t, s = c.t, c.s
    parts = []
    if extra:
        parts.append(html.escape(extra))
    parts.append(html.escape(fmt(s["deck_count_total"], total)))
    if due:
        parts.append('<b style="color:%s">%s</b>' % (t["accent"], html.escape(fmt(s["deck_count_due"], due))))
    if new:
        parts.append(html.escape(fmt(s["deck_count_new"], new)))
    return " · ".join(parts)


def bar(c, learned, total, h=4):
    t = c.t
    pct = 0 if total == 0 else round(100.0 * learned / total)
    return '<div style="height:%dpx;border-radius:%dpx;background:%s;margin-top:8px;overflow:hidden"><div style="width:%d%%;height:100%%;background:%s"></div></div>' % (h, h // 2, t["border"], pct, t["accent"])


def icon_btn(c, name, color, bg=None, circle=False):
    inner = ic(c, name, color, 24)
    if circle:
        inner = '<div style="width:40px;height:40px;border-radius:20px;background:%s;display:flex;align-items:center;justify-content:center">%s</div>' % (bg, ic(c, name, color, 24))
    return '<div style="width:48px;height:48px;display:flex;align-items:center;justify-content:center;flex:none">%s</div>' % inner


def study_btn(c):
    t = c.t
    return icon_btn(c, "play", t["onAccentContainer"], t["accentContainer"], circle=True)


def more_btn(c):
    return icon_btn(c, "more", c.t["textSecondary"])


def card(c, inner, pad="8px 4px 12px 16px"):
    t = c.t
    return '<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;padding:%s">%s</div>' % (t["surfaceSoft"], t["border"], pad, inner)


def title(c, text, role="titleMedium", clamp=2):
    t = c.t
    cl = "display:-webkit-box;-webkit-line-clamp:%d;-webkit-box-orient:vertical;overflow:hidden;" % clamp if c.scale < 1.3 else ""
    return '<div dir="auto" style="%s%s">%s</div>' % (c.tx(role, t["textPrimary"]), cl, html.escape(text))


def desc(c, text):
    if not text:
        return ""
    cl = "display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;" if c.scale < 1.3 else ""
    return '<div dir="auto" style="%s%s">%s</div>' % (c.tx("bodySmall", c.t["textSecondary"]), cl, html.escape(text))


def deck_card(c, d):
    t = c.t
    body = ('<div style="flex:1;min-width:0;padding-top:8px">%s%s<div style="%s;margin-top:2px">%s</div>%s</div>' % (
        title(c, d["name"]), desc(c, d["desc"]), c.tx("bodySmall", t["textSecondary"]), meta_line(c, d["total"], d["due"], d["new"]),
        bar(c, d["total"] - d["new"], d["total"]) if d["total"] else ""))
    return card(c, '<div style="display:flex;align-items:flex-start;gap:4px">%s<div style="display:flex;flex:none">%s%s</div></div>' % (body, study_btn(c), more_btn(c)))


def lesson_row(c, l, first=False):
    t = c.t
    sep = '' if first else '<div style="height:1px;background:%s;margin:0 0 0 52px"></div>' % t["border"]
    body = ('<div style="flex:1;min-width:0;padding:6px 0">%s<div style="%s">%s</div></div>' % (
        title(c, l["name"], "titleSmall"), c.tx("bodySmall", t["textSecondary"]), meta_line(c, l["total"], l["due"], l["new"])))
    return sep + '<div style="display:flex;align-items:center;gap:4px;padding-left:52px;min-height:56px">%s<div style="display:flex;flex:none">%s%s</div></div>' % (body, study_btn(c), more_btn(c))


def book_card(c, b, expanded):
    t, s = c.t, c.s
    n = len(b["lessons"])
    total = b["own"] + sum(l["total"] for l in b["lessons"])
    due = b["own_due"] + sum(l["due"] for l in b["lessons"])
    new = b["own_new"] + sum(l["new"] for l in b["lessons"])
    chev = icon_btn(c, "collapse" if expanded else "expand", t["textSecondary"])
    head = ('<div style="display:flex;align-items:flex-start;gap:0"><div style="margin-left:-12px;margin-top:4px">%s</div>'
            '<div style="flex:1;min-width:0;padding-top:8px;margin-left:0">%s%s<div style="%s;margin-top:2px">%s</div>%s</div>'
            '<div style="display:flex;flex:none">%s%s</div></div>') % (
        chev, title(c, b["name"]), desc(c, b["desc"]), c.tx("bodySmall", t["textSecondary"]),
        meta_line(c, total, due, new, extra=fmt(s["deck_lessons_count"], n)), bar(c, total - new, total), study_btn(c), more_btn(c))
    lessons = ""
    if expanded:
        lessons = '<div style="margin-top:8px;border-top:1px solid %s;margin-left:-16px;padding-right:0">%s</div>' % (
            t["border"], "".join(lesson_row(c, l, i == 0) for i, l in enumerate(b["lessons"])))
    return card(c, head + lessons, pad="8px 4px 8px 16px")


def header(c, show_button=True):
    t, s = c.t, c.s
    large = c.scale >= 1.3
    btn = ('<div style="min-height:48px;padding:0 16px;border-radius:12px;box-shadow:inset 0 0 0 1px %s;display:flex;align-items:center;justify-content:%s;gap:8px;%s">%s<span style="%s">%s</span></div>' % (
        t["border"], "center" if large else "flex-start", "width:100%" if large else "", ic(c, "add", t["accent"], 20), c.tx("labelLarge", t["accent"]), html.escape(s["decks_new"]))) if show_button else ""
    ttl = '<div style="%s">%s</div>' % (
        c.tx("headlineMedium", t["textPrimary"]).replace("28.00px", "%.2fpx" % (24 * c.scale)).replace("40.00px", "%.2fpx" % (36 * c.scale)).replace("font-weight:700", "font-weight:600"),
        html.escape(c.s["nav_decks"]))
    if large:   # at larger font sizes the action moves under the title and takes the full width
        return '<div style="display:flex;flex-direction:column;gap:8px;padding:4px 16px 8px">%s%s</div>' % (ttl, btn)
    return '<div style="display:flex;align-items:center;justify-content:space-between;min-height:56px;padding:0 16px">%s%s</div>' % (ttl, btn)


def list_wrap(items):
    return '<div style="padding:4px 16px 16px;display:flex;flex-direction:column;gap:12px">%s</div>' % "".join(items)


def empty_state(c):
    t, s = c.t, c.s
    msg = s["decks_empty_message"]
    return ('<div style="padding:56px 32px;display:flex;flex-direction:column;align-items:center;text-align:center;gap:8px">'
            '<div style="width:72px;height:72px;border-radius:20px;background:%s;display:flex;align-items:center;justify-content:center;margin-bottom:8px">%s</div>'
            '<div style="%s">%s</div><div style="%s">%s</div>'
            '<div style="margin-top:16px;min-height:48px;padding:0 24px;border-radius:12px;background:%s;display:flex;align-items:center;gap:8px">%s<span style="%s">%s</span></div></div>') % (
        t["accentContainer"], ic(c, "style", t["onAccentContainer"], 36), c.tx("titleMedium", t["textPrimary"]), html.escape(s["decks_empty_title"]),
        c.tx("bodyMedium", t["textSecondary"]), html.escape(msg), t["accent"], ic(c, "add", t["onAccent"], 20), c.tx("labelLarge", t["onAccent"]), html.escape(s["decks_new"]))


# ---- alternative B: one grouped surface, flat rows, any depth, indentation guides
def tree_row(c, name, total, due, new, depth, kind, expanded=None, last=False):
    t, s = c.t, c.s
    indent = 16 + depth * 20
    guide = "".join('<div style="position:absolute;top:0;bottom:0;%s:%dpx;width:1px;background:%s"></div>' % ("right" if c.rtl else "left", 16 + k * 20 + 10, t["border"]) for k in range(depth))
    chev = icon_btn(c, "collapse" if expanded else "expand", t["textSecondary"]) if expanded is not None else '<div style="width:48px;flex:none"></div>'
    sub = fmt(s["deck_count_total"], total) + ("" if not due else " · <b style='color:%s'>%s</b>" % (t["accent"], html.escape(fmt(s["deck_count_due"], due)))) + ("" if not new else " · " + html.escape(fmt(s["deck_count_new"], new)))
    return ('<div style="position:relative;display:flex;align-items:center;min-height:60px;padding-%s:%dpx;padding-%s:4px">%s%s'
            '<div style="flex:1;min-width:0;padding:6px 0">%s<div style="%s">%s</div></div><div style="display:flex;flex:none">%s%s</div></div>' % (
                "right" if c.rtl else "left", indent - 8, "left" if c.rtl else "right", guide, chev,
                title(c, name, "titleMedium" if depth == 0 else "titleSmall", 2), c.tx("bodySmall", t["textSecondary"]), sub, study_btn(c), more_btn(c)))


def tree_surface(c, rows):
    t = c.t
    out = []
    for i, r in enumerate(rows):
        if i:
            out.append('<div style="height:1px;background:%s;margin:0 16px"></div>' % t["border"])
        out.append(r)
    return '<div style="margin:4px 16px 16px;background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (t["surfaceSoft"], t["border"], "".join(out))


# ---- recursive tree (hierarchy architecture consultation): the Calm List evolved to any depth
class N:
    def __init__(self, name, total, due, new, kids=None):
        self.name, self.total, self.due, self.new, self.kids = name, total, due, new, kids or []


TREE = [
    N("Languages", 412, 36, 20, [
        N("English", 300, 30, 12, [
            N("Go for it! B1", 210, 24, 9, [
                N("Unit 1", 96, 12, 4, [N("Vocabulary", 56, 8, 2), N("Grammar", 40, 4, 2)]),
                N("Unit 2", 64, 7, 3), N("Unit 3", 50, 5, 2)]),
            N("Everyday English", 90, 6, 3)]),
        N("Spanish", 112, 6, 8)]),
    N("University", 188, 14, 9, [
        N("Artificial Intelligence", 188, 14, 9, [
            N("Mathematics", 120, 10, 6, [
                N("Linear Algebra", 80, 7, 4, [N("Eigenvalues", 30, 3, 1), N("Eigenvectors", 28, 4, 0), N("Matrices", 22, 0, 3)]),
                N("Probability", 40, 3, 2)]),
            N("Machine Learning", 68, 4, 3)])]),
    N("My Words", 120, 14, 8),
]
FA_NAMES = {"Languages": "زبان‌ها", "English": "انگلیسی", "Go for it! B1": "Go for it! B1", "Unit 1": "درس ۱", "Unit 2": "درس ۲", "Unit 3": "درس ۳",
            "Vocabulary": "واژگان", "Grammar": "دستور زبان", "Everyday English": "انگلیسی روزمره", "Spanish": "اسپانیایی", "University": "دانشگاه",
            "Artificial Intelligence": "هوش مصنوعی", "Mathematics": "ریاضیات", "Linear Algebra": "جبر خطی", "Eigenvalues": "مقادیر ویژه",
            "Eigenvectors": "بردارهای ویژه", "Matrices": "ماتریس‌ها", "Probability": "احتمال", "Machine Learning": "یادگیری ماشین", "My Words": "واژه‌های من"}
MAX_INLINE = 3      # inline expansion levels below the focus root; deeper levels are entered ("drill in")
INDENT = 16         # dp per level (bounded: at most MAX_INLINE levels of indentation)


def nm(c, n):
    return FA_NAMES.get(n.name, n.name) if c.rtl else n.name


def tree_row2(c, n, level, expanded=None, drill=False, first=False):
    t, s = c.t, c.s
    indent = min(level, MAX_INLINE) * INDENT
    guides = "".join('<div style="position:absolute;top:0;bottom:0;%s:%dpx;width:1px;background:%s"></div>' % ("right" if c.rtl else "left", 28 + k * INDENT, t["border"]) for k in range(1, min(level, MAX_INLINE) + 1))
    if drill:
        lead = icon_btn(c, "chev", t["accent"])
    elif expanded is None:
        lead = '<div style="width:48px;flex:none"></div>'
    else:
        lead = icon_btn(c, "collapse" if expanded else "expand", t["textSecondary"])
    sep = "" if first else '<div style="height:1px;background:%s;margin:0 0 0 %dpx"></div>' % (t["border"], 52 + indent) if not c.rtl else ("" if first else '<div style="height:1px;background:%s;margin:0 %dpx 0 0"></div>' % (t["border"], 52 + indent))
    side = "right" if c.rtl else "left"
    meta_sub = fmt(s["deck_count_total"], n.total) + ("" if not n.due else " · <b style='color:%s'>%s</b>" % (t["accent"], html.escape(fmt(s["deck_count_due"], n.due)))) + ("" if not n.new else " · " + html.escape(fmt(s["deck_count_new"], n.new)))
    body = ('<div style="position:relative;display:flex;align-items:center;gap:0;min-height:56px;padding-%s:%dpx;padding-%s:4px">%s%s'
            '<div style="flex:1;min-width:0;padding:6px 0">%s<div style="%s">%s</div></div><div style="display:flex;flex:none">%s%s</div></div>') % (
        side, indent, "left" if c.rtl else "right", guides, lead, title(c, nm(c, n), "titleMedium" if level == 0 else "titleSmall", 2), c.tx("bodySmall", t["textSecondary"]), meta_sub, study_btn(c), more_btn(c))
    return sep + body


def render_tree(c, nodes, expanded_names, level=0, first_ref=None):
    out = []
    for n in nodes:
        has = bool(n.kids)
        is_exp = has and n.name in expanded_names and level < MAX_INLINE
        drill = has and level >= MAX_INLINE
        out.append(tree_row2(c, n, level, expanded=(is_exp if has and not drill else None), drill=drill, first=(not out and level == 0)))
        if is_exp:
            out.append(render_tree(c, n.kids, expanded_names, level + 1))
    return "".join(out)


def root_cards(c, roots, expanded_names):
    cards = []
    for n in roots:
        cards.append('<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (c.t["surfaceSoft"], c.t["border"], render_tree(c, [n], expanded_names)))
    return list_wrap(cards)


def breadcrumb(c, path):
    t = c.t
    segs = []
    for i, p in enumerate(path):
        last = i == len(path) - 1
        segs.append('<span style="min-height:48px;display:inline-flex;align-items:center;%s">%s</span>' % (c.tx("labelLarge", t["textPrimary"] if last else t["accent"]), html.escape(p)))
    sep = '<span style="%s;display:inline-flex;align-items:center;transform:%s">›</span>' % (c.tx("labelLarge", t["textSecondary"]), "scaleX(-1)" if c.rtl else "none")
    return '<div style="display:flex;align-items:center;gap:8px;padding:0 16px;overflow:hidden;white-space:nowrap">%s</div>' % sep.join(segs).join(["", ""]).replace("</span>" + sep, "</span>" + sep)


def focus_header(c, node, path):
    t, s = c.t, c.s
    back = icon_btn(c, "back", t["textPrimary"])
    meta = fmt(s["deck_count_total"], node.total) + ("" if not node.due else " · <b style='color:%s'>%s</b>" % (t["accent"], html.escape(fmt(s["deck_count_due"], node.due)))) + ("" if not node.new else " · " + html.escape(fmt(s["deck_count_new"], node.new)))
    top = ('<div style="display:flex;align-items:center;gap:4px;min-height:56px;padding:0 8px 0 4px"><div style="margin-left:0;transform:%s">%s</div><div style="flex:1;min-width:0">%s<div style="%s">%s</div></div>%s%s</div>') % (
        "scaleX(-1)" if c.rtl else "none", back, title(c, nm(c, node), "titleMedium", 2), c.tx("bodySmall", t["textSecondary"]), meta, study_btn(c), more_btn(c))
    return top + breadcrumb(c, path)


def find(nodes, name, path=()):
    for n in nodes:
        if n.name == name:
            return n, list(path) + [n.name]
        r = find(n.kids, name, list(path) + [n.name])
        if r:
            return r
    return None


def bottom_nav(c, nav_h, inset, mode):
    t = c.t
    icons = ["home", "decks", "search", "chart", "gear"]
    items = "".join(
        '<div style="width:64px;display:flex;flex-direction:column;align-items:center;gap:4px;color:%s;font:500 12px/16px %s"><div style="width:64px;height:32px;border-radius:16px;background:%s;display:flex;align-items:center;justify-content:center">%s</div><span>%s</span></div>' % (
            t["textPrimary"] if i == 1 else t["textSecondary"], FONT, t["accentContainer"] if i == 1 else "transparent",
            ic(c, icons[i], t["onAccentContainer"] if i == 1 else t["textSecondary"], 24), html.escape(n)) for i, n in enumerate(NAV[c.lang]))
    bar_ = '<div style="height:%dpx;display:flex;justify-content:space-around;align-items:flex-start;padding-top:12px">%s</div>' % (nav_h, items)
    if mode == "gesture":
        sysnav = '<div style="height:%dpx;display:flex;align-items:center;justify-content:center"><div style="width:108px;height:4px;border-radius:2px;background:%s"></div></div>' % (inset, t["textPrimary"])
    else:
        g = ('<svg width="20" height="20" viewBox="0 0 20 20"><path d="M14 3L5 10l9 7z" fill="%s"/></svg><svg width="20" height="20" viewBox="0 0 20 20"><circle cx="10" cy="10" r="7" fill="none" stroke="%s" stroke-width="2"/></svg>'
             '<svg width="20" height="20" viewBox="0 0 20 20"><rect x="3" y="3" width="14" height="14" rx="2" fill="none" stroke="%s" stroke-width="2"/></svg>') % (t["textPrimary"], t["textPrimary"], t["textPrimary"])
        sysnav = '<div dir="ltr" style="height:%dpx;display:flex;align-items:center;justify-content:space-around">%s</div>' % (inset, g)
    return '<div style="background:%s">%s%s</div>' % (t["surfaceSoft"], bar_, sysnav)


def device(c, vp, nav_mode, content, did):
    t = c.t
    inset = CFG["navInset"][nav_mode]
    return ('<div class="device" id="%s" data-vp="%s" data-nav="%s" dir="%s" lang="%s" style="width:%dpx;height:%dpx;display:flex;flex-direction:column;background:%s;color:%s;font-family:%s;overflow:hidden;position:relative">'
            '%s<div class="vp" style="flex:1;min-height:0;overflow:hidden;position:relative"><div class="content">%s</div></div>%s</div>') % (
        did, vp["id"], nav_mode, "rtl" if c.rtl else "ltr", c.lang, vp["w"], vp["h"], t["canvas"], t["textPrimary"], FONT,
        bl.status_bar(c, vp["status"]), content, bottom_nav(c, CFG["bottomNavHeight"], inset, nav_mode))


def screens():
    VP = {v["id"]: v for v in CFG["viewports"]}
    th = {"light": theme("indigoSlate", "cleanLight"), "dark": theme("indigoSlate", "materialDark")}
    frames = []   # (id, html)

    def add(did, c, vp, nav, content):
        frames.append((did, device(c, VP[vp], nav, content, did)))

    for lang in ["en", "fa"]:
        D = DATA[lang]
        for mode in (["light", "dark"] if lang == "en" else ["light"]):
            for scale in ([1.0, 1.3, 2.0] if (lang == "en" and mode == "light") else [1.0]):
                c = C(th[mode], lang, scale)
                suf = "%s-%s-%d" % (lang, mode, int(scale * 100))
                base = [book_card(c, D["german"], False), deck_card(c, D["mywords"]), deck_card(c, D["long"]), book_card(c, D["spanish"], False), deck_card(c, D["biology"]), deck_card(c, D["travel"])]
                exp = [book_card(c, D["german"], True), deck_card(c, D["mywords"]), deck_card(c, D["long"])]
                for vp, nav in [("411x914", "threebutton"), ("360x640", "threebutton")] if scale == 1.0 else [("411x914", "threebutton")]:
                    add("A-populated-%s-%s" % (vp, suf), c, vp, nav, header(c) + list_wrap(base))
                    add("A-expanded-%s-%s" % (vp, suf), c, vp, nav, header(c) + list_wrap(exp))
                if scale == 1.0 and mode == "light":
                    add("A-empty-411x914-%s" % suf, c, "411x914", "threebutton", header(c, False) + empty_state(c))
                    add("A-empty-360x640-%s" % suf, c, "360x640", "threebutton", header(c, False) + empty_state(c))
                    add("A-spanish-411x914-%s" % suf, c, "411x914", "threebutton",
                        header(c) + list_wrap([book_card(c, D["spanish"], True)]))
    # alternative B: tree with a third level, on the same data
    c = C(th["light"], "en")
    rows = [tree_row(c, "German A1", 110, 10, 6, 0, "book", True)] + [tree_row(c, l["name"], l["total"], l["due"], l["new"], 1, "lesson") for l in DATA["en"]["german"]["lessons"]] + [
        tree_row(c, "Anatomy", 45, 9, 4, 0, "book", True), tree_row(c, "Cardiology", 35, 7, 3, 1, "lesson", True), tree_row(c, "Valves", 15, 3, 1, 2, "lesson"),
        tree_row(c, "Biology 101", 64, 5, 12, 0, "deck")]
    add("B-tree-411x914-en-light-100", c, "411x914", "threebutton", header(c) + tree_surface(c, rows))
    c = C(th["light"], "fa")
    add("B-tree-411x914-fa-light-100", c, "411x914", "threebutton", header(c) + tree_surface(c, [
        tree_row(c, "آلمانی A1", 110, 10, 6, 0, "book", True), tree_row(c, "درس ۱ — احوال‌پرسی", 24, 3, 2, 1, "lesson"), tree_row(c, "درس ۲ — اعداد", 30, 0, 4, 1, "lesson"),
        tree_row(c, "آناتومی", 45, 9, 4, 0, "book", True), tree_row(c, "قلب", 35, 7, 3, 1, "lesson", True), tree_row(c, "دریچه‌ها", 15, 3, 1, 2, "lesson"),
        tree_row(c, "زیست‌شناسی ۱۰۱", 64, 5, 12, 0, "deck")]))
    # recursive tree scenes (consultation): roots collapsed, expanded to the inline limit, focus mode, deep branch, RTL, 200 %
    def tree_frames(lang, mode, scale, vp, tag):
        c = C(th[mode], lang, scale)
        suf = "%s-%s-%d-%s" % (lang, mode, int(scale * 100), vp)
        add("T1-roots-%s" % suf, c, vp, "threebutton", header(c) + root_cards(c, TREE, set()))
        add("T2-expanded-%s" % suf, c, vp, "threebutton", header(c) + root_cards(c, TREE[:1], {"Languages", "English", "Go for it! B1", "Unit 1"}))
        node, path = find(TREE, "Go for it! B1")
        pth = [nm(c, N(p, 0, 0, 0)) for p in path[:-1]] + [nm(c, node)]
        add("T3-focus-%s" % suf, c, vp, "threebutton", focus_header(c, node, pth) + list_wrap([('<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (c.t["surfaceSoft"], c.t["border"], render_tree(c, node.kids, {"Unit 1"})))]))
        node2, path2 = find(TREE, "Linear Algebra")
        pth2 = [nm(c, N(p, 0, 0, 0)) for p in path2]
        add("T4-deep-%s" % suf, c, vp, "threebutton", focus_header(c, node2, pth2) + list_wrap([('<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (c.t["surfaceSoft"], c.t["border"], render_tree(c, node2.kids, set())))]))
        root = TREE[1]
        add("T5-university-%s" % suf, c, vp, "threebutton", header(c) + root_cards(c, TREE[1:2], {"University", "Artificial Intelligence", "Mathematics", "Linear Algebra"}))
    tree_frames("en", "light", 1.0, "411x914", "")
    tree_frames("en", "light", 1.0, "360x640", "")
    tree_frames("fa", "light", 1.0, "411x914", "")
    tree_frames("en", "dark", 1.0, "411x914", "")
    c = C(th["light"], "en", 2.0)
    add("T6-expanded-en-light-200-411x914", c, "411x914", "threebutton", header(c) + root_cards(c, TREE[:1], {"Languages", "English"}))
    return frames


def page(frames):
    css = """*{box-sizing:border-box}body{margin:0;background:#D9DDE6;font:13px Roboto,'Segoe UI',Arial,sans-serif}
.wrap{padding:16px;display:flex;flex-wrap:wrap;gap:16px;align-items:flex-start}.device{border:1px solid #8892A6;border-radius:12px}
.fade{position:absolute;left:0;right:0;bottom:0;height:28px;background:linear-gradient(transparent,rgba(120,130,150,.35));pointer-events:none}"""
    return '<!doctype html><html><head><meta charset="utf-8"><title>Yamora Decks concept</title><style>%s</style></head><body><div class="wrap">%s</div></body></html>' % (css, "".join(h for _, h in frames))


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    frames = screens()
    open(os.path.join(OUT, "decks-concepts.html"), "w", encoding="utf-8").write(page(frames))
    json.dump([i for i, _ in frames], open(os.path.join(OUT, "meta.json"), "w"))
    print("wrote", len(frames), "frames")
