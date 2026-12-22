#!/usr/bin/env python3
"""Fabrique les plateaux et les tuiles de KBS WORDS : images originales, calculées par ce script avec
les matières et les moulures de KBS DAMES (dames/tools/make_boards.py). Aucune ressource extérieure.

Usage : python3 make_boards.py RACINE_DU_PROJET [dossier_des_apercus] [--all]
Sans --all, seules les tuiles dont l'image n'existe pas encore sont fabriquées ; les plateaux et les tuiles déjà
présents ne sont pas réécrits. Avec --all, tout est refait (le résultat est le même à chaque fois).
"""
import importlib.util
import os
import sys

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ARGS = [a for a in sys.argv[1:] if not a.startswith("--")]
EVERYTHING = "--all" in sys.argv
ROOT = ARGS[0]
PREVIEW = ARGS[1] if len(ARGS) > 1 else None
ASSETS = os.path.join(ROOT, "app/src/main/assets")

path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../dames/tools/make_boards.py")
spec_ = importlib.util.spec_from_file_location("kbs_matieres", path)
m = importlib.util.module_from_spec(spec_)
spec_.loader.exec_module(m)
rgb, F32 = m.rgb, m.F32

# Même répartition que engine/Board.kt.
PATTERN = [
    "T..d...T...d..T", ".D...t...t...D.", "..D...d.d...D..", "d..D...d...D..d", "....D.....D....",
    ".t...t...t...t.", "..d...d.d...d..", "T..d...S...d..T", "..d...d.d...d..", ".t...t...t...t.",
    "....D.....D....", "d..D...d...D..d", "..D...d.d...D..", ".D...t...t...D.", "T..d...T...d..T",
]
KEY = {".": "vide", "d": "DL", "t": "TL", "D": "DW", "T": "TW", "S": "DW"}
BOARD, CELL, GAP = 1500, 100, 4
FRAME = 24  # même proportion que ui/components/Board.kt : 24 / 1080

GOLD = (m.GOLD, m.GOLD_LIGHT, m.GOLD_DARK)
DIM_GOLD = (rgb(120, 98, 44), rgb(196, 166, 90), rgb(56, 44, 18))


def gap_metal(tones):
    return lambda h, w, rng: m.metal_fill(h, w, *tones)


