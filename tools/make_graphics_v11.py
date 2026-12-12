#!/usr/bin/env python3
"""Grafiki ZyskFlip v1.1: 6 zrzutow 1080x1920 nowego czarno-zlotego UI
(wierne odwzorowanie: kolory, teksty, uklad aplikacji) + naglowek README
1280x640 z ikona Antoniego. Zapis: screenshots-v11/, github-package/,
play-package/."""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os, math

ROOT = os.path.join(os.path.dirname(__file__), "..")
SHOTS = os.path.join(ROOT, "screenshots-v11")
GH_SHOTS = os.path.join(ROOT, "github-package", "docs", "screenshots")
PLAY_SHOTS = os.path.join(ROOT, "play-package", "screenshots")
for d in (SHOTS, GH_SHOTS, PLAY_SHOTS):
    os.makedirs(d, exist_ok=True)

BG = (7, 7, 11); SURFACE = (21, 21, 31); SURFACE2 = (30, 30, 43)
STROKE = (43, 43, 61); WHITE = (248, 244, 233); MUTED = (169, 165, 188)
GOLD = (233, 182, 63); GOLD_L = (247, 214, 124); GOLD_D = (184, 134, 11)
INK = (26, 20, 5); GREEN = (47, 214, 123); RED = (251, 113, 133)
AMBER = (251, 191, 36); BLUE = (125, 211, 252); VIOLET = (196, 181, 253)
HERO1 = (51, 39, 10); HERO2 = (16, 16, 24)

F = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def font(size, bold=False):
    return ImageFont.truetype(FB if bold else F, size)

def rr(d, box, radius, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)

def gradient(w, h, c1, c2):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        for x in range(0, w, 4):
            t = (x / w * 0.6 + y / h * 0.4)
            col = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
            for dx in range(4):
                if x + dx < w:
                    px[x + dx, y] = col
    return img

def paste_rounded(base, box, radius, c1, c2, outline=None):
    x0, y0, x1, y1 = box
    g = gradient(x1 - x0, y1 - y0, c1, c2)
    mask = Image.new("L", (x1 - x0, y1 - y0), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, x1 - x0 - 1, y1 - y0 - 1],
                                           radius=radius, fill=255)
    base.paste(g, (x0, y0), mask)
    if outline:
        ImageDraw.Draw(base).rounded_rectangle(box, radius=radius, outline=outline, width=2)

W, H = 1080, 1920
NAV = ["Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej"]

GLYPH_CENTER = {  # jak glyphCenter w MainActivity.kt (v1.1.1)
    "chart": (12.5, 12), "chat": (12, 12.75), "lock": (12, 12.5),
    "truck": (12, 13.2), "tag": (12, 11.75), "spark": (12, 11),
    "bell": (12, 12.88), "star": (12, 11.9), "share": (11.75, 12),
    "search": (12.5, 12.5), "flame": (12, 11.5),
}

