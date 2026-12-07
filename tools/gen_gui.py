"""Génère les textures du Gamble Dex (style Pokédex rouge et blanc).
Les coordonnées suivent les constantes de GambleScreen / GambleMenu : à relancer si la disposition change.
Usage : python3 tools/gen_gui.py"""
from PIL import Image
import os

OUT = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/cobblemongamble/textures/gui')
W, H = 248, 240
BLACK = (16, 16, 20, 255)
RED, RED_L, RED_D = (214, 38, 46, 255), (246, 104, 100, 255), (132, 14, 22, 255)
WHITE, WHITE_L, WHITE_D = (232, 232, 238, 255), (255, 255, 255, 255), (168, 168, 180, 255)
SCREEN, SCREEN_L, SCREEN_LINE = (30, 54, 40, 255), (66, 112, 82, 255), (24, 44, 33, 255)
SLOT, SLOT_D, SLOT_L = (139, 139, 139, 255), (55, 55, 55, 255), (255, 255, 255, 255)


def rect(px, x, y, w, h, c):
    for yy in range(max(0, y), min(px.size[1], y + h)):
        for xx in range(max(0, x), min(px.size[0], x + w)):
            px.putpixel((xx, yy), c)


def disc(px, cx, cy, r, c):
    for yy in range(cy - r, cy + r + 1):
        for xx in range(cx - r, cx + r + 1):
            if (xx - cx) ** 2 + (yy - cy) ** 2 <= r * r + r:
                px.putpixel((xx, yy), c)


def bevel(px, x, y, w, h, base, light, dark):
    rect(px, x, y, w, h, base)
    rect(px, x, y, w - 1, 1, light)
    rect(px, x, y, 1, h - 1, light)
    rect(px, x + 1, y + h - 1, w - 1, 1, dark)
    rect(px, x + w - 1, y + 1, 1, h - 1, dark)


def slot(px, x, y):
    rect(px, x, y, 18, 18, SLOT)
    rect(px, x, y, 17, 1, SLOT_D)
    rect(px, x, y, 1, 17, SLOT_D)
    rect(px, x + 1, y + 17, 17, 1, SLOT_L)
    rect(px, x + 17, y + 1, 1, 17, SLOT_L)


def screen(px, x, y, w, h):
    rect(px, x - 1, y - 1, w + 2, h + 2, BLACK)
    rect(px, x, y, w, h, SCREEN)
    for yy in range(y + 2, y + h, 3):
        rect(px, x + 1, yy, w - 2, 1, SCREEN_LINE)
    rect(px, x, y, w, 1, SCREEN_L)
    rect(px, x, y, 1, h, SCREEN_L)


def rounded_shell(px, w, h):
    """Contour noir aux coins arrondis, coque rouge en haut, blanche en bas (y >= 152)."""
    split = 152
    for y in range(h):
        for x in range(w):
            corner = min(x, w - 1 - x) + min(y, h - 1 - y)
            if corner < 2 and (x in (0, w - 1)) and (y in (0, h - 1)):
                continue
            px.putpixel((x, y), BLACK)
    top_base = (RED, RED_L, RED_D)
    bot_base = (WHITE, WHITE_L, WHITE_D)
    for (y0, y1, (b, l, d)) in ((1, split, top_base), (split + 2, h - 1, bot_base)):
        rect(px, 1, y0, w - 2, y1 - y0, b)
        rect(px, 1, y0, w - 2, 2, l)
        rect(px, 1, y0, 2, y1 - y0, l)
        rect(px, 1, y1 - 2, w - 2, 2, d)
        rect(px, w - 3, y0, 2, y1 - y0, d)
    # charnière entre les deux moitiés
    rect(px, 1, split, w - 2, 2, BLACK)
    for hx in (20, w - 34):
        rect(px, hx, split - 1, 14, 4, (60, 60, 66, 255))
        rect(px, hx + 1, split, 12, 1, (110, 110, 120, 255))


