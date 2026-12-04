"""Draws the launcher icons (dark and light variants) into res/mipmap-*/. Run: python3 tools/make_icons.py"""
import os, math
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

def draw(size, light):
    S = size * 4  # supersample
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    top, bot = ((255, 255, 255), (236, 228, 255)) if light else ((139, 92, 246), (76, 29, 149))
    grad = Image.new("RGBA", (S, S))
    gd = ImageDraw.Draw(grad)
    for y in range(S):
        t = y / (S - 1)
        gd.line([(0, y), (S, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)) + (255,))
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([S * .04, S * .04, S * .96, S * .96], radius=S * .22, fill=255)
    im.paste(grad, (0, 0), mask)
    fg = (124, 77, 219, 255) if light else (255, 255, 255, 255)
    acc = (67, 201, 138, 255)
    # dish: a tilted bowl (ellipse arc filled), feed arm and LNB, stand
    cx, cy = S * .44, S * .52
    w, h = S * .50, S * .50
    bowl = Image.new("L", (S, S), 0)
    bd = ImageDraw.Draw(bowl)
    bd.pieslice([cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2], 100, 280, fill=255)
    bowl = bowl.rotate(-35, center=(cx, cy))
    im.paste(Image.new("RGBA", (S, S), fg), (0, 0), bowl)
    lw = int(S * .035)
    fx, fy = cx + S * .22, cy - S * .18
    d.line([(cx - S * .01, cy + S * .02), (fx, fy)], fill=fg, width=lw)
    d.ellipse([fx - S * .045, fy - S * .045, fx + S * .045, fy + S * .045], fill=acc)
    # signal waves
    for i, r in enumerate((.10, .17)):
        R = S * r
        d.arc([fx - R, fy - R, fx + R, fy + R], 290, 350, fill=acc, width=int(S * .025))
    d.line([(cx - S * .02, cy + S * .14), (cx - S * .08, cy + S * .30)], fill=fg, width=lw)
    d.line([(cx - S * .02, cy + S * .14), (cx + S * .06, cy + S * .30)], fill=fg, width=lw)
    d.rounded_rectangle([cx - S * .16, cy + S * .29, cx + S * .14, cy + S * .33], radius=S * .02, fill=fg)
    return im.resize((size, size), Image.LANCZOS)

for dens, px in SIZES.items():
    out = os.path.join(ROOT, "mipmap-" + dens)
    os.makedirs(out, exist_ok=True)
    draw(px, False).save(os.path.join(out, "ic_launcher.png"))
    draw(px, True).save(os.path.join(out, "ic_launcher_light.png"))
print("icons written to", os.path.normpath(ROOT))