def draw_icon(d, kind, cx, cy, s, color):
    """Proste ikony liniowe jak w aplikacji (s = polowa rozmiaru)."""
    gx, gy = GLYPH_CENTER.get(kind, (12, 12))
    cx += (12 - gx) / 12 * s
    cy += (12 - gy) / 12 * s
    wdt = max(3, int(s * 0.16))
    def line(pts):
        d.line([(cx + (x - 12) / 12 * s, cy + (y - 12) / 12 * s) for x, y in pts],
               fill=color, width=wdt, joint="curve")
    def circ(x, y, r, fill=False):
        X, Y, R = cx + (x - 12) / 12 * s, cy + (y - 12) / 12 * s, r / 12 * s
        if fill:
            d.ellipse([X - R, Y - R, X + R, Y + R], fill=color)
        else:
            d.ellipse([X - R, Y - R, X + R, Y + R], outline=color, width=wdt)
    if kind == "home":
        line([(4, 11), (12, 4), (20, 11)]); line([(6.5, 9.5), (6.5, 20), (17.5, 20), (17.5, 9.5)])
    elif kind == "calc":
        rr(d, [cx - s * 0.55, cy - s * 0.85, cx + s * 0.55, cy + s * 0.85], int(s * 0.2), outline=color, width=wdt)
        line([(8.5, 7), (15.5, 7)])
        for r in range(3):
            for c in range(3):
                circ(9 + c * 3, 11.5 + r * 3.2, 0.9, True)
    elif kind == "box":
        line([(4, 8), (12, 4), (20, 8), (20, 16), (12, 20), (4, 16), (4, 8)])
        line([(4, 8), (12, 12), (20, 8)]); line([(12, 12), (12, 20)])
    elif kind == "pen":
        line([(4, 20), (5, 15.5), (16.5, 4), (20, 7.5), (8.5, 19), (4, 20)])
    elif kind == "dots":
        for x in (5, 12, 19):
            circ(x, 12, 1.6, True)
    elif kind == "tag":
        line([(4, 4), (12.5, 4), (20, 11.5), (12, 19.5), (4, 11.5), (4, 4)])
        circ(8.5, 8.5, 1.6, True)
    elif kind == "truck":
        rr(d, [cx - s * 0.9, cy - s * 0.5, cx + s * 0.15, cy + s * 0.35], int(s * 0.12), outline=color, width=wdt)
        line([(14, 10), (18, 10), (21.5, 13.5), (21.5, 16), (14, 16)])
        circ(7, 18.5, 1.9); circ(17.5, 18.5, 1.9)
    elif kind == "wallet":
        rr(d, [cx - s * 0.85, cy - s * 0.55, cx + s * 0.85, cy + s * 0.55], int(s * 0.2), outline=color, width=wdt)
        circ(16.8, 14, 1.4, True)
    elif kind == "chart":
        line([(4, 4), (4, 20), (21, 20)])
        for (x, y) in [(7, 13), (12, 9.5), (17, 6)]:
            d.rectangle([cx + (x - 12) / 12 * s, cy + (y - 12) / 12 * s,
                         cx + (x + 3 - 12) / 12 * s, cy + (20 - 12) / 12 * s], fill=color)
    elif kind == "lock":
        rr(d, [cx - s * 0.55, cy - s * 0.1, cx + s * 0.55, cy + s * 0.75], int(s * 0.2), outline=color, width=wdt)
        d.arc([cx - s * 0.35, cy - s * 0.75, cx + s * 0.35, cy + s * 0.15], 180, 360, fill=color, width=wdt)
        circ(12, 15.5, 1.7, True)
    elif kind == "percent":
        line([(18.5, 5), (5.5, 19)]); circ(7.5, 7.5, 2.6); circ(16.5, 16.5, 2.6)
    elif kind == "spark":
        line([(12, 3), (13.8, 9.2), (20, 11), (13.8, 12.8), (12, 19), (10.2, 12.8), (4, 11), (10.2, 9.2), (12, 3)])
    elif kind == "check":
        line([(4.5, 12.5), (9.5, 17.5), (19.5, 6.5)])
    elif kind == "chat":
        rr(d, [cx - s * 0.85, cy - s * 0.65, cx + s * 0.85, cy + s * 0.35], int(s * 0.25), outline=color, width=wdt)
        line([(8, 16), (8, 20.5), (12.5, 16)])
    elif kind == "star":
        pts = []
        for i in range(10):
            ang = -math.pi / 2 + i * math.pi / 5
            r = s * (0.95 if i % 2 == 0 else 0.42)
            pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
        d.line(pts + [pts[0]], fill=color, width=wdt, joint="curve")
    elif kind == "plus":
        line([(12, 5), (12, 19)]); line([(5, 12), (19, 12)])
    elif kind == "bell":
        line([(6, 16.5), (6, 11), (12, 4.5), (18, 11), (18, 16.5), (6, 16.5)])
        line([(4, 19), (20, 19)])