def main():
    img = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    rounded_shell(img, W, H)
    # en-tête : lentille bleue et voyants
    disc(img, 10, 9, 6, BLACK)
    disc(img, 10, 9, 5, (70, 170, 250, 255))
    disc(img, 9, 8, 2, (170, 220, 255, 255))
    img.putpixel((8, 7), (255, 255, 255, 255))
    for i, c in enumerate([(255, 70, 70, 255), (255, 214, 60, 255), (90, 220, 90, 255)]):
        disc(img, 22 + i * 7, 6, 2, BLACK)
        disc(img, 22 + i * 7, 6, 1, c)
    rect(img, 1, 16, W - 2, 2, BLACK)  # bandeau sous le titre
    # écrans Mise / Cible et fenêtre de la roue
    screen(img, 7, 19, 66, 60)
    screen(img, 175, 19, 66, 60)
    rect(img, 91, 18, 67, 62, BLACK)
    rect(img, 92, 19, 65, 60, (26, 26, 32, 255))
    # flèches blanches mise -> roue -> cible
    for ax in (76, 166):
        for i in range(4):
            rect(img, ax + i, 49 - 3 + i, 1, 7 - 2 * i, WHITE_L)
    # cadre de la liste et de la barre de défilement
    rect(img, 6, 96, 218, 38, BLACK)
    rect(img, 227, 96, 12, 38, BLACK)
    # inventaire (cases sur la coque blanche)
    for r in range(3):
        for c in range(9):
            slot(img, 43 + c * 18, 157 + r * 18)
    for c in range(9):
        slot(img, 43 + c * 18, 215)
    # croix directionnelle à gauche, haut-parleur à droite
    cx, cy = 22, 190
    rect(img, cx - 10, cy - 4, 21, 9, BLACK)
    rect(img, cx - 4, cy - 10, 9, 21, BLACK)
    rect(img, cx - 9, cy - 3, 19, 7, (60, 60, 68, 255))
    rect(img, cx - 3, cy - 9, 7, 19, (60, 60, 68, 255))
    rect(img, cx - 1, cy - 1, 3, 3, (40, 40, 46, 255))
    disc(img, 16, 214, 4, BLACK)
    disc(img, 16, 214, 3, RED)
    disc(img, 28, 220, 4, BLACK)
    disc(img, 28, 220, 3, (70, 170, 250, 255))
    for i in range(5):
        rect(img, 214, 172 + i * 6, 24, 2, (150, 150, 162, 255))
    img.save(os.path.join(OUT, 'gamble_dex.png'))

    # Volet de l'équipe (32 × 118), glissé sous le côté gauche
    party = Image.new('RGBA', (32, 128), (0, 0, 0, 0))
    rect(party, 0, 0, 32, 118, BLACK)
    bevel(party, 1, 1, 30, 116, RED_D, RED, (90, 8, 14, 255))
    party.save(os.path.join(OUT, 'party.png'))


if __name__ == '__main__':
    main()


def dex_3d():
    """Texture 64×64 du Pokédex 3D de l'animation d'ouverture (modèles item/gamble_dex_base et _lid)."""
    t = Image.new('RGBA', (64, 64), (0, 0, 0, 255))
    rect(t, 0, 0, 16, 16, RED)                       # rouge plein        uv 0,0,4,4
    # dessus du couvercle : rouge, lentille bleue, voyants, bandeau
    rect(t, 0, 16, 16, 20, RED)
    for yy in range(16, 36):
        for xx in range(0, 16):
            t.putpixel((xx, yy), RED)
    rect(t, 0, 16, 16, 1, RED_L)
    disc(t, 4, 21, 3, BLACK)
    disc(t, 4, 21, 2, (70, 170, 250, 255))
    t.putpixel((3, 20), (220, 240, 255, 255))
    for i, c in enumerate([(255, 70, 70, 255), (255, 214, 60, 255), (90, 220, 90, 255)]):
        t.putpixel((9 + i * 2, 19), c)
    rect(t, 0, 27, 16, 1, BLACK)
    rect(t, 0, 35, 16, 1, RED_D)
    # face intérieure du couvercle : écran vert avec la roue    uv 4,0,16,9
    rect(t, 16, 0, 48, 36, RED_D)
    rect(t, 18, 2, 44, 32, BLACK)
    rect(t, 19, 3, 42, 30, SCREEN)
    for yy in range(4, 33, 2):
        rect(t, 19, yy, 42, 1, SCREEN_LINE)
    import math
    cx, cy, r = 40, 18, 11
    for yy in range(cy - r, cy + r + 1):
        for xx in range(cx - r, cx + r + 1):
            d = math.hypot(xx - cx, yy - cy)
            if 6 <= d <= r:
                a = (math.atan2(yy - cy, xx - cx) + math.pi / 2) / (2 * math.pi) % 1
                t.putpixel((xx, yy), (255, 195, 40, 255) if d > r - 1.2 else
                           ((76, 212, 106, 255) if a < 0.4 else (200, 38, 46, 255)))
    rect(t, 39, 8, 3, 6, WHITE_L)                    # aiguille
    rect(t, 22, 8, 8, 8, SLOT)                       # case mise
    rect(t, 50, 8, 8, 8, SLOT)                       # case cible
    # face intérieure du socle : blanc, croix, cases            uv 0,9,12,16
    rect(t, 0, 36, 48, 28, WHITE)
    rect(t, 0, 36, 48, 1, WHITE_D)
    rect(t, 4, 46, 8, 3, (60, 60, 68, 255))
    rect(t, 6, 44, 3, 8, (60, 60, 68, 255))
    for r_ in range(2):
        for c in range(6):
            rect(t, 16 + c * 5, 42 + r_ * 6, 4, 4, SLOT)
    disc(t, 8, 58, 2, RED)
    disc(t, 40, 58, 2, (70, 170, 250, 255))
    rect(t, 48, 36, 4, 4, BLACK)                     # noir        uv 12,9,13,10
    rect(t, 52, 36, 4, 4, (70, 170, 250, 255))       # bleu        uv 13,9,14,10
    rect(t, 56, 36, 4, 4, RED_D)                     # rouge foncé uv 14,9,15,10
    out = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/cobblemongamble/textures/item/gamble_dex_3d.png')
    t.save(out)


if __name__ == '__main__':
    dex_3d()
