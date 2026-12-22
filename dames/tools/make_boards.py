#!/usr/bin/env python3
"""Fabrique les plateaux et les pions de KBS DAMES : images originales, calculées par ce script
(bruit, veinages, fil du bois, reliefs éclairés). Aucune photo ni ressource extérieure.

Usage : python3 make_boards.py RACINE_DU_PROJET_DAMES [dossier_des_apercus]
"""
import math
import os
import sys

import cv2
import numpy as np
from PIL import Image

ROOT = sys.argv[1]
PREVIEW = sys.argv[2] if len(sys.argv) > 2 else None
ASSETS = os.path.join(ROOT, "app/src/main/assets")
MONOGRAM = os.path.join(ROOT, "app/src/main/res/drawable-nodpi/kbs_monogram.png")

SIZE = 1080
FRAME = 45  # même proportion que Board.kt : 45 / 1080

F32 = np.float32


def rgb(r, g, b):
    return np.array([r, g, b], F32)


GOLD = rgb(214, 174, 74)
GOLD_LIGHT = rgb(255, 232, 160)
GOLD_DARK = rgb(120, 88, 26)


# ---------------------------------------------------------------- bruits et matières

def vnoise(h, w, cy, cx, rng):
    """Bruit de valeurs lissé : environ cy x cx cellules sur l'image."""
    g = rng.random((cy + 3, cx + 3)).astype(F32)
    big = cv2.resize(g, (int(round(w * (cx + 3) / cx)), int(round(h * (cy + 3) / cy))), interpolation=cv2.INTER_CUBIC)
    return big[h // cy:h // cy + h, w // cx:w // cx + w]


def fbm(h, w, cells, octaves, rng, gain=0.5, sy=1.0, sx=1.0):
    total = np.zeros((h, w), F32)
    amp, norm = 1.0, 0.0
    for o in range(octaves):
        cy = max(1, min(h, int(cells * sy * 2 ** o)))
        cx = max(1, min(w, int(cells * sx * 2 ** o)))
        total += amp * vnoise(h, w, cy, cx, rng)
        norm += amp
        amp *= gain
    return total / norm


def stretch01(a, low=2, high=98):
    lo, hi = np.percentile(a, (low, high))
    return np.clip((a - lo) / max(hi - lo, 1e-6), 0, 1)


def warp(a, dx, dy):
    h, w = a.shape[:2]
    xx, yy = np.meshgrid(np.arange(w, dtype=F32), np.arange(h, dtype=F32))
    return cv2.remap(a, xx + dx, yy + dy, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)


def lerp(a, b, t):
    return a + (b - a) * t[..., None]


def solid(h, w, color):
    return np.broadcast_to(color, (h, w, 3)).copy()


def grain(h, w, rng, amount):
    return (vnoise(h, w, h // 2, w // 2, rng) - 0.5)[..., None] * amount


def veins(h, w, rng, cells, sharp, turbulence):
    n = fbm(h, w, cells, 5, rng, 0.55)
    dx = (fbm(h, w, cells * 2, 4, rng) - 0.5) * turbulence
    dy = (fbm(h, w, cells * 2, 4, rng) - 0.5) * turbulence
    ridge = 1 - np.abs(2 * warp(n, dx, dy) - 1)
    return np.clip(ridge, 0, 1) ** sharp


def marble(base, cloud, vein, strength=0.85, sharp=16, fine=0.45):
    def make(h, w, rng):
        img = lerp(solid(h, w, base), cloud, stretch01(fbm(h, w, 4, 5, rng)))
        big = veins(h, w, rng, 3, sharp, 90) * (0.35 + 0.65 * stretch01(fbm(h, w, 3, 3, rng)))
        img = lerp(img, vein, np.clip(big * strength, 0, 1))
        img = lerp(img, vein, np.clip(veins(h, w, rng, 7, sharp * 2, 45) * fine, 0, 1))
        return img + grain(h, w, rng, 7)
    return make


def wood(base, streak, deep, rings=13.0, contrast=1.0):
    def make(h, w, rng):
        xx, yy = np.meshgrid(np.arange(w, dtype=F32) / w, np.arange(h, dtype=F32) / h)
        bend = (fbm(h, w, 3, 3, rng, 0.5, sy=1.0, sx=0.5) - 0.5) * 0.55
        phase = (yy + bend) * rings * (h / 512.0)
        band = (0.5 + 0.5 * np.sin(2 * math.pi * phase)) ** 3
        fibre = stretch01(fbm(h, w, 1, 3, rng, 0.6, sy=h / 4, sx=5))
        fibre = warp(fibre, np.zeros((h, w), F32), (bend * h * 0.35).astype(F32))
        img = lerp(solid(h, w, base), streak, np.clip((fibre - 0.35) * 1.3 * contrast, 0, 1))
        img = lerp(img, deep, np.clip(band * 0.55 * contrast + (0.4 - fibre) * 0.5, 0, 1))
        pores = stretch01(vnoise(h, w, h // 2, w // 14, rng), 1, 99)
        pores = np.clip((pores - 0.74) * 4, 0, 1)
        img = lerp(img, deep * 0.6, pores * 0.45)
        figure = fbm(h, w, 5, 3, rng, sy=0.6, sx=2.4) - 0.5
        return img * (1 + figure[..., None] * 0.22) + grain(h, w, rng, 6)
    return make


def jade(dark, mid, pale):
    def make(h, w, rng):
        a = stretch01(fbm(h, w, 5, 6, rng, 0.6))
        dx = (fbm(h, w, 6, 4, rng) - 0.5) * 70
        dy = (fbm(h, w, 6, 4, rng) - 0.5) * 70
        a = warp(a, dx, dy)
        img = lerp(solid(h, w, dark), mid, a)
        img = lerp(img, pale, np.clip((stretch01(fbm(h, w, 7, 5, rng)) - 0.62) * 2.2, 0, 1) * 0.8)
        img = lerp(img, dark * 0.55, veins(h, w, rng, 5, 30, 60) * 0.55)
        img = lerp(img, pale, veins(h, w, rng, 4, 40, 60) * 0.35)
        return img + grain(h, w, rng, 6)
    return make


def lapis(h, w, rng):
    img = lerp(solid(h, w, rgb(10, 22, 70)), rgb(30, 68, 158), stretch01(fbm(h, w, 6, 6, rng, 0.62)))
    img = lerp(img, rgb(5, 9, 34), np.clip((stretch01(fbm(h, w, 5, 5, rng)) - 0.55) * 2, 0, 1))
    img = lerp(img, rgb(170, 190, 235), veins(h, w, rng, 4, 34, 80) * 0.4)
    seeds = (rng.random((h, w)) > 0.9985).astype(F32)
    cluster = np.clip((stretch01(fbm(h, w, 6, 4, rng)) - 0.45) * 3, 0, 1)
    flecks = np.clip(cv2.GaussianBlur(seeds * (0.35 + cluster), (0, 0), 1.1) * 9, 0, 1)
    img = lerp(img, rgb(244, 204, 100), flecks)
    return img + grain(h, w, rng, 9)


def velvet(color, depth=0.34):
    def make(h, w, rng):
        cloud = fbm(h, w, 5, 4, rng) - 0.5
        img = solid(h, w, color) * (1 + cloud[..., None] * depth)
        fuzz = vnoise(h, w, h // 3, w // 3, rng) - 0.5
        return img * (1 + fuzz[..., None] * 0.2) + grain(h, w, rng, 10)
    return make


def leather(color, size=9, relief=0.20):
    def make(h, w, rng):
        mask = np.full((h, w), 255, np.uint8)
        count = int(h * w / (size * size))
        mask[rng.integers(0, h, count), rng.integers(0, w, count)] = 0
        dist = cv2.distanceTransform(mask, cv2.DIST_L2, 3)
        height = np.sqrt(np.clip(dist / (size * 0.55), 0, 1))
        height = cv2.GaussianBlur(height, (0, 0), 0.9)
        light = -(cv2.Sobel(height, cv2.CV_32F, 1, 0) + cv2.Sobel(height, cv2.CV_32F, 0, 1)) / 4
        tone = fbm(h, w, 4, 4, rng) - 0.5
        img = solid(h, w, color) * (1 + (light * relief + tone * 0.18 - (1 - height) * 0.10)[..., None])
        return img + grain(h, w, rng, 6)
    return make


def metal(dark, mid, pale):
    """Métal brossé."""
    def make(h, w, rng):
        brush = stretch01(fbm(h, w, 1, 3, rng, 0.7, sy=h / 3, sx=3))
        sheen = stretch01(fbm(h, w, 3, 3, rng))
        img = lerp(solid(h, w, dark), mid, np.clip(sheen * 0.8 + brush * 0.45, 0, 1))
        img = lerp(img, pale, np.clip((sheen - 0.5) * 1.3 + (brush - 0.6) * 0.6, 0, 1))
        return img + grain(h, w, rng, 9)
    return make


def nacre(h, w, rng):
    img = lerp(solid(h, w, rgb(218, 218, 214)), rgb(244, 242, 236), stretch01(fbm(h, w, 5, 5, rng)))
    for tint, cells in ((rgb(236, 208, 222), 4), (rgb(198, 226, 232), 5), (rgb(240, 230, 196), 6)):
        a = stretch01(fbm(h, w, cells, 4, rng))
        dx = (fbm(h, w, 6, 3, rng) - 0.5) * 120
        a = warp(a, dx, dx[::-1].copy())
        img = lerp(img, tint, np.clip((a - 0.55) * 1.8, 0, 1) * 0.8)
    img = lerp(img, rgb(255, 255, 255), veins(h, w, rng, 6, 12, 80) * 0.45)
    return img + grain(h, w, rng, 5)


def obsidian(h, w, rng):
    img = lerp(solid(h, w, rgb(9, 8, 9)), rgb(38, 34, 33), stretch01(fbm(h, w, 4, 6, rng, 0.55)) ** 2)
    img = lerp(img, rgb(92, 82, 70), veins(h, w, rng, 3, 26, 110) * 0.30)
    img = lerp(img, rgb(176, 140, 70), veins(h, w, rng, 4, 60, 70) * 0.28)
    return img + grain(h, w, rng, 5)


# ---------------------------------------------------------------- cadre

def metal_fill(h, w, base=GOLD, pale=GOLD_LIGHT, dark=GOLD_DARK):
    xx, yy = np.meshgrid(np.arange(w, dtype=F32), np.arange(h, dtype=F32))
    t = 0.5 + 0.5 * np.sin((xx + yy) * 2 * math.pi / 330.0 + 0.7)
    img = lerp(solid(h, w, dark), base, np.clip(t * 1.7, 0, 1))
    return lerp(img, pale, np.clip((t - 0.62) * 2.6, 0, 1))


def lay(img, color, mask):
    """Pose une couleur (ou une image) là où le masque (0..255) le demande."""
    a = (mask.astype(F32) / 255.0)[..., None]
    return img * (1 - a) + color * a


def frame_distances():
    xx, yy = np.meshgrid(np.arange(SIZE, dtype=F32) + 0.5, np.arange(SIZE, dtype=F32) + 0.5)
    return np.minimum(np.minimum(xx, SIZE - xx), np.minimum(yy, SIZE - yy)), xx, yy


def frame_texture(maker, rng, directional):
    """Texture du cadre ; pour le bois, le fil suit chaque côté et les angles sont en onglet."""
    big = maker(SIZE, SIZE, rng)
    if not directional:
        return big
    turned = np.ascontiguousarray(np.rot90(big))
    _, xx, yy = frame_distances()
    sides = np.minimum(xx, SIZE - xx) < np.minimum(yy, SIZE - yy)
    return np.where(sides[..., None], turned, big)


def poly_mask(polys, scale=4):
    m = np.zeros((SIZE * scale, SIZE * scale), np.uint8)
    for p in polys:
        cv2.fillPoly(m, [np.round(np.array(p, F32) * scale).astype(np.int32)], 255)
    return cv2.resize(m, (SIZE, SIZE), interpolation=cv2.INTER_AREA)


def line_mask(inset, width, scale=4):
    m = np.zeros((SIZE * scale, SIZE * scale), np.uint8)
    a, b = int(inset * scale), int((SIZE - inset) * scale)
    cv2.rectangle(m, (a, a), (b, b), 255, max(1, int(width * scale)))
    return cv2.resize(m, (SIZE, SIZE), interpolation=cv2.INTER_AREA)


def star(cx, cy, outer, inner, points=8, turn=0.0):
    out = []
    for i in range(points * 2):
        r = outer if i % 2 == 0 else inner
        a = turn + math.pi * i / points
        out.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return out


def diamond(cx, cy, rx, ry):
    return [(cx - rx, cy), (cx, cy - ry), (cx + rx, cy), (cx, cy + ry)]


def build_frame(spec, rng):
    d, xx, yy = frame_distances()
    img = frame_texture(spec["frame"], rng, spec.get("directional", False))
    metal = spec.get("metal", (GOLD, GOLD_LIGHT, GOLD_DARK))
    gold = metal_fill(SIZE, SIZE, *metal)
    c = FRAME / 2.0

    # Moulure : relief calculé à partir de la distance au bord, éclairé en haut à gauche.
    t = np.clip(d / FRAME, 0, 1)
    height = np.where(t < 0.28, np.sin(t / 0.28 * math.pi / 2), 1.0)
    height = np.where(t > 0.80, np.cos((t - 0.80) / 0.20 * math.pi / 2), height).astype(F32) * 9
    height = cv2.GaussianBlur(height, (0, 0), 1.2)
    gx = cv2.Sobel(height, cv2.CV_32F, 1, 0) / 8
    gy = cv2.Sobel(height, cv2.CV_32F, 0, 1) / 8
    light = np.clip((gx * 0.62 + gy * 0.78), -1, 1)
    img = img * (1 + light[..., None] * 0.95) + np.clip(light, 0, 1)[..., None] * 38

    ornament = spec.get("ornament", "rosette")
    if ornament == "kita":
        # Frise géométrique originale : losanges et triangles entre deux filets.
        polys, accent = [], []
        step = (SIZE - 2 * FRAME) / 30.0
        for i in range(30):
            p = FRAME + step * (i + 0.5)
            for cx, cy, flat in ((p, c, True), (p, SIZE - c, True), (c, p, False), (SIZE - c, p, False)):
                rx, ry = (step * 0.36, FRAME * 0.22) if flat else (FRAME * 0.22, step * 0.36)
                (polys if i % 2 == 0 else accent).append(diamond(cx, cy, rx, ry))
        img = lay(img, gold, poly_mask(polys))
        img = lay(img, solid(SIZE, SIZE, rgb(176, 62, 34)), poly_mask(accent))
        img = lay(img, gold, line_mask(FRAME * 0.17, 2.2))
        img = lay(img, gold, line_mask(FRAME * 0.83, 2.2))
    else:
        img = lay(img, gold, line_mask(FRAME * 0.30, 2.6))
        img = lay(img, gold, line_mask(FRAME * 0.74, 1.4))

    corners = [(c, c), (SIZE - c, c), (c, SIZE - c), (SIZE - c, SIZE - c)]
    plates = [[(x - c * 0.86, y - c * 0.86), (x + c * 0.86, y - c * 0.86), (x + c * 0.86, y + c * 0.86),
               (x - c * 0.86, y + c * 0.86)] for x, y in corners]
    img = lay(img, gold, poly_mask(plates))
    img = lay(img, solid(SIZE, SIZE, rgb(16, 12, 6)), poly_mask([star(x, y, c * 0.72, c * 0.30) for x, y in corners]))
    img = lay(img, gold, poly_mask([star(x, y, c * 0.34, c * 0.16, turn=math.pi / 8) for x, y in corners]))
    if ornament == "rosette":
        mids = []
        for x, y, flat in ((SIZE / 2, c, True), (SIZE / 2, SIZE - c, True), (c, SIZE / 2, False),
                           (SIZE - c, SIZE / 2, False)):
            rx, ry = (FRAME * 0.95, FRAME * 0.26) if flat else (FRAME * 0.26, FRAME * 0.95)
            mids.append(diamond(x, y, rx, ry))
        img = lay(img, gold, poly_mask(mids))
    return img


def board(spec, n, seed):
    rng = np.random.default_rng(seed)
    img = build_frame(spec, rng)
    play = SIZE - 2 * FRAME
    edges = [FRAME + int(round(play * i / n)) for i in range(n + 1)]
    tex = {False: spec["light"](1024, 1024, rng), True: spec["dark"](1024, 1024, rng)}
    for r in range(n):
        for c in range(n):
            dark = (r + c) % 2 == 1
            y0, y1, x0, x1 = edges[r], edges[r + 1], edges[c], edges[c + 1]
            h, w = y1 - y0, x1 - x0
            side = max(h, w)
            oy = int(rng.integers(0, 1024 - side))
            ox = int(rng.integers(0, 1024 - side))
            crop = tex[dark][oy:oy + side, ox:ox + side]
            if rng.random() < 0.5:
                crop = crop[:, ::-1]
            # Marqueterie : le fil des cases claires est croisé avec celui des cases foncées.
            if spec.get("cross") and not dark:
                crop = np.rot90(crop)
            tile = crop[:h, :w].copy()
            # Arête de chaque case : lumière en haut à gauche, ombre en bas à droite.
            tile[:2, :] = tile[:2, :] * 0.82 + 255 * 0.18
            tile[:, :2] = tile[:, :2] * 0.87 + 255 * 0.13
            tile[-2:, :] *= 0.66
            tile[:, -2:] *= 0.72
            gy, gx = np.mgrid[0:h, 0:w].astype(F32)
            slope = (gx / w + gy / h) / 2
            tile *= (1.07 - 0.14 * slope)[..., None]
            img[y0:y1, x0:x1] = tile
    if spec.get("joint"):
        m = np.zeros((SIZE, SIZE), np.uint8)
        for e in edges[1:-1]:
            m[FRAME:SIZE - FRAME, e - 1:e + 1] = 150
            m[e - 1:e + 1, FRAME:SIZE - FRAME] = 150
        img = lay(img, metal_fill(SIZE, SIZE, *spec.get("metal", (GOLD, GOLD_LIGHT, GOLD_DARK))), m)
    metal = metal_fill(SIZE, SIZE, *spec.get("metal", (GOLD, GOLD_LIGHT, GOLD_DARK)))
    img = lay(img, metal, line_mask(FRAME - 1.5, 3.4))

    # Ombre portée du cadre sur le jeu, puis reflet de vernis.
    _, xx, yy = frame_distances()
    inside = (xx > FRAME) & (xx < SIZE - FRAME) & (yy > FRAME) & (yy < SIZE - FRAME)
    top_left = np.clip(1 - np.minimum(xx - FRAME, yy - FRAME) / 26.0, 0, 1) ** 2
    bottom_right = np.clip(1 - np.minimum(SIZE - FRAME - xx, SIZE - FRAME - yy) / 12.0, 0, 1) ** 2
    shade = np.where(inside, top_left * 0.45 + bottom_right * 0.18, 0).astype(F32)
    img = img * (1 - shade[..., None])
    gloss = np.exp(-(((xx + yy) - SIZE * 0.62) ** 2) / (2 * (SIZE * 0.24) ** 2))
    gloss += 0.45 * np.exp(-(((xx + yy) - SIZE * 1.32) ** 2) / (2 * (SIZE * 0.07) ** 2))
    img = img + (gloss * 17 * spec.get("gloss", 1.0))[..., None]
    r2 = ((xx - SIZE / 2) ** 2 + (yy - SIZE / 2) ** 2) / (SIZE / 2) ** 2
    img = img * (1.03 - 0.09 * r2)[..., None]
    return np.clip(img, 0, 255).astype(np.uint8)


SILVER = (rgb(176, 188, 204), rgb(248, 252, 255), rgb(84, 94, 112))

BOARDS = [
    ("OBSIDIENNE", dict(light=metal(rgb(186, 156, 96), rgb(226, 204, 150), rgb(250, 236, 196)), dark=obsidian,
                        frame=obsidian, joint=True)),
    ("MARBRE", dict(light=marble(rgb(232, 229, 222), rgb(250, 248, 244), rgb(138, 134, 130), 0.75, 14),
                    dark=marble(rgb(14, 14, 16), rgb(40, 39, 42), rgb(214, 210, 202), 0.7, 22, 0.3),
                    frame=marble(rgb(12, 11, 12), rgb(34, 30, 28), rgb(196, 156, 80), 0.85, 20))),
    ("EBENE", dict(light=wood(rgb(226, 190, 132), rgb(240, 212, 160), rgb(174, 128, 74), 9, 0.8),
                   dark=wood(rgb(44, 30, 22), rgb(70, 46, 30), rgb(12, 8, 6), 11),
                   frame=wood(rgb(84, 50, 28), rgb(122, 78, 42), rgb(36, 20, 10), 12),
                   directional=True, cross=True, gloss=1.2)),
    ("ACAJOU", dict(light=wood(rgb(216, 168, 100), rgb(236, 196, 128), rgb(160, 108, 56), 8, 0.7),
                    dark=wood(rgb(112, 36, 20), rgb(150, 56, 30), rgb(56, 14, 8), 10),
                    frame=wood(rgb(68, 20, 12), rgb(112, 40, 22), rgb(26, 8, 6), 13),
                    directional=True, gloss=1.35)),
    ("JADE", dict(light=marble(rgb(232, 224, 200), rgb(248, 242, 224), rgb(182, 166, 126), 0.55, 14),
                  dark=jade(rgb(6, 62, 46), rgb(28, 122, 88), rgb(128, 190, 148)),
                  frame=jade(rgb(4, 34, 26), rgb(14, 70, 50), rgb(70, 128, 98)), joint=True)),
    ("LAPIS", dict(light=nacre, dark=lapis, frame=lapis, joint=True)),
    ("RUBIS", dict(light=leather(rgb(232, 213, 176)), dark=velvet(rgb(128, 14, 30)),
                   frame=velvet(rgb(70, 6, 18), 0.5), joint=True, gloss=0.6)),
    ("HERITAGE", dict(light=leather(rgb(214, 156, 84), 11, 0.14), dark=wood(rgb(48, 27, 17), rgb(78, 44, 24), rgb(18, 9, 5), 9),
                      frame=wood(rgb(34, 20, 14), rgb(52, 30, 18), rgb(14, 8, 5), 10),
                      directional=True, ornament="kita")),
    ("DIAMANT", dict(light=metal(rgb(172, 190, 210), rgb(214, 228, 242), rgb(250, 253, 255)),
                     dark=marble(rgb(12, 24, 52), rgb(30, 56, 100), rgb(150, 196, 240), 0.55, 24, 0.3),
                     frame=marble(rgb(8, 14, 30), rgb(22, 36, 64), rgb(140, 170, 210), 0.5, 24),
                     metal=SILVER, joint=True, gloss=1.25)),
    ("TOURNOI", dict(light=wood(rgb(236, 220, 180), rgb(246, 232, 196), rgb(206, 182, 138), 8, 0.4),
                     dark=leather(rgb(34, 92, 60), 7, 0.10),
                     frame=leather(rgb(20, 44, 32), 9, 0.22), ornament="none", gloss=0.5)),
]


# ---------------------------------------------------------------- pions

SPRITE = 256
RADIUS = 104  # rayon du disque dans l'image ; Board.kt utilise la même valeur
SS = 4
CX, CY, DEPTH = 128, 122, 17

def light(albedo, side, inlay, spec, stone, ambient=0.34, diffuse=0.56, env=0.62, power=34, spec_gain=0.85):
    """Pion clair : métal poli, ivoire. Le motif est incrusté en plus foncé."""
    return dict(albedo=rgb(*albedo), ambient=ambient, diffuse=diffuse, env=env, spec=rgb(*spec), power=power,
                spec_gain=spec_gain, side=rgb(*side), inlay=rgb(*inlay), stone=rgb(*stone))


def dark(albedo, spec, accent, accent_spec, foot, stone, side=None, ambient=0.55, diffuse=0.85, env=0.75, power=58,
         spec_gain=0.80):
    """Pion foncé : laque ou pierre. Le motif et le liseré sont incrustés d'un métal clair [accent]."""
    shade_side = side or tuple(int(c * 0.55) for c in albedo)
    return dict(albedo=rgb(*albedo), ambient=ambient, diffuse=diffuse, env=env, spec=rgb(*spec), power=power,
                spec_gain=spec_gain, side=rgb(*shade_side), accent=rgb(*accent), accent_spec=rgb(*accent_spec),
                foot=rgb(*foot), stone=rgb(*stone))


GOLD_MAN = light((226, 178, 62), (148, 106, 28), (122, 86, 20), (255, 244, 202), (236, 118, 14))
IVORY_MAN = light((238, 228, 202), (176, 158, 122), (150, 126, 84), (255, 252, 240), (190, 40, 50),
                  ambient=0.46, diffuse=0.50, env=0.34, power=40, spec_gain=0.55)
SILVER_MAN = light((196, 204, 216), (112, 120, 134), (92, 102, 122), (255, 255, 255), (214, 60, 90),
                   ambient=0.34, diffuse=0.55, env=0.70, power=46, spec_gain=0.95)

BLACK_MAN = dark((30, 29, 33), (226, 228, 240), (226, 178, 62), (255, 244, 202), (196, 156, 66), (34, 40, 70),
                 side=(16, 15, 18))
EBONY_MAN = dark((30, 29, 33), (226, 228, 240), (200, 208, 222), (255, 255, 255), (150, 158, 172), (40, 60, 120),
                 side=(16, 15, 18))
SAPPHIRE_MAN = dark((26, 54, 136), (214, 226, 255), (206, 214, 228), (255, 255, 255), (150, 160, 180), (220, 230, 255))
RUBY_MAN = dark((136, 18, 38), (255, 214, 214), (226, 178, 62), (255, 244, 202), (196, 156, 66), (236, 150, 30))
EMERALD_MAN = dark((12, 96, 64), (210, 255, 235), (226, 178, 62), (255, 244, 202), (196, 156, 66), (244, 224, 130))
AMETHYST_MAN = dark((92, 38, 142), (238, 222, 255), (206, 214, 228), (255, 255, 255), (150, 160, 180), (240, 150, 205))

# Coloris : (identifiant, nom, description, pions du premier camp, pions du second camp).
# Le premier camp s'appelle « or » dans tout le code, le second « noir », quelle que soit sa couleur.
COLORWAYS = [
    ("OR_NOIR", "Or & Noir", "La signature KBS.", GOLD_MAN, BLACK_MAN),
    ("IVOIRE_EBENE", "Ivoire & Ébène", "Le duo classique, en blanc cassé et noir.", IVORY_MAN, EBONY_MAN),
    ("ARGENT_SAPHIR", "Argent & Saphir", "Métal argenté contre bleu royal.", SILVER_MAN, SAPPHIRE_MAN),
    ("IVOIRE_RUBIS", "Ivoire & Rubis", "Blanc cassé contre rouge profond.", IVORY_MAN, RUBY_MAN),
    ("OR_EMERAUDE", "Or & Émeraude", "Or poli contre vert de jade foncé.", GOLD_MAN, EMERALD_MAN),
    ("ARGENT_AMETHYSTE", "Argent & Améthyste", "Argent contre violet impérial.", SILVER_MAN, AMETHYST_MAN),
]
MATERIALS = {"or": COLORWAYS[0][3], "noir": COLORWAYS[0][4]}


def use_colorway(identifier):
    for name, _, _, first, second in COLORWAYS:
        if name == identifier:
            MATERIALS["or"], MATERIALS["noir"] = first, second
            return
    raise KeyError(identifier)


def ring(r, at, width):
    return np.clip(1 - np.abs(r - at) / width, 0, 1)


def smooth(x):
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def load_monogram(size):
    a = np.asarray(Image.open(MONOGRAM).convert("RGBA"))[..., 3]
    s = size / max(a.shape)
    a = cv2.resize(a, (int(a.shape[1] * s), int(a.shape[0] * s)), interpolation=cv2.INTER_AREA)
    return a.astype(F32) / 255


def centred(mask, size, cx, cy):
    out = np.zeros((size, size), F32)
    h, w = mask.shape
    y, x = int(cy - h / 2), int(cx - w / 2)
    out[y:y + h, x:x + w] = mask
    return out


def shape_mask(polys, size):
    m = np.zeros((size, size), np.uint8)
    for p in polys:
        cv2.fillPoly(m, [np.round(np.array(p, F32)).astype(np.int32)], 255, cv2.LINE_AA)
    return m.astype(F32) / 255


def crown_polys(cx, cy, w, h):
    body = [(cx - w, cy + h * 0.45), (cx - w * 1.08, cy - h * 0.75), (cx - w * 0.48, cy - h * 0.10),
            (cx, cy - h), (cx + w * 0.48, cy - h * 0.10), (cx + w * 1.08, cy - h * 0.75), (cx + w, cy + h * 0.45)]
    band = [(cx - w, cy + h * 0.62), (cx + w, cy + h * 0.62), (cx + w, cy + h), (cx - w, cy + h)]
    jewels = [star(px, py, h * 0.17, h * 0.17, 8) for px, py in
              ((cx - w * 1.08, cy - h * 0.86), (cx, cy - h * 1.14), (cx + w * 1.08, cy - h * 0.86))]
    return [body, band] + jewels


def laurel_polys(cx, cy, radius):
    leaves = []
    for side in (-1, 1):
        for i in range(8):
            a = math.pi / 2 + side * (0.28 + i * 0.335)
            x, y = cx + radius * math.cos(a), cy + radius * math.sin(a)
            tangent = a + side * math.pi / 2
            for tilt in (-0.5, 0.5):
                d = tangent + tilt
                length = radius * 0.30
                tip = (x + length * math.cos(d), y + length * math.sin(d))
                mid = (x + length * 0.5 * math.cos(d), y + length * 0.5 * math.sin(d))
                nx, ny = -math.sin(d) * length * 0.22, math.cos(d) * length * 0.22
                leaves.append([(x, y), (mid[0] + nx, mid[1] + ny), tip, (mid[0] - nx, mid[1] - ny)])
    return leaves


def face(style, side, king, cx, cy, size):
    """Relief (hauteur) et masque d'incrustation de la face supérieure."""
    R = RADIUS * SS
    yy, xx = np.mgrid[0:size, 0:size].astype(F32)
    dx, dy = xx - cx, yy - cy
    r = np.sqrt(dx * dx + dy * dy) / R
    a = np.arctan2(dy, dx)
    height = smooth((1.0 - r) / 0.09) * 9.0  # arête arrondie
    inlay = np.zeros((size, size), F32)
    gem = np.zeros((size, size), F32)
    rim_line = ring(r, 0.855, 0.020)
    if style == "CLASSIQUE":
        for at, amp, width in ((0.83, -3.5, 0.05), (0.70, 3.0, 0.07), (0.56, -3.0, 0.05), (0.42, 2.6, 0.07),
                               (0.27, -2.4, 0.05)):
            height += amp * smooth(ring(r, at, width))
        height += 3.0 * smooth((0.16 - r) / 0.10)
        rim_line = ring(r, 0.90, 0.018)
    else:
        height += 3.5 * smooth(ring(r, 0.89, 0.085)) - 3.2 * smooth(ring(r, 0.77, 0.055))
        height += 1.0 * smooth((0.72 - r) / 0.30)

    emblem = None
    if king:
        emblem = shape_mask(crown_polys(cx, cy + R * 0.03, R * 0.40, R * 0.34), size)
    elif style == "SCEAU":
        emblem = centred(load_monogram(int(R * 1.22)), size, cx, cy)
    elif style == "ETOILE":
        emblem = shape_mask([star(cx, cy, R * 0.60, R * 0.27, 8, -math.pi / 2)], size)
        height += 3.0 * smooth(1 - r / 0.60) * emblem * (0.6 + 0.4 * np.abs(np.cos(a * 4)))
    elif style == "LAURIER":
        emblem = shape_mask(laurel_polys(cx, cy, R * 0.47), size)
        emblem = np.maximum(emblem, shape_mask([star(cx, cy, R * 0.19, R * 0.08, 5, -math.pi / 2)], size))
    elif style == "JOYAU":
        gem = smooth((0.45 - r) / 0.012)
        facets = np.cos(((a + math.pi / 8) % (math.pi / 4)) - math.pi / 8)
        octagon = r * facets / math.cos(math.pi / 8)
        height += gem * np.where(octagon < 0.22, 15.0, 15.0 - (octagon - 0.22) * 58.0).astype(F32)
        inlay = np.maximum(inlay, smooth(ring(r, 0.49, 0.045) * 2))
        height += 3.0 * smooth(ring(r, 0.49, 0.06))
    if emblem is not None:
        relief = cv2.GaussianBlur(emblem, (0, 0), SS * 1.3)
        height += relief * (6.0 if not king else 7.0)
        inlay = np.maximum(inlay, emblem)
        if king:
            gem = gem * 0
    if style in ("SCEAU", "ETOILE", "LAURIER", "JOYAU", "CLASSIQUE") and side == "noir":
        inlay = np.maximum(inlay, smooth(rim_line * 2.2))
    elif side == "or":
        inlay = np.maximum(inlay, smooth(rim_line * 2.2) * 0.75)
    return r, a, height, inlay, gem


def shade(style, side, king, cx, cy, size):
    m = MATERIALS[side]
    r, a, height, inlay, gem = face(style, side, king, cx, cy, size)
    h = cv2.GaussianBlur(height, (0, 0), SS * 0.55) * SS
    gx = cv2.Sobel(h, cv2.CV_32F, 1, 0) / 8
    gy = cv2.Sobel(h, cv2.CV_32F, 0, 1) / 8
    nx, ny, nz = -gx * 0.75, -gy * 0.75, np.ones_like(gx)
    norm = np.sqrt(nx * nx + ny * ny + nz * nz)
    nx, ny, nz = nx / norm, ny / norm, nz / norm
    light = np.array([-0.45, -0.62, 0.64], F32)
    light /= np.linalg.norm(light)
    diffuse = np.clip(nx * light[0] + ny * light[1] + nz * light[2], 0, 1)
    half = light + np.array([0, 0, 1], F32)
    half /= np.linalg.norm(half)
    spec = np.clip(nx * half[0] + ny * half[1] + nz * half[2], 0, 1) ** m["power"]
    # Reflet d'environnement : ciel clair en haut, sol sombre en bas, une bande pour l'éclat du métal.
    rx, ry = 2 * nz * nx, 2 * nz * ny
    R = RADIUS * SS
    ux, uy = (np.arange(size, dtype=F32) - cx) / R, (np.arange(size, dtype=F32) - cy) / R
    sweep = ux[None, :] * 0.55 + uy[:, None] * 0.83
    env = 0.45 - 0.55 * ry - 0.22 * rx + 0.30 * np.exp(-((sweep + 0.45) / 0.30) ** 2) - 0.12 * sweep

    def lit(albedo, spec_color, gain):
        base = albedo * (m["ambient"] + m["diffuse"] * diffuse + m["env"] * (env - 0.35))[..., None]
        return base + spec_color * (spec * gain)[..., None]

    img = lit(solid(size, size, m["albedo"]), m["spec"], m["spec_gain"])
    if side == "noir":
        img += (np.clip(env - 0.35, 0, 1) * 46)[..., None] * rgb(0.85, 0.88, 1.0)
        gold_lit = m["accent"] * (0.45 + 0.6 * diffuse + 0.55 * (env - 0.35))[..., None]
        gold_lit = gold_lit + m["accent_spec"] * (spec * 0.8)[..., None]
        img = img + (gold_lit - img) * inlay[..., None]
    else:
        deep = lit(solid(size, size, m["inlay"]), m["spec"], 0.7)
        if king or style in ("ETOILE", "LAURIER"):
            img = img + (deep - img) * inlay[..., None]
        else:
            img = img + (deep - img) * (inlay * 0.72)[..., None]
        # Liseré sombre autour du motif, pour qu'il reste lisible en petit.
        soft = cv2.GaussianBlur(inlay, (0, 0), SS * 1.6)
        img = img * (1 - np.clip(soft - inlay, 0, 1)[..., None] * 0.45)
    if gem.max() > 0:
        stone = m["stone"]
        facet = np.floor((a + math.pi) / (math.pi / 4)).astype(np.int32)
        tones = np.array([1.25, 1.55, 1.05, 0.70, 0.55, 0.62, 0.85, 1.0], F32)[facet % 8]
        octa = r * np.cos(((a + math.pi / 8) % (math.pi / 4)) - math.pi / 8) / math.cos(math.pi / 8)
        tones = np.where(octa < 0.22, 1.1 - (a * 0 + (r * np.cos(a - 0.9))) * 1.4, tones)
        body = stone * tones[..., None]
        glint = np.exp(-(((np.arange(size)[None, :] - (cx - R * 0.12)) / (R * 0.07)) ** 2
                         + ((np.arange(size)[:, None] - (cy - R * 0.14)) / (R * 0.045)) ** 2))
        body = body + 255 * glint[..., None] * 0.9 + m["spec"] * (spec * 0.6)[..., None]
        img = img + (body - img) * gem[..., None]
    alpha = smooth((1.0 - r) * R / SS + 0.5)
    return np.clip(img, 0, 255), alpha


def over(canvas, color, alpha):
    a = alpha[..., None]
    out_a = a + canvas[..., 3:] * (1 - a)
    canvas[..., :3] = (color * a + canvas[..., :3] * canvas[..., 3:] * (1 - a)) / np.maximum(out_a, 1e-6)
    canvas[..., 3:] = out_a


def circle_mask(size, cx, cy, radius):
    yy, xx = np.ogrid[0:size, 0:size]
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    return np.clip(radius - d + 0.5, 0, 1).astype(F32)


def disc(canvas, style, side, king, cx, cy, depth):
    size = canvas.shape[0]
    R = RADIUS * SS
    m = MATERIALS[side]
    wall = np.zeros((size, size), F32)
    for step in range(0, int(depth) + 1, 3):
        wall = np.maximum(wall, circle_mask(size, cx, cy + step, R))
    u = np.clip((np.arange(size, dtype=F32) - cx) / R, -1, 1)
    tone = 0.85 + 0.55 * np.exp(-((u + 0.55) / 0.22) ** 2) - 0.45 * np.clip(u, 0, 1)
    ridges = 0.88 + 0.12 * np.cos(np.arcsin(u) * 90) if style == "CLASSIQUE" else np.ones(size, F32)
    color = m["side"][None, None, :] * (tone * ridges)[None, :, None]
    color = np.broadcast_to(color, (size, size, 3)).copy()
    over(canvas, color, wall)
    if side == "noir":
        foot = np.clip(circle_mask(size, cx, cy + depth, R) - circle_mask(size, cx, cy + depth - 2.2 * SS, R), 0, 1)
        over(canvas, solid(size, size, m["foot"]), foot)
    top, alpha = shade(style, side, king, cx, cy, size)
    over(canvas, top, alpha)


def piece(style, side, king):
    size = SPRITE * SS
    canvas = np.zeros((size, size, 4), F32)
    cx, cy, depth = CX * SS, CY * SS, DEPTH * SS
    shadow = circle_mask(size, cx + 9 * SS, cy + depth + 8 * SS, RADIUS * SS)
    shadow = cv2.GaussianBlur(shadow, (0, 0), 8 * SS) * 0.58
    over(canvas, solid(size, size, rgb(0, 0, 0)), shadow)
    if king:
        disc(canvas, style, side, False, cx, cy + 6 * SS, depth * 0.95)
        disc(canvas, style, side, True, cx, cy - 16 * SS, depth * 0.95)
    else:
        disc(canvas, style, side, False, cx, cy, depth)
    premult = canvas.copy()
    premult[..., :3] *= canvas[..., 3:]
    small = cv2.resize(premult, (SPRITE, SPRITE), interpolation=cv2.INTER_AREA)
    a = small[..., 3:]
    small[..., :3] = small[..., :3] / np.maximum(a, 1e-6)
    out = np.dstack([np.clip(small[..., :3], 0, 255), np.clip(a * 255, 0, 255)])
    return out.astype(np.uint8)


PIECES = ["SCEAU", "CLASSIQUE", "ETOILE", "LAURIER", "JOYAU"]


# ---------------------------------------------------------------- aperçus

def preview_board(img, n, sprites):
    out = Image.fromarray(img).convert("RGBA")
    cell = (SIZE - 2 * FRAME) / n
    rows = 4 if n == 10 else 3
    scale = cell * 0.84 / 2 / RADIUS
    for r in range(n):
        for c in range(n):
            if (r + c) % 2 == 0:
                continue
            side = "noir" if r < rows else ("or" if r >= n - rows else None)
            if side is None:
                continue
            king = (r, c) in ((0, 1), (n - 1, 0))
            sp = Image.fromarray(sprites[(side, king)], "RGBA")
            sp = sp.resize((int(SPRITE * scale), int(SPRITE * scale)), Image.LANCZOS)
            x = FRAME + (c + 0.5) * cell - CX * scale
            y = FRAME + (r + 0.5) * cell - (CY + DEPTH / 2) * scale
            out.alpha_composite(sp, (int(x), int(y)))
    return out.convert("RGB")


def main():
    only = os.environ.get("SEULEMENT", "").split(",") if os.environ.get("SEULEMENT") else None
    os.makedirs(os.path.join(ASSETS, "boards"), exist_ok=True)
    os.makedirs(os.path.join(ASSETS, "pieces"), exist_ok=True)
    sets = {}
    colorway_sets = {}
    for colorway, _, _, _, _ in COLORWAYS:
        use_colorway(colorway)
        for style in PIECES:
            sprites = {}
            for side in ("or", "noir"):
                for king in (False, True):
                    data = piece(style, side, king)
                    sprites[(side, king)] = data
                    # Le coloris d'origine garde les noms historiques des fichiers.
                    prefix = style.lower() if colorway == "OR_NOIR" else f"{style.lower()}_{colorway.lower()}"
                    name = f"{prefix}_{side}_{'dame' if king else 'pion'}.webp"
                    Image.fromarray(data, "RGBA").save(os.path.join(ASSETS, "pieces", name), "WEBP", quality=92,
                                                       method=6, alpha_quality=100)
            if colorway == "OR_NOIR":
                sets[style] = sprites
            if style == "SCEAU":
                colorway_sets[colorway] = sprites
        print("coloris", colorway, flush=True)
    use_colorway("OR_NOIR")
    for index, (name, spec) in enumerate(BOARDS):
        if only and name not in only:
            continue
        for n in (10, 8):
            img = board(spec, n, 1000 + index * 10 + n)
            Image.fromarray(img).save(os.path.join(ASSETS, "boards", f"{name.lower()}_{n}.webp"), "WEBP",
                                      quality=86, method=6)
            if PREVIEW and n == 10:
                os.makedirs(PREVIEW, exist_ok=True)
                preview_board(img, n, sets["SCEAU"]).save(os.path.join(PREVIEW, f"{name.lower()}.png"))
        print(name, flush=True)
    if PREVIEW:
        sheet = Image.new("RGB", (len(PIECES) * 4 * 200, 200), (90, 90, 96))
        x = 0
        for style in PIECES:
            for side in ("or", "noir"):
                for king in (False, True):
                    sp = Image.fromarray(sets[style][(side, king)], "RGBA").resize((200, 200), Image.LANCZOS)
                    sheet.paste(sp, (x, 0), sp)
                    x += 200
        sheet.save(os.path.join(PREVIEW, "pions.png"))
        sheet = Image.new("RGB", (len(COLORWAYS) * 2 * 200, 400), (90, 90, 96))
        for i, (colorway, _, _, _, _) in enumerate(COLORWAYS):
            for j, (side, king) in enumerate((("or", False), ("noir", False), ("or", True), ("noir", True))):
                sp = Image.fromarray(colorway_sets[colorway][(side, king)], "RGBA").resize((200, 200), Image.LANCZOS)
                sheet.paste(sp, ((i * 2 + j % 2) * 200, (j // 2) * 200), sp)
        sheet.save(os.path.join(PREVIEW, "coloris.png"))


if __name__ == "__main__":
    main()
