#!/usr/bin/env python3
"""
B2.4 (recursive Decks screen) design-review mockups, drawn in HTML/CSS at true dp scale (1 CSS px = 1 dp) from
tokens.json, with the Indigo Mist palette.

  python3 docs/design/previews/tools/build_b24_mockups.py     # writes docs/design/previews/b24/b24-mockups.html + meta.json
  node    docs/design/previews/tools/render_b24_mockups.js    # renders one PNG per frame and one contact sheet per scenario

CONCEPTUAL MOCKUPS: NOT Compose renders and NOT app screenshots. Every frame is a whole screen: the status bar, the Decks
content, the existing bottom navigation with Decks selected, and the system navigation area, using the sizes measured in
viewports.json. Every count is computed from per-deck OWN counts and rolled up, so subtree and overview figures are
consistent and no card is counted twice.
"""
import html
import importlib.util
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, os.path.join(HERE, file))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


dm = load("dm", "build_decks_mockups.py")      # device frame, bottom navigation (Decks selected), helpers
bl = dm.bl
IC, ic, theme, TY, FONT, CFG = dm.IC, dm.ic, dm.theme, dm.TY, dm.FONT, dm.CFG
OUT = os.path.normpath(os.path.join(HERE, "..", "b24"))

IC.update({
    "close": "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z",
    "cards": "M3 5h12v14H3zM17 7h2v12H9v-2h8z",
    "folder": "M10 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z",
})

FA_DIGITS = str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹")

# ---------------------------------------------------------------- strings (proposed; final wording is a mockup-review item)
S = {
    "en": dict(
        title="Decks", new_deck="New deck", search_hint="Search decks", decks="%d decks", decks1="1 deck", top="%d top-level",
        cards="%d cards", learned="%d of %d learned", due="%d due", new="%d new", today="Daily review today",
        today_line="%d due · %d new", limit="new-card limit %d a day", excluded_n="%d decks not in daily review", excluded_n1="1 deck not in daily review",
        excluded="Not in daily review", empty_deck="No cards yet", nothing="Nothing to study now", all_learned="All %d learned",
        here="%d cards in this deck", subdecks="%d sub-decks", subdecks1="1 sub-deck", all_learned_short="all learned", open_cards="Cards in this deck", sub_title="Sub-decks",
        no_results="No decks match “%s”", no_results_hint="Deck search covers deck names and paths. Card search is in Browse.",
        results="%d decks", empty_title="No decks yet", empty_body="A deck holds your cards. You can add sub-decks later.",
        create="Create a deck", created="created %s", ws_lang="Language learning", ws_gen="General learning",
        expand_all="Expand all", mode_note="", study="Study", partly="Partly in daily review", today2="Today’s review",
        here_short="%d in this deck", learned_of="learned"),
    "fa": dict(
        title="دسته‌ها", new_deck="دستهٔ جدید", search_hint="جستجوی دسته‌ها", decks="%d دسته", decks1="۱ دسته", top="%d دستهٔ اصلی",
        cards="%d کارت", learned="%d از %d آموخته", due="%d سررسید", new="%d جدید", today="مرور امروز",
        today_line="%d سررسید · %d جدید", limit="سقف کارت جدید: %d در روز", excluded_n="%d دسته در مرور روزانه نیست", excluded_n1="۱ دسته در مرور روزانه نیست",
        excluded="در مرور روزانه نیست", empty_deck="هنوز کارتی ندارد", nothing="فعلاً چیزی برای مطالعه نیست", all_learned="هر %d کارت آموخته",
        here="%d کارت در همین دسته", subdecks="%d زیردسته", subdecks1="۱ زیردسته", all_learned_short="همه آموخته", open_cards="کارت‌های همین دسته", sub_title="زیردسته‌ها",
        no_results="دسته‌ای با «%s» پیدا نشد", no_results_hint="جستجوی دسته‌ها نام و مسیر دسته‌ها را می‌گردد. برای جستجوی کارت‌ها از «مرور آزاد» استفاده کنید.",
        results="%d دسته", empty_title="هنوز دسته‌ای ندارید", empty_body="دسته کارت‌های شما را نگه می‌دارد. زیردسته‌ها را بعداً می‌توانید اضافه کنید.",
        create="ساخت دسته", created="ساخته‌شده در %s", ws_lang="یادگیری زبان", ws_gen="یادگیری عمومی",
        expand_all="باز کردن همه", mode_note="", study="مطالعه", partly="بخشی در مرور روزانه نیست", today2="مرور امروز",
        here_short="%d در همین دسته", learned_of="آموخته"),
}


class Ctx:
    def __init__(self, t, lang, scale=1.0):
        self.t, self.lang, self.scale, self.s = t, lang, scale, S[lang]
        self.rtl = lang == "fa"
        self.st = dm.ST[lang]
        self.narrow = False     # < 400 dp wide: icon-only Study everywhere

    def tx(self, role, color, extra=""):
        size, lh, w = TY[role]
        return "font-size:%.2fpx;line-height:%.2fpx;font-weight:%d;color:%s;%s" % (size * self.scale, lh * self.scale, w, color, extra)

    def f(self, key, *a):
        out = self.s[key]
        for v in a:
            out = out.replace("%d", str(v), 1) if isinstance(v, int) else out.replace("%s", str(v), 1)
        return out.translate(FA_DIGITS) if self.rtl else out

    def p(self, key, n):
        """Plural-aware: uses key1 for one."""
        return self.f(key + "1") if n == 1 and (key + "1") in self.s else self.f(key, n)

    @property
    def large(self):
        return self.scale >= 1.3


