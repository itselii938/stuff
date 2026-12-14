#!/usr/bin/env python3
"""Generates the 2A design-language sheets as SVG, then renders them with Chrome."""

import subprocess, os

OUT = os.path.dirname(os.path.abspath(__file__))
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

FONT = "Helvetica Neue, Helvetica, Arial, sans-serif"

CANVAS = "#0A0B0D"
SURF = "#101215"
SURF_L = "#16181C"
SURF_H = "#1D2025"
HAIR = "rgba(255,255,255,0.13)"
HAIR_HI = "rgba(255,255,255,0.24)"
TXT = "#F2F3F5"
TXT2 = "#9AA0A8"
TXT3 = "#6A7078"
ACC = "#A9BFFA"          # Cobalt Deep, dark tone
ACC_DIM = "rgba(169,191,250,0.16)"


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def rect(x, y, w, h, fill="none", rx=0, stroke=None, sw=1, opacity=1):
    s = f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{rx:.1f}" fill="{fill}"'
    if opacity != 1:
        s += f' fill-opacity="{opacity}"'
    if stroke:
        s += f' stroke="{stroke}" stroke-width="{sw}"'
    return s + "/>"


def circle(cx, cy, r, fill="none", stroke=None, sw=1, opacity=1):
    s = f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r:.1f}" fill="{fill}"'
    if opacity != 1:
        s += f' fill-opacity="{opacity}"'
    if stroke:
        s += f' stroke="{stroke}" stroke-width="{sw}"'
    return s + "/>"


def text(x, y, s, size=15, fill=TXT, weight=400, anchor="start", ls=0, opacity=1, family=None):
    lsattr = f' letter-spacing="{ls}"' if ls else ""
    op = f' fill-opacity="{opacity}"' if opacity != 1 else ""
    fam = family or FONT
    return (f'<text x="{x:.1f}" y="{y:.1f}" font-family="{fam}" font-size="{size}" '
            f'font-weight="{weight}" fill="{fill}" text-anchor="{anchor}"{lsattr}{op}>{esc(s)}</text>')


def label(x, y, s, fill=TXT3):
    return text(x, y, s.upper(), 10.5, fill, 600, ls="1.8")


def line(x1, y1, x2, y2, stroke=HAIR, sw=1):
    return f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="{stroke}" stroke-width="{sw}"/>'


def hline(x, y, w, stroke=HAIR):
    return line(x, y, x + w, y, stroke)


# ---------------------------------------------------------------- phone chrome

def status_bar(p, w):
    out = []
    out.append(text(p.x(20), p.y(28), "14:06", p.sz(11), TXT, 600))
    # wifi arcs
    cx, cy = p.x(w - 96), p.y(28)
    for i, r in enumerate((3.2, 6.2, 9.2)):
        out.append(f'<path d="M {cx-r:.1f} {cy-r*0.55:.1f} A {r:.1f} {r:.1f} 0 0 1 {cx+r:.1f} {cy-r*0.55:.1f}" '
                   f'fill="none" stroke="{TXT}" stroke-width="{p.sz(1.6):.1f}" stroke-linecap="round"/>')
    out.append(circle(cx, cy + 1.4 * p.s, 1.2 * p.sz(1), TXT))
    # signal bars
    bx, by = p.x(w - 74), p.y(34)
    for i in range(4):
        h = p.sz(3 + i * 2.6)
        out.append(rect(bx + i * p.sz(3.2), by - h, p.sz(2.2), h, TXT if i < 3 else "rgba(255,255,255,0.3)", 1))
    # pill battery with the number inside
    pw, ph = p.sz(30), p.sz(15)
    bx, by = p.x(w - 60), p.y(21)
    out.append(rect(bx, by, pw, ph, "rgba(255,255,255,0.26)", ph / 2))
    out.append(rect(bx, by, pw, ph, TXT, ph / 2))
    out.append(text(bx + pw / 2, by + ph * 0.72, "78", p.sz(9.5), SURF, 700, "middle"))
    return out


