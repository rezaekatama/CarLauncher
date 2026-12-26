"""The tea gardens of Puncak: python3 tea.py <work folder> (with the landmarks in it, see make.sh)

Writes assets/tex/teh_near.webp (rolling hills with rows of tea, villas and the At-Ta'awun mosque), teh_lights.webp
(their lights at night) and teh_far.webp (the mountains Pangrango and Gede as seen from Cisarua). All tile in x."""
import os, sys, cv2, numpy as np
import panorama

HERE = os.path.dirname(os.path.abspath(__file__)); TEX = HERE + '/../../app/src/main/assets/tex/'
W, H, OV = 2048, 256, 2                       # pixels, and how much finer it is drawn first
P, NEAR, FAR = 300., 34., 420.                # metres: the width of the piece, its first and last row
FOCUS, EYE, FOOT = 760., 5., 246              # px (before OV) per unit of slope, eye height, row of the eye level
r = np.random.default_rng(23)
wrap = lambda d: (d + P / 2) % P - P / 2


def noise(shape, s, seed):                    # smooth, repeats in x
    v = np.random.default_rng(seed).normal(size=shape).astype(np.float32); v = np.hstack([v, v, v]); v = cv2.GaussianBlur(v, (0, 0), s); v = v[:, shape[1]:2 * shape[1]]; return v / v.std()


def land():
    nx, ny = W * OV // 2, 1400; x = np.arange(nx) * P / nx; y = np.linspace(NEAR, FAR, ny)[:, None]; h = np.zeros((ny, nx), np.float32)
    #      x    y   height  wide  deep
    for a, b, t, u, v in ((40, 330, 66, 52, 80), (118, 250, 27, 44, 55), (176, 360, 50, 40, 70), (236, 300, 60, 46, 70), (285, 180, 17, 40, 40), (80, 150, 12, 46, 36), (205, 170, 14, 36, 36), (150, 110, 4, 40, 22)):
        h += t * np.exp(-(wrap(x - a) / u) ** 2 - ((y - b) / v) ** 2)
    return x, y[:, 0], h + (y - NEAR) * .035 + 1.6 * noise(h.shape, 60, 1) * np.clip((y - 60) / 120, 0, 1)


