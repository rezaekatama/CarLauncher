"""The tea gardens of Puncak: python3 tea.py <work folder> (with the landmarks in it, see make.sh)

Writes to assets/tex: teh_row.webp (24 m of a clipped hedge of tea, seen from the side; the app plants rows of it on
the bank beside the road), teh_near.webp (slopes of tea with pines on the crests and the At-Ta'awun mosque),
teh_lights.webp (the lights of the mosque) and teh_far.webp (Pangrango and Gede as seen from Cisarua). All tile in x."""
import os, sys, cv2, numpy as np
import panorama

HERE = os.path.dirname(os.path.abspath(__file__)); TEX = HERE + '/../../app/src/main/assets/tex/'
W, H, OV = 2048, 256, 2                       # pixels, and how much finer it is drawn first
P, NEAR, FAR = 340., 60., 470.                # metres: the width of the piece, its first and last row
FOCUS, EYE, FOOT = 1473., 1., 246             # px per unit of slope and eye height as in world.vert, row of the horizon
# along the piece, down it, model, mirrored
VILLAS = (((214, 104, 2, False), (322, 96, 1, False)), ((690, 124, 3, False), (752, 112, 0, True)), ((1484, 112, 2, True), (1556, 114, 1, True), (1622, 110, 3, False)), ((1800, 118, 0, False), (1950, 136, 3, True)))
wrap = lambda d: (d + P / 2) % P - P / 2
to = lambda v: (v * 255).clip(0, 255).round().astype(np.uint8)


def save(name, q, quality):                   # premultiplied in; colour also where it is clear, or the edges get dark
    al = q[..., 3:]; f = cv2.blur(q, (31, 31)); c = np.where(al > .02, q[..., :3] / np.maximum(al, 1e-3), f[..., :3] / np.maximum(f[..., 3:], 1e-3)); cv2.imwrite(TEX + name, to(np.dstack([c, al])), [cv2.IMWRITE_WEBP_QUALITY, quality])


def noise(shape, s, seed):                    # smooth, repeats in x; s across and down
    s = s if isinstance(s, tuple) else (s, s); v = np.random.default_rng(seed).normal(size=shape).astype(np.float32); v = np.hstack([v, v, v]); v = cv2.GaussianBlur(v, (0, 0), sigmaX=s[0], sigmaY=s[1]); v = v[:, shape[1]:2 * shape[1]]; return v / v.std()


def hedge():
    """2048 x 128 px = 24 x 1.5 m: thousands of leaves, dark inside, young and light on top"""
    r = np.random.default_rng(5); s = 3; w, h = 2048 * s, 128 * s; m = w / 24.; x = np.arange(w); img, al = np.zeros((h, w, 3), np.float32), np.zeros((h, w), np.float32)
    n = 30; ed = (np.arange(n) + r.uniform(-.42, .42, n)) * w / n; near = np.sort(np.abs((x[:, None] - ed[None] + w / 2) % w - w / 2), 1); dome = np.sqrt(np.clip(near[:, 0] / (w / n * .5), 0, 1))      # one plant beside the other
    crown = (1.10 + .05 * dome + .022 * noise((3, w), 45, 1)[1] + .035 * noise((3, w), 330, 7)[1]) * m; own = np.argmin(np.abs((x[:, None] - ed[None] + w / 2) % w - w / 2), 1); tint = r.uniform(.90, 1.10, n)[own]
    for c in range(w): al[int(h - crown[c] * .97):, c] = 1; img[int(h - crown[c] * .97):, c] = np.float32((.04, .17, .115)) * np.clip(1 - (np.arange(int(crown[c] * .97) + 1)[:h - int(h - crown[c] * .97)] / (crown[c] * .45)), .12, 1)[:, None]
    N = 60000; lx = r.uniform(0, w, N); d = r.random(N) ** 1.5; order = np.argsort(-d)            # d: 0 at the very top, 1 at the ground
    for i in order:
        c = int(lx[i]) % w; y = h - crown[c] * (1 - d[i] * .98) + r.normal() * 2; L = r.uniform(4, 7.5) * s / 3 * 2.2; B = L * r.uniform(.32, .5); up = d[i] < .09
        a = r.normal(-np.pi / 2, .7) if up else r.uniform(0, np.pi); u, v = np.array((np.cos(a), np.sin(a))) * L / 2, np.array((-np.sin(a), np.cos(a))) * B / 2; p = np.array((lx[i], y))
        k = (.13 + .87 * np.exp(-(d[i] / .24) ** 1.6)) * (.74 + .26 * dome[c]) * tint[c] * r.uniform(.62, 1.30); col = np.float32((.095, .42, .29)) * k * 1.8 + np.float32((.020, .055, .032)); 
        if up and r.random() < .55: col = np.float32((.17, .68, .52)) * r.uniform(.75, 1.15) * tint[c]
        pts = np.float32([p - u, p - u * .2 + v, p + u, p - u * .2 - v])
        for o in ((0,) if L < lx[i] < w - L else (-w, w, 0)): q = [np.int32((pts + (o, 0)) * 8)]; cv2.fillPoly(img, q, col.tolist(), cv2.LINE_8, 3); cv2.fillPoly(al, q, 1., cv2.LINE_8, 3)
    q = cv2.resize(np.dstack([img * al[..., None], al]), (2048, 128), interpolation=cv2.INTER_AREA); save('teh_row.webp', q, 84); return q