def header(p, w, title, back=False, action=None, glass=True):
    out = []
    if glass:
        out.append(rect(p.x(0), p.y(44), p.w(w), p.y(56), "rgba(255,255,255,0.045)", 0))
        out.append(hline(p.x(0), p.y(100), p.w(w), HAIR))
    ty = p.y(44 + 36)
    if back:
        out.append(f'<path d="M {p.x(30):.1f} {ty-10:.1f} L {p.x(21):.1f} {ty-1:.1f} L {p.x(30):.1f} {ty+8:.1f}" '
                   f'fill="none" stroke="{TXT}" stroke-width="{p.sz(2):.1f}" stroke-linecap="round" stroke-linejoin="round"/>')
        out.append(text(p.x(48), ty, title, p.sz(20), TXT, 600))
    else:
        out.append(text(p.x(20), ty, title, p.sz(22), TXT, 600))
    if action == "plus":
        cx, cy = p.x(w - 30), ty - p.sz(7)
        out.append(circle(cx, cy, p.sz(11), "rgba(255,255,255,0.07)"))
        out.append(line(cx - p.sz(5), cy, cx + p.sz(5), cy, TXT, p.sz(1.6)))
        out.append(line(cx, cy - p.sz(5), cx, cy + p.sz(5), TXT, p.sz(1.6)))
    elif action == "dots":
        cx, cy = p.x(w - 30), ty - p.sz(7)
        for dx in (-7, 0, 7):
            out.append(circle(cx + p.sz(dx), cy, p.sz(1.5), TXT))
    return out


class Phone:
    def __init__(self, x, y, s=1.0):
        self.ox, self.oy, self.s = x, y, s

    def x(self, dp):
        return self.ox + dp * self.s

    def y(self, dp):
        return self.oy + dp * self.s

    def w(self, dp):
        return dp * self.s

    def sz(self, dp):
        return dp * self.s

    def frame(self, w, h):
        return [rect(self.ox, self.oy, self.w(w), self.w(h), SURF, self.sz(34), HAIR_HI, 1)]


def mini_app(x, y, s, w, h, title, body_fn, back=False, action=None, canvas=SURF, head=True):
    p = Phone(x, y, s)
    out = [rect(p.ox, p.oy, p.w(w), p.w(h), canvas, p.sz(34))]
    out.append(f'<clipPath id="clip{int(x)}_{int(y)}"><rect x="{p.ox:.1f}" y="{p.oy:.1f}" '
               f'width="{p.w(w):.1f}" height="{p.w(h):.1f}" rx="{p.sz(34):.1f}"/></clipPath>')
    out.append(f'<g clip-path="url(#clip{int(x)}_{int(y)})">')
    out += status_bar(p, w)
    if head:
        out += header(p, w, title, back=back, action=action)
    out += body_fn(p, w, h)
    out.append("</g>")
    out.append(rect(p.ox, p.oy, p.w(w), p.w(h), "none", p.sz(34), HAIR_HI, 1))
    return out, p


def card(x, y, w, h, fill=SURF_L, rx=22, stroke=None, sw=1):
    return rect(x, y, w, h, fill, rx, stroke, sw)


def row_item(p, y, w, title, sub, trailing="", leading_glyph=True, h=72):
    out = []
    out.append(hline(p.x(20), p.y(y + h), p.w(w - 40)))
    if leading_glyph:
        out.append(rect(p.x(20), p.y(y + h / 2 - 11), p.sz(22), p.sz(22), "rgba(255,255,255,0.09)", p.sz(7)))
        tx = 54
    else:
        tx = 20
    out.append(text(p.x(tx), p.y(y + 30), title, p.sz(16), TXT, 500))
    out.append(text(p.x(tx), p.y(y + 49), sub, p.sz(13), TXT2, 400))
    if trailing:
        out.append(text(p.x(w - 20), p.y(y + 30), trailing, p.sz(12), TXT3, 400, "end"))
    return out


# ---------------------------------------------------------------- sheet 1

