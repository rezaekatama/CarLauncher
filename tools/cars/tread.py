"""Where the tyres are in the picture of each car, so that their pattern can turn: tread_<key>.png for tread.frag.

python3 tools/cars/tread.py app/src/main/assets          after the pictures and cars.json are made

The tyres are drums in the camera of world.vert, moved so that they lie round the rims of the picture. Red and green are the
cosine and the sine of the place round the axle, as strong as the tyre shows there; blue is the way from the rim (0) over the
edge (0.4) to the inner side of the tread (1). The pattern itself, tread.png, is made by air_ev.py from the photograph.
paint.py takes the pattern that is in the other pictures out of them, with plain().
"""
import json
import sys

import cv2
import numpy as np
from scipy.ndimage import distance_transform_edt, gaussian_filter1d

RECTS = [(1130, 440, 200, 225), (1405, 395, 200, 215)]      # as in SceneRenderer.kt
AYLA = dict(wheelbase=2.455, radius=.29, outside=-.045, tread=.16, rims=[[1050, 848, 77.4, 144.9, 0], [1671.5, 696, 35.5, 102.5, .03]])
N, OVER = 128, 4
SHADE = .25      # paint is more colourful than rubber


def project(s, t, h):
    x, z = .627 + s * .65 - t * .76, 4.14 + s * .76 + t * .65
    return np.array([1004 + 1473 * x / z, 297 + 1473 * (1.006 - h) / z])


def drum(c, k, px, py):
    """For design pixels: is this the tyre, cosine and sine of the place round the axle, the way across it."""
    s0, R, out, wide = (0, c['wheelbase'])[k], c['radius'], c.get('outside', -.045), c['tread']
    rim = c['rims'][k]
    move = np.array([722 + rim[0] / 2, 128 + rim[1] / 2]) - project(s0, out, R)
    a, b = (px - move[0] - 1004) / 1473, (py - move[1] - 297) / 1473
    # along a ray, by its depth z: s, t and the height are straight lines
    s1, t1, h1 = .65 * a + .76, -.76 * a + .65, -b
    s_, t_, h_ = -.65 * .627 - .76 * 4.14, .76 * .627 - .65 * 4.14, 1.006
    z = (out - t_) / t1
    s, hh = s_ + s1 * z - s0, h_ + h1 * z - R
    face = np.hypot(s, hh) < R
    r_rim = R * rim[3] / abs(project(s0, out, 2 * R)[1] - project(s0, out, 0)[1])
    A, B, C = s1 ** 2 + h1 ** 2, 2 * (s1 * (s_ - s0) + h1 * (h_ - R)), (s_ - s0) ** 2 + (h_ - R) ** 2 - R ** 2
    D = B * B - 4 * A * C
    z2 = (-B - np.sqrt(np.maximum(D, 0))) / 2 / A
    t = t_ + t1 * z2
    band = ~face & (D > 0) & (t > out) & (t < out + wide)
    s, hh = np.where(face, s, s_ + s1 * z2 - s0), np.where(face, hh, h_ + h1 * z2 - R)
    r = np.hypot(s, hh)
    across = np.where(face, .4 * (r - r_rim) / (R - r_rim), .4 + .6 * (t - out) / wide)
    return face & (across > .02) | band, s / np.maximum(r, 1e-6), hh / np.maximum(r, 1e-6), across