def main(work):
    x, y, h = land(); ny, nx = h.shape; dx, dy = P / nx, y[1] - y[0]
    gx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) / (2 * dx); gy = np.gradient(h, dy, axis=0)
    # blocks of tea, each with rows of its own direction that bend with the slope; narrow paths between them
    X, Y = np.meshgrid(x, y); wx, wy = 5 * noise(h.shape, 40, 2), 5 * noise(h.shape, 40, 3); best, second, own = np.full(h.shape, 1e9, np.float32), np.full(h.shape, 1e9, np.float32), np.zeros(h.shape, np.int32)
    seeds = [((i + r.uniform(.1, .9)) * P / 8, NEAR + (j + r.uniform(.1, .9)) * (FAR - NEAR) / 11) for i in range(8) for j in range(11)]
    for i, (a, b) in enumerate(seeds): d = np.hypot(wrap(X + wx - a), (Y + wy - b) * .8).astype(np.float32); c = d < best; second = np.where(c, best, np.minimum(second, d)); own = np.where(c, i, own); best = np.where(c, d, best)
    tilt = r.uniform(-.5, .5, len(seeds))[own]; row = (Y * .75 + h * 1.5 + tilt * 9 * np.sin(2 * np.pi * X / P * 2 + own) + .8 * noise(h.shape, 14, 4)) / 2.7
    bush = np.abs(np.sin(np.pi * row)); path = 1 - np.clip((second - best - .7) / 1.1, 0, 1); shade = r.uniform(.90, 1.10, len(seeds))[own]; young = (r.random(len(seeds)) < .25)[own]
    fine = noise(h.shape, 1.2, 5)
    # the light comes from the left and a little from behind the car
    k = np.sqrt(1 + gx ** 2 + gy ** 2); sun = np.clip((-.62 * gx - .30 * gy + .62) / k, 0, 1.2); hollow = np.clip(.5 + .5 * (h - cv2.blur(np.hstack([h, h, h]), (161, 161))[:, nx:2 * nx]) / 3, 0, 1)
    tea = np.float32((.085, .31, .20))[None, None] * (1 - young[..., None]) + np.float32((.10, .43, .29))[None, None] * young[..., None]
    col = tea * (.42 + .75 * np.clip(bush * 1.35, 0, 1) + .07 * fine)[..., None] * shade[..., None]; col = col * (1 - path[..., None]) + np.float32((.20, .33, .33)) * path[..., None]
    col *= ((.42 + .85 * sun) * (.80 + .25 * hollow))[..., None]
    # from the front to the back: whatever rises above what is already there gets seen
    w, hh = W * OV, H * OV; sy = (FOOT - FOCUS * (h - EYE) / Y) * OV; top = np.minimum.accumulate(sy, 0); img, dep = np.zeros((hh, w, 3), np.float32), np.full((hh, w), 1e9, np.float32); sky = np.zeros(w)
    for c in range(w):
        t = top[:, c // 2]; i = np.minimum(np.searchsorted(-t, -np.arange(hh)[::-1].astype(np.float32)), ny - 1)[::-1]; img[:, c] = col[i, c // 2]; dep[:, c] = y[i]; sky[c] = t[-1]
    sky = cv2.GaussianBlur(np.tile(sky, 3)[None].astype(np.float32), (0, 0), 2)[0, w:2 * w]; al = np.clip(np.arange(hh)[:, None] - sky[None] + .5, 0, 1); dep[al < .5] = 1e9; lit = np.zeros_like(img); img *= al[..., None]
    air = np.clip((np.minimum(dep, FAR) - 60) / 900, 0, .4)[..., None]; img = img * (1 - air) + np.float32((.42, .40, .30)) * air * al[..., None]

    def put(q, n, a, b, metres, sink=.3, flip=False):
        """a picture (straight alpha) and its lights at a metres along and b metres away, so many metres high"""
        nonlocal al
        i, j = int(np.searchsorted(y, b)), int(a / dx) % nx; ht = metres * FOCUS / b * OV; f = ht / q.shape[0]; wd = max(2, int(q.shape[1] * f)); ht = max(2, int(ht)); foot = int(sy[i, j] + sink * FOCUS / b * OV)
        q = np.dstack([q[..., :3] * q[..., 3:], q[..., 3]]); q = cv2.resize(q, (wd, ht), interpolation=cv2.INTER_AREA); n = None if n is None else cv2.resize(n, (wd, ht), interpolation=cv2.INTER_AREA)
        if flip: q = q[:, ::-1]; n = None if n is None else n[:, ::-1]
        xs = (np.arange(wd) + int(a / P * w) - wd // 2) % w; ys = np.arange(foot - ht, foot); ok = (ys >= 0) & (ys < hh); I = np.ix_(ys[ok], xs); q = q[ok]; see = (dep[I] >= b * .985)[..., None]; m = q[..., 3:] * see; v = min(max((b - 60) / 900, 0), .4)
        img[I] = img[I] * (1 - m) + (q[..., :3] * (1 - v) + np.float32((.42, .40, .30)) * v * q[..., 3:]) * see; al[I] = al[I] * (1 - m[..., 0]) + m[..., 0]; lit[I] *= 1 - m
        if n is not None: lit[I] += n[ok] * see

    t = cv2.imread(HERE + '/trees.png', -1).astype(np.float32) / 255; tree = [t[160 - b:, a:a + c] for a, c, b in ((0, 90, 68), (90, 128, 80), (218, 75, 76), (293, 90, 84), (383, 109, 72))]
    load = lambda n: (lambda d, l: (np.dstack([d[..., :3], d[..., 3]]), l[..., :3] * l[..., 3:] * .7))(*[cv2.imread(f'{work}/{n}_{s}.png', -1).astype(np.float32) / 255 for s in ('day', 'night')])

    def villa(tile, wall):
        s = 16; q, n = np.zeros((9 * s, 14 * s, 4), np.float32), np.zeros((9 * s, 14 * s, 3), np.float32); poly = lambda im, pts, c: cv2.fillPoly(im, [np.int32([(a * s, b * s) for a, b in pts])], c)
        poly(q, ((1.5, 4), (12.5, 4), (12.5, 9), (1.5, 9)), (*wall, 1)); poly(q, ((8.6, 4), (12.5, 4), (12.5, 9), (8.6, 9)), (*[v * .82 for v in wall], 1)); poly(n, ((1.5, 4), (12.5, 4), (12.5, 9), (1.5, 9)), (.05, .09, .13))
        for a in (2.3, 4.6, 6.8, 9.4, 11.2):
            for b in (4.7, 6.9): poly(q, ((a, b), (a + 1.1, b), (a + 1.1, b + 1.4), (a, b + 1.4)), (.22, .20, .18, 1)); poly(n, ((a, b), (a + 1.1, b), (a + 1.1, b + 1.4), (a, b + 1.4)), (.36, .70, .98) if r.random() < .75 else (.04, .06, .08))
        for pts, g in ((((3.4, .3), (10.2, .3), (13.8, 4.5), (.3, 4.5)), 1.), (((8.2, 1.2), (12.2, 1.2), (13.9, 4.8), (7.2, 4.8)), 1.16)): poly(q, pts, (*[v * g for v in tile], 1)); poly(n, pts, (0, 0, 0))
        return q, n

    things = []
    for a, b, m in ((20, 300, 8), (31, 292, 7), (12, 272, 8), (44, 268, 7), (52, 300, 7.5), (112, 236, 7), (124, 228, 7.5), (226, 268, 8), (240, 262, 7), (252, 276, 7.5), (233, 240, 7), (290, 172, 6), (173, 318, 8), (184, 312, 7)):
        q, n = villa(((.17, .22, .52), (.16, .25, .60), (.22, .24, .36))[r.integers(3)], ((.78, .84, .88), (.70, .82, .88))[r.integers(2)]); things.append((b, q, n, a, m, r.random() < .5))
    for i in range(120):                      # shade trees: alone in the rows, and in groups around the houses and on the crests
        if i < 45: a, b, m = r.uniform(0, P), r.uniform(110, 390), r.uniform(5, 9)
        elif i < 95: g = things[r.integers(14)]; a, b, m = g[3] + r.normal() * 9, g[0] + r.uniform(4, 16), r.uniform(7, 12)
        else: c = r.integers(3); a, b, m = (40, 176, 236)[c] + r.normal() * 16, (338, 366, 308)[c] + r.normal() * 6, r.uniform(8, 13)
        things.append((b, tree[r.integers(5)] * np.float32((.62, .98, .98, 1)), None, a % P, m, r.random() < .5))
    q, n = load('attaawun'); things.append((196, q, n, 158, 27, False))
    for b, q, n, a, m, f in sorted(things, key=lambda v: -v[0]): put(q, n, a, b, m, flip=f)

    q = cv2.resize(np.dstack([img, al]).astype(np.float32), (W, H), interpolation=cv2.INTER_AREA); al = q[..., 3:]; c = q[..., :3] / np.maximum(al, 1e-3); m = (c.mean(2) * al[..., 0]).sum() / al.sum(); c = (c * .30 / m).clip(0, 1)
    q = np.dstack([c * al, al]); f = cv2.blur(q, (31, 31)); c = np.where(al > .02, c, f[..., :3] / np.maximum(f[..., 3:], 1e-3)); to = lambda v: (v * 255).clip(0, 255).round().astype(np.uint8); print('brightness', m)
    cv2.imwrite(TEX + 'teh_near.webp', to(np.dstack([c, al])), [cv2.IMWRITE_WEBP_QUALITY, 86]); cv2.imwrite(TEX + 'teh_lights.webp', to(cv2.resize(lit, (W, H), interpolation=cv2.INTER_AREA)), [cv2.IMWRITE_WEBP_QUALITY, 84])
    f, hi = panorama.draw(work + '/dem', -6.680, 106.940, 170, 100, near=3000); cv2.imwrite(TEX + 'teh_far.webp', f, [cv2.IMWRITE_WEBP_QUALITY, 82]); print('mountains', hi, 'degrees')


if __name__ == '__main__': main(sys.argv[1])