BOARDS = [
    ("ENCRE", dict(
        vide=m.obsidian, DL=m.velvet(rgb(30, 76, 104)), TL=m.velvet(rgb(22, 98, 150)),
        DW=m.velvet(rgb(112, 40, 50)), TW=m.velvet(rgb(158, 42, 28)),
        gap=gap_metal(DIM_GOLD), frame=m.obsidian)),
    ("MARBRE", dict(
        vide=m.marble(rgb(232, 229, 222), rgb(250, 248, 244), rgb(146, 140, 134), 0.6, 14),
        DL=m.marble(rgb(86, 140, 170), rgb(110, 164, 192), rgb(226, 240, 248), 0.6, 18),
        TL=m.marble(rgb(30, 70, 130), rgb(46, 92, 156), rgb(190, 214, 248), 0.6, 20),
        DW=m.marble(rgb(182, 96, 104), rgb(204, 120, 124), rgb(252, 228, 224), 0.6, 18),
        TW=m.marble(rgb(140, 30, 34), rgb(170, 46, 44), rgb(246, 196, 176), 0.55, 20),
        gap=m.marble(rgb(14, 13, 14), rgb(34, 30, 28), rgb(190, 150, 78), 0.8, 20),
        frame=m.marble(rgb(12, 11, 12), rgb(34, 30, 28), rgb(196, 156, 80), 0.85, 20))),
    ("CUIR", dict(
        vide=m.leather(rgb(108, 66, 38), 10, 0.24), DL=m.leather(rgb(46, 100, 110), 10, 0.24),
        TL=m.leather(rgb(34, 66, 124), 10, 0.24), DW=m.leather(rgb(128, 44, 58), 10, 0.24),
        TW=m.leather(rgb(168, 52, 36), 10, 0.24), gap=m.leather(rgb(30, 17, 9), 7, 0.2),
        frame=m.wood(rgb(84, 50, 28), rgb(122, 78, 42), rgb(36, 20, 10), 12), directional=True)),
    ("EMERAUDE", dict(
        vide=m.velvet(rgb(14, 78, 56)), DL=m.velvet(rgb(46, 112, 156)), TL=m.velvet(rgb(30, 62, 142)),
        DW=m.velvet(rgb(150, 72, 84)), TW=m.velvet(rgb(170, 46, 36)), gap=gap_metal(DIM_GOLD),
        frame=m.wood(rgb(68, 20, 12), rgb(112, 40, 22), rgb(26, 8, 6), 13), directional=True, gloss=0.5)),
    ("NUIT", dict(
        vide=lambda h, w, rng: m.lapis(h, w, rng) * 0.55,
        DL=m.jade(rgb(10, 70, 82), rgb(30, 120, 128), rgb(130, 200, 200)),
        TL=m.marble(rgb(26, 72, 160), rgb(46, 100, 192), rgb(196, 220, 255), 0.6, 20),
        DW=m.marble(rgb(84, 40, 122), rgb(112, 60, 150), rgb(228, 206, 250), 0.6, 20),
        TW=m.marble(rgb(146, 24, 56), rgb(176, 40, 72), rgb(255, 196, 210), 0.55, 20),
        gap=gap_metal((rgb(104, 116, 138), rgb(188, 200, 220), rgb(40, 46, 62))), frame=m.lapis,
        metal=m.SILVER)),
    ("ERABLE", dict(
        vide=m.wood(rgb(226, 190, 132), rgb(240, 212, 160), rgb(184, 138, 84), 7, 0.7),
        DL=m.wood(rgb(84, 134, 150), rgb(108, 158, 170), rgb(48, 90, 106), 8),
        TL=m.wood(rgb(44, 78, 130), rgb(62, 100, 156), rgb(20, 40, 80), 8),
        DW=m.wood(rgb(176, 90, 82), rgb(198, 114, 100), rgb(128, 52, 48), 8),
        TW=m.wood(rgb(142, 40, 24), rgb(176, 60, 36), rgb(88, 20, 12), 8),
        gap=m.wood(rgb(62, 36, 20), rgb(90, 56, 32), rgb(28, 16, 8), 10),
        frame=m.wood(rgb(84, 50, 28), rgb(122, 78, 42), rgb(36, 20, 10), 12), directional=True, gloss=1.1)),
    ("JADE", dict(
        vide=m.jade(rgb(6, 58, 44), rgb(22, 104, 76), rgb(108, 172, 134)),
        DL=m.jade(rgb(24, 122, 132), rgb(58, 164, 170), rgb(176, 226, 222)), TL=m.lapis,
        DW=m.marble(rgb(188, 96, 80), rgb(214, 122, 100), rgb(255, 230, 214), 0.55, 18),
        TW=m.marble(rgb(150, 42, 22), rgb(186, 64, 30), rgb(255, 190, 140), 0.55, 20),
        gap=m.marble(rgb(224, 214, 188), rgb(244, 236, 214), rgb(170, 152, 110), 0.6, 14),
        frame=m.jade(rgb(4, 34, 26), rgb(14, 70, 50), rgb(70, 128, 98)))),
    ("HERITAGE", dict(
        vide=m.wood(rgb(214, 152, 76), rgb(238, 184, 104), rgb(168, 104, 42), 7, 0.9),
        DL=m.leather(rgb(38, 96, 92), 11, 0.16), TL=m.leather(rgb(38, 48, 108), 11, 0.16),
        DW=m.leather(rgb(170, 70, 38), 11, 0.16), TW=m.leather(rgb(128, 26, 22), 11, 0.16),
        gap=m.wood(rgb(48, 27, 17), rgb(78, 44, 24), rgb(18, 9, 5), 9),
        frame=m.wood(rgb(34, 20, 14), rgb(52, 30, 18), rgb(14, 8, 5), 10), directional=True, ornament="kita")),
]


def rounded(size, inset, radius, scale=4):
    big = Image.new("L", (size * scale, size * scale), 0)
    ImageDraw.Draw(big).rounded_rectangle(
        (inset * scale, inset * scale, (size - inset) * scale - 1, (size - inset) * scale - 1), radius * scale, fill=255)
    return np.asarray(big.resize((size, size), Image.LANCZOS), F32) / 255


def board(spec, seed):
    rng = np.random.default_rng(seed)
    img = np.ascontiguousarray(spec["gap"](1024, 1024, rng))
    img = cv2.resize(img, (BOARD, BOARD), interpolation=cv2.INTER_CUBIC)
    textures = {k: spec[k](1024, 1024, rng) for k in ("vide", "DL", "TL", "DW", "TW")}
    mask = rounded(CELL, GAP, 11)
    # Relief de la case : bord supérieur clair, bord inférieur ombré.
    height = cv2.GaussianBlur(mask, (0, 0), 2.2) * 7
    light = -(cv2.Sobel(height, cv2.CV_32F, 1, 0) * 0.5 + cv2.Sobel(height, cv2.CV_32F, 0, 1)) / 8
    light = np.clip(-light, -1, 1)
    yy, xx = np.mgrid[0:CELL, 0:CELL].astype(F32) / CELL
    slope = 1.10 - 0.20 * (xx * 0.35 + yy * 0.65)
    shadow = cv2.GaussianBlur(np.roll(mask, (4, 3), (0, 1)), (0, 0), 3)
    for r in range(15):
        for c in range(15):
            key = KEY[PATTERN[r][c]]
            oy, ox = int(rng.integers(0, 1024 - CELL)), int(rng.integers(0, 1024 - CELL))
            tile = textures[key][oy:oy + CELL, ox:ox + CELL].copy()
            tile = tile * slope[..., None] + (light * 70)[..., None]
            y, x = r * CELL, c * CELL
            under = img[y:y + CELL, x:x + CELL]
            under = under * (1 - (shadow * 0.45 * (1 - mask))[..., None])
            img[y:y + CELL, x:x + CELL] = under * (1 - mask[..., None]) + tile * mask[..., None]
    gy, gx = np.mgrid[0:BOARD, 0:BOARD].astype(F32)
    gloss = np.exp(-(((gx + gy) - BOARD * 0.62) ** 2) / (2 * (BOARD * 0.24) ** 2))
    img = img + (gloss * 13 * spec.get("gloss", 1.0))[..., None]
    return np.clip(img, 0, 255).astype(np.uint8)


