#!/usr/bin/env python3
"""Décline le logo officiel KBS pour KBS DAMES (redimensionnement et détourage, sans redessin) et
synthétise les sons originaux de l'application.

Usage : python3 -I make_assets.py LOGO_ORIGINAL.png RACINE_DU_PROJET_DAMES
"""
import importlib.util
import math
import os
import struct
import sys
import wave

import numpy as np
from PIL import Image, ImageDraw

SRC, ROOT = sys.argv[1], sys.argv[2]
RES = os.path.join(ROOT, "app/src/main/res")
BRAND = os.path.join(ROOT, "brand")
BLACK = (5, 5, 5, 255)

# Les fonctions de détourage et de synthèse sont celles de KBS WORDS (même logo, même marque).
words = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../tools/make_assets.py")
code = open(words, encoding="utf-8").read().replace("\nicons()\nsounds()\nprint(\"ok\")", "")
kbs = {}
saved_argv = sys.argv
sys.argv = [words, SRC, ROOT]
exec(compile(code, words, "exec"), kbs)
sys.argv = saved_argv


def save(img, *path):
    p = os.path.join(*path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def medallion(mono, size, scale, background):
    """Le monogramme posé sur un pion vu de dessus : ce qui distingue l'icône de KBS DAMES."""
    s = size * 4
    canvas = Image.new("RGBA", (s, s), background)
    d = ImageDraw.Draw(canvas)
    c = s / 2
    r = s * scale / 2

    def disc(radius, color):
        d.ellipse((c - radius, c - radius, c + radius, c + radius), fill=color)

    disc(r, (125, 96, 24, 255))
    disc(r * 0.975, (233, 196, 84, 255))
    disc(r * 0.90, (58, 45, 12, 255))
    disc(r * 0.865, (212, 175, 55, 255))
    disc(r * 0.815, (10, 10, 11, 255))
    canvas = canvas.resize((size, size), Image.LANCZOS)
    inner = kbs["fit"](mono, size, scale * 0.66, (0, 0, 0, 0))
    canvas.alpha_composite(inner)
    return canvas


def icons():
    original = Image.open(SRC)
    os.makedirs(BRAND, exist_ok=True)
    with open(SRC, "rb") as f, open(os.path.join(BRAND, "logo_KBS_original.png"), "wb") as out:
        out.write(f.read())  # copie octet pour octet
    full = original.convert("RGB")
    full.thumbnail((1200, 1200), Image.LANCZOS)
    save(full, RES, "drawable-nodpi", "kbs_logo_full.png")
    mono = kbs["monogram"](original)
    big = mono.copy()
    big.thumbnail((900, 900), Image.LANCZOS)
    save(big, RES, "drawable-nodpi", "kbs_monogram.png")
    save(medallion(mono, 1024, 0.88, BLACK).convert("RGB"), BRAND, "icone_1024.png")
    save(medallion(mono, 512, 0.88, BLACK).convert("RGB"), BRAND, "icone_play_store_512.png")
    for name, dp in (("mdpi", 1), ("hdpi", 1.5), ("xhdpi", 2), ("xxhdpi", 3), ("xxxhdpi", 4)):
        fg = medallion(mono, int(108 * dp), 0.62, (0, 0, 0, 0))
        save(fg, RES, f"mipmap-{name}", "ic_launcher_foreground.png")
        flat = kbs["fit"](mono, int(108 * dp), 0.56, (0, 0, 0, 0))
        silhouette = Image.new("RGBA", flat.size, (255, 255, 255, 0))
        silhouette.putalpha(flat.getchannel("A"))
        save(silhouette, RES, f"mipmap-{name}", "ic_launcher_monochrome.png")
        legacy = medallion(mono, int(48 * dp), 0.94, BLACK)
        save(legacy, RES, f"mipmap-{name}", "ic_launcher.png")
        circle = Image.new("L", legacy.size, 0)
        ImageDraw.Draw(circle).ellipse((0, 0, legacy.width - 1, legacy.height - 1), fill=255)
        rounded = legacy.copy()
        rounded.putalpha(circle)
        save(rounded, RES, f"mipmap-{name}", "ic_launcher_round.png")


def sounds():
    tone, noise, mix = kbs["tone"], kbs["noise"], kbs["mix"]
    n = lambda semis: 392.0 * 2 ** (semis / 12)  # Sol4 : plus grave que KBS WORDS
    stone = ((1, 1.0), (1.51, 0.55), (2.93, 0.3), (4.7, 0.12))
    bowl = ((1, 1.0), (2.76, 0.4), (5.4, 0.15), (8.9, 0.05))

    def clack(freq, vol=0.7):
        return mix((0, tone(freq, 0.12, 48, vol, stone)), (0, noise(0.025, 190, vol * 0.45, 4200)))

    bank = {
        "select": mix((0, tone(1180, 0.05, 90, 0.35, stone))),
        "move": clack(240),
        "capture": mix((0, clack(300)), (0.085, clack(205))),
        "promote": mix(*[(i * 0.09, tone(n(s), 0.8, 4.5, 0.4, bowl)) for i, s in enumerate((0, 7, 12, 19))]),
        "invalid": mix((0, tone(150, 0.14, 18, 0.55, stone))),
        "win": mix(*[(s, tone(n(p), 1.2, 3, 0.35, bowl)) for s, p in
                     ((0, 0), (0.18, 7), (0.36, 12), (0.6, 16), (0.6, 19), (0.6, 24))]),
        "lose": mix(*[(i * 0.24, tone(n(s), 0.9, 4, 0.4, bowl)) for i, s in enumerate((0, -4, -7, -12))]),
        "trophy": mix(*[(i * 0.08, tone(n(s), 1.3, 2.8, 0.32, bowl)) for i, s in enumerate((12, 19, 24, 31, 36))]),
    }
    raw = os.path.join(RES, "raw")
    os.makedirs(raw, exist_ok=True)
    for name, data in bank.items():
        pcm = (np.clip(data, -1, 1) * 32767).astype(np.int16)
        with wave.open(os.path.join(raw, f"snd_{name}.wav"), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(kbs["RATE"])
            w.writeframes(struct.pack("<%dh" % len(pcm), *pcm.tolist()))


icons()
sounds()
print("ok")