def land():
    nx, ny = W * OV // 2, 1640; x = np.arange(nx) * P / nx; y = np.linspace(NEAR, FAR, ny)[:, None]; h = np.zeros((ny, nx), np.float32)
    #      x    y   height  wide  deep    : slopes that hide one another
    for a, b, t, u, v in ((52, 300, 34, 58, 95), (150, 215, 13, 50, 60), (196, 390, 40, 50, 90), (262, 270, 25, 52, 80), (330, 180, 10, 46, 55), (110, 430, 40, 60, 60), (300, 440, 46, 60, 60)):
        h += t * np.exp(-(np.abs(wrap(x - a)) / u) ** 2.2 - (np.abs(y - b) / v) ** 2.2)
    fold = noise(h.shape, (46, 120), 1); return x, y[:, 0], h + (y - NEAR) * .012 + 1.5 * fold * np.clip((y - 90) / 120, 0, 1)


def main(work):
    r = np.random.default_rng(23); hedge()
    x, y, h = land(); ny, nx = h.shape; dx, dy = P / nx, y[1] - y[0]; X, Y = np.meshgrid(x, y)
    gx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) / (2 * dx); gy = np.gradient(h, dy, axis=0)
    # thick rows along the slope, with deep narrow gaps; every plot has its own, and is as light as its leaves are young
    wx, wy = 9 * noise(h.shape, 50, 2), 9 * noise(h.shape, 50, 3); best, second, own = np.full(h.shape, 1e9, np.float32), np.full(h.shape, 1e9, np.float32), np.zeros(h.shape, np.int32)
    seeds = [((i + r.uniform(.1, .9)) * P / 6, NEAR + (j + r.uniform(.1, .9)) * (FAR - NEAR) / 8) for i in range(6) for j in range(8)]
    for i, (a, b) in enumerate(seeds): d = np.hypot(wrap(X + wx - a), (Y + wy - b) * .8).astype(np.float32); c = d < best; second = np.where(c, best, np.minimum(second, d)); own = np.where(c, i, own); best = np.where(c, d, best)
    lean = r.uniform(-.16, .16, len(seeds))[own] * wrap(X - np.array([s[0] for s in seeds])[own]); row = (h * 1.55 + Y * .42 + lean + .55 * noise(h.shape, (16, 10), 4)) / 3.1 + own * .37
    f = row % 1; lump = noise(h.shape, (5, 4), 6); leaf = noise(h.shape, 1.0, 5); body = np.clip(f / .20, 0, 1) * np.clip((1 - f) / .10, 0, 1); top = np.clip((f - .12) / .55, 0, 1)
    gap = 1 - np.clip((second - best - .25) / .7, 0, 1); shade = r.uniform(.84, 1.14, len(seeds))[own] * (1 + .07 * noise(h.shape, 40, 8))
    k = np.sqrt(1 + gx ** 2 + gy ** 2); sun = np.clip((-.80 * gx - .30 * gy + .62) / k, .05, 1.2); g3 = lambda s: cv2.blur(np.hstack([h, h, h]), (s, s))[:, nx:2 * nx]; hollow = np.clip(.55 + .5 * (h - g3(201)) / 4, .25, 1)
    v = np.clip(.16 + body * (1 - gap) * (.36 + .56 * top + .10 * lump + .09 * leaf), .08, 1.25); col = np.float32((.072, .30, .205))[None, None] * v[..., None] * shade[..., None] + np.float32((.03, .10, .085))[None, None] * np.clip(top * body - .55, 0, 1)[..., None]
    col *= ((.40 + .90 * sun) * (.62 + .48 * hollow))[..., None]
    wood = np.clip((noise(h.shape, (60, 45), 11) + (Y - 350) / 60) * 1.2 - 1.6 * np.exp(-(wrap(X - 118) / 26) ** 2) - 1.2 * np.exp(-(wrap(X - 262) / 20) ** 2), 0, 1) * (Y > 215); col = col * (1 - .8 * wood[..., None]) + np.float32((.035, .085, .06)) * .8 * wood[..., None]
    # from the front to the back: whatever rises above what is already there gets seen
    w, hh = W * OV, H * OV; sy = (FOOT - FOCUS * (h - EYE) / Y) * OV; top_ = np.minimum.accumulate(sy, 0); img, dep = np.zeros((hh, w, 3), np.float32), np.full((hh, w), 1e9, np.float32); sky = np.zeros(w); rows = -np.arange(hh)[::-1].astype(np.float32)
    for c in range(w): t = top_[:, c // 2]; i = np.minimum(np.searchsorted(-t, rows), ny - 1)[::-1]; img[:, c] = col[i, c // 2]; dep[:, c] = y[i]; sky[c] = t[-1]
    al = np.clip(np.arange(hh)[:, None] - sky[None] + .5, 0, 1).astype(np.float32); dep[al < .5] = 1e9; lit = np.zeros_like(img); AIR = np.float32((.38, .36, .29)); far = lambda b: np.clip((b - 150) / 1150, 0, .3)
    v = far(np.minimum(dep, FAR))[..., None]; img = (img * (1 - v) + AIR * v) * al[..., None]

    def put(q, n, a, b, metres, sink=.4, flip=False, wide=1.):
        """a picture (premultiplied) and its lights at a metres along and b metres away, so many metres high"""
        i, j = int(np.searchsorted(y, b)), int(a / dx) % nx; foot = int(sy[i, j] + sink * FOCUS / b * OV); ht = max(3, int(metres * FOCUS / b * OV)); wd = max(2, int(q.shape[1] * ht / q.shape[0] * wide))
        q = cv2.resize(q, (wd, ht), interpolation=cv2.INTER_AREA); n = None if n is None else cv2.resize(n, (wd, ht), interpolation=cv2.INTER_AREA)
        if foot - ht < 6: return              # no room above it: its crown would be cut off
        if flip: q = q[:, ::-1]
        xs = (np.arange(wd) + int(a / P * w) - wd // 2) % w; ys = np.arange(foot - ht, foot); ok = (ys >= 0) & (ys < hh); I = np.ix_(ys[ok], xs); see = (dep[I] >= b * .985)[..., None]; q = q[ok] * see; m = q[..., 3:]; v = far(b)
        img[I] = img[I] * (1 - m) + q[..., :3] * (1 - v) + AIR * v * m; al[I] = al[I] * (1 - m[..., 0]) + m[..., 0]; lit[I] *= 1 - m
        if n is not None: lit[I] += n[ok] * see

    pre = lambda q: np.dstack([q[..., :3] * q[..., 3:], q[..., 3]]).astype(np.float32)

    def needles(q, i=0):                           # the photo was taken in the mist: make the crowns dark and dense again
        a = np.clip((q[..., 3] - .28) / .34, 0, 1); L = q[..., :3].mean(2); g = np.clip((q[..., 1] - q[..., 2]) / .05 + .3, 0, 1)[..., None]; L = L / (cv2.blur(L * a, (41, 41)) / np.maximum(cv2.blur(a, (41, 41)), .02) + 1e-3)
        # and give them a top: the window it was cut out with is square
        u = np.abs(np.linspace(-1, 1, q.shape[1]))[None]; v = np.linspace(0, 1, 300)[:, None]; e = np.clip(.10 + (v / (.30, .20, .42)[i % 3]) ** (.75, .55, .9)[i % 3], 0, 1) * np.clip((.66 - v) / .12, 0, 1) + (v > .5) * .16; rough = cv2.GaussianBlur(np.random.default_rng(i).normal(size=a.shape), (0, 0), 5); a = a * np.clip((e - u + .9 * rough / rough.std() * .16) / .10, 0, 1)
        side = np.linspace(1.35, .70, q.shape[1])[None, :, None]; c = (np.float32((.045, .115, .075)) * g + np.float32((.075, .105, .135)) * (1 - g)) * np.clip(L, .3, 2)[..., None] ** 1.3 * side; return np.dstack([c * a[..., None], a]).astype(np.float32)

    t = cv2.imread(HERE + '/pines.png', -1).astype(np.float32) / 255; pine = [needles(t[:, a:a + b], i) for i, (a, b) in enumerate( ((0, 109), (109, 79), (188, 98), (286, 75), (361, 67), (428, 64), (492, 85), (577, 66), (643, 97), (740, 94)))]
    t = cv2.imread(HERE + '/trees.png', -1).astype(np.float32) / 255; tree = [pre(t[160 - b:, a:a + c] * np.float32((.42, .66, .62, 1))) for a, c, b in ((0, 90, 68), (90, 128, 80), (218, 75, 76), (293, 90, 84), (383, 109, 72))]
    things = []; at = lambda a, b: (min(int(np.searchsorted(y, b)), ny - 1), int((a % P) / dx) % nx)
    for i in range(5200):                     # the woods: closed, trees of all sizes with pines above them
        a, b = r.uniform(0, P), r.uniform(200, FAR - 2)
        if r.random() < wood[at(a, b)] ** 1.5: things.append((b, pine[r.integers(10)], None, a, r.uniform(9, 15), .5, r.random() < .5, 1.15) if r.random() < .30 else (b, tree[r.integers(5)], None, a, r.uniform(4, 9), 1., r.random() < .5, r.uniform(.8, 1.1)))
    crest = [(j * P / 400, y[np.argmin(sy[:, int(j * P / 400 / dx)] + 0 * y)]) for j in range(400)]
    for a, b in crest:                        # and pines in a line on the crests
        if r.random() < .62 * np.clip(.55 + .8 * np.sin(a / P * 6 * np.pi + 1) + .3 * np.sin(a / P * 14 * np.pi), 0, 1): things.append((min(b + r.uniform(-6, 5), FAR - 1), pine[r.integers(10)], None, a + r.normal(), r.uniform(9, 16), .5, r.random() < .5, 1.1))
    for a, b, n in ((60, 205, 3), (150, 190, 2), (232, 215, 4), (322, 168, 2), (285, 235, 3), (100, 262, 4)):      # a few stand in the tea, in small groups
        for i in range(n): things.append((b + r.uniform(-9, 9), pine[r.integers(10)], None, a + r.normal() * 5, r.uniform(9, 14), .5, r.random() < .5, 1.1))
    d, l = [cv2.imread(f'{work}/attaawun_{s}.png', -1).astype(np.float32) / 255 for s in ('day', 'night')]; b = 262; a = 172; q = pre(d); q[..., :3] *= .66; things.append((b, q, l[..., :3] * l[..., 3:] * .62, a, 21, .6, False, 1.))
    for i in range(46): s = r.choice((-1, 1)); things.append((b + r.uniform(3, 22), tree[r.integers(5)], None, a + r.normal() * 13, r.uniform(8, 14), 1.5, r.random() < .5, 1.))      # it stands in a grove
    for i in range(20): things.append((b - r.uniform(2, 7), tree[r.integers(5)], None, a + r.choice((-1, 1)) * r.uniform(4, 17), r.uniform(3, 6), 1., r.random() < .5, 1.1))
    # villas: little groups of them, half hidden among trees; (pixel across, pixel down, which one, mirrored)
    villa = [[cv2.imread(f'{work}/villa{i}_{s}.png', -1).astype(np.float32) / 255 for s in ('day', 'night')] for i in (1, 2, 3, 4)]; tall = (14, 14, 12, 14)
    for group in VILLAS:
        spots = [(u * P / W, float(dep[v * OV, u * OV]), i, f) for u, v, i, f in group]
        for a, b, i, f in spots:
            d, l = villa[i]; q = pre(d); q[..., :3] *= np.float32((.62, .60, .55)); things.append((b, q, l[..., :3] * l[..., 3:] * .9, a, tall[i] * (.62 + .28 * min(b / 300, 1)), .7, f, 1.))
            clear = lambda t: not (t[2] is None and t[0] < b and b - t[0] < 90 and abs(wrap(t[3] - a)) < 6); things[:] = [t for t in things if clear(t)]
        for a, b, i, f in spots:
            for k in range(9): things.append((b + r.uniform(4, 14), tree[r.integers(5)], None, a + r.normal() * 8, r.uniform(6, 11), 1.5, r.random() < .5, 1.))
            for k in range(3): things.append((b + r.uniform(5, 12), pine[r.integers(10)], None, a + r.normal() * 8, r.uniform(12, 16), .5, r.random() < .5, 1.1))
            for s in (-1, 1): things.append((b - r.uniform(1, 4), tree[r.integers(5)], None, a + s * r.uniform(5, 8), r.uniform(2.5, 4.5), .8, r.random() < .5, 1.1))
    for b, q, n, a, m, s, f, u in sorted(things, key=lambda v: -v[0]): put(q, n, a % P, b, m, s, f, u)

    q = cv2.resize(np.dstack([img, al]).astype(np.float32), (W, H), interpolation=cv2.INTER_AREA); m = q[..., :3].mean(2).sum() / q[..., 3].sum(); print(len(things), 'things, brightness', m); q[..., :3] = np.minimum(q[..., :3] * .275 / m, q[..., 3:])
    save('teh_near.webp', q, 86); cv2.imwrite(TEX + 'teh_lights.webp', to(cv2.resize(lit, (W, H), interpolation=cv2.INTER_AREA)), [cv2.IMWRITE_WEBP_QUALITY, 84])
    f, hi = panorama.draw(work + '/dem', -6.680, 106.940, 170, 100, near=3000); cv2.imwrite(TEX + 'teh_far.webp', f, [cv2.IMWRITE_WEBP_QUALITY, 82])


if __name__ == '__main__': main(sys.argv[1])