def frame(spec, seed):
    m.FRAME = FRAME
    img = m.build_frame(spec, np.random.default_rng(seed))
    m.FRAME = 45
    # Le centre est caché par le plateau : uni, pour alléger le fichier.
    img[FRAME + 4:m.SIZE - FRAME - 4, FRAME + 4:m.SIZE - FRAME - 4] = 8
    return np.clip(img, 0, 255).astype(np.uint8)


# Tuiles : carré de 236 points placé en (10, 8) dans une image de 256 (voir ui/components/Board.kt).
TILES = [
    ("OR", m.metal(rgb(206, 160, 56), rgb(240, 202, 98), rgb(255, 232, 160))),
    ("IVOIRE", m.marble(rgb(236, 226, 200), rgb(250, 243, 224), rgb(188, 170, 130), 0.3, 12, 0.2)),
    ("ERABLE", m.wood(rgb(232, 196, 138), rgb(246, 218, 168), rgb(186, 138, 84), 6, 0.8)),
    ("ONYX", m.obsidian),
    ("NACRE", m.nacre),
    ("JADE", m.jade(rgb(18, 96, 74), rgb(40, 140, 106), rgb(150, 204, 170))),
    # Version 1.7.0 : d'autres couleurs de tuiles.
    ("RUBIS", m.jade(rgb(92, 8, 26), rgb(150, 22, 44), rgb(226, 122, 124))),
    ("SAPHIR", m.jade(rgb(12, 30, 98), rgb(28, 66, 158), rgb(132, 168, 234))),
    ("AMETHYSTE", m.jade(rgb(62, 22, 104), rgb(112, 54, 166), rgb(198, 152, 234))),
    ("ARGENT", m.metal(rgb(138, 146, 160), rgb(196, 204, 216), rgb(248, 250, 255))),
    ("ACAJOU", m.wood(rgb(122, 60, 38), rgb(160, 88, 54), rgb(58, 24, 14), 7, 0.9)),
    ("CORAIL", m.marble(rgb(238, 160, 142), rgb(252, 198, 178), rgb(188, 92, 80), 0.4, 12, 0.2)),
]


def tile(name, material, seed):
    rng = np.random.default_rng(seed)
    scale = 3
    size, side, x0, y0 = 256 * scale, 236 * scale, 10 * scale, 8 * scale
    depth, radius = int(side * 0.09), int(side * 0.16)
    tex = cv2.resize(material(512, 512, rng), (size, size), interpolation=cv2.INTER_CUBIC)

    def box(x, y, w, h):
        big = Image.new("L", (size, size), 0)
        ImageDraw.Draw(big).rounded_rectangle((x, y, x + w - 1, y + h - 1), radius, fill=255)
        return np.asarray(big, F32) / 255

    canvas = np.zeros((size, size, 4), F32)
    shadow = cv2.GaussianBlur(box(x0 + depth * 0.6, y0 + depth, side, side), (0, 0), depth * 0.45) * 0.55
    m.over(canvas, m.solid(size, size, rgb(0, 0, 0)), shadow)
    edge = box(x0, y0, side, side)
    shade = 0.52 if name != "ONYX" else 1.6
    m.over(canvas, np.clip(tex * shade, 0, 255), edge)
    face = box(x0, y0, side, side - depth)
    dist = cv2.distanceTransform((face > 0.5).astype(np.uint8), cv2.DIST_L2, 5)
    height = np.sin(np.clip(dist / (side * 0.085), 0, 1) * np.pi / 2).astype(F32) * 13 * scale
    height = cv2.GaussianBlur(height, (0, 0), 2.0 * scale)
    gx = cv2.Sobel(height, cv2.CV_32F, 1, 0) / 8
    gy = cv2.Sobel(height, cv2.CV_32F, 0, 1) / 8
    nx, ny, nz = -gx, -gy, np.ones_like(gx)
    norm = np.sqrt(nx * nx + ny * ny + nz * nz)
    nx, ny, nz = nx / norm, ny / norm, nz / norm
    lx, ly, lz = -0.45, -0.66, 0.60
    diffuse = np.clip(nx * lx + ny * ly + nz * lz, 0, 1)
    spec_ = np.clip((nx * lx + ny * ly + nz * (lz + 1)) / np.sqrt(lx * lx + ly * ly + (lz + 1) ** 2), 0, 1) ** 42
    yy, xx = np.mgrid[0:size, 0:size].astype(F32) / size
    sweep = 1.09 - 0.17 * (xx * 0.4 + yy * 0.6)
    lit = tex * ((0.70 + 0.50 * diffuse) * sweep)[..., None] + (spec_ * 120)[..., None]
    if name == "ONYX":
        lit = lit + (diffuse - 0.6)[..., None] * 60 + 6
    m.over(canvas, np.clip(lit, 0, 255), face)
    premult = canvas.copy()
    premult[..., :3] *= canvas[..., 3:]
    small = cv2.resize(premult, (256, 256), interpolation=cv2.INTER_AREA)
    a = small[..., 3:]
    small[..., :3] /= np.maximum(a, 1e-6)
    return np.dstack([np.clip(small[..., :3], 0, 255), np.clip(a * 255, 0, 255)]).astype(np.uint8)


