#!/usr/bin/env python3
"""Dessine la planche « fête foraine » de l'interface (textures/gui/fairground.png).

Direction artistique commune aux mods de Yann : tout est dessiné ici, aucune texture de Minecraft,
de Cobblemon ou de Pokémon n'est copiée. Propre à ce mod : le casino, avec un store vert tapis
et crème, un haut-de-forme sur la mascotte et de l'acajou.
Les positions sont reprises dans FairGui : changer l'une oblige à changer l'autre.

Planche 256x256 :
- (0, 0) 64x64 planches claires, (64, 0) 64x64 planches sombres ;
- (128, 0) et (148, 0) 18x26 : bandes du store (vert, crème) ;
- (168, 0) 20x28 mascotte avec son chapeau ; (192, 0) 17x17 Poké Ball ;
- (0, 64) 13x13 étincelle de shiny ; (16, 64) 9x9 étoile ; (28, 64) 3x15 chaîne ; (32, 64) 7x10 éclair ;
- (40, 64) 9x9 jeton.
"""
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/cobblemongamble/textures/gui/fairground.png"

INK = (24, 15, 10)
LIGHT_WOOD = ((74, 28, 24), (98, 40, 33), (110, 46, 38), (125, 56, 45))
DARK_WOOD = ((44, 28, 17), (62, 40, 24), (68, 44, 27), (76, 50, 31))
CLOTH = (0x2F, 0x7D, 0x4F)
CLOTH2 = (0xF4, 0xE6, 0xC4)
RED = (0xD8, 0x38, 0x2C)
BONE = (0xF2, 0xEE, 0xE4)
WHITE = (255, 255, 255)
CHEEK = (0xF0, 0x8A, 0x8A)

SPARKLE = """
......0......
.....010.....
.....010.....
....01110....
..001121100..
.01112221110.
..001121100..
....01110....
.....010..0..
.....010.010.
......0.01210
.........010.
..........0.."""
STAR = """
....0....
...010...
...010...
000112000
.0111120.
..01120..
..01020..
.010.010.
.00...00."""
BOLT = """
...0000
..0110.
..0110.
.01100.
.011110
.000120
..0120.
..020..
.020...
.00...."""
COIN = """
..00000..
.0222110.
021111130
021444130
021411130
021444130
021111130
.0133330.
..00000.."""
MASCOT_HAT = """
....00000000....
....01111110....
....01111110....
....02222220....
....01111110....
.00000000000000.
.01111111111110.
.00000000000000."""
GOLDS = {"0": INK, "1": (0xFF, 0xD8, 0x4A), "2": (0xE8, 0x9A, 0x2C)}
HAT = {"0": INK, "1": (0x3B, 0x35, 0x46), "2": (0xE4, 0xB6, 0x4A)}
COINS = {"0": INK, "1": (0xFF, 0xC8, 0x3D), "2": (0xFF, 0xF3, 0xB0), "3": (0xD0, 0x86, 0x24), "4": (0x9A, 0x5A, 0x18)}
SPARKS = {"0": INK, "1": (0xFF, 0xD8, 0x4A), "2": (0xFF, 0xFB, 0xE0)}


def shade(color, factor):
    return tuple(max(0, min(255, int(v * factor))) for v in color)


def rect(img, x, y, w, h, color):
    if w > 0 and h > 0:
        img.paste(color + (255,), (x, y, x + w, y + h))


def sprite(art, colors=GOLDS):
    rows = art.strip("\n").split("\n")
    img = Image.new("RGBA", (max(map(len, rows)), len(rows)))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in colors:
                img.putpixel((x, y), colors[c] + (255,))
    return img