def sheet1():
    W, H = 2400, 1480
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">']
    o.append(rect(0, 0, W, H, CANVAS))

    o.append(text(64, 76, "2A  Mini-app design language", 34, TXT, 700, ls="-0.6"))
    o.append(text(64, 112, "One hand made all thirty. The chrome, the rows, the states are identical. Only the content is different.",
                  15, TXT2))
    o.append(hline(64, 140, W - 128))

    # ---- 01 surfaces
    o.append(label(64, 190, "01  surfaces"))
    sw = 54
    items = [
        (CANVAS, "canvas", "sits behind every screen", True),
        (SURF, "surface", "app base, always this", True),
        (SURF_L, "surfaceContainerLow", "cards, list groups", True),
        (SURF_H, "surfaceContainerHigh", "inputs, chips, pressed", True),
        ("none", "hairline 13%", "the only border weight", False),
    ]
    y = 220
    for fill, name, note, solid in items:
        if solid:
            o.append(rect(64, y, sw, sw, fill, 13))
            if name == "canvas":
                o.append(rect(64, y, sw, sw, "none", 13, HAIR, 1))
        else:
            o.append(rect(64, y, sw, sw, "none", 13, HAIR, 1))
        o.append(text(134, y + 22, name, 14, TXT, 500))
        o.append(text(134, y + 40, note, 12.5, TXT2))
        y += 68

    o.append(label(64, 596, "glass: chrome only"))
    o.append(rect(64, 620, 260, 84, "rgba(255,255,255,0.05)", 20, HAIR_HI, 1))
    o.append(text(84, 656, "bars, sheets, capsules", 13, TXT, 500))
    o.append(text(84, 676, "anything that floats over content", 12, TXT2))
    o.append(text(340, 656, "yes", 13, ACC, 600))

    o.append(rect(64, 720, 260, 84, SURF_L, 20, HAIR, 1))
    o.append(text(84, 756, "content cards", 13, TXT, 500))
    o.append(text(84, 776, "text needs a floor, not a blur", 12, TXT2))
    o.append(text(340, 756, "no", 13, TXT3, 600))

    # ---- 02 shape and type
    o.append(label(720, 190, "02  shape and type"))
    radii = [(10, "chip, input"), (16, "inside a card"), (22, "card, sheet"), (99, "pill, action")]
    x = 720
    for r, nm in radii:
        o.append(rect(x, 220, 64, 64, SURF_L, min(r, 32), HAIR_HI, 1))
        o.append(text(x, 312, f"{r if r != 99 else 50}", 13, TXT, 600))
        o.append(text(x, 330, nm, 11.5, TXT3))
        x += 92

    o.append(text(720, 400, "Title  22 / 28 semibold", 22, TXT, 600))
    o.append(text(720, 436, "Body  16 / 22", 16, TXT, 400))
    o.append(text(720, 464, "Secondary  13 / 18", 13, TXT2, 400))
    o.append(text(720, 496, "LABEL  11 / 14  TRACKED", 11, TXT3, 600, ls="1.6"))
    o.append(text(720, 526, "numbers use the same face, always tabular", 12, TXT3))

    o.append(label(720, 588, "03  motion"))
    motions = [
        ("spatial", "position, size, shape.  low bounce, medium-low stiffness"),
        ("spatialFast", "small moves, dismissal.  no bounce, medium stiffness"),
        ("effect", "colour and opacity.  never overshoots"),
    ]
    y = 616
    for nm, note in motions:
        o.append(text(720, y, nm, 15, TXT, 500))
        o.append(text(860, y, note, 12.5, TXT2))
        y += 34

    o.append(label(720, 760, "04  accent"))
    o.append(text(720, 790, "One accent, user chosen. It marks state and action.", 13, TXT2))
    o.append(text(720, 810, "Never decoration, never a second hue.", 13, TXT2))
    o.append(rect(720, 830, 120, 34, ACC, 10))
    o.append(text(738, 852, "selected", 12.5, "#0F2470", 600))
    o.append(rect(852, 830, 120, 34, ACC_DIM, 10))
    o.append(text(870, 852, "active row", 12.5, ACC, 600))

    # ---- 05 anatomy
    o.append(label(1400, 190, "05  anatomy of a screen"))

    body = []
    rows = [
        ("Draft 4", "Renewal notes, a=2 a²=4", "14:02"),
        ("Lab 3", "titration curve, endpoints", "12:48"),
        ("Reading", "Romans 1, verses 16 to 32", "Tue"),
        ("Shopping", "rice, oil, chilli", "Mon"),
        ("Sermon", "Ephesians 1, note to self", "Sun"),
    ]
    for i, (t, s, tr) in enumerate(rows):
        body += row_item(Phone(1440, 190, 1.0), 100 + i * 72, 360, t, s, tr)

    ph, p = mini_app(1440, 190, 1.0, 360, 620, "Notes", lambda *a: body, action="plus")

    # dimension callouts
    y0 = 190
    o.append(line(1400, y0 + 130, 1440, y0 + 130, ACC, 1))
    o.append(text(1402, y0 + 124, "20", 11, ACC, 600))
    o.append(line(1810, y0 + 44, 1830, y0 + 44, ACC, 1))
    o.append(line(1810, y0 + 100, 1830, y0 + 100, ACC, 1))
    o.append(line(1820, y0 + 44, 1820, y0 + 100, ACC, 1))
    o.append(text(1836, y0 + 76, "56", 11, ACC, 600))
    o.append(line(1810, y0 + 100, 1830, y0 + 100, ACC, 1))
    o.append(line(1810, y0 + 172, 1830, y0 + 172, ACC, 1))
    o.append(line(1820, y0 + 100, 1820, y0 + 172, ACC, 1))
    o.append(text(1836, y0 + 140, "72", 11, ACC, 600))

    o += ph

    notes = [
        ("20", "screen gutter, left and right, everywhere"),
        ("56", "header, glass, title left, one action right"),
        ("72", "row height, identical in all thirty apps"),
        ("22", "card radius, 16 inside a card, 10 on a chip"),
        ("16", "card padding, 12 between stacked cards"),
        ("1", "accent per screen. Two means you are decorating"),
    ]
    y = 240
    for num, note in notes:
        o.append(text(1870, y, num, 13, ACC if num != "0" else TXT3, 600))
        o.append(text(1912, y, note, 13, TXT2))
        y += 30

    o.append(label(1850, 420, "08  enforcement"))
    enf = [
        "check_design.sh greps every app module for",
        "raw surfaces, off-token spacing, radii that are",
        "not 10, 16, 22 or 50, and a missing state set.",
        "A drift does not get a review, it fails the build.",
    ]
    ey = 452
    for e in enf:
        o.append(text(1850, ey, e, 12.5, TXT2))
        ey += 22

    o.append(hline(1850, 200, 486))
    o.append(text(1850, 180, "the numbers that never change", 12, TXT3))

    # ---- states band
    o.append(label(64, 896, "06  the five states, shared components, fixed tone"))
    tiles = [
        ("empty", "glyph, one line, one action", "frame"),
        ("loading", "skeletons that match the real rows", "bar"),
        ("error", "what happened, then retry", "line"),
        ("offline", "cached content, thin banner", "banner"),
        ("denied", "why it is needed, grant or not now", "lock"),
    ]
    x = 64
    for name, note, glyph in tiles:
        o.append(rect(x, 926, 420, 286, SURF_L, 22, HAIR, 1))
        gx, gy = x + 32, 962
        if glyph == "frame":
            o.append(rect(gx, gy, 76, 76, "none", 18, HAIR_HI, 1.4))
            o.append(rect(gx + 22, gy + 26, 32, 4, "rgba(255,255,255,0.18)", 2))
            o.append(rect(gx + 22, gy + 38, 22, 4, "rgba(255,255,255,0.12)", 2))
        if glyph == "bar":
            for i in range(3):
                o.append(rect(gx, gy + 14 + i * 24, 300 - i * 70, 12, "rgba(255,255,255,0.09)", 6))
        if glyph == "line":
            o.append(rect(gx, gy + 18, 250, 10, "rgba(255,255,255,0.14)", 5))
            o.append(rect(gx, gy + 36, 180, 10, "rgba(255,255,255,0.09)", 5))
        if glyph == "banner":
            o.append(rect(gx, gy, 340, 30, ACC_DIM, 8))
            o.append(rect(gx + 14, gy + 12, 120, 6, ACC, 3))
            o.append(rect(gx, gy + 46, 300, 10, "rgba(255,255,255,0.08)", 5))
            o.append(rect(gx, gy + 64, 240, 10, "rgba(255,255,255,0.06)", 5))
        if glyph == "lock":
            o.append(rect(gx + 6, gy + 26, 40, 34, "none", 9, HAIR_HI, 1.4))
            o.append(f'<path d="M {gx+16:.1f} {gy+26:.1f} L {gx+16:.1f} {gy+16:.1f} A 10 10 0 0 1 {gx+36:.1f} {gy+16:.1f} L {gx+36:.1f} {gy+26:.1f}" fill="none" stroke="{HAIR_HI}" stroke-width="1.4"/>')
        o.append(text(x + 32, 1108, name, 16, TXT, 600))
        o.append(text(x + 32, 1132, note, 12.5, TXT2))
        if glyph != "bar":
            o.append(rect(x + 32, 1150, 128, 30, ACC, 50))
            o.append(text(x + 96, 1170, "action", 12, "#0F2470", 600, "middle"))
        x += 442

    o.append(text(64, 1258, "An app without all five is not finished, no matter how good the happy path looks.", 14, TXT2))

    # ---- games carve out
    o.append(hline(64, 1302, W - 128))
    o.append(label(64, 1344, "07  games"))
    o.append(text(64, 1380, "Tower defence and Particles inherit the chrome: bars, back gesture, pause, menus, type. "
                             "They own their canvas, and nothing else.", 14, TXT2))
    o.append(text(64, 1404, "No row anatomy, no card radius, no five states inside the playfield. Pause and game over do use the shared sheets.",
                  14, TXT2))

    o.append("</svg>")
    return "\n".join(o), W, H


