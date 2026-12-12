#!/usr/bin/env python3
"""Weryfikacja wysrodkowania ikon ZyskFlip v1.1.1.

Renderuje kazda ikone (te same sciezki siatki 24x24 i korekty srodka glifu
co IconView w MainActivity.kt) w chipie, mierzy srodek bounding boxa
pikseli wzgledem srodka chipa i zapisuje powiekszony podglad + pigulke
nawigacji. Supersampling 4x dla dokladnosci pomiaru.
"""
from PIL import Image, ImageDraw, ImageFont
import os

ROOT = os.path.join(os.path.dirname(__file__), "..")
OUT = os.path.join(ROOT, "screenshots-v111")
os.makedirs(OUT, exist_ok=True)

BG = (7, 7, 11); SURFACE = (21, 21, 31); STROKE = (43, 43, 61)
WHITE = (248, 244, 233); MUTED = (169, 165, 188)
GOLD = (233, 182, 63); GOLD_L = (247, 214, 124); GOLD_D = (184, 134, 11)
GREEN = (47, 214, 123)
F = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

# Srodki glifow - identyczne jak glyphCenter w MainActivity.kt
CENTER = {
    "chart": (12.5, 12), "chat": (12, 12.75), "lock": (12, 12.5),
    "truck": (12, 13.2), "tag": (12, 11.75), "spark": (12, 11),
    "bell": (12, 12.88), "star": (12, 11.9), "share": (11.75, 12),
    "search": (12.5, 12.5), "flame": (12, 11.5),
}

# Prymitywy: ("line", [pts]), ("circ", x, y, r, fill), ("rr", l,t,r,b,rad,fill)
ICONS = {
    "home": [("line", [(4,11),(12,4),(20,11)]), ("line", [(6.5,9.5),(6.5,20),(17.5,20),(17.5,9.5)]), ("rr",10,14.5,14,20,1,False)],
    "calc": [("rr",5.5,3,18.5,21,2.5,False), ("line",[(8.5,7),(15.5,7)])] +
            [("circ",9+c*3,11.5+r*3.2,0.9,True) for r in range(3) for c in range(3)],
    "box": [("line",[(4,8),(12,4),(20,8),(20,16),(12,20),(4,16),(4,8)]), ("line",[(4,8),(12,12),(20,8)]), ("line",[(12,12),(12,20)])],
    "pen": [("line",[(4,20),(5,15.5),(16.5,4),(20,7.5),(8.5,19),(4,20)]), ("line",[(14.5,6),(18,9.5)])],
    "dots": [("circ",5,12,1.6,True),("circ",12,12,1.6,True),("circ",19,12,1.6,True)],
    "chart": [("line",[(4,4),(4,20)]),("line",[(4,20),(21,20)]),("rr",7,13,10,20,0.8,True),("rr",12,9.5,15,20,0.8,True),("rr",17,6,20,20,0.8,True)],
    "chat": [("rr",3.5,5,20.5,16,3,False),("line",[(8,16),(8,20.5),(12.5,16)]),("line",[(7.5,9.5),(16.5,9.5)]),("line",[(7.5,12.8),(13.5,12.8)])],
    "lock": [("rr",5.5,10.5,18.5,20.5,2.5,False),("line",[(8.5,10.5),(8.5,7.5),(12,4.5),(15.5,7.5),(15.5,10.5)]),("circ",12,15.5,1.7,True)],
    "check": [("line",[(4.5,12.5),(9.5,17.5),(19.5,6.5)])],
    "truck": [("rr",2.5,6,14,16,1.5,False),("line",[(14,10),(18,10),(21.5,13.5),(21.5,16),(14,16)]),("circ",7,18.5,1.9,False),("circ",17.5,18.5,1.9,False)],
    "tag": [("line",[(4,4),(12.5,4),(20,11.5),(12,19.5),(4,11.5),(4,4)]),("circ",8.5,8.5,1.6,True)],
    "spark": [("line",[(12,3),(13.8,9.2),(20,11),(13.8,12.8),(12,19),(10.2,12.8),(4,11),(10.2,9.2),(12,3)]),("circ",18.5,18,1.3,True)],
    "shield": [("line",[(12,3.5),(19,6),(19,12),(12,20.5),(5,12),(5,6),(12,3.5)]),("line",[(9,11.8),(11.3,14),(15.2,9.8)])],
    "download": [("line",[(12,4),(12,15)]),("line",[(7,10.5),(12,15.5),(17,10.5)]),("line",[(5,20),(19,20)])],
    "trash": [("line",[(4.5,6.5),(19.5,6.5)]),("line",[(6.5,6.5),(7.5,20),(16.5,20),(17.5,6.5)]),("line",[(9.5,6.5),(10,4),(14,4),(14.5,6.5)])],
    "bell": [("line",[(6,16.5),(6,11),(12,4.5),(18,11),(18,16.5),(6,16.5)]),("line",[(4,19),(20,19)]),("circ",12,21,1.2,True)],
    "star": [("line",[(12,3.5),(14.6,9.3),(20.8,10),(16.2,14.2),(17.6,20.3),(12,17.2),(6.4,20.3),(7.8,14.2),(3.2,10),(9.4,9.3),(12,3.5)])],
    "copy": [("rr",8.5,8.5,20,20,2,False),("line",[(15.5,8.5),(15.5,6),(13.5,4),(6,4),(4,6),(4,15.5),(6,17.5),(8.5,17.5)])],
    "share": [("circ",6,12,2.4,False),("circ",17.5,5.5,2.4,False),("circ",17.5,18.5,2.4,False),("line",[(8.2,10.8),(15.3,6.7)]),("line",[(8.2,13.2),(15.3,17.3)])],
    "plus": [("line",[(12,5),(12,19)]),("line",[(5,12),(19,12)])],
    "search": [("circ",10.5,10.5,6,False),("line",[(15.2,15.2),(20.5,20.5)])],
    "wallet": [("rr",3.5,6,20.5,18,2.5,False),("line",[(3.5,9.5),(17,9.5)]),("circ",16.8,14,1.4,True)],
    "percent": [("line",[(18.5,5),(5.5,19)]),("circ",7.5,7.5,2.6,False),("circ",16.5,16.5,2.6,False)],
    "clock": [("circ",12,12,8.5,False),("line",[(12,7.5),(12,12),(15.5,14)])],
    "flame": [("line",[(12,3.5),(15.5,8),(17.5,11.5),(17.5,15),(14.8,19.5),(9.2,19.5),(6.5,15),(6.5,11.5),(9,8),(12,3.5)])],
}

