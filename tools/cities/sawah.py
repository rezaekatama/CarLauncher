"""The paddies: python3 sawah.py <work folder> (with the landmarks in it, see make.sh)

Writes to assets/tex: sawah_row.webp (24 m of rice as it stands beside the road, green and ripe; the app plants rows
of it), sawah_near.webp (terraces with a village among palms), sawah_lights.webp (its windows
at night) and sawah_far.webp (Ciremai, whose shape is in ciremai.webp). All tile in x."""
import sys, cv2, numpy as np
from slope import FOOT, H, HERE, OV, TEX, W, Slope, house, noise, pre, read, save, to, trees

P, NEAR, FAR, STEP = 340., 60., 470., 2.1     # metres: the width of the piece, its first and last row, from terrace to terrace
wrap = lambda d: (d + P / 2) % P - P / 2
# along the piece, down it, which one, mirrored
VILLAGE = (((150, 170, 0, False), (218, 160, 1, True), (290, 168, 1, False), (90, 160, 1, False)), ((930, 172, 0, True), (1000, 164, 3, False), (1072, 172, 1, True)), ((1560, 158, 1, False), (1632, 166, 0, False), (1700, 160, 0, True)))
HUTS = ((430, 196), (690, 178), (1260, 190), (1850, 186), (1460, 200))


def rice():
    """2048 x 256 px = 24 m x 2 x 1.125 m: green rice, and ripe rice below it"""
    r = np.random.default_rng(8); s = 3; w = 2048 * s; m = w / 24.; out = []

    def stand(rows, base, n, tall, deep, light, ripe=False, lean=.5):
        h = rows * s; img, al = np.zeros((h, w, 3), np.float32), np.zeros((h, w), np.float32); under = int(h - tall * m * .55); al[under:] = 1; img[under:] = np.float32(deep) * np.linspace(1.1, .5, h - under)[:, None, None]
        for row in range(4):                  # clumps one behind the other, the last row first
            bright = (.50, .68, .84, 1.)[row]
            for x0 in (np.arange(n) + r.uniform(-.3, .3, n) + row * .25) * w / n:
                clump = r.uniform(.86, 1.1) * (1 - .03 * (3 - row)); tone = r.uniform(.86, 1.14)
                for _ in range(19):
                    a = r.normal() * lean; L = tall * m * clump * r.uniform(.72, 1.04); t = np.linspace(0, 1, 6); bow = a * L * (.25 * t + .75 * t ** 2.4) * .75; X = x0 + r.normal() * .05 * m + bow; Y = h - base * m - L * (t - .24 * min(abs(a), 1.2) * t ** 3)
                    c = np.float32(light) * bright * tone * r.uniform(.72, 1.22)
                    for k in range(5):
                        q = c * (.26 + .74 * ((k + .5) / 5) ** 1.1); p = np.int32([[X[k] * 8, Y[k] * 8], [X[k + 1] * 8, Y[k + 1] * 8]]); wd = 3 if k < 3 else 2
                        for o in ((0,) if 60 < X[k] < w - 60 else (-w, 0, w)): z = [p + np.int32([o * 8, 0])]; cv2.polylines(img, z, False, q.tolist(), wd, cv2.LINE_8, 3); cv2.polylines(al, z, False, 1., wd, cv2.LINE_8, 3)
                    if ripe and r.random() < .30:      # the ears hang over
                        x1, y1 = X[-1], Y[-1]; d = np.sign(a) or 1.; g = np.float32((.13, .50, .74)) * bright * r.uniform(.75, 1.2)
                        for k in range(7): u = k / 6; e = (int((x1 + d * u * 15) % w), int(y1 + 22 * u ** 1.7)); cv2.circle(img, e, 3, (g * (1 - .3 * (k % 2))).tolist(), -1); cv2.circle(al, e, 3, 1., -1)
        q = np.dstack([img * al[..., None], al]); return cv2.resize(q, (2048, 128), interpolation=cv2.INTER_AREA)

    out = [stand(96, 0, 104, .92, (.010, .045, .022), (.125, .64, .42)), stand(96, 0, 104, .90, (.015, .055, .050), (.095, .54, .72), True, .62)]
    q = np.vstack(out); save('sawah_row.webp', q, 86); return q


def land():
    nx, ny = W * OV // 2, 1640; x = np.arange(nx) * P / nx; y = np.linspace(NEAR, FAR, ny)[:, None]; h = np.zeros((ny, nx), np.float32)
    #      x    y   height  wide  deep
    for a, b, t, u, v in ((58, 330, 15, 60, 100), (150, 400, 16, 52, 90), (235, 300, 11, 46, 80), (300, 420, 21, 60, 90), (20, 440, 14, 50, 60)):
        h += t * np.exp(-(np.abs(wrap(x - a)) / u) ** 2.2 - (np.abs(y - b) / v) ** 2.2)
    return x, y[:, 0], h + (y - NEAR) * .032 + (1.1 * noise(h.shape, (34, 90), 1) + .35 * noise(h.shape, (11, 40), 2)) * np.clip((y - 80) / 80, 0, 1)


