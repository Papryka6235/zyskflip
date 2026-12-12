#!/usr/bin/env python3
"""Grafiki ZyskFlip: ikona 512, naglowek README 1280x640, zrzuty 1080x1920.
Zrzuty wiernie odzwierciedlaja prawdziwy UI (kolory, teksty, uklad aplikacji)."""
from PIL import Image, ImageDraw, ImageFont
import os

OUT = os.path.join(os.path.dirname(__file__), "..", "github-package")
SHOTS = os.path.join(OUT, "screenshots")
os.makedirs(SHOTS, exist_ok=True)

BG = (10, 25, 48); SURFACE = (18, 41, 77); SURFACE2 = (24, 51, 94)
WHITE = (255, 255, 255); MUTED = (169, 188, 214)
GREEN = (34, 197, 94); GREEN_D = (21, 128, 61)
GOLD = (245, 179, 1); GOLD_L = (255, 211, 77); RED = (248, 113, 113)
LINE = (36, 64, 110)

F = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def font(size, bold=False):
    return ImageFont.truetype(FB if bold else F, size)

def rr(d, box, radius, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)

def draw_icon(size):
    img = Image.new("RGB", (size, size), BG)
    d = ImageDraw.Draw(img)
    s = size / 132.0
    ox, oy = 12 * s, 16 * s
    d.polygon([(0, 92*s), (132*s, 44*s), (132*s, 132*s), (0, 132*s)], fill=SURFACE)
    cx, cy = 54*s+ox, 20*s+oy
    d.ellipse([cx-21*s, cy-21*s, cx+21*s, cy+21*s], fill=GOLD)
    d.ellipse([cx-15*s, cy-15*s, cx+15*s, cy+15*s], fill=GOLD_L)
    d.line([(46*s+ox, 14*s+oy), (62*s+ox, 14*s+oy), (47*s+ox, 27*s+oy), (62*s+ox, 27*s+oy)],
           fill=BG, width=max(2, int(4.5*s)), joint="curve")
    pts = [(22*s+ox, 86*s+oy), (42*s+ox, 70*s+oy), (56*s+ox, 77*s+oy), (84*s+ox, 54*s+oy)]
    d.line(pts, fill=GREEN, width=max(2, int(6*s)), joint="curve")
    d.polygon([(84*s+ox, 44*s+oy), (88*s+ox, 60*s+oy), (72*s+ox, 55*s+oy)], fill=GREEN)
    return img

draw_icon(512).save(os.path.join(OUT, "icon-512.png"))

# naglowek README 1280x640
img = Image.new("RGB", (1280, 640), BG)
d = ImageDraw.Draw(img)
d.polygon([(0, 470), (1280, 180), (1280, 640), (0, 640)], fill=SURFACE)
icon = draw_icon(360)
img.paste(icon, (90, 140))
d.text((510, 170), "ZyskFlip", font=font(110, True), fill=WHITE)
d.text((515, 300), "Pomocnik sprzedawcy Vinted", font=font(44, True), fill=GOLD)
d.text((515, 365), "Kalkulator zysku • magazyn rzeczy • generator ogłoszeń",
       font=font(32), fill=MUTED)
d.text((515, 420), "Klasyczne dane za darmo. Rozbudowane po reklamie z nagrodą.",
       font=font(32), fill=GREEN)
d.text((515, 500), "Aplikacja nieoficjalna, niepowiązana z Vinted.",
       font=font(26), fill=MUTED)
img.save(os.path.join(OUT, "header-1280x640.png"))

# ---------------------------------------------------------------- zrzuty
W, H = 1080, 1920
NAV = ["Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej"]

def base(active):
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    # pasek statusu
    d.text((48, 36), "12:30", font=font(34, True), fill=WHITE)
    d.text((W-210, 36), "5G  ▰▰▰", font=font(32), fill=MUTED)
    # dolna nawigacja
    d.rectangle([0, H-170, W, H], fill=(13, 33, 66))
    icons = ["⌂", "▦", "▦", "✎", "☰"]
    icons[1] = "▦"
    for i, label in enumerate(NAV):
        cx = W * (i + 0.5) / 5
        col = GOLD if i == active else MUTED
        tcol = WHITE if i == active else MUTED
        d.text((cx, H-128), icons[i], font=font(46, i == active), fill=col, anchor="mm")
        d.text((cx, H-58), label, font=font(30, i == active), fill=tcol, anchor="mm")
    return img, d