def base(active):
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.text((54, 40), "12:30", font=font(36, True), fill=WHITE)
    d.text((W - 54, 40), "5G  ▰▰▰", font=font(32), fill=MUTED, anchor="ra")
    # plywajaca pigulka nawigacji
    pill = [48, H - 216, W - 48, H - 42]
    rr(d, pill, 87, fill=(18, 18, 27), outline=STROKE, width=2)
    slot = (pill[2] - pill[0] - 48) / 5
    ind = [pill[0] + 24 + slot * active, pill[1] + 24,
           pill[0] + 24 + slot * (active + 1), pill[3] - 24]
    paste_rounded(img, [int(v) for v in ind], 62, (58, 44, 7), (36, 27, 4), outline=GOLD_D)
    d = ImageDraw.Draw(img)
    kinds = ["home", "calc", "box", "pen", "dots"]
    for i, label in enumerate(NAV):
        cx = pill[0] + 24 + slot * (i + 0.5)
        col = GOLD_L if i == active else MUTED
        draw_icon(d, kinds[i], cx, pill[1] + 66, 34, col)
        d.text((cx, pill[3] - 44), label, font=font(27, i == active),
               fill=WHITE if i == active else MUTED, anchor="mm")
    return img, d

def header(d, title, subtitle=None, eyebrow="Z Y S K F L I P"):
    d.text((54, 118), eyebrow, font=font(27, True), fill=GOLD)
    d.text((54, 158), title, font=font(76, True), fill=WHITE)
    y = 258
    if subtitle:
        # zawijanie reczne co ~52 znaki
        words, lines, cur = subtitle.split(), [], ""
        for w_ in words:
            if len(cur) + len(w_) > 52:
                lines.append(cur); cur = w_
            else:
                cur = (cur + " " + w_).strip()
        if cur:
            lines.append(cur)
        for ln in lines:
            d.text((54, y), ln, font=font(36), fill=MUTED)
            y += 48
        y += 18
    return y

def card(img, box, radius=64, fill=SURFACE, outline=STROKE):
    rr(ImageDraw.Draw(img), box, radius, fill=fill, outline=outline, width=2)
    return ImageDraw.Draw(img)

def chip(d, x, y, text, color):
    f = font(29, True)
    w = d.textlength(text, font=f) + 44
    fill = tuple(int(color[i] * 0.16 + SURFACE[i] * 0.84) for i in range(3))
    rr(d, [x, y, x + w, y + 52], 26, fill=fill, outline=color, width=2)
    d.text((x + w / 2, y + 27), text, font=f, fill=color, anchor="mm")
    return x + w + 16

def gold_btn(img, box, text, icon=None):
    paste_rounded(img, box, 48, GOLD_L, (201, 146, 14))
    d = ImageDraw.Draw(img)
    f = font(40 if len(text) < 34 else 34, True)
    tw = d.textlength(text, font=f)
    cx = (box[0] + box[2]) / 2
    if icon:
        draw_icon(d, icon, cx - tw / 2 - 34, (box[1] + box[3]) / 2, 26, INK)
        d.text((cx + 26, (box[1] + box[3]) / 2), text, font=f, fill=INK, anchor="mm")
    else:
        d.text((cx, (box[1] + box[3]) / 2), text, font=f, fill=INK, anchor="mm")
    return d

def field(d, box, label, value, value_color=WHITE):
    d.text((box[0] + 6, box[1]), label, font=font(31, True), fill=MUTED)
    rr(d, [box[0], box[1] + 46, box[2], box[1] + 46 + 104], 42,
       fill=SURFACE2, outline=STROKE, width=2)
    d.text((box[0] + 36, box[1] + 98), value, font=font(40), fill=value_color, anchor="lm")
    return box[1] + 46 + 104