def draw_icon(d, kind, cx, cy, size, color):
    """size = rozmiar widoku ikony px; siatka 24, korekta srodka glifu."""
    u = size / 24.0
    gx, gy = CENTER.get(kind, (12, 12))
    ox, oy = cx - 12 * u + (12 - gx) * u, cy - 12 * u + (12 - gy) * u
    wdt = max(1, round(1.9 * u))
    def P(x, y): return (ox + x * u, oy + y * u)
    for prim in ICONS[kind]:
        if prim[0] == "line":
            d.line([P(x, y) for x, y in prim[1]], fill=color, width=wdt, joint="curve")
            for x, y in (prim[1][0], prim[1][-1]):  # okragle zakonczenia
                X, Y = P(x, y); r = wdt / 2
                d.ellipse([X - r, Y - r, X + r, Y + r], fill=color)
        elif prim[0] == "circ":
            _, x, y, r, fill = prim
            X, Y, R = *P(x, y), r * u
            if fill:
                d.ellipse([X - R, Y - R, X + R, Y + R], fill=color)
            else:
                # Android centruje stroke na sciezce; PIL rysuje obrys do
                # wewnatrz boxa - powiekszamy box o polowe grubosci.
                e = R + wdt / 2
                d.ellipse([X - e, Y - e, X + e, Y + e], outline=color, width=wdt)
        elif prim[0] == "rr":
            _, l, t, r, b, rad, fill = prim
            box = [*P(l, t), *P(r, b)]
            if fill:
                d.rounded_rectangle(box, radius=rad * u, fill=color)
            else:
                e = wdt / 2
                box = [box[0] - e, box[1] - e, box[2] + e, box[3] + e]
                d.rounded_rectangle(box, radius=rad * u + e, outline=color, width=wdt)