# ---------------------------------------------------------------- sheet 2

def s_notes(p, w, h):
    o = []
    for i, (t, s, tr) in enumerate([
        ("Draft 4", "renewal notes", "14:02"),
        ("Lab 3", "titration, endpoints", "12:48"),
        ("Reading", "Romans 1", "Tue"),
    ]):
        o += row_item(p, 100 + i * 72, w, t, s, tr)
    # the maths block, inline in the note, not a mode
    bx, by = p.x(20), p.y(330)
    o.append(card(bx, by, p.w(w - 40), p.y(236), SURF_L, p.sz(22), HAIR, 1))
    o.append(text(p.x(38), p.y(362), "Bench area", p.sz(13), TXT3, 600, ls="1.2"))
    lines = [("a = 2", None), ("b = 3", None), ("a² + b =", "7"), ("a × b =", "6")]
    ly = 392
    for src, res in lines:
        o.append(text(p.x(38), p.y(ly), src, p.sz(15), TXT, 400))
        if res:
            chipw = p.sz(40)
            x0 = p.x(38) + p.sz(78)
            o.append(rect(x0, p.y(ly - 18), chipw, p.sz(26), ACC_DIM, p.sz(8)))
            o.append(text(x0 + chipw / 2, p.y(ly), res, p.sz(14), ACC, 600, "middle"))
        ly += 44
    o.append(text(p.x(38), p.y(594), "each note keeps its own variables", p.sz(11.5), TXT3))
    return o