def wood(tones, seed):
    """64x64 de bois calme (demande de Yann : pas trop détaillé) : lames de 16 pixels, une coupe par lame, peu de veines."""
    rng = random.Random(seed)
    img = Image.new("RGBA", (64, 64), tones[2] + (255,))
    for y, cut in zip(range(0, 64, 16), (40, 12, 54, 26)):
        rect(img, 0, y, 64, 1, tones[3])
        rect(img, 0, y + 15, 64, 1, tones[0])
        rect(img, cut, y, 1, 15, tones[0])
        for _ in range(2):
            rect(img, rng.randint(0, 50), y + rng.choice((5, 8, 11)), rng.randint(6, 12), 1, tones[1])
    return img


def awning(color):
    """Une bande de store : toile, ourlet sombre et feston arrondi."""
    img = Image.new("RGBA", (18, 26))
    rect(img, 0, 0, 18, 19, color)
    rect(img, 0, 0, 18, 1, INK)
    rect(img, 0, 1, 18, 2, shade(color, 1.15))
    rect(img, 0, 16, 18, 3, shade(color, .8))
    rect(img, 17, 1, 1, 18, shade(color, .86))
    for k, inset in enumerate((0, 0, 0, 1, 2, 4)):
        rect(img, inset, 19 + k, 18 - 2 * inset, 1, shade(color, .95 if k < 4 else .75))
        rect(img, inset, 19 + k, 1, 1, INK)
        rect(img, 17 - inset, 19 + k, 1, 1, INK)
    rect(img, 4, 25, 10, 1, INK)
    return img


def ball():
    r = 8
    n = 2 * r + 1
    img = Image.new("RGBA", (n, n))
    for y in range(n):
        for x in range(n):
            dx, dy = x - r, y - r
            d = dx * dx + dy * dy
            if d > (r + .4) ** 2:
                continue
            if d > (r - .7) ** 2 or dy in (-1, 0):
                color = INK
            elif dy < 0:
                color = shade(RED, 1.3) if dx < -2 and dy < -4 else shade(RED, .75) if dx > r - 4 or dy > -2 else RED
            else:
                color = (0xB9, 0xB4, 0xAE) if dy > r - 3 or dx > r - 4 else BONE
            rect(img, x, y, 1, 1, color)
    rect(img, r - 2, r - 3, 5, 4, INK)
    rect(img, r - 1, r - 2, 3, 2, BONE)
    return img


def mascot():
    img = ball()
    for eye in (4, 11):
        rect(img, eye, 10, 2, 3, INK)
        rect(img, eye, 10, 1, 1, WHITE)
    rect(img, 8, 12, 1, 1, INK)
    for cheek in (2, 13):
        rect(img, cheek, 12, 2, 1, CHEEK)
    return img


def chain():
    img = Image.new("RGBA", (3, 15))
    dark, mid, light = (62, 64, 71), (122, 126, 134), (168, 172, 180)
    for y in range(15):
        if y % 5 in (0, 3):
            rect(img, 0, y, 3, 1, dark)
        elif y % 5 in (1, 2):
            rect(img, 0, y, 1, 1, mid)
            rect(img, 2, y, 1, 1, dark)
        else:
            rect(img, 1, y, 1, 1, light)
    return img


def main():
    sheet = Image.new("RGBA", (256, 256))
    sheet.paste(wood(LIGHT_WOOD, 11), (0, 0))
    sheet.paste(wood(DARK_WOOD, 8), (64, 0))
    sheet.paste(awning(CLOTH), (128, 0))
    sheet.paste(awning(CLOTH2), (148, 0))
    sheet.paste(mascot(), (169, 11))
    sheet.alpha_composite(sprite(MASCOT_HAT, HAT), (170, 5))
    sheet.paste(ball(), (192, 0))
    sheet.paste(sprite(SPARKLE, SPARKS), (0, 64))
    sheet.paste(sprite(STAR), (16, 64))
    sheet.paste(chain(), (28, 64))
    sheet.paste(sprite(BOLT), (32, 64))
    sheet.paste(sprite(COIN, COINS), (40, 64))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(OUT)


if __name__ == "__main__":
    main()