SS = 4  # supersampling

def measure(kind):
    """Ikona 21dp w chipie 38dp (jak kafelki Pulpitu), skala 10px/dp."""
    chip, icon = 380 * SS, 210 * SS
    img = Image.new("L", (chip, chip), 0)
    d = ImageDraw.Draw(img)
    draw_icon(d, kind, chip / 2, chip / 2, icon, 255)
    bbox = img.point(lambda v: 255 if v > 40 else 0).getbbox()
    cx = (bbox[0] + bbox[2] - 1) / 2 / SS / 10  # dp od lewej krawedzi chipa
    cy = (bbox[1] + bbox[3] - 1) / 2 / SS / 10
    return cx - 19, cy - 19  # odchyłka od srodka chipa (19,19) w dp

print(f"{'ikona':10s} {'dx [dp]':>8s} {'dy [dp]':>8s}")
worst = 0
for kind in ICONS:
    dx, dy = measure(kind)
    worst = max(worst, abs(dx), abs(dy))
    print(f"{kind:10s} {dx:+8.2f} {dy:+8.2f}")
print(f"max |odchylka| = {worst:.2f} dp")

# --- podglad: siatka chipow z liniami srodka ---
kinds = list(ICONS)
cols, cell = 5, 300
rows = (len(kinds) + cols - 1) // cols
img = Image.new("RGB", (cols * cell, rows * cell + 70), BG)
d = ImageDraw.Draw(img)
d.text((30, 18), "ZyskFlip v1.1.1 - ikony wysrodkowane w chipach (linie = srodek)",
       font=ImageFont.truetype(FB, 30), fill=WHITE)
for i, kind in enumerate(kinds):
    x0, y0 = (i % cols) * cell, 70 + (i // cols) * cell
    chip = [x0 + 45, y0 + 30, x0 + cell - 45, y0 + cell - 75]
    d.rounded_rectangle(chip, radius=48, fill=(43, 35, 12), outline=GOLD_D, width=2)
    cx, cy = (chip[0] + chip[2]) / 2, (chip[1] + chip[3]) / 2
    d.line([(cx, chip[1] + 8), (cx, chip[3] - 8)], fill=(90, 80, 40), width=1)
    d.line([(chip[0] + 8, cy), (chip[2] - 8, cy)], fill=(90, 80, 40), width=1)
    draw_icon(d, kind, cx, cy, 118, GOLD_L)
    d.text((cx, y0 + cell - 42), kind, font=ImageFont.truetype(F, 26),
           fill=MUTED, anchor="mm")
img.save(os.path.join(OUT, "ikony-podglad.png"))

# --- podglad: pigulka nawigacji (geometria jak po poprawce) ---
W, H = 1080, 300
img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
pill = [48, 60, W - 48, 252]
d.rounded_rectangle(pill, radius=96, fill=(18, 18, 27), outline=STROKE, width=2)
# sloty: padding 8dp przy skali 2.7px/dp ~ 22px; wskaznik = slot
pad = 22
slot = (pill[2] - pill[0] - 2 * pad) / 5
labels = ["Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej"]
nav = ["home", "calc", "box", "pen", "dots"]
for active in (0,):
    ind = [pill[0] + pad + slot * active, pill[1] + 22,
           pill[0] + pad + slot * (active + 1), pill[3] - 22]
    d.rounded_rectangle(ind, radius=74, fill=(58, 44, 7), outline=GOLD_D, width=2)
for i, (kind, label) in enumerate(zip(nav, labels)):
    cx = pill[0] + pad + slot * (i + 0.5)
    draw_icon(d, kind, cx, pill[1] + 72, 70, GOLD_L if i == 0 else MUTED)
    d.text((cx, pill[3] - 48), label, font=ImageFont.truetype(FB if i == 0 else F, 30),
           fill=WHITE if i == 0 else MUTED, anchor="mm")
    d.line([(cx, pill[1] + 10), (cx, pill[3] - 10)], fill=(60, 55, 80), width=1)
img.save(os.path.join(OUT, "nawigacja-podglad.png"))
print("zapisano:", os.path.join(OUT, "ikony-podglad.png"),
      os.path.join(OUT, "nawigacja-podglad.png"))