def save(img, name):
    img.save(os.path.join(SHOTS, name))
    img.save(os.path.join(GH_SHOTS, name))
    img.save(os.path.join(PLAY_SHOTS, name))
    print(name)

# ------------------------------------------------------------ 1 Pulpit
img, d = base(0)
y = header(d, "Cześć, sprzedawco",
           "Twój zysk, terminy wysyłki i zalegające ogłoszenia w jednym miejscu.")
paste_rounded(img, [54, y, W - 54, y + 560], 68, HERO1, HERO2, outline=GOLD_D)
d = ImageDraw.Draw(img)
d.text((102, y + 44), "Z Y S K   W   T Y M   M I E S I Ą C U", font=font(28, True), fill=GOLD)
chip(d, W - 330, y + 34, "0 zł prowizji", GREEN)
d.text((102, y + 96), "412,50 zł", font=font(104, True), fill=GOLD_L)
d.text((102, y + 228), "Zysk zrealizowany łącznie: 986,00 zł", font=font(34), fill=MUTED)
# mini wykres slupkowy
vals = [("wrz 26", 180), ("paź 26", 260), ("lis 26", 320), ("gru 26", 412)]
slot = (W - 108 - 96) / 4
for i, (lab, v) in enumerate(vals):
    cx = 102 + slot * (i + 0.5)
    bh = v / 412 * 170
    paste_rounded(img, [int(cx - 52), int(y + 500 - bh), int(cx + 52), y + 500],
                  16, GOLD_L, GOLD_D)
    d = ImageDraw.Draw(img)
    d.text((cx, y + 482 - bh), f"{v},00", font=font(27, True), fill=WHITE, anchor="mm")
    d.text((cx, y + 528), lab, font=font(27), fill=MUTED, anchor="mm")
y += 560 + 34
tiles = [("WYSTAWIONE", "12", "tag", GOLD), ("DO WYSYŁKI", "2", "truck", AMBER),
         ("ZAINWESTOWANE", "640,00 zł", "wallet", BLUE),
         ("PRZEWIDYWANY ZYSK", "735,00 zł", "chart", GREEN)]