def esc(x):
    return html.escape(x)


# ---------------------------------------------------------------- data: own counts per deck, rolled up
class D:
    """A deck with its OWN cards (total, due, new, learned) and its sub-decks."""

    def __init__(self, name, total=0, due=0, new=0, learned=0, kids=None, excluded=False, fa=None, created=None):
        self.name, self.fa = name, fa or name
        self.own = dict(total=total, due=due, new=new, learned=learned)
        self.kids, self.excluded, self.created = kids or [], excluded, created

    def sub(self):
        s = dict(self.own)
        for k in self.kids:
            for key, v in k.sub().items():
                s[key] += v
        return s

    def count_decks(self):
        return 1 + sum(k.count_decks() for k in self.kids)

    def label(self, c):
        return self.fa if c.rtl else self.name


def totals(roots):
    s = dict(total=0, due=0, new=0, learned=0)
    for r in roots:
        for k, v in r.sub().items():
            s[k] += v
    return s


def walk(roots, path=()):
    for r in roots:
        yield r, list(path) + [r]
        yield from walk(r.kids, list(path) + [r])


# ---------------------------------------------------------------- building blocks
def icon_btn(c, name, color, size=24, flip=False, disabled=False):
    style = "transform:scaleX(-1);" if (flip and c.rtl) else ""
    op = "opacity:.38;" if disabled else ""
    return '<div style="width:48px;height:48px;display:flex;align-items:center;justify-content:center;flex:none;%s%s">%s</div>' % (style, op, ic(c, name, color, size))


def study_btn(c, disabled=False, labelled=False):
    """Study: a tonal pill "▶ Study" on top-level rows and in the focus header; a tonal 40 dp circle in a 48 dp target
    on sub-deck rows. Always labelled for accessibility ("Study <deck> and its sub-decks")."""
    t = c.t
    bg = t["accentContainer"] if not disabled else t["border"]
    fg = t["onAccentContainer"] if not disabled else t["textSecondary"]
    op = "opacity:.6;" if disabled else ""
    if labelled:
        return ('<div style="height:48px;display:flex;align-items:center;flex:none;%s"><div style="height:40px;padding:0 14px 0 10px;border-radius:20px;background:%s;display:flex;align-items:center;gap:4px">%s<span style="%s">%s</span></div></div>') % (
            op, bg, ic(c, "play", fg, 20), c.tx("labelLarge", fg), esc(c.s["study"]))
    return ('<div style="width:48px;height:48px;display:flex;align-items:center;justify-content:center;flex:none;%s">'
            '<div style="width:40px;height:40px;border-radius:20px;background:%s;display:flex;align-items:center;justify-content:center">%s</div></div>') % (
        op, bg, ic(c, "play", fg, 24))


def more_btn(c):
    return icon_btn(c, "more", c.t["textSecondary"])


def chip(c, text):
    t = c.t
    return ('<span style="display:inline-flex;align-items:center;gap:4px;min-height:24px;padding:0 8px;border-radius:8px;'
            'box-shadow:inset 0 0 0 1px %s;%s;white-space:nowrap">%s</span>') % (t["textSecondary"], c.tx("labelMedium", t["textSecondary"]), esc(text))


