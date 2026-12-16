#!/usr/bin/env python3
"""Décline le logo officiel KBS (redimensionnement et détourage du fond, sans redessin)
et synthétise les sons originaux de l'application.

Usage : python3 -I make_assets.py LOGO_ORIGINAL.png RACINE_DU_PROJET
"""
import math
import os
import random
import struct
import sys
import wave

import numpy as np
from PIL import Image
from scipy import ndimage

SRC, ROOT = sys.argv[1], sys.argv[2]
RES = os.path.join(ROOT, "app/src/main/res")
BRAND = os.path.join(ROOT, "brand")
BLACK = (5, 5, 5)


def save(img, *path):
    p = os.path.join(*path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def monogram(original):
    """Alpha = pixels du fil doré ; les couleurs d'origine sont conservées telles quelles."""
    a = np.asarray(original.convert("RGB"), dtype=np.float32)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    warmth = np.minimum(r - b, (r + g) / 2 - b)
    core = warmth > 55
    core = ndimage.binary_closing(core, iterations=3)
    labels, n = ndimage.label(core)
    sizes = ndimage.sum(core, labels, range(1, n + 1))
    keep = np.isin(labels, 1 + np.flatnonzero(sizes > 4000))
    # Reboucher seulement les petits creux de la broderie (pas les contre-formes des lettres).
    holes, m = ndimage.label(~keep)
    hsizes = ndimage.sum(~keep, holes, range(1, m + 1))
    keep |= np.isin(holes, 1 + np.flatnonzero(hsizes < 1500))
    # Le liseré piqué autour du fil fait partie du logo : légère dilatation.
    edge = ndimage.binary_dilation(keep, iterations=5) & (np.maximum(r, g) > 45)
    mask = keep | edge
    alpha = ndimage.gaussian_filter(mask.astype(np.float32), 1.0)
    rgba = np.dstack([a, np.clip(alpha * 255, 0, 255)]).astype(np.uint8)
    out = Image.fromarray(rgba, "RGBA")
    return out.crop(out.getchannel("A").point(lambda v: 255 if v > 20 else 0).getbbox())


def fit(img, size, ratio, background):
    canvas = Image.new("RGBA", (size, size), background)
    scale = size * ratio / max(img.size)
    small = img.resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS)
    canvas.alpha_composite(small, ((size - small.width) // 2, (size - small.height) // 2))
    return canvas


def icons():
    original = Image.open(SRC)
    os.makedirs(BRAND, exist_ok=True)
    with open(SRC, "rb") as f, open(os.path.join(BRAND, "logo_KBS_original.png"), "wb") as out:
        out.write(f.read())  # copie octet pour octet
    full = original.convert("RGB")
    full.thumbnail((1200, 1200), Image.LANCZOS)
    save(full, RES, "drawable-nodpi", "kbs_logo_full.png")
    mono = monogram(original)
    big = mono.copy()
    big.thumbnail((900, 900), Image.LANCZOS)
    save(big, RES, "drawable-nodpi", "kbs_monogram.png")
    save(big, BRAND, "kbs_monogramme_transparent.png")
    save(fit(mono, 1024, 0.80, BLACK + (255,)).convert("RGB"), BRAND, "icone_1024.png")
    save(fit(mono, 512, 0.80, BLACK + (255,)).convert("RGB"), BRAND, "icone_play_store_512.png")
    # Icône adaptative (108 dp) : le monogramme reste dans la zone sûre de 66 dp.
    for name, dp in (("mdpi", 1), ("hdpi", 1.5), ("xhdpi", 2), ("xxhdpi", 3), ("xxxhdpi", 4)):
        fg = fit(mono, int(108 * dp), 0.58, (0, 0, 0, 0))
        save(fg, RES, f"mipmap-{name}", "ic_launcher_foreground.png")
        silhouette = Image.new("RGBA", fg.size, (255, 255, 255, 0))
        silhouette.putalpha(fg.getchannel("A"))
        save(silhouette, RES, f"mipmap-{name}", "ic_launcher_monochrome.png")
        legacy = fit(mono, int(48 * dp), 0.84, BLACK + (255,))
        save(legacy, RES, f"mipmap-{name}", "ic_launcher.png")
        circle = Image.new("L", legacy.size, 0)
        from PIL import ImageDraw
        ImageDraw.Draw(circle).ellipse((0, 0, legacy.width - 1, legacy.height - 1), fill=255)
        rounded = legacy.copy()
        rounded.putalpha(circle)
        save(rounded, RES, f"mipmap-{name}", "ic_launcher_round.png")


RATE = 22050


def tone(freq, dur, decay, vol=0.5, harmonics=((1, 1.0),), attack=0.004):
    t = np.arange(int(RATE * dur)) / RATE
    wave_ = sum(a * np.sin(2 * math.pi * freq * h * t) for h, a in harmonics)
    env = np.minimum(1, t / attack) * np.exp(-t * decay)
    return vol * wave_ * env / sum(a for _, a in harmonics)


def noise(dur, decay, vol, cutoff):
    random.seed(7)
    x = np.array([random.uniform(-1, 1) for _ in range(int(RATE * dur))])
    k = math.exp(-2 * math.pi * cutoff / RATE)
    y = np.zeros_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - k) * v + k * acc
        y[i] = acc
    t = np.arange(len(x)) / RATE
    return vol * y * np.exp(-t * decay) * 3


def mix(*parts):
    """parts : (début en secondes, signal)."""
    n = max(int(s * RATE) + len(x) for s, x in parts)
    out = np.zeros(n)
    for s, x in parts:
        i = int(s * RATE)
        out[i:i + len(x)] += x
    peak = np.max(np.abs(out))
    return out / peak * 0.85 if peak > 0.85 else out


BELL = ((1, 1.0), (2.01, 0.45), (3.0, 0.2), (4.2, 0.1))
WOOD = ((1, 1.0), (2.7, 0.35), (5.4, 0.12))


def sounds():
    n = lambda semis: 523.25 * 2 ** (semis / 12)  # Do5
    bank = {
        "tap": mix((0, tone(820, 0.07, 70, 0.5, WOOD)), (0, noise(0.03, 140, 0.25, 2500))),
        "place": mix((0, tone(330, 0.14, 38, 0.7, WOOD)), (0, noise(0.05, 90, 0.35, 1400))),
        "shuffle": mix(*[(i * 0.045, tone(500 + 90 * ((i * 3) % 5), 0.06, 80, 0.35, WOOD)) for i in range(6)]),
        "valid": mix((0, tone(n(0), 0.35, 9, 0.45, BELL)), (0.09, tone(n(7), 0.45, 8, 0.45, BELL))),
        "invalid": mix((0, tone(180, 0.16, 16, 0.6, WOOD)), (0.11, tone(140, 0.22, 14, 0.6, WOOD))),
        "special": mix(*[(i * 0.07, tone(n(s), 0.6, 6, 0.4, BELL)) for i, s in enumerate((0, 4, 7, 12, 16))]),
        "win": mix(*[(s, tone(n(p), 0.9, 4, 0.4, BELL)) for s, p in
                     ((0, 0), (0.14, 4), (0.28, 7), (0.42, 12), (0.62, 7), (0.62, 12), (0.62, 16))]),
        "lose": mix(*[(i * 0.2, tone(n(s), 0.7, 5, 0.4, BELL)) for i, s in enumerate((-2, -5, -9, -14))]),
        "trophy": mix(*[(i * 0.11, tone(n(s), 1.1, 3.2, 0.35, BELL)) for i, s in enumerate((7, 12, 16, 19, 24))]),
    }
    raw = os.path.join(RES, "raw")
    os.makedirs(raw, exist_ok=True)
    for name, data in bank.items():
        pcm = (np.clip(data, -1, 1) * 32767).astype(np.int16)
        with wave.open(os.path.join(raw, f"snd_{name}.wav"), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(struct.pack("<%dh" % len(pcm), *pcm.tolist()))


icons()
sounds()
print("ok")