def s_calendar(p, w, h):
    o = []
    # week strip
    days = ["M", "T", "W", "T", "F", "S", "S"]
    nums = [1, 2, 3, 4, 5, 6, 7]
    for i in range(7):
        cx = p.x(38 + i * 46)
        o.append(text(cx, p.y(126), days[i], p.sz(11), TXT3, 500, "middle"))
        if i == 5:
            o.append(circle(cx, p.y(152), p.sz(16), ACC))
            o.append(text(cx, p.y(157), str(nums[i]), p.sz(13), "#0F2470", 700, "middle"))
        else:
            o.append(text(cx, p.y(157), str(nums[i]), p.sz(13), TXT2, 500, "middle"))
    o.append(hline(p.x(20), p.y(190), p.w(w - 40)))
    o.append(text(p.x(20), p.y(216), "Saturday 5", p.sz(15), TXT, 600))
    ev = [("09:30", "Chem tutorial", "Lab 2, Dr Patel"), ("13:00", "Gym", "legs, 40 min"), ("18:00", "Dinner", "with Mum")]
    y = 236
    for tm, t, s in ev:
        o.append(line(p.x(20), p.y(y + 22), p.x(20), p.y(y + 62), HAIR_HI, p.sz(2)))
        o.append(text(p.x(34), p.y(y + 26), tm, p.sz(12), TXT3, 500))
        o.append(text(p.x(34), p.y(y + 46), t, p.sz(15), TXT, 500))
        o.append(text(p.x(34), p.y(y + 64), s, p.sz(12.5), TXT2))
        y += 86
    o.append(rect(p.x(w / 2 - 62), p.y(h - 96), p.w(124), p.sz(44), ACC, p.sz(50)))
    o.append(text(p.x(w / 2), p.y(h - 68), "New event", p.sz(14), "#0F2470", 600, "middle"))
    return o