INKS = {"OR": (24, 18, 3), "IVOIRE": (30, 24, 14), "ERABLE": (46, 27, 8), "ONYX": (236, 196, 96),
        "NACRE": (24, 40, 80), "JADE": (250, 244, 224), "RUBIS": (255, 236, 214), "SAPHIR": (240, 246, 255),
        "AMETHYSTE": (250, 240, 255), "ARGENT": (26, 30, 40), "ACAJOU": (252, 228, 192), "CORAIL": (84, 26, 22)}


def preview(img, border, sprite, ink):
    size = 1080
    out = Image.fromarray(border).convert("RGBA")
    inner = size - 2 * FRAME
    out.paste(Image.fromarray(img).resize((inner, inner), Image.LANCZOS), (FRAME, FRAME))
    d = ImageDraw.Draw(out)
    cell = inner / 15
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf", int(cell * 0.5))
    small = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", int(cell * 0.3))
    letters = {(7, 4 + i): ch for i, ch in enumerate("EMPIRE")}
    letters.update({(8, 5): "O", (9, 5): "T", (10, 5): "S"})
    for r in range(15):
        for c in range(15):
            key = PATTERN[r][c]
            x, y = FRAME + c * cell, FRAME + r * cell
            if (r, c) in letters:
                s = cell * 0.92
                sp = Image.fromarray(sprite, "RGBA").resize((int(s * 256 / 236), int(s * 256 / 236)), Image.LANCZOS)
                out.alpha_composite(sp, (int(x + cell * 0.04 - s * 10 / 236), int(y + cell * 0.04 - s * 8 / 236)))
                d.text((x + cell * 0.46, y + cell * 0.45), letters[(r, c)], font=font, fill=ink, anchor="mm")
            elif key != ".":
                text = {"d": "LD", "t": "LT", "D": "MD", "T": "MT", "S": "★"}[key]
                d.text((x + cell / 2, y + cell / 2), text, font=small, fill=(250, 240, 208), anchor="mm",
                       stroke_width=2, stroke_fill=(0, 0, 0))
    return out.convert("RGB")


def main():
    for folder in ("boards", "tiles"):
        os.makedirs(os.path.join(ASSETS, folder), exist_ok=True)
    sprites = {}
    for i, (name, material) in enumerate(TILES):
        target = os.path.join(ASSETS, "tiles", f"{name.lower()}.webp")
        if os.path.exists(target) and not EVERYTHING:
            continue
        sprites[name] = tile(name, material, 3000 + i)
        Image.fromarray(sprites[name], "RGBA").save(target, "WEBP", quality=92, method=6, alpha_quality=100)
        print("tuile", name, flush=True)
    for i, (name, spec) in enumerate(BOARDS):
        if not EVERYTHING:
            break
        img, border = board(spec, 2000 + i), frame(spec, 2100 + i)
        Image.fromarray(img).save(os.path.join(ASSETS, "boards", f"{name.lower()}.webp"), "WEBP", quality=84, method=6)
        Image.fromarray(border).save(os.path.join(ASSETS, "boards", f"{name.lower()}_cadre.webp"), "WEBP",
                                     quality=88, method=6)
        if PREVIEW:
            os.makedirs(PREVIEW, exist_ok=True)
            style = TILES[i % len(TILES)][0]
            preview(img, border, sprites[style], INKS[style]).save(os.path.join(PREVIEW, f"{name.lower()}.png"))
        print(name, flush=True)


main()