def progress(c, learned, total, h=4, mt=6, alpha=1.0):
    t = c.t
    pct = 0 if total == 0 else 100.0 * learned / total
    return ('<div style="height:%dpx;border-radius:%dpx;background:%s;margin-top:%dpx;overflow:hidden"><div style="width:%.1f%%;height:100%%;background:%s;opacity:%.2f;%s"></div></div>' % (
        h, max(1, h // 2), t["border"], mt, pct, t["accent"], alpha, "margin-left:auto;" if c.rtl else ""))


def meta(c, s, extra=None):
    """'86 cards · 12 due · 4 new' (subtree counts). Due is emphasised; zero due/new are left out."""
    t = c.t
    parts = []
    if extra:
        parts.append(esc(extra))
    if s["total"] == 0:
        parts.append(esc(c.s["empty_deck"]))
        return " · ".join(parts)
    parts.append(esc(c.f("cards", s["total"])))
    if s["due"]:
        parts.append('<b style="color:%s;font-weight:600">%s</b>' % (t["accent"], esc(c.f("due", s["due"]))))
    if s["new"]:
        parts.append(esc(c.f("new", s["new"])))
    if s["learned"] == s["total"]:
        parts.append(esc(c.s["all_learned_short"]))
    return " · ".join(parts)


def name_html(c, text, role, clamp=2, hl=None):
    t = c.t
    cl = "display:-webkit-box;-webkit-line-clamp:%d;-webkit-box-orient:vertical;overflow:hidden;" % clamp if not c.large else ""
    body = esc(text)
    if hl:
        i = text.lower().find(hl.lower())
        if i >= 0:
            body = esc(text[:i]) + '<b style="color:%s;font-weight:700">%s</b>' % (t["accent"], esc(text[i:i + len(hl)])) + esc(text[i + len(hl):])
    return '<div dir="auto" style="%s%s">%s</div>' % (c.tx(role, t["textPrimary"]), cl, body)


def any_excluded_below(d):
    stack = list(d.kids)
    while stack:
        k = stack.pop()
        if k.excluded:
            return True
        stack.extend(k.kids)
    return False


def sub_line(c, d, s, level=0):
    """Learned-progress bar (lighter below the top level) and the exclusion indicator. The learned figure itself is in
    the focus header, the overview and the row's accessible description, which keeps rows to two lines of text."""
    ind = ""
    if d.excluded:
        ind = chip(c, c.s["excluded"])
    elif d.kids and any_excluded_below(d):
        ind = chip(c, c.s["partly"])
    chipline = '<div style="margin-top:6px">%s</div>' % ind if ind else ""
    if s["total"] == 0:
        return chipline
    return progress(c, s["learned"], s["total"], 4 if level == 0 else 3, 6, 1.0 if level == 0 else 0.7) + chipline


INDENT, MAX_INLINE, LEAD = 16, 3, 40
MIXED = "badges"      # "badges" (recommended) | "inline" | "line": how a deck's direct cards and sub-decks are shown in the list


def badges(c, d):
    """Small icon + count markers on the name line: sub-decks (for any parent) and direct cards (only for mixed decks)."""
    t = c.t
    out = []
    if d.own["total"] and d.kids:
        out.append('<span style="display:inline-flex;align-items:center;gap:3px">%s<span>%s</span></span>' % (ic(c, "cards", t["textSecondary"], 16), esc(c.f("cards", d.own["total"]).split(" ")[0] if not c.rtl else c.f("cards", d.own["total"]).split(" ")[0])))
    if d.kids:
        out.append('<span style="display:inline-flex;align-items:center;gap:3px">%s<span>%s</span></span>' % (ic(c, "folder", t["textSecondary"], 16), esc((str(len(d.kids))).translate(FA_DIGITS) if c.rtl else str(len(d.kids)))))
    if not out:
        return ""
    return '<span style="display:inline-flex;align-items:center;gap:10px;margin-%s:8px;vertical-align:middle;%s">%s</span>' % (
        "right" if c.rtl else "left", c.tx("labelMedium", t["textSecondary"]), "".join(out))


def row(c, d, level, expanded=None, drill=False, first=False, collapsed_count=True, mixed=None):
    """One deck row: lead slot (chevron / drill / blank, always LEAD dp) + name (with badges) + one meta line + progress + Study + More."""
    t = c.t
    s = d.sub()
    mixed = mixed or MIXED
    lv = min(level, 1 if c.large else MAX_INLINE)
    indent = 4 + lv * INDENT
    side, other = ("right", "left") if c.rtl else ("left", "right")
    guides = "".join('<div style="position:absolute;top:0;bottom:0;%s:%dpx;width:1px;background:%s"></div>' % (
        side, 4 + (k - 1) * INDENT + LEAD // 2, t["border"]) for k in range(1, lv + 1))
    def slot(inner):
        return '<div style="width:%dpx;height:48px;flex:none;display:flex;align-items:center;justify-content:center;%s">%s</div>' % (LEAD, "transform:scaleX(-1);" if (drill and c.rtl) else "", inner)
    if drill:
        lead = slot(ic(c, "chev", t["accent"], 24))
    elif expanded is None:
        lead = slot("")
    else:
        lead = slot(ic(c, "collapse" if expanded else "expand", t["textSecondary"], 24))
    extra = None
    second = ""
    nm_badges = ""
    if mixed == "badges":
        nm_badges = badges(c, d)
    elif mixed == "inline":
        if d.kids:
            extra = c.p("subdecks", len(d.kids))
    elif mixed == "line" and d.kids and d.own["total"]:
        second = '<div style="%s;margin-top:1px">%s · %s</div>' % (c.tx("labelMedium", t["textSecondary"]), esc(c.f("here", d.own["total"])), esc(c.p("subdecks", len(d.kids))))
    meta_html = meta(c, s, extra)
    if mixed == "inline" and d.kids and d.own["total"]:
        meta_html += " · " + esc(c.f("here_short", d.own["total"]))
    sep = "" if first else '<div style="height:1px;background:%s;margin-%s:%dpx"></div>' % (t["border"], side, indent + LEAD)
    disabled = s["total"] == 0 or (s["due"] == 0 and s["new"] == 0)
    name_role = "titleMedium" if level == 0 else "titleSmall"
    nm = '<div style="display:flex;align-items:center;flex-wrap:wrap;gap:0">%s%s</div>' % (name_html(c, d.label(c), name_role), nm_badges)
    act = study_btn(c, disabled, labelled=(level == 0 and not c.large and not c.narrow)) + more_btn(c)
    body = ('<div style="position:relative;display:flex;align-items:flex-start;min-height:64px;padding-%s:%dpx;padding-%s:4px;padding-top:4px;padding-bottom:6px">%s%s'
            '<div style="flex:1;min-width:0;padding:8px 0 4px">%s<div style="%s;margin-top:2px">%s</div>%s%s</div>'
            '<div style="display:flex;flex:none;align-items:center">%s</div></div>') % (
        side, indent, other, guides, lead, nm,
        c.tx("bodyMedium", t["textSecondary"]), meta_html, second, sub_line(c, d, s, level), act)
    return sep + body


def tree(c, nodes, expanded, level=0, first=True, drill_from=MAX_INLINE):
    out = []
    for i, n in enumerate(nodes):
        has = bool(n.kids)
        limit = 1 if c.large else drill_from
        drill = has and level >= limit
        is_exp = has and not drill and n.name in expanded
        out.append(row(c, n, level, expanded=(is_exp if has and not drill else None), drill=drill, first=(first and i == 0)))
        if is_exp:
            out.append(tree(c, n.kids, expanded, level + 1, first=False, drill_from=drill_from))
    return "".join(out)


def group(c, inner):
    t = c.t
    return '<div style="background:%s;box-shadow:inset 0 0 0 1px %s;border-radius:16px;overflow:hidden">%s</div>' % (t["surfaceSoft"], t["border"], inner)


def stack(items, gap=12, pad="4px 16px 24px"):
    return '<div style="padding:%s;display:flex;flex-direction:column;gap:%dpx">%s</div>' % (pad, gap, "".join(items))


def top_bar(c, new_button=True):
    t, s = c.t, c.s
    ttl = '<div style="font-size:%.2fpx;line-height:%.2fpx;font-weight:600;color:%s">%s</div>' % (24 * c.scale, 36 * c.scale, t["textPrimary"], esc(s["title"]))
    btn = ('<div style="min-height:40px;padding:0 14px;border-radius:12px;box-shadow:inset 0 0 0 1px %s;display:flex;align-items:center;gap:6px;flex:none">%s<span style="%s">%s</span></div>' % (
        t["border"], ic(c, "add", t["accent"], 20), c.tx("labelLarge", t["accent"]), esc(s["new_deck"]))) if new_button else ""
    tools = icon_btn(c, "search", t["textPrimary"]) + icon_btn(c, "more", t["textSecondary"])
    if c.large:
        return ('<div style="display:flex;flex-direction:column;gap:4px;padding-block:4px 8px;padding-inline:16px 8px"><div style="display:flex;align-items:center;justify-content:space-between">%s<div style="display:flex">%s</div></div>%s</div>' % (
            ttl, tools, btn.replace("flex:none", "flex:none;justify-content:center;margin-%s:8px" % ("left" if c.rtl else "right"))))
    return '<div style="display:flex;align-items:center;gap:4px;min-height:56px;padding-block:0;padding-inline:16px 4px"><div style="flex:1">%s</div>%s%s</div>' % (ttl, btn, tools)


def overview(c, roots, ws, mode_key="ws_lang", daily=None, limit=20, variant="strip"):
    """Workspace overview, three short blocks with a clear hierarchy:
    1. identity: the workspace name (titleSmall) and its mode; underneath, the unique deck and card totals;
    2. actual learning progress: a bar with "323 of 499 learned";
    3. today's review: what the daily session offers now (exclusions and the remaining daily new-card limit applied),
       as two accent figures, with the limit and the exclusions in one secondary line.
    Nothing is hidden at large font sizes: the blocks wrap instead."""
    t, s = c.t, c.s
    tot = totals(roots)
    ndecks = sum(r.count_decks() for r in roots)
    nexcl = sum(1 for d, _ in walk(roots) if d.excluded)
    daily = daily or (sum(d.own["due"] for d, _ in walk(roots) if not d.excluded), min(sum(d.own["new"] for d, _ in walk(roots) if not d.excluded), limit))
    agg = "%s (%s) · %s" % (c.p("decks", ndecks), c.f("top", len(roots)), c.f("cards", tot["total"]))
    if variant == "line":   # alternative: one line only
        return ('<div style="margin:0 16px 4px;padding:10px 16px;border-radius:12px;background:%s;%s">%s · %s</div>' % (
            t["surface"], c.tx("labelMedium", t["textSecondary"]), esc(agg), esc(c.f("learned", tot["learned"], tot["total"]))))
    ident = ('<div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">%s<span dir="auto" style="%s">%s</span>'
             '<span style="%s;padding:0 8px;border-radius:8px;background:%s">%s</span></div>'
             '<div style="%s;margin-top:2px">%s</div>') % (
        ic(c, "globe", t["accent"], 18), c.tx("titleSmall", t["textPrimary"]), esc(ws), c.tx("labelMedium", t["onAccentContainer"]), t["accentContainer"], esc(s[mode_key]),
        c.tx("bodyMedium", t["textSecondary"]), esc(agg))
    prog = ('%s<div style="%s;margin-top:6px">%s</div>') % (
        progress(c, tot["learned"], tot["total"], 6, 12), c.tx("bodyMedium", t["textPrimary"]), esc(c.f("learned", tot["learned"], tot["total"])))
    def fig(n, label):
        return '<span style="display:inline-flex;align-items:baseline;gap:4px"><span style="%s">%s</span><span style="%s">%s</span></span>' % (
            c.tx("titleMedium", t["accent"]), esc(str(n).translate(FA_DIGITS) if c.rtl else str(n)), c.tx("bodyMedium", t["textSecondary"]), esc(label))
    lbl_due = c.f("due", 0).replace("0", "").replace("۰", "").strip()
    lbl_new = c.f("new", 0).replace("0", "").replace("۰", "").strip()
    today = ('<div style="height:1px;background:%s;margin:12px 0 10px"></div>'
             '<div style="display:flex;align-items:baseline;justify-content:space-between;gap:12px;flex-wrap:wrap"><span style="%s">%s</span>'
             '<span style="display:inline-flex;gap:16px">%s%s</span></div>'
             '<div style="%s;margin-top:2px">%s%s</div>') % (
        t["border"], c.tx("titleSmall", t["textPrimary"]), esc(s["today2"]), fig(daily[0], lbl_due), fig(daily[1], lbl_new),
        c.tx("bodySmall", t["textSecondary"]), esc(c.f("limit", limit)), (" · " + esc(c.p("excluded_n", nexcl))) if nexcl else "")
    return '<div style="margin:0 16px 4px;padding:14px 16px;border-radius:16px;background:%s;box-shadow:inset 0 0 0 1px %s">%s%s%s</div>' % (
        t["surface"], t["border"], ident, prog, today)


def crumbs(c, path, collapse=False):
    t = c.t
    names = [p.label(c) for p in path]
    if len(names) > 3:      # middle-collapsed; tapping "…" shows the whole path (and the row scrolls horizontally)
        names = [names[0], "…"] + names[-2:]
    segs = []
    for i, p in enumerate(names):
        last = i == len(names) - 1
        col = t["textPrimary"] if last else t["accent"]
        segs.append('<span style="min-height:40px;display:inline-flex;align-items:center;%s">%s</span>' % (c.tx("labelLarge", col, "white-space:nowrap;"), esc(p)))
    sep = '<span style="%s;display:inline-flex;align-items:center">%s</span>' % (c.tx("labelLarge", t["textSecondary"]), "›")  # bidi-mirrored: shows as ‹ in RTL
    return '<div style="display:flex;align-items:center;gap:6px;padding:0 16px;overflow:hidden;white-space:nowrap">%s</div>' % sep.join(segs)


def focus_header(c, d, path, collapse=False):
    t = c.t
    s = d.sub()
    info = []
    if d.own["total"] and d.kids:
        info.append(c.f("here", d.own["total"]))
    if d.kids:
        info.append(c.p("subdecks", len(d.kids)))
    learned = c.f("learned", s["learned"], s["total"]) if s["total"] else ""
    top = ('<div style="display:flex;align-items:flex-start;gap:0;padding:4px 4px 0 4px">%s<div style="flex:1;min-width:0;padding-top:8px">%s'
           '<div style="%s;margin-top:1px">%s</div><div style="%s;margin-top:1px">%s</div>%s</div>%s%s</div>') % (
        icon_btn(c, "back", t["textPrimary"], flip=True), name_html(c, d.label(c), "titleLarge" if "titleLarge" in TY else "titleMedium"),
        c.tx("bodySmall", t["textSecondary"]), meta(c, s), c.tx("labelMedium", t["textSecondary"]), esc(" · ".join(info + ([learned] if learned else []))),
        sub_line(c, d, s), study_btn(c, labelled=not c.large), more_btn(c))
    return top + crumbs(c, path, collapse)


def cards_here_row(c, d):
    t = c.t
    if not d.own["total"]:
        return ""
    return group(c, '<div style="display:flex;align-items:center;gap:12px;min-height:56px;padding:0 8px 0 16px">%s<div style="flex:1"><div style="%s">%s</div><div style="%s">%s</div></div>%s</div>' % (
        ic(c, "cards", t["accent"], 24), c.tx("titleSmall", t["textPrimary"]), esc(c.s["open_cards"]), c.tx("bodySmall", t["textSecondary"]),
        meta(c, d.own), icon_btn(c, "chev", t["textSecondary"], flip=True)))


def section_label(c, text):
    return '<div style="%s;padding:8px 4px 0">%s</div>' % (c.tx("labelLarge", c.t["textSecondary"]), esc(text))


def search_bar(c, query):
    t = c.t
    q = ('<span dir="auto" style="%s">%s</span>' % (c.tx("bodyMedium", t["textPrimary"]), esc(query))) if query else '<span style="%s">%s</span>' % (c.tx("bodyMedium", t["textSecondary"]), esc(c.s["search_hint"]))
    caret = '<span style="display:inline-block;width:2px;height:20px;background:%s;margin:0 1px"></span>' % t["accent"]
    return ('<div style="display:flex;align-items:center;gap:4px;padding:4px 16px 8px 4px">%s'
            '<div style="flex:1;min-height:48px;border-radius:24px;background:%s;box-shadow:inset 0 0 0 2px %s;display:flex;align-items:center;gap:8px;padding:0 8px 0 16px">%s<div style="flex:1;display:flex;align-items:center">%s%s</div>%s</div></div>') % (
        icon_btn(c, "back", t["textPrimary"], flip=True), t["surface"], t["accent"], ic(c, "search", t["textSecondary"], 20), q, caret,
        icon_btn(c, "close", t["textSecondary"], 20) if query else "")


def result_row(c, d, path, query, first=False, secondary=None):
    t = c.t
    s = d.sub()
    trail = [p.label(c) for p in path[:-1]]
    sep = " › "  # bidi-mirrored in RTL
    ptxt = sep.join(trail) if trail else ""
    detail = meta(c, s)
    if secondary:
        detail += " · " + esc(secondary)
    hr = "" if first else '<div style="height:1px;background:%s;margin-%s:16px"></div>' % (t["border"], "right" if c.rtl else "left")
    return hr + ('<div style="display:flex;align-items:center;gap:4px;min-height:64px;padding:8px 4px 8px 16px">'
                 '<div style="flex:1;min-width:0">%s%s<div style="%s">%s</div></div>%s</div>') % (
        name_html(c, d.label(c), "titleSmall", hl=query),
        ('<div dir="auto" style="%s;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">%s</div>' % (c.tx("labelMedium", t["textSecondary"]), esc(ptxt))) if ptxt else "",
        c.tx("bodySmall", t["textSecondary"]), detail, icon_btn(c, "chev", t["textSecondary"], flip=True))


def results(c, roots, query, dup_detail=None):
    found = [(d, p) for d, p in walk(roots) if query.lower() in d.label(c).lower() or query.lower() in d.name.lower()]
    rows = []
    for i, (d, p) in enumerate(found):
        rows.append(result_row(c, d, p, query, first=(i == 0), secondary=(dup_detail or {}).get(id(d))))
    head = '<div style="%s;padding:0 20px 8px">%s</div>' % (c.tx("labelLarge", c.t["textSecondary"]), esc(c.f("results", len(found))))
    return head + stack([group(c, "".join(rows))], pad="0 16px 24px")


def no_results(c, query):
    t = c.t
    return ('<div style="padding:48px 32px;display:flex;flex-direction:column;align-items:center;text-align:center;gap:8px">%s'
            '<div style="%s">%s</div><div style="%s">%s</div></div>') % (
        ic(c, "search", t["textSecondary"], 40), c.tx("titleMedium", t["textPrimary"]), esc(c.f("no_results", query)),
        c.tx("bodyMedium", t["textSecondary"]), esc(c.s["no_results_hint"]))


def empty_workspace(c):
    t, s = c.t, c.s
    return ('<div style="padding:72px 32px;display:flex;flex-direction:column;align-items:center;text-align:center;gap:8px">'
            '<div style="width:72px;height:72px;border-radius:20px;background:%s;display:flex;align-items:center;justify-content:center;margin-bottom:8px">%s</div>'
            '<div style="%s">%s</div><div style="%s">%s</div>'
            '<div style="margin-top:16px;min-height:48px;padding:0 24px;border-radius:12px;background:%s;display:flex;align-items:center;gap:8px">%s<span style="%s">%s</span></div></div>') % (
        t["accentContainer"], ic(c, "style", t["onAccentContainer"], 36), c.tx("titleMedium", t["textPrimary"]), esc(s["empty_title"]),
        c.tx("bodyMedium", t["textSecondary"]), esc(s["empty_body"]), t["accent"], ic(c, "add", t["onAccent"], 20), c.tx("labelLarge", t["onAccent"]), esc(s["create"]))


def frame(c, vp, content, did, note):
    VP = {v["id"]: v for v in CFG["viewports"]}
    dc = dm.C(c.t, c.lang, c.scale)
    return did, note, dm.device(dc, VP[vp], "gesture", content, did)


# ---------------------------------------------------------------- scenario data
SIMPLE = [
    D("Everyday phrases", 48, 6, 4, 30, fa="عبارت‌های روزمره"),
    D("Verbs", 64, 0, 8, 50, fa="فعل‌ها"),
    D("Travel", 22, 3, 0, 19, fa="سفر"),
    D("Numbers and time", 30, 0, 0, 30, fa="اعداد و زمان"),
]

NESTED = [
    D("Go for it! B1", 12, 1, 2, 8, fa="Go for it! B1", kids=[
        D("Unit 1", 0, 0, 0, 0, fa="واحد ۱", kids=[D("Vocabulary", 56, 8, 2, 40, fa="واژگان"), D("Grammar", 40, 4, 2, 30, fa="دستور زبان")]),
        D("Unit 2", 24, 3, 2, 15, fa="واحد ۲", kids=[D("Vocabulary", 38, 5, 3, 22, fa="واژگان")]),
        D("Unit 3", 0, 0, 0, 0, fa="واحد ۳")]),
    D("Everyday English", 90, 6, 3, 70, fa="انگلیسی روزمره"),
    D("IELTS Writing", 0, 0, 0, 0, fa="رایتینگ آیلتس", kids=[D("Task 1", 30, 2, 4, 18, fa="تسک ۱"), D("Task 2", 44, 5, 6, 20, fa="تسک ۲"),
                                                             D("Vocabulary", 60, 4, 10, 35, fa="واژگان"), D("Linking words", 25, 0, 0, 25, excluded=True, fa="کلمات ربط")]),
    D("Phrasal verbs", 80, 9, 5, 40, excluded=True, fa="افعال عبارتی"),
]

DEEP = [
    D("University", 0, kids=[
        D("Artificial Intelligence", 10, 1, 1, 6, kids=[
            D("Mathematics", 0, kids=[
                D("Linear Algebra", 20, 2, 2, 12, kids=[
                    D("Spectral theory", 8, 1, 0, 6, kids=[
                        D("Eigenvalues", 14, 2, 1, 9, kids=[
                            D("Proofs", 12, 1, 2, 6, kids=[D("Exercises", 18, 3, 4, 8), D("Worked examples", 9, 0, 1, 8)]),
                            D("Academic vocabulary", 16, 2, 3, 9)]),
                        D("Eigenvectors", 11, 1, 1, 7)]),
                    D("Matrices", 22, 0, 3, 19)]),
                D("Probability", 40, 3, 2, 30)]),
            D("Machine Learning", 68, 4, 3, 50)])]),
    D("My Words", 120, 14, 8, 90),
]
DEEP_FA = {"University": "دانشگاه", "Artificial Intelligence": "هوش مصنوعی", "Mathematics": "ریاضیات", "Linear Algebra": "جبر خطی",
           "Spectral theory": "نظریهٔ طیفی", "Eigenvalues": "مقادیر ویژه", "Proofs": "اثبات‌ها", "Exercises": "تمرین‌ها",
           "Worked examples": "مثال‌های حل‌شده", "Academic vocabulary": "واژگان دانشگاهی", "Eigenvectors": "بردارهای ویژه",
           "Matrices": "ماتریس‌ها", "Probability": "احتمال", "Machine Learning": "یادگیری ماشین", "My Words": "واژه‌های من"}
for d, _ in walk(DEEP):
    d.fa = DEEP_FA.get(d.name, d.name)

LEARNING = [
    D("Due and new", 40, 8, 6, 20, fa="سررسید و جدید"),
    D("Partly learned", 50, 0, 10, 28, fa="نیمه‌آموخته"),
    D("Fully learned", 36, 0, 0, 36, fa="کاملاً آموخته"),
    D("Excluded, not finished", 45, 7, 9, 18, excluded=True, fa="خارج از مرور، ناتمام"),
    D("Empty deck", 0, fa="دستهٔ خالی"),
    D("Cards and sub-decks", 14, 2, 1, 9, kids=[D("Part A", 20, 1, 2, 12), D("Part B", 16, 0, 3, 10)], fa="کارت و زیردسته"),
    D("Partly excluded", 0, kids=[D("Included part", 20, 2, 2, 10), D("Excluded part", 18, 3, 1, 9, excluded=True)], fa="بخشی خارج"),
]

GENERAL = [
    D("Cell biology", 30, 3, 2, 20, kids=[D("Organelles", 42, 4, 6, 25), D("Membranes", 18, 0, 2, 15)]),
    D("Genetics", 55, 6, 5, 30),
    D("Exam questions 2026", 0, kids=[D("Midterm", 25, 2, 0, 20), D("Final", 0)]),
]

# legacy identical siblings (decision 1.7): same name AND same path, told apart by a secondary detail
DUP = [D("Go for it! B1", 0, kids=[D("Unit 2", 0, kids=[D("Vocabulary", 38, 5, 3, 22, created="3 Dec 2026"), D("Vocabulary", 12, 0, 4, 6, created="9 Dec 2026")]),
                                    D("Unit 1", 0, kids=[D("Vocabulary", 56, 8, 2, 40)])]),
       D("IELTS Writing", 0, kids=[D("Vocabulary", 60, 4, 10, 35)])]


def build():
    light = theme("indigoMist", "cleanLight")
    dark = theme("indigoMist", "materialDark")
    F = []
    en = Ctx(light, "en")

    # A. simple collection (and an alternative for comparison)
    F.append(("A", frame(en, "411x914", top_bar(en) + overview(en, SIMPLE, "Persian → German") + stack([group(en, row(en, d, 0, first=True)) for d in SIMPLE]),
                         "A1", "Simple collection: one card per deck, no chevrons, no indentation.")))
    F.append(("A", frame(en, "411x914", top_bar(en) + overview(en, SIMPLE, "Persian → German", variant="line") + stack([group(en, "".join(row(en, d, 0, first=(i == 0)) for i, d in enumerate(SIMPLE)))]),
                         "A2-alt", "Alternative: one grouped surface and a one-line overview (denser; less separation between decks).")))

    # B. typical nested collection
    expB = {"Go for it! B1", "Unit 1", "Unit 2"}
    F.append(("B", frame(en, "411x914", top_bar(en) + overview(en, NESTED, "Persian → English") + stack([group(en, tree(en, [r], expB)) for r in NESTED]),
                         "B1", "Nested collection: one card per top-level deck; sub-decks as light rows; mixed deck shows its own cards.")))
    F.append(("B", frame(en, "411x914", top_bar(en) + overview(en, NESTED, "Persian → English") + stack([group(en, tree(en, [r], set())) for r in NESTED]),
                         "B2", "The same collection collapsed: roots only, each with its sub-deck count.")))

    # C. deep hierarchy (8 levels)
    expC = {"University", "Artificial Intelligence", "Mathematics", "Linear Algebra"}
    F.append(("C", frame(en, "411x914", top_bar(en) + overview(en, DEEP, "Persian → English") + stack([group(en, tree(en, [r], expC)) for r in DEEP]),
                         "C1", "Deep hierarchy: indentation stops at the third level; deeper decks open (accent chevron).")))
    la, pla = next((d, p) for d, p in walk(DEEP) if d.name == "Linear Algebra")
    F.append(("C", frame(en, "411x914", focus_header(en, la, pla) + stack([cards_here_row(en, la), section_label(en, en.s["sub_title"]), group(en, tree(en, la.kids, {"Spectral theory"}))]),
                         "C2", "Focused deck (level 4): header with Study for the whole subtree, full breadcrumb, its own cards, its sub-decks.")))
    pr, ppr = next((d, p) for d, p in walk(DEEP) if d.name == "Proofs")
    F.append(("C", frame(en, "411x914", focus_header(en, pr, ppr, collapse=True) + stack([cards_here_row(en, pr), section_label(en, en.s["sub_title"]), group(en, tree(en, pr.kids, set()))]),
                         "C3", "Focused deck (level 7): long path collapsed in the middle (tap … to show it all); each segment goes back to that level.")))
    F.append(("C", frame(en, "411x914", search_bar(en, "vocab") + results(en, DEEP + NESTED[2:3], "vocab"),
                         "C4", "Deep search: a match at level 7 and at level 2, each with its full path.")))

    # D. search
    F.append(("D", frame(en, "411x914", search_bar(en, "") + overview(en, NESTED, "Persian → English") + stack([group(en, tree(en, [r], set())) for r in NESTED]),
                         "D1", "Search entry: the field replaces the title; the list stays until typing starts.")))
    F.append(("D", frame(en, "411x914", search_bar(en, "vocab") + results(en, NESTED, "vocab"),
                         "D2", "Several matches, including identically named decks told apart by their paths.")))
    dups = {}
    for d, p in walk(DUP):
        if d.created:
            dups[id(d)] = en.f("created", d.created)
    F.append(("D", frame(en, "411x914", search_bar(en, "vocabulary") + results(en, DUP, "vocabulary", dups),
                         "D3", "Legacy identical paths (decision 1.7): a secondary detail (creation date) tells them apart; nothing is renamed.")))
    F.append(("D", frame(en, "411x914", search_bar(en, "zzx") + no_results(en, "zzx"),
                         "D4", "No results: says what was searched and where card search is.")))

    # E. learning and eligibility
    F.append(("E", frame(en, "411x914", top_bar(en) + overview(en, LEARNING, "Persian → English") + stack([group(en, tree(en, [r], {"Cards and sub-decks"})) for r in LEARNING]),
                         "E1", "Learning states: due and new; partly learned; fully learned; excluded but unfinished (chip, counts unchanged); empty; mixed.")))

    # M. mixed decks: three treatments of the same collapsed decks (direct cards + sub-decks), for comparison
    mix = [NESTED[0], D("Everyday English", 90, 6, 3, 70), NESTED[2]]
    def mixed_group(mode, title):
        lab = '<div style="%s;padding:12px 4px 4px">%s</div>' % (en.tx("labelLarge", en.t["textSecondary"]), esc(title))
        return lab + group(en, "".join(row(en, d, 0, expanded=(False if d.kids else None), first=(i == 0), mixed=mode) for i, d in enumerate(mix)))
    F.append(("M", frame(en, "411x914", top_bar(en) + stack([mixed_group("badges", "M1 (recommended): badges on the name line"),
                                                             mixed_group("inline", "M2: in the meta line")], gap=4),
                         "M1-mixed", "Mixed decks, collapsed: M1 badges (recommended) and M2 meta line. Row counts stay subtree counts.")))
    F.append(("M", frame(en, "411x914", top_bar(en) + stack([mixed_group("line", "M3: an extra line, mixed decks only")], gap=4),
                         "M2-mixed", "M3: an extra line for mixed decks only (heavier; one more line per mixed deck).")))

    # F. themes, RTL, large font, small screen, General Learning
    F.append(("F", frame(Ctx(dark, "en"), "411x914", top_bar(Ctx(dark, "en")) + overview(Ctx(dark, "en"), NESTED, "Persian → English") + stack([group(Ctx(dark, "en"), tree(Ctx(dark, "en"), [r], expB)) for r in NESTED]),
                         "F1-dark", "Dark theme (Indigo Mist on the dark surface mode).")))
    fa = Ctx(light, "fa")
    F.append(("F", frame(fa, "411x914", top_bar(fa) + overview(fa, NESTED, "فارسی → انگلیسی") + stack([group(fa, tree(fa, [r], expB)) for r in NESTED]),
                         "F2-fa", "Persian RTL: mirrored indentation, guides, chevrons and breadcrumb separators; Persian digits.")))
    fa_la = la
    F.append(("F", frame(fa, "411x914", focus_header(fa, fa_la, pla) + stack([cards_here_row(fa, fa_la), section_label(fa, fa.s["sub_title"]), group(fa, tree(fa, fa_la.kids, {"Spectral theory"}))]),
                         "F3-fa-focus", "Persian RTL focused deck with breadcrumb.")))
    big = Ctx(light, "en", 2.0)
    F.append(("F", frame(big, "411x914", top_bar(big) + overview(big, NESTED, "Persian → English") + stack([group(big, tree(big, [r], {"Go for it! B1"})) for r in NESTED[:2]]),
                         "F4-200", "200 % font: rows wrap, indentation collapses to one level, deeper decks open.")))
    mid = Ctx(light, "en", 1.3)
    F.append(("F", frame(mid, "411x914", top_bar(mid) + overview(mid, NESTED, "Persian → English") + stack([group(mid, tree(mid, [r], expB)) for r in NESTED[:3]]),
                         "F5-130", "130 % font.")))
    sm = Ctx(light, "en"); sm.narrow = True
    F.append(("F", frame(sm, "360x640", top_bar(sm) + overview(sm, NESTED, "Persian → English") + stack([group(sm, tree(sm, [r], expB)) for r in NESTED]),
                         "F6-360", "Small screen 360 × 640 dp.")))
    F.append(("F", frame(en, "411x914", top_bar(en) + overview(en, GENERAL, "Biology 101", mode_key="ws_gen") + stack([group(en, tree(en, [r], {"Cell biology", "Exam questions 2026"})) for r in GENERAL]),
                         "F7-general", "General Learning workspace: the same model and rows.")))

    # G. empty workspace
    F.append(("G", frame(en, "411x914", top_bar(en, new_button=False) + empty_workspace(en), "G1", "Empty workspace: one primary action.")))
    F.append(("G", frame(fa, "411x914", top_bar(fa, new_button=False) + empty_workspace(fa), "G2-fa", "Empty workspace, Persian.")))
    return F


def page(frames):
    css = """*{box-sizing:border-box}body{margin:0;background:#D9DDE6;font:13px Roboto,'Segoe UI',Arial,sans-serif}
.cell{display:inline-flex;flex-direction:column;gap:6px;margin:12px;vertical-align:top;width:fit-content}
.cap{max-width:411px;font:500 13px/18px Roboto,Arial,sans-serif;color:#1d2433}.device{border:1px solid #8892A6;border-radius:12px}
.fade{position:absolute;left:0;right:0;bottom:0;height:28px;background:linear-gradient(transparent,rgba(120,130,150,.35));pointer-events:none}"""
    cells = "".join('<div class="cell" data-scn="%s"><div class="cap"><b>%s</b> · %s</div>%s</div>' % (scn, did, html.escape(note), h) for scn, (did, note, h) in frames)
    return '<!doctype html><html><head><meta charset="utf-8"><title>Yamora B2.4 Decks mockups</title><style>%s</style></head><body>%s</body></html>' % (css, cells)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    frames = build()
    open(os.path.join(OUT, "b24-mockups.html"), "w", encoding="utf-8").write(page(frames))
    json.dump([dict(scenario=s, id=d, note=n) for s, (d, n, _) in frames], open(os.path.join(OUT, "meta.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("wrote", len(frames), "frames")