def s_weather(p, w, h):
    o = []
    o.append(text(p.x(20), p.y(150), "Auckland", p.sz(16), TXT2, 500))
    o.append(text(p.x(20), p.y(228), "21°", p.sz(64), TXT, 600, ls="-2"))
    o.append(text(p.x(20), p.y(258), "Partly cloudy   high 23  low 14", p.sz(13), TXT2))
    # hour strip as one card
    o.append(card(p.x(20), p.y(290), p.w(w - 40), p.y(104), SURF_L, p.sz(22), HAIR, 1))
    hrs = [("now", "21"), ("3", "21"), ("4", "20"), ("5", "19"), ("6", "18")]
    for i, (lab, temp) in enumerate(hrs):
        cx = p.x(48 + i * 66)
        o.append(text(cx, p.y(322), lab, p.sz(11), TXT3, 500))
        o.append(circle(cx, p.y(348), p.sz(7), "rgba(255,255,255,0.18)"))
        o.append(text(cx, p.y(378), temp, p.sz(13), TXT, 600))
    y = 432
    for d, cond, hi in [("Sun", "Rain, evening", "22"), ("Mon", "Clear", "24"), ("Tue", "Wind", "19")]:
        o.append(hline(p.x(20), p.y(y + 56), p.w(w - 40)))
        o.append(text(p.x(20), p.y(y + 34), d, p.sz(15), TXT, 500))
        o.append(text(p.x(90), p.y(y + 34), cond, p.sz(13), TXT2))
        o.append(text(p.x(w - 20), p.y(y + 34), hi, p.sz(15), TXT, 500, "end"))
        y += 56
    return o


