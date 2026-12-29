"""Finds the painted parts of a car picture, as a mask the launcher uses to give the car another colour.

The pictures are of an orange car. Reflections on the paint are white, so colour alone does not find them:
orange areas are closed and the holes in them filled, and what is not paint is cut out by hand.
"""
import sys
import cv2
import numpy as np
from tread import plain

# not painted, in pixels of the 2048x1024 picture
LAMPS = [
    [(660, 533), (700, 497), (760, 462), (880, 408), (975, 386), (1030, 384), (1051, 398), (1040, 425), (990, 508), (880, 545), (768, 573), (740, 563)],
    [(118, 470), (124, 440), (150, 400), (182, 372), (212, 365), (196, 392), (190, 440), (196, 470), (184, 505), (146, 540), (128, 515)],
]
GLASS = [
    [(486, 292), (640, 180), (800, 100), (1000, 88), (1345, 86), (1330, 130), (1212, 268), (1176, 284), (1000, 300), (700, 302)],
    [(1350, 268), (1360, 222), (1440, 140), (1530, 112), (1580, 118), (1612, 285), (1534, 300), (1536, 260), (1500, 240), (1400, 240), (1372, 262), (1368, 320), (1345, 330)],
    [(1604, 118), (1790, 136), (1828, 208), (1800, 250), (1668, 282)],
]
# painted, but as white as the sky
WHITE = [
    [(1000, 84), (1190, 50), (1420, 44), (1352, 84), (1300, 82)],
    [(1400, 40), (1470, 38), (1600, 54), (1740, 86), (1806, 126), (1800, 138), (1786, 134), (1700, 106), (1565, 68), (1480, 66), (1440, 72), (1360, 84)],
    [(1786, 138), (1802, 138), (1840, 214), (1826, 232), (1828, 208)],
    [(1890, 276), (1932, 296), (1916, 288), (1899, 296)],
    [(700, 303), (1140, 303), (1130, 316), (760, 314)],
]
TAIL = [(1899, 296), (1916, 288), (1932, 300), (1936, 345), (1942, 408), (1925, 412), (1912, 372)]
SIGNAL = [(1452, 288), (1470, 279), (1532, 274), (1534, 287), (1500, 292), (1458, 294)]


def paint_mask(bgra):
    bgr = bgra[..., :3].astype(np.float32)
    b, g, r = bgr[..., 0], bgr[..., 1], bgr[..., 2]
    # the sky on roof and shoulders leaves only a trace of orange
    orange = ((r - b > 24) & (r - g > 9) & (r > 48) & (r - b > 0.17 * r) & (g - b > -14) & (bgra[..., 3] > 0)).astype(np.uint8)
    for p in GLASS:
        cv2.fillPoly(orange, [np.array(p, np.int32)], 0)
    for p in WHITE:
        cv2.fillPoly(orange, [np.array(p, np.int32)], 1)
    k = lambda n: cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (n, n))
    m = cv2.morphologyEx(orange, cv2.MORPH_OPEN, k(3))
    # small islands: reflections of the paint in glass, lamps and tyres
    n, lab, stat, _ = cv2.connectedComponentsWithStats(m)
    for i in range(1, n):
        if stat[i, cv2.CC_STAT_AREA] < 900:
            m[lab == i] = 0
    # white reflections inside the paint
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, k(7))
    n, lab, stat, _ = cv2.connectedComponentsWithStats(1 - m)
    for i in range(1, n):
        x, y, w, h, a = stat[i]
        light = np.median(bgr[lab == i].mean(1))
        if a < 26000 and light > 95 and x > 0 and y > 0:
            m[lab == i] = 1
    return m


def finish(m, bgra, cut):
    """[cut]: what is not paint. Its rim still is where it is plainly orange."""
    bgr = bgra[..., :3].astype(np.float32)
    plain = (bgr[..., 2] - bgr[..., 0] > 0.55 * bgr[..., 2]) & (bgr[..., 2] > 40)
    for p in cut:
        whole = cv2.fillPoly(np.zeros_like(m), [np.array(p, np.int32)], 1)
        rim = whole - cv2.erode(whole, np.ones((3, 3), np.uint8), iterations=9 if p in LAMPS else 3)
        m[whole == 1] = 0
        m[(rim == 1) & plain] = 1
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (5, 5)))
    # the paint runs on under the soft edge of the picture
    alpha = bgra[..., 3]
    m = np.where((alpha > 0) & (alpha < 250), cv2.dilate(m, np.ones((7, 7), np.uint8)), m)
    return cv2.GaussianBlur(m.astype(np.float32), (0, 0), 0.9)


def neutral(bgra, m):
    """Takes the orange glow off the black plastic, tyres and gaps beside the paint."""
    bgr = bgra[..., :3].astype(np.float32)
    grey = bgr @ np.array([0.11, 0.59, 0.30], np.float32)
    red = np.clip((bgr[..., 2] - bgr[..., 0] - 4) / 8, 0, 1) * (bgr[..., 2] < 105) * (1 - m)
    out = bgra.copy()
    out[..., :3] = np.clip(bgr + (grey[..., None] - bgr) * 0.85 * red[..., None], 0, 255)
    return out


def write(name, bgra, m, tex, keep=0):
    """[keep]: where the colour stays although it is next to the paint, a sticker for instance."""
    # rims of the paint against dark or in between: better painted than left orange
    bgr = bgra[..., :3].astype(np.float32)
    rim = (bgr.mean(2) < 75) | (bgr[..., 2] - bgr[..., 0] > 0.35 * bgr[..., 2])
    m = np.where(rim, cv2.dilate(m, np.ones((5, 5), np.uint8)), m) * (1 - keep)
    bgra = plain(bgra, m)
    cv2.imwrite(f'{tex}/car_{name}.webp', bgra, [cv2.IMWRITE_WEBP_QUALITY, 93])
    # small and lossless; the edge is soft enough for half the size
    cv2.imwrite(f'{tex}/paint_{name}.png', np.round(cv2.resize(m, None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA) * 255).astype(np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])


def ayla(here):
    im = cv2.imread(f'{here}/ayla_2017.webp', cv2.IMREAD_UNCHANGED)
    m = finish(paint_mask(im), im, LAMPS + [TAIL, SIGNAL])
    return neutral(im, m), m


if __name__ == '__main__':
    here, tex = sys.argv[1:3]
    write('ayla_2017', *ayla(here), tex)