def main(work):
    r = np.random.default_rng(31); rice()
    x, y, g = land(); ny, nx = g.shape; dx, dy = P / nx, y[1] - y[0]; X, Y = np.meshgrid(x, y); g = np.maximum.accumulate(g, 0) * .8 + g * .2
    # terraces: a steep bank, then a field that still leans to the road a little, or it could not be seen from there
    u = g / STEP; lev = np.floor(u); f = u - lev; BANK = .14; rise = np.clip(f / BANK, 0, 1); h = (lev + .34 * rise + .66 * f) * STEP
    gx = (np.roll(g, -1, 1) - np.roll(g, 1, 1)) / (2 * dx); gy = np.gradient(g, dy, axis=0); steep = np.sqrt(gx ** 2 + gy ** 2) + 1e-3
    # plots along each terrace, with a low bank between them, in every stage
    lv = lev.astype(int) % 64; wide = r.uniform(17, 34, 64)[lv]; n = np.round(P / wide); s0 = (X + 5 * noise(h.shape, (30, 60), 5)) / P * n + r.uniform(0, 1, 64)[lv]; cell = np.floor(s0); e = np.abs(s0 - np.round(s0)) * P / n
    kind = r.random((64, 32))[lv, (cell % n).astype(int) % 32]; tone = r.uniform(.84, 1.16, (64, 32))[lv, (cell % n).astype(int) % 32]
    lip = np.clip(1.4 - (1 - f) * STEP / steep / 1.0, 0, 1); side = np.clip(1.5 - e / .45, 0, 1) * (f > BANK); bank = (f < BANK) * 1.
    leaf, lump = noise(h.shape, 1.0, 6), noise(h.shape, (6, 5), 7); tuft = .5 + .5 * np.sin((f / BANK if 0 else Y * 2 * np.pi / 1.3) + .8 * noise(h.shape, (20, 8), 8))
    col = np.zeros(h.shape + (3,), np.float32); solid = np.ones(h.shape, np.float32); v = (.80 + .16 * leaf + .10 * lump + .20 * (tuft - .5))[..., None]
    lush, light, ripe, cut = np.float32((.065, .285, .170)), np.float32((.095, .42, .29)), np.float32((.085, .37, .47)), np.float32((.12, .20, .26)); wet = kind < .26
    for want, c in ((kind >= .26, lush), (kind >= .56, light), (kind >= .80, ripe), (kind >= .97, cut)): col = np.where(want[..., None], c * v, col)
    young = np.clip(.34 + .40 * (tuft - .5) + .16 * leaf + .10 * lump, 0, .8) * np.clip((f - BANK) / .25, .35, 1)      # just planted: tufts in still water
    col = np.where(wet[..., None], light * .95 * young[..., None] + np.float32((.34, .32, .28)) * .62 * (1 - young[..., None]), col); solid = np.where(wet, .62 + .38 * young, solid)
    col *= tone[..., None]; grass = np.float32((.075, .26, .20)) * (.85 + .22 * leaf + .12 * lump)[..., None]
    earth = np.clip(.5 + .8 * noise(h.shape, (14, 3), 9), 0, 1)[..., None] * .35; wall = (grass * (1 - earth) + np.float32((.085, .15, .19)) * earth) * (.62 + .45 * rise)[..., None]
    m = np.maximum(lip, side)[..., None]; col = col * (1 - m) + grass * 1.35 * m; col = np.where(bank[..., None] > 0, wall, col); solid = np.where((m[..., 0] > .3) | (bank > 0), 1, solid)
    col *= (.55 + .45 * np.clip((f - BANK) / .10, 0, 1) * (f > BANK) + .45 * bank)[..., None]      # the shade at the foot of what grows there
    sun = np.clip((-.9 * gx - .3 * gy + .85), .45, 1.25); col *= sun[..., None]
    wood = np.clip((noise(h.shape, (50, 40), 11) + (Y - 400) / 35) * 1.3, 0, 1) * (Y > 300); w_ = wood[..., None]; col = col * (1 - .8 * w_) + np.float32((.035, .085, .06)) * .8 * w_; solid = np.maximum(solid, np.clip(wood * 3, 0, 1))
    s = Slope(x, y, h, col, np.float32((.40, .37, .30)), lambda b: np.clip((b - 170) / 1200, 0, .26), solid)

    tree = trees(); t = read(HERE + '/palms.png'); palm = [pre(t[:, a:a + b] * np.float32((.62, .72, .62, 1))) for a, b in ((0, 119), (121, 108), (231, 98), (331, 100), (433, 108))]; banana = [pre(t[70:, a:a + b] * np.float32((.40, .66, .55, 1))) for a, b in ((543, 86), (631, 63), (696, 88), (786, 109), (897, 148))]
    things = []; one = lambda l: l[r.integers(len(l))]; flip = lambda: r.random() < .5
    for i in range(5200):                     # woods where the fields end, with palms above them
        a, b = r.uniform(0, P), r.uniform(290, FAR - 2)
        if r.random() < wood[s.at(a, b)] ** 1.4: things.append((b, one(palm), None, a, r.uniform(10, 16), .5, flip(), 1.) if r.random() < .10 else (b, one(tree), None, a, r.uniform(4, 9), 1., flip(), r.uniform(.8, 1.1)))
    for i in range(46):                       # palms along the banks, alone or two together
        a, b = r.uniform(0, P), r.uniform(150, 380)
        for k in range(r.integers(1, 3)): things.append((b + k * 2, one(palm), None, a + r.normal() * 3, r.uniform(9, 15), .5, flip(), 1.))
    for i in range(60): things.append((r.uniform(170, 400), one(tree), None, r.uniform(0, P), r.uniform(1.6, 4), .5, flip(), 1.2))      # and scrub
    home = [house(work, n) for n in ('kampung1', 'kampung2', 'saung', 'musala')]; tall = (8.5, 9, 5, 13)
    for group in VILLAGE:
        spots = [(u * P / W, float(s.dep[v * OV, u * OV]), i, f) for u, v, i, f in group]; print([(round(a), round(b)) for a, b, i, f in spots])
        spots = [(a, b, i, f) for a, b, i, f in spots if b < FAR]
        for a, b, i, f in spots:
            things[:] = [t for t in things if not (t[2] is None and t[0] < b and b - t[0] < 120 and abs(wrap(t[3] - a)) < 7)]
        for a, b, i, f in spots:
            q, l = home[i]; q = q.copy(); q[..., :3] *= np.float32((.62, .60, .56)); things.append((b, q, l * .9, a, tall[i] * 1.12, .5, f, 1.))
            for k in range(9): things.append((b + r.uniform(4, 14), one(tree), None, a + r.normal() * 9, r.uniform(5, 9), 1., flip(), 1.))
            for k in range(3): things.append((b + r.uniform(3, 12), one(palm), None, a + r.normal() * 9, r.uniform(12, 18), .5, flip(), 1.))
            for k in range(2): things.append((b + r.uniform(1, 5), one(banana), None, a + r.choice((-1, 1)) * r.uniform(6, 10), r.uniform(3, 4.6), .6, flip(), 1.))
            for e in (-1, 1): things.append((b - r.uniform(1, 3), one(banana + tree), None, a + e * r.uniform(6, 9), r.uniform(1.8, 3), .6, flip(), 1.1))
    for u, v in HUTS: a, b = u * P / W, float(s.dep[v * OV, u * OV]); things[:] = [t for t in things if not (t[2] is None and t[0] < b and abs(wrap(t[3] - a)) < 3)]; q, l = home[2]; q = q.copy(); q[..., :3] *= .72; things.append((b, q, l * .5, a, 5.2, .3, flip(), 1.))
    for b, q, n, a, m, z, f, u in sorted(things, key=lambda v: -v[0]): s.put(q, n, a % P, b, m, z, f, u)
    s.write('sawah', .27)

    # Ciremai: woods on its lower slopes, gullies that run down from the top, haze only at its foot
    q = read(HERE + '/ciremai.webp'); al = q[..., 3]; c = q[..., :3]; yy = np.arange(H)[:, None] / H; top = np.argmax(al > .5, 0)[None] / H; d = np.clip((yy - top) / (1 - top), 0, 1); L = c.mean(2); flat = cv2.GaussianBlur(np.hstack([L] * 3), (0, 0), 24)[:, W:2 * W]
    peak = 590; run = (np.arange(W)[None] - peak) / (30 + 900 * np.clip(yy - .02, .02, 1)); line = noise((8, 4096), (5, .1), 4)[2] * .6 + noise((8, 4096), (14, .1), 5)[2]; gully = cv2.remap(np.tile(line, (4, 1)).astype(np.float32), ((run * 420 + 2048) % 4095).astype(np.float32), np.full(run.shape, 1, np.float32), cv2.INTER_LINEAR); on = np.exp(-((np.arange(W)[None] - peak) / 420) ** 4)
    speck = noise((H, W), (1.4, .9), 6) * .55 + noise((H, W), (5, 2.5), 7) * .45; k = np.clip(1 + (L / np.maximum(flat, .02) - 1) * 2.0, .5, 1.7) * (1 + .06 * gully * on * np.clip(d * 4, 0, 1)) * (1 + .06 * speck)
    base = np.float32((.200, .205, .150)) * (1 - d[..., None]) + np.float32((.125, .195, .130)) * d[..., None]; c = base * k[..., None]; m = np.clip((yy - .80) / .2, 0, 1)[..., None] * .35; c = c * (1 - m) + np.float32((.42, .38, .31)) * m
    cv2.imwrite(TEX + 'sawah_far.webp', to(np.dstack([c * .25 / ((c.mean(2) * al).sum() / al.sum()), al])), [cv2.IMWRITE_WEBP_QUALITY, 84])


if __name__ == '__main__': main(sys.argv[1])