def s_translate(p, w, h):
    o = []
    o.append(card(p.x(20), p.y(104), p.w(w - 40), p.y(150), SURF_L, p.sz(22), HAIR, 1))
    o.append(text(p.x(38), p.y(132), "ENGLISH", p.sz(10.5), TXT3, 600, ls="1.4"))
    o.append(text(p.x(38), p.y(160), "the road was closed so", p.sz(15), TXT))
    o.append(text(p.x(38), p.y(182), "we took the long way", p.sz(15), TXT))
    o.append(text(p.x(w - 38), p.y(240), "0 / 200", p.sz(11), TXT3, 400, "end"))

    o.append(circle(p.x(w / 2), p.y(268), p.sz(18), SURF_H, HAIR, 1))
    o.append(f'<path d="M {p.x(w/2-5):.1f} {p.y(268):.1f} L {p.x(w/2+5):.1f} {p.y(268):.1f}" stroke="{TXT}" stroke-width="{p.sz(1.6):.1f}"/>')
    o.append(f'<path d="M {p.x(w/2+2):.1f} {p.y(265):.1f} L {p.x(w/2+5):.1f} {p.y(268):.1f} L {p.x(w/2+2):.1f} {p.y(271):.1f}" fill="none" stroke="{TXT}" stroke-width="{p.sz(1.6):.1f}" stroke-linecap="round"/>')

    o.append(card(p.x(20), p.y(300), p.w(w - 40), p.y(150), SURF_L, p.sz(22), HAIR, 1))
    o.append(text(p.x(38), p.y(328), "CHINESE", p.sz(10.5), TXT3, 600, ls="1.4"))
    o.append(text(p.x(38), p.y(358), "路封了，所以", p.sz(16), TXT))
    o.append(text(p.x(38), p.y(384), "我们绕了远路", p.sz(16), TXT))

    o.append(rect(p.x(20), p.y(h - 84), p.w(w - 40), p.sz(46), ACC, p.sz(50)))
    o.append(text(p.x(w / 2), p.y(h - 55), "Translate", p.sz(15), "#0F2470", 600, "middle"))
    return o


def s_camera(p, w, h):
    o = []
    o.append(rect(p.x(0), p.y(100), p.w(w), p.y(h - 100), "#07080A"))
    o.append(circle(p.x(w - 34), p.y(124), p.sz(17), "rgba(255,255,255,0.10)"))
    o.append(f'<path d="M {p.x(w-40):.1f} {p.y(118):.1f} L {p.x(w-28):.1f} {p.y(130):.1f} M {p.x(w-28):.1f} {p.y(118):.1f} L {p.x(w-40):.1f} {p.y(130):.1f}" stroke="{TXT}" stroke-width="{p.sz(1.6):.1f}" stroke-linecap="round"/>')
    # viewfinder corner marks
    for (cx, cy, sx, sy) in [(28, 176, 1, 1), (w - 28, 176, -1, 1), (28, h - 130, 1, -1), (w - 28, h - 130, -1, -1)]:
        xd, yd = p.x(cx), p.y(cy)
        L = p.sz(18)
        o.append(f'<path d="M {xd:.1f} {yd + sy*L:.1f} L {xd:.1f} {yd:.1f} L {xd + sx*L:.1f} {yd:.1f}" fill="none" stroke="rgba(255,255,255,0.55)" stroke-width="{p.sz(1.6):.1f}"/>')
    o.append(text(p.x(w / 2), p.y(h - 214), "AUTO  PHOTO  PQ", p.sz(11), "rgba(255,255,255,0.85)", 600, "middle", ls="2"))
    # glass control strip
    o.append(rect(p.x(0), p.y(h - 190), p.w(w), p.y(190), "rgba(255,255,255,0.05)", 0))
    o.append(hline(p.x(0), p.y(h - 190), p.w(w), HAIR))
    for i in range(3):
        o.append(rect(p.x(34 + i * 42), p.y(h - 168), p.sz(28), p.sz(28), "rgba(255,255,255,0.10)", p.sz(9)))
    o.append(circle(p.x(w / 2), p.y(h - 112), p.sz(33), "rgba(255,255,255,0.14)"))
    o.append(circle(p.x(w / 2), p.y(h - 112), p.sz(27), TXT))
    o.append(circle(p.x(w - 52), p.y(h - 112), p.sz(18), "rgba(255,255,255,0.10)"))
    return o