for i, (lab, val, kind, col) in enumerate(tiles):
    x0 = 54 + (i % 2) * ((W - 108 - 28) / 2 + 28)
    y0 = y + (i // 2) * 268
    x1 = x0 + (W - 108 - 28) / 2
    d = card(img, [x0, y0, x1, y0 + 240], 58)
    wrap = tuple(int(col[j] * 0.16 + SURFACE[j] * 0.84) for j in range(3))
    rr(d, [x0 + 36, y0 + 32, x0 + 128, y0 + 124], 32, fill=wrap)
    draw_icon(d, kind, x0 + 82, y0 + 78, 34, col)
    d.text((x0 + 36, y0 + 146), val, font=font(48, True),
           fill=AMBER if lab == "DO WYSYŁKI" else (GREEN if "ZYSK" in lab else WHITE))
    d.text((x0 + 36, y0 + 206), lab, font=font(26, True), fill=MUTED)
y += 2 * 268 + 10
rr(d, [54, y, 66, y + 46], 6, fill=GOLD)
d.text((92, y + 2), "Szybkie akcje", font=font(42, True), fill=WHITE)
y += 78
for i, (lab, kind) in enumerate([("Policz zysk", "calc"), ("Oceń ofertę", "percent")]):
    x0 = 54 + i * ((W - 108 - 28) / 2 + 28)
    x1 = x0 + (W - 108 - 28) / 2
    d = card(img, [x0, y, x1, y + 104], 40, fill=SURFACE2)
    draw_icon(d, kind, x0 + 62, y + 52, 28, GOLD)
    d.text((x0 + 108, y + 52), lab, font=font(36, True), fill=WHITE, anchor="lm")
save(img, "1-pulpit.png")

# ------------------------------------------------------------ 2 Kalkulator
img, d = base(1)
y = header(d, "Kalkulator zysku",
           "Sprzedający na Vinted płaci 0 zł prowizji. Kupujący płaci opłatę Vinted i wysyłkę.")
d = card(img, [54, y, W - 54, y + 470], 64)
d.text((102, y + 40), "Ceny", font=font(42, True), fill=WHITE)
d.text((102, y + 112), "Cena sprzedaży: 69,00 zł", font=font(34, True), fill=GOLD_L)
rr(d, [102, y + 176, W - 102, y + 190], 7, fill=SURFACE2)
rr(d, [102, y + 176, 102 + (W - 204) * 0.14, y + 190], 7, fill=GOLD)
d.ellipse([102 + (W - 204) * 0.14 - 26, y + 157, 102 + (W - 204) * 0.14 + 26, y + 209], fill=GOLD_L)
yy = field(d, [102, y + 232, W - 102, 0], "Cena sprzedaży / wystawienia (zł)", "69")
y += 470 + 34
paste_rounded(img, [54, y, W - 54, y + 560], 68, (36, 27, 4), SURFACE, outline=GOLD_D)
d = ImageDraw.Draw(img)
d.text((102, y + 44), "Z Y S K   N A   C Z Y S T O", font=font(28, True), fill=GOLD)
chip(d, W - 320, y + 34, "Dobry flip", GREEN)
d.text((102, y + 96), "38,00 zł", font=font(96, True), fill=GREEN)
lines = [("Dostajesz z Vinted (100% ceny)", "69,00 zł"),
         ("Cena zakupu", "-25,00 zł"), ("Koszty własne", "-6,00 zł"),
         ("Marża (zysk / cena)", "55,1%"), ("ROI (zysk / zakup)", "152%")]
ly = y + 240
for lab, val in lines:
    d.text((102, ly), lab, font=font(36), fill=MUTED)
    d.text((W - 102, ly), val, font=font(38), fill=WHITE, anchor="ra")
    ly += 62
save(img, "2-kalkulator.png")

# ------------------------------------------------------------ 3 Rzeczy
img, d = base(2)
y = header(d, "Rzeczy", "Twój magazyn sprzedaży na Vinted (3)")
rr(d, [54, y, W - 54, y + 104], 42, fill=SURFACE2, outline=STROKE, width=2)
d.text((90, y + 52), "Szukaj po nazwie lub marce…", font=font(37),
       fill=(110, 106, 130), anchor="lm")
y += 136
x = 54
for lab, active in [("Wszystkie", True), ("Do przygotowania", False), ("Wystawione", False)]:
    f = font(33, True)
    w = d.textlength(lab, font=f) + 64
    if active:
        paste_rounded(img, [int(x), y, int(x + w), y + 88], 42, GOLD_L, (201, 146, 14))
        d = ImageDraw.Draw(img)
        d.text((x + w / 2, y + 45), lab, font=f, fill=INK, anchor="mm")
    else:
        rr(d, [x, y, x + w, y + 88], 42, fill=SURFACE2, outline=STROKE, width=2)
        d.text((x + w / 2, y + 45), lab, font=f, fill=WHITE, anchor="mm")
    x += w + 20
y += 122
d = gold_btn(img, [54, y, W - 54, y + 112], "Dodaj rzecz", "plus")
y += 146
items = [
    ("Adidas Sneakersy", "65,01 zł", GREEN,
     [("Sprzedane – do wysyłki", AMBER), ("rozmiar 42", MUTED), ("PRZYKŁAD", VIOLET)],
     "Sprzedano za 135,00 zł • koszty 69,99 zł",
     "Zostało 4 dni na nadanie (do 18.12.2026)", AMBER, 0.25),
    ("Reserved Kurtka jeansowa", "41,00 zł", GREEN,
     [("Wystawione", GOLD_L), ("rozmiar M", MUTED), ("PRZYKŁAD", VIOLET)],
     "Cena wystawienia 69,00 zł • koszty 28,00 zł",
     "Wystawione 18 dni — obniżka lub Podbicie?", AMBER, 0.6),
    ("H&M Sukienka letnia", "43,00 zł", GREEN,
     [("Do przygotowania", VIOLET), ("rozmiar S", MUTED), ("PRZYKŁAD", VIOLET)],
     "Cena wystawienia 45,00 zł • koszty 2,00 zł", None, None, None),
]
for title, profit, pcol, chips, price, warn, wcol, frac in items:
    hgt = 330 if warn else 262
    d = card(img, [54, y, W - 54, y + hgt], 58)
    d.text((102, y + 38), title, font=font(38, True), fill=WHITE)
    d.text((W - 102, y + 38), profit, font=font(38, True), fill=pcol, anchor="ra")
    cx = 102
    for lab, col in chips:
        cx = chip(d, cx, y + 102, lab, col)
    d.text((102, y + 182), price, font=font(29), fill=MUTED)
    if warn:
        draw_icon(d, "truck", 126, y + 252, 26, wcol)
        d.text((166, y + 252), warn, font=font(33, True), fill=wcol, anchor="lm")
        rr(d, [102, y + 292, W - 102, y + 306], 7, fill=SURFACE2)
        rr(d, [102, y + 292, 102 + (W - 204) * frac, y + 306], 7, fill=wcol)
    y += hgt + 32
save(img, "3-rzeczy.png")

# ------------------------------------------------------------ 4 Generator
img, d = base(3)
y = header(d, "Generator ogłoszenia",
           "Wypełnij pola — dostaniesz tytuł i opis gotowe do wklejenia na Vinted.")
d = card(img, [54, y, W - 54, y + 620], 64)
d.text((102, y + 40), "Dane rzeczy", font=font(42, True), fill=WHITE)
yy = field(d, [102, y + 104, W - 102, 0], "Marka", "Zara")
yy = field(d, [102, yy + 26, W - 102, 0], "Nazwa / model *", "Sukienka midi w kwiaty")
yy = field(d, [102, yy + 26, 102 + (W - 204 - 28) / 2, 0], "Rozmiar", "M")
field(d, [102 + (W - 204 - 28) / 2 + 28, yy - 150, W - 102, 0], "Kolor", "zielony")
y += 620 + 34
d = gold_btn(img, [54, y, W - 54, y + 112], "Generuj ogłoszenie", "spark")
y += 146
paste_rounded(img, [54, y, W - 54, y + 430], 68, (36, 27, 4), SURFACE, outline=GOLD_D)
d = ImageDraw.Draw(img)
d.text((102, y + 40), "Tytuł ogłoszenia", font=font(42, True), fill=WHITE)
d.text((102, y + 116), "Zara Sukienka midi w kwiaty – rozmiar M", font=font(36), fill=WHITE)
chip(d, 102, y + 176, "39 zn.", MUTED)
rr(d, [102, y + 258, W - 102, y + 392], 42, fill=SURFACE2, outline=STROKE, width=2)
d.text((138, y + 288), "Opis standard (312 znaków)", font=font(33, True), fill=GOLD_L)
d.text((138, y + 338), "• Marka: Zara   • Rozmiar: M   • Stan: Bardzo dobry",
       font=font(31), fill=WHITE)
save(img, "4-generator.png")

# ------------------------------------------------------------ 5 Statystyki
img, d = base(4)
y = header(d, "Statystyki szczegółowe")
tiles = [("ZYSK ZREALIZOWANY", "986,00 zł", "wallet", GREEN),
         ("PRZEWIDYWANY ZYSK", "735,00 zł", "chart", GOLD),
         ("SPRZEDANE RZECZY", "24", "check", BLUE),
         ("ŚR. CZAS SPRZEDAŻY", "9,5 dni", None, VIOLET)]
for i, (lab, val, kind, col) in enumerate(tiles):
    x0 = 54 + (i % 2) * ((W - 108 - 28) / 2 + 28)
    y0 = y + (i // 2) * 268
    x1 = x0 + (W - 108 - 28) / 2
    d = card(img, [x0, y0, x1, y0 + 240], 58)
    wrap = tuple(int(col[j] * 0.16 + SURFACE[j] * 0.84) for j in range(3))
    rr(d, [x0 + 36, y0 + 32, x0 + 128, y0 + 124], 32, fill=wrap)
    if kind:
        draw_icon(d, kind, x0 + 82, y0 + 78, 34, col)
    else:
        d.ellipse([x0 + 48, y0 + 44, x0 + 116, y0 + 112], outline=col, width=6)
        d.line([(x0 + 82, y0 + 58), (x0 + 82, y0 + 78), (x0 + 98, y0 + 88)], fill=col, width=6)
    d.text((x0 + 36, y0 + 146), val, font=font(46, True),
           fill=GREEN if "ZREALIZOWANY" in lab else WHITE)
    d.text((x0 + 36, y0 + 206), lab, font=font(25, True), fill=MUTED)
y += 2 * 268 + 16
rr(d, [54, y, 66, y + 46], 6, fill=GOLD)
d.text((92, y + 2), "Zysk wg miesiąca sprzedaży (zł)", font=font(40, True), fill=WHITE)
y += 80
d = card(img, [54, y, W - 54, y + 500], 64)
vals = [("wrz 26", 180), ("paź 26", 260), ("lis 26", 320), ("gru 26", 412)]
slot = (W - 108 - 96) / 4
for i, (lab, v) in enumerate(vals):
    cx = 102 + slot * (i + 0.5)
    bh = v / 412 * 330
    paste_rounded(img, [int(cx - 58), int(y + 420 - bh), int(cx + 58), y + 420],
                  18, GOLD_L, GOLD_D)
    d = ImageDraw.Draw(img)
    d.text((cx, y + 398 - bh), f"{v},00", font=font(30, True), fill=WHITE, anchor="mm")
    d.text((cx, y + 458), lab, font=font(29), fill=MUTED, anchor="mm")
y += 534
paste_rounded(img, [54, y, W - 54, y + 210], 64, (36, 27, 4), SURFACE, outline=GOLD_D)
d = ImageDraw.Draw(img)
draw_icon(d, "star", 128, y + 62, 30, GOLD_L)
d.text((176, y + 62), "Najlepszy flip", font=font(38, True), fill=GOLD_L, anchor="lm")
d.text((102, y + 122), "Adidas Sneakersy — 86,00 zł", font=font(40, True), fill=WHITE)
save(img, "5-statystyki.png")

# ------------------------------------------------------------ 6 Odblokowanie
img, d = base(4)
y = header(d, "Więcej")
paste_rounded(img, [54, y, W - 54, y + 640], 68, (36, 27, 4), SURFACE, outline=GOLD_D)
d = ImageDraw.Draw(img)
paste_rounded(img, [102, y + 44, 214, y + 156], 40, GOLD_L, (201, 146, 14))
d = ImageDraw.Draw(img)
draw_icon(d, "lock", 158, y + 100, 42, INK)
d.text((246, y + 52), "R O Z B U D O W A N E   D A N E", font=font(27, True), fill=GOLD)
d.text((246, y + 96), "Statystyki, negocjacje", font=font(42, True), fill=WHITE)
d.text((246, y + 150), "i eksport", font=font(42, True), fill=WHITE)
chip(d, W - 240, y + 44, "24 h", GOLD_L)
txt = ("Wykres zysku wg miesięcy, symulator negocjacji i obniżek, "
       "sugerowana cena, licznik roczny DAC7, eksport CSV i kopia zapasowa, "
       "generator premium i wszystkie szablony.")
words, lines, cur = txt.split(), [], ""
for w_ in words:
    if len(cur) + len(w_) > 47:
        lines.append(cur); cur = w_
    else:
        cur = (cur + " " + w_).strip()
lines.append(cur)
ly = y + 238
for ln in lines:
    d.text((102, ly), ln, font=font(36), fill=MUTED)
    ly += 50
d = gold_btn(img, [102, y + 470, W - 102, y + 582],
             "Obejrzyj reklamę i odblokuj na 24 godziny", "spark")
y += 640 + 40
d.text((54, y), "Jedna reklama z nagrodą odblokowuje wszystkie", font=font(34), fill=MUTED)
d.text((54, y + 48), "rozbudowane dane na 24 godziny. Klasyczne dane", font=font(34), fill=MUTED)
d.text((54, y + 96), "działają zawsze za darmo, a Twoje rzeczy nigdy", font=font(34), fill=MUTED)
d.text((54, y + 144), "nie znikają.", font=font(34), fill=MUTED)
y += 240
for title, sub, kind, col in [
        ("Ocena oferty", "Czy znalezioną ofertę opłaca się kupić?", "percent", GREEN),
        ("Szablony odpowiedzi", "Gotowe odpowiedzi do kupujących", "chat", BLUE)]:
    d = card(img, [54, y, W - 54, y + 150], 52)
    wrap = tuple(int(col[j] * 0.16 + SURFACE[j] * 0.84) for j in range(3))
    rr(d, [90, y + 30, 180, y + 120], 34, fill=wrap)
    draw_icon(d, kind, 135, y + 75, 34, col)
    d.text((216, y + 36), title, font=font(40, True), fill=WHITE)
    d.text((216, y + 92), sub, font=font(32), fill=MUTED)
    d.text((W - 110, y + 75), "›", font=font(56, True), fill=MUTED, anchor="mm")
    y += 182
save(img, "6-odblokowanie.png")

# ------------------------------------------------------------ naglowek README
icon = Image.open(os.path.join(SHOTS, "icon-512.png")).convert("RGB")
hdr = gradient(1280, 640, (10, 8, 4), (24, 20, 10))
hd = ImageDraw.Draw(hdr)
# zlote fale jak na ikonie
for i, alpha in enumerate([70, 45, 28]):
    overlay = Image.new("RGBA", (1280, 640), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    od.polygon([(0, 640), (1280, 300 + i * 90), (1280, 640)],
               fill=(184, 134, 11, alpha))
    hdr.paste(Image.alpha_composite(hdr.convert("RGBA"), overlay).convert("RGB"), (0, 0))
hd = ImageDraw.Draw(hdr)
icon_big = icon.resize((400, 400), Image.LANCZOS)
mask = Image.new("L", (400, 400), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, 399, 399], radius=88, fill=255)
hdr.paste(icon_big, (80, 120), mask)
hd.text((540, 150), "Zysk", font=font(104, True), fill=WHITE)
zw = hd.textlength("Zysk", font=font(104, True))
hd.text((540 + zw, 150), "Flip", font=font(104, True), fill=GOLD)
hd.text((545, 300), "Pomocnik sprzedawcy Vinted", font=font(40, True), fill=GOLD_L)
hd.text((545, 372), "Kalkulator zysku • ocena oferty • magazyn",
        font=font(29), fill=MUTED)
hd.text((545, 424), "Klasyczne dane za darmo. Rozbudowane po reklamie",
        font=font(29), fill=GREEN)
hd.text((545, 492), "Aplikacja nieoficjalna, niepowiązana z Vinted.",
        font=font(28), fill=MUTED)
hdr.save(os.path.join(SHOTS, "header-1280x640.png"))
hdr.save(os.path.join(ROOT, "github-package", "header-1280x640.png"))
# grafika promocyjna Play 1024x500 (ta sama kompozycja)
hdr.resize((1024, 500), Image.LANCZOS).save(
    os.path.join(ROOT, "play-package", "feature-graphic-1024x500.png"))
print("header-1280x640.png + feature-graphic")
