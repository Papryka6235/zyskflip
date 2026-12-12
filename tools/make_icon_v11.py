#!/usr/bin/env python3
"""Ikona ZyskFlip v1.1 z grafiki Antoniego (czarno-zlota metka + wozek).
Nie zmienia znaku ani napisu: tylko przycina zaokraglony kwadrat,
skaluje do ikon adaptacyjnych (bezpieczny margines) i rozmiarow Play/GitHub."""
from PIL import Image, ImageDraw
import os

ROOT = os.path.join(os.path.dirname(__file__), "..")
SRC = "/home/hatch/workspace/user/files/1000017486_0_7unk.png"
im = Image.open(SRC).convert("RGB")
# zaokraglony kwadrat w zrodle (1010x1010): ok. x 60..950, y 55..945
crop = im.crop((60, 55, 950, 945)).resize((1024, 1024), Image.LANCZOS)

os.makedirs(os.path.join(ROOT, "screenshots-v11"), exist_ok=True)
crop.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, "screenshots-v11", "icon-512.png"))
crop.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, "github-package", "icon-512.png"))
crop.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, "play-package", "icon-512.png"))

# ikona adaptacyjna: foreground 432x432, tresc 72% (bezpieczna strefa masek)
fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
inner = crop.resize((311, 311), Image.LANCZOS).convert("RGBA")
# zaokragl rogi tresci, zeby czarne rogi nie wystawaly poza maske
mask = Image.new("L", (311, 311), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, 310, 310], radius=62, fill=255)
inner.putalpha(mask)
fg.paste(inner, ((432 - 311) // 2, (432 - 311) // 2), inner)
d = os.path.join(ROOT, "app/src/main/res/drawable-xxxhdpi")
os.makedirs(d, exist_ok=True)
fg.save(os.path.join(d, "ic_launcher_foreground.png"))

# klasyczne ikony mipmap (urzadzenia bez ikon adaptacyjnych)
for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72), ("mipmap-xhdpi", 96),
                     ("mipmap-xxhdpi", 144), ("mipmap-xxxhdpi", 192)]:
    dd = os.path.join(ROOT, "app/src/main/res", folder)
    os.makedirs(dd, exist_ok=True)
    icon = crop.resize((size, size), Image.LANCZOS).convert("RGBA")
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1],
                                        radius=int(size * 0.20), fill=255)
    icon.putalpha(m)
    icon.save(os.path.join(dd, "ic_launcher.png"))
    # okragla wersja
    m2 = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m2).ellipse([0, 0, size - 1, size - 1], fill=255)
    icon2 = crop.resize((size, size), Image.LANCZOS).convert("RGBA")
    icon2.putalpha(m2)
    icon2.save(os.path.join(dd, "ic_launcher_round.png"))

# podglad: maski systemowe (kwadrat zaokraglony, kolo, squircle) na jasnym i ciemnym tle
prev = Image.new("RGB", (1200, 560), (245, 242, 238))
pd = ImageDraw.Draw(prev)
bg = Image.new("RGB", (432, 432), (5, 5, 8))
bg.paste(fg, (0, 0), fg)
for i, kind in enumerate(["rounded", "circle", "squircle"]):
    m = Image.new("L", (432, 432), 0)
    md = ImageDraw.Draw(m)
    if kind == "circle":
        md.ellipse([36, 36, 396, 396], fill=255)
    elif kind == "rounded":
        md.rounded_rectangle([36, 36, 396, 396], radius=90, fill=255)
    else:
        md.rounded_rectangle([36, 36, 396, 396], radius=150, fill=255)
    tile = bg.resize((360, 360), Image.LANCZOS)
    tile.putalpha(m.resize((360, 360), Image.LANCZOS))
    prev.paste(tile, (40 + i * 400, 60), tile)
    pd.text((40 + i * 400 + 120, 450), kind, fill=(60, 55, 45))
prev.save(os.path.join(ROOT, "screenshots-v11", "icon-preview.png"))
print("OK ikona v1.1")