def s_game(p, w, h):
    o = []
    o.append(rect(p.x(0), p.y(44), p.w(w), p.y(h - 44), "#0C0F12"))
    # grid
    for gx in range(0, w, 45):
        o.append(line(p.x(gx), p.y(100), p.x(gx), p.y(h), "rgba(255,255,255,0.05)"))
    for gy in range(135, h, 45):
        o.append(line(p.x(0), p.y(gy), p.w(w), p.y(gy), "rgba(255,255,255,0.05)"))
    # path
    o.append(f'<path d="M {p.x(0):.1f} {p.y(260):.1f} L {p.x(150):.1f} {p.y(260):.1f} L {p.x(150):.1f} {p.y(420):.1f} L {p.x(300):.1f} {p.y(420):.1f}" '
             f'fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="{p.sz(26):.1f}"/>')
    for (tx, ty) in [(96, 160), (200, 330), (60, 470)]:
        o.append(rect(p.x(tx), p.y(ty), p.sz(34), p.sz(34), "#1B2026", p.sz(8), HAIR_HI, 1))
    o.append(circle(p.x(150), p.y(260), p.sz(6), ACC))
    # inherited chrome: back + pause as glass chips
    o.append(circle(p.x(38), p.y(124), p.sz(20), "rgba(255,255,255,0.07)"))
    o.append(f'<path d="M {p.x(43):.1f} {p.y(116):.1f} L {p.x(34):.1f} {p.y(124):.1f} L {p.x(43):.1f} {p.y(132):.1f}" fill="none" stroke="{TXT}" stroke-width="{p.sz(1.8):.1f}" stroke-linecap="round"/>')
    o.append(circle(p.x(w - 38), p.y(124), p.sz(20), "rgba(255,255,255,0.07)"))
    o.append(rect(p.x(w - 42), p.y(118), p.sz(3), p.sz(12), TXT, 1))
    o.append(rect(p.x(w - 37), p.y(118), p.sz(3), p.sz(12), TXT, 1))
    return o


def sheet2():
    W, H = 1720, 1650
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">']
    o.append(rect(0, 0, W, H, CANVAS))
    o.append(text(60, 72, "Same chrome, same rows, same states", 30, TXT, 700, ls="-0.4"))
    o.append(text(60, 104, "Six different jobs. One hand. The header, the bar, the type, the surfaces never move.", 14, TXT2))
    o.append(hline(60, 130, W - 120))

    s = 0.86
    pw, ph = 360 * s, 720 * s
    gap = (W - 120 - 3 * pw) / 2
    specs = [
        ("Notes", "list, then editor", s_notes, "plus", "Notes", True),
        ("Calendar", "list, then form", s_calendar, "plus", "Calendar", True),
        ("Weather", "read only, no list", s_weather, "dots", "Weather", True),
        ("Translate", "input, then result", s_translate, None, "Translate", True),
        ("Camera", "capture, glass chrome", s_camera, None, "", False),
        ("TD", "owns its canvas", s_game, None, "", False),
    ]
    for idx, (name, kind, fn, action, title, head) in enumerate(specs):
        col = idx % 3
        rown = idx // 3
        x = 60 + col * (pw + gap)
        y = 176 + rown * (ph + 96)
        frames, p = mini_app(x, y, s, 360, 720, title, fn, action=action,
                             canvas="#07080A" if name in ("Camera", "TD") else SURF, head=head)
        o += frames
        o.append(text(x, y + ph + 30, name, 17, TXT, 600))
        o.append(text(x, y + ph + 50, kind, 12.5, TXT2))

    o.append(text(60, H - 40, "Games keep the bars, the back gesture and the pause sheet. Everything inside the playfield is theirs.",
                  13, TXT3))
    o.append("</svg>")
    return "\n".join(o), W, H


def render(name, svg, w, h):
    svg_path = os.path.join(OUT, name + ".svg")
    open(svg_path, "w").write(svg)
    png = os.path.join(OUT, name + ".png")
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                    "--force-device-scale-factor=1", f"--window-size={w},{h}",
                    f"--screenshot={png}", f"file://{svg_path}"],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    print("wrote", svg_path, "and", png)


if __name__ == "__main__":
    s1, w1, h1 = sheet1()
    s2, w2, h2 = sheet2()
    render("2a-language", s1, w1, h1)
    render("2a-screens", s2, w2, h2)