def rubber(on, p, painted, bright, px):
    """What of the tyre the body leaves in view; [px]: the size of a design pixel here."""
    odd = lambda v: np.ones((int(v * px) // 2 * 2 + 1,) * 2)
    see = on & (p[..., 3] > .9) & (painted < .1) & (p[..., :3].max(2) - p[..., :3].min(2) < SHADE) & (p[..., :3].max(2) < bright)
    see = cv2.morphologyEx(see.astype(np.uint8), cv2.MORPH_CLOSE, odd(3.5))
    return cv2.morphologyEx(see, cv2.MORPH_OPEN, odd(5.1))


def cell(car, c, mask, k):
    x0, y0, w, h = RECTS[k]
    n = N * OVER
    v, u = (np.mgrid[0:n, 0:n] + .5) / n
    px, py = x0 + u * w, y0 + v * h
    on, cx, sx, across = drum(c, k, px, py)
    near = distance_transform_edt(~on, return_distances=False, return_indices=True)
    cx, sx, across = (q[near[0], near[1]] for q in (cx, sx, across))
    at = lambda im: cv2.remap(im, np.float32((px - 722) / 900 * im.shape[1] - .5), np.float32((py - 128) / 559.5 * im.shape[0] - .5), cv2.INTER_LINEAR) / 255.
    see = cv2.erode(rubber(on, at(car), at(mask), .62, n / w), np.ones((5, 5)))
    see = cv2.GaussianBlur(see.astype(np.float32), (0, 0), 2.5)
    im = np.dstack([across, sx * see / 2 + .5, cx * see / 2 + .5]).clip(0, 1).astype(np.float32)      # BGR
    return cv2.resize(im, (N, N), interpolation=cv2.INTER_AREA)


def plain(car, painted, c=AYLA):
    """The picture without the pattern on its tyres: what stands still in it is only light and shade."""
    H, W = car.shape[:2]
    car = car.copy()
    for k, (x0, y0, w, h) in enumerate(RECTS):
        xa, xb, ya, yb = int((x0 - 722) / 900 * W), int((x0 + w - 722) / 900 * W), int((y0 - 128) / 559.5 * H), int((y0 + h - 128) / 559.5 * H)
        xb, yb = min(xb, W), min(yb, H)
        y, x = np.mgrid[ya:yb, xa:xb] + .5
        on, cx, sx, across = drum(c, k, 722 + x / W * 900, 128 + y / H * 559.5)
        p = car[ya:yb, xa:xb].astype(np.float32) / 255
        see = rubber(on, p, painted[ya:yb, xa:xb], .85, W / 900)
        full = see > 0
        i = np.float32((np.arctan2(sx, cx) / 2 / np.pi % 1) * 720)
        j = np.float32(np.clip(across, 0, 1) * 95)
        light = np.log(np.maximum(p[..., :3].mean(2), .02))
        light = np.minimum(light, cv2.erode(cv2.dilate(light, np.ones((3, 3))), np.ones((9, 9))) + .15)      # no glints
        g = np.zeros((2, 720, 96))
        np.add.at(g[0], (np.int32(i[full]) % 720, np.int32(j[full] + .5)), light[full])
        np.add.at(g[1], (np.int32(i[full]) % 720, np.int32(j[full] + .5)), 1)
        g = gaussian_filter1d(gaussian_filter1d(g, 24, axis=1, mode='wrap'), 1.2, axis=2)
        g = np.float32(g[0] / np.maximum(g[1], 1e-6))
        g = np.vstack([g, g[:1]])
        even = np.exp(cv2.remap(g, j, i, cv2.INTER_LINEAR)) * np.random.default_rng(k).normal(1, .035, i.shape)
        for groove in (.57, .72, .87):      # these run around it and look the same however it turns
            even *= 1 - .38 * np.exp(-((across - groove) / .017) ** 2)
        soft = cv2.GaussianBlur(cv2.erode(see, np.ones((3, 3))).astype(np.float32), (0, 0), 1.2)[..., None]
        tone = p[..., :3] / np.maximum(p[..., :3].mean(2, keepdims=True), .02)
        tone = cv2.GaussianBlur(tone, (0, 0), 6)
        car[ya:yb, xa:xb, :3] = np.clip((p[..., :3] * (1 - soft) + tone * even[..., None] * soft) * 255, 0, 255).round()
    return car


if __name__ == '__main__':
    assets = sys.argv[1]
    for c in json.load(open(f'{assets}/cars.json')):
        car = cv2.imread(f'{assets}/tex/car_{c["key"]}.webp', -1)
        mask = cv2.imread(f'{assets}/tex/paint_{c["key"]}.png', 0)
        im = np.hstack([cell(car, c.get('stance', AYLA), mask, k) for k in (0, 1)])
        cv2.imwrite(f'{assets}/tex/tread_{c["key"]}.png', (im * 255).round().astype(np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])