def header(d, title, subtitle=None):
    d.text((48, 120), title, font=font(72, True), fill=WHITE)
    y = 215
    if subtitle:
        # zawijanie podtytulu
        words, line = subtitle.split(), ""
        for w in words:
            if d.textlength(line + " " + w, font=font(36)) > W - 110 and line:
                d.text((48, y), line, font=font(36), fill=MUTED); y += 48; line = w
            else:
                line = (line + " " + w).strip()
        if line:
            d.text((48, y), line, font=font(36), fill=MUTED); y += 48
    return y + 26

def card(d, y, h):
    rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
    return y + h + 32

def stat(d, x, y, w, label, value, color=WHITE):
    rr(d, [x, y, x+w, y+170], 44, fill=SURFACE, outline=LINE, width=2)
    d.text((x+36, y+30), label, font=font(30, True), fill=MUTED)
    d.text((x+36, y+80), value, font=font(54, True), fill=color)

def button(d, y, text, primary=True):
    rr(d, [48, y, W-48, y+118], 38, fill=GREEN_D if primary else SURFACE2,
       outline=None if primary else LINE, width=2)
    d.text((W//2, y+59), text, font=font(40), fill=WHITE, anchor="mm")
    return y + 118 + 28

def item_card(d, y, title, profit, meta, price_line, warn=None, warn_color=GOLD):
    h = 250 if warn else 205
    rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
    d.text((92, y+34), title, font=font(42, True), fill=WHITE)
    d.text((W-92, y+34), profit, font=font(42, True),
           fill=GREEN if not profit.startswith("-") else RED, anchor="ra")
    d.text((92, y+96), meta, font=font(34), fill=MUTED)
    d.text((92, y+146), price_line, font=font(34), fill=MUTED)
    if warn:
        d.text((92, y+196), warn, font=font(36, True), fill=warn_color)
    return y + h + 32

# 1. Pulpit
img, d = base(0)
y = header(d, "ZyskFlip", "Pomocnik sprzedawcy Vinted • aplikacja nieoficjalna")
half = (W - 96 - 24) // 2
stat(d, 48, y, half, "ZYSK W TYM MIESIĄCU", "412,50 zł", GREEN)
stat(d, 48+half+24, y, half, "ZYSK ZREALIZOWANY", "1 284,00 zł", GREEN); y += 202
stat(d, 48, y, half, "WYSTAWIONE", "14")
stat(d, 48+half+24, y, half, "DO WYSYŁKI", "2", GOLD); y += 202
stat(d, 48, y, half, "ZAINWESTOWANE", "386,00 zł")
stat(d, 48+half+24, y, half, "PRZEWIDYWANY ZYSK", "740,50 zł", GREEN); y += 230
d.text((48, y), "Do wysyłki — pilnuj terminu", font=font(46, True), fill=GOLD); y += 76
y = item_card(d, y, "Adidas Sneakersy", "65,01 zł",
              "Sprzedane – do wysyłki • rozmiar 42 • Dobry",
              "Sprzedano za 135,00 zł • koszty 69,99 zł",
              "! Zostało 4 dni na nadanie (do 18.12.2026)")
d.text((48, y), "Szybkie akcje", font=font(46, True), fill=GOLD); y += 76
y = button(d, y, "Policz zysk ze sprzedaży")
y = button(d, y, "+ Dodaj rzecz", primary=False)
img.save(os.path.join(SHOTS, "1-pulpit.png"))

# 2. Kalkulator
img, d = base(1)
y = header(d, "Kalkulator zysku",
           "Sprzedający na Vinted płaci 0 zł prowizji. Kupujący płaci opłatę Vinted i wysyłkę.")
def field(d, y, label, value):
    d.text((48, y), label, font=font(34, True), fill=MUTED); y += 52
    rr(d, [48, y, W-48, y+104], 32, fill=SURFACE2, outline=LINE, width=2)
    d.text((84, y+52), value, font=font(42), fill=WHITE, anchor="lm")
    return y + 104 + 26
y = field(d, y, "Cena zakupu (zł)", "25")
y = field(d, y, "Cena sprzedaży / wystawienia (zł)", "69")
h = 560
rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
d.text((92, y+36), "Zysk na czysto", font=font(34, True), fill=MUTED)
d.text((92, y+88), "40,50 zł", font=font(88, True), fill=GREEN)
d.text((92, y+200), "Dobry flip", font=font(42, True), fill=GOLD)
rows = [("Dostajesz z Vinted (100% ceny)", "69,00 zł"),
        ("Cena zakupu", "-25,00 zł"), ("Koszty własne", "-3,50 zł"),
        ("Marża (zysk / cena)", "58,7%"), ("ROI (zysk / zakup)", "162%")]
ry = y + 276
for lab, val in rows:
    d.text((92, ry), lab, font=font(36), fill=MUTED)
    d.text((W-92, ry), val, font=font(38), fill=WHITE, anchor="ra")
    ry += 56
y += h + 32
rr(d, [48, y, W-48, y+300], 44, fill=SURFACE, outline=LINE, width=2)
d.text((92, y+34), "Negocjacje, obniżki i sugerowana cena", font=font(40, True), fill=WHITE)
d.text((92, y+104), "Rozbudowane dane odblokowujesz jedną", font=font(36), fill=MUTED)
d.text((92, y+154), "reklamą z nagrodą na 24 godziny.", font=font(36), fill=MUTED)
rr(d, [92, y+210, W-92, y+210+0], 1, fill=SURFACE)
img.save(os.path.join(SHOTS, "2-kalkulator.png"))

# 3. Rzeczy
img, d = base(2)
y = header(d, "Rzeczy", "Twój magazyn sprzedaży na Vinted (17)")
rr(d, [48, y, W-48, y+104], 32, fill=SURFACE2, outline=LINE, width=2)
d.text((84, y+52), "Szukaj po nazwie lub marce…", font=font(38), fill=(110, 132, 166), anchor="lm")
y += 130
chips = ["Wszystkie", "Wystawione", "Sprzedane – do wysyłki"]
cx = 48
for i, c in enumerate(chips):
    wch = int(d.textlength(c, font=font(34))) + 56
    rr(d, [cx, y, cx+wch, y+84], 42, fill=GREEN_D if i == 0 else SURFACE2,
       outline=None if i == 0 else LINE, width=2)
    d.text((cx+wch//2, y+42), c, font=font(34), fill=WHITE, anchor="mm")
    cx += wch + 20
    if cx > W - 200:
        break
y += 116
y = button(d, y, "+ Dodaj rzecz")
y = item_card(d, y, "Reserved Kurtka jeansowa", "40,50 zł",
              "Wystawione • rozmiar M • Bardzo dobry",
              "Cena wystawienia 69,00 zł • koszty 28,50 zł",
              "Wystawione 18 dni — rozważ obniżkę lub Podbicie")
y = item_card(d, y, "Adidas Sneakersy", "65,01 zł",
              "Sprzedane – do wysyłki • rozmiar 42 • Dobry",
              "Sprzedano za 135,00 zł • koszty 69,99 zł",
              "! Zostało 4 dni na nadanie (do 18.12.2026)")
y = item_card(d, y, "H&M Sukienka letnia", "43,00 zł",
              "Do przygotowania • rozmiar S • Nowy bez metki",
              "Cena wystawienia 45,00 zł • koszty 2,00 zł")
img.save(os.path.join(SHOTS, "3-rzeczy.png"))

# 4. Generator + odblokowanie
img, d = base(3)
y = header(d, "Generator ogłoszenia",
           "Tytuł i opis gotowe do wklejenia na Vinted.")
y = field(d, y, "Marka", "Zara")
y = field(d, y, "Nazwa / model *", "Sukienka midi w kwiaty")
y = button(d, y, "Generuj ogłoszenie")
h = 640
rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
d.text((92, y+36), "Tytuł ogłoszenia", font=font(44, True), fill=WHITE)
d.text((92, y+110), "• Zara Sukienka midi w kwiaty – rozmiar M", font=font(36), fill=WHITE)
d.text((92, y+190), "Opis standard (486 znaków)", font=font(40, True), fill=GOLD)
lines = ["Zara Sukienka midi w kwiaty – rozmiar M", "",
         "• Marka: Zara", "• Rozmiar: M", "• Stan: Bardzo dobry",
         "• Kolor: zielony", "• Materiał / skład: 100% wiskoza", "",
         "Bez wad — stan zgodny z opisem i zdjęciami."]
ly = y + 260
for ln in lines:
    d.text((92, ly), ln, font=font(34), fill=WHITE); ly += 46
y += h + 32
rr(d, [48, y, W-48, y+240], 44, fill=SURFACE, outline=LINE, width=2)
d.text((92, y+34), "Rozbudowane dane", font=font(42, True), fill=WHITE)
d.text((92, y+104), "Statystyki szczegółowe, symulator negocjacji,", font=font(36), fill=MUTED)
d.text((92, y+154), "eksport CSV — jedna reklama, 24 h dostępu.", font=font(36), fill=MUTED)
img.save(os.path.join(SHOTS, "4-generator.png"))

print("grafiki OK:", sorted(os.listdir(OUT)), sorted(os.listdir(SHOTS)))

# 5. Statystyki z wykresem (rozbudowane dane, dane przykladowe)
img, d = base(4)
y = header(d, "Statystyki szczegółowe")
rr(d, [48, y, W-48, y+110], 44, fill=(18, 53, 36), outline=GREEN_D, width=2)
d.text((92, y+55), "✓ Rozbudowane dane aktywne jeszcze 18 h 30 min",
       font=font(36, True), fill=GREEN, anchor="lm")
y += 142
stat(d, 48, y, half, "ZYSK ZREALIZOWANY", "1 284,00 zł", GREEN)
stat(d, 48+half+24, y, half, "PRZEWIDYWANY ZYSK", "740,50 zł", GREEN); y += 202
stat(d, 48, y, half, "SPRZEDANE RZECZY", "37")
stat(d, 48+half+24, y, half, "ŚR. CZAS SPRZEDAŻY", "9,5 dni"); y += 230
d.text((48, y), "Zysk wg miesiąca sprzedaży (zł)", font=font(44, True), fill=GOLD); y += 84
h = 520
rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
months = [("lip 26", 180), ("sie 26", 240), ("wrz 26", 205),
          ("paź 26", 320), ("lis 26", 286), ("gru 26", 412)]
maxv = max(v for _, v in months)
slot = (W - 96 - 80) / len(months)
for i, (lab, val) in enumerate(months):
    cx = 48 + 40 + slot * (i + 0.5)
    bh = (h - 170) * val / maxv
    rr(d, [cx - slot*0.28, y + h - 90 - bh, cx + slot*0.28, y + h - 90], 14, fill=GREEN)
    d.text((cx, y + h - 110 - bh), str(val), font=font(32, True), fill=WHITE, anchor="mm")
    d.text((cx, y + h - 48), lab, font=font(30), fill=MUTED, anchor="mm")
y += h + 32
d.text((48, y), "Dane przykładowe", font=font(30), fill=MUTED)
img.save(os.path.join(SHOTS, "5-statystyki.png"))

# 6. Ekran odblokowania rozbudowanych danych
img, d = base(1)
y = header(d, "Rozbudowane dane")
h = 760
rr(d, [48, y, W-48, y+h], 44, fill=SURFACE, outline=LINE, width=2)
d.text((92, y+44), "Negocjacje, obniżki i sugerowana cena",
       font=font(42, True), fill=WHITE)
lines = ["Symulator negocjacji (-10/-20/-30%), cena",
         "wystawienia z zapasem, cena minimalna dla",
         "docelowego zysku i sugerowana cena z ceny",
         "sklepowej.", "",
         "Przykład: oferta -20% przy cenie 69 zł to",
         "55,20 zł — zobaczysz od razu, ile zarobisz."]
ly = y + 130
for ln in lines:
    d.text((92, ly), ln, font=font(37), fill=MUTED); ly += 54
rr(d, [92, y+h-250, W-92, y+h-132], 38, fill=GREEN_D)
d.text((W//2, y+h-191), "Obejrzyj reklamę i odblokuj", font=font(40), fill=WHITE, anchor="mm")
d.text((92, y+h-92), "rozbudowane dane na 24 godziny", font=font(36), fill=MUTED)
y += h + 40
d.text((48, y), "Jedna reklama z nagrodą odblokowuje wszystkie", font=font(36), fill=MUTED); y += 52
d.text((48, y), "rozbudowane dane na 24 godziny. Klasyczne dane", font=font(36), fill=MUTED); y += 52
d.text((48, y), "działają zawsze za darmo.", font=font(36), fill=MUTED)
img.save(os.path.join(SHOTS, "6-odblokowanie.png"))
print("zrzuty 5-6 OK")
