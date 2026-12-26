"""Slopes seen from the road, painted from the front to the back, with trees and houses on them. Tiles in x."""
import os, cv2, numpy as np

HERE = os.path.dirname(os.path.abspath(__file__)); TEX = HERE + '/../../app/src/main/assets/tex/'
W, H, OV = 2048, 256, 2                       # pixels, and how much finer it is drawn first
FOCUS, EYE, FOOT = 1473., 1., 246             # px per unit of slope and eye height as in world.vert, row of the horizon
to = lambda v: (v * 255).clip(0, 255).round().astype(np.uint8)
pre = lambda q: np.dstack([q[..., :3] * q[..., 3:], q[..., 3]]).astype(np.float32)
read = lambda f: cv2.imread(f, -1).astype(np.float32) / 255


def save(name, q, quality):                   # premultiplied in; colour also where it is clear, or the edges get dark
    al = q[..., 3:]; f = cv2.blur(q, (31, 31)); c = np.where(al > .02, q[..., :3] / np.maximum(al, 1e-3), f[..., :3] / np.maximum(f[..., 3:], 1e-3)); cv2.imwrite(TEX + name, to(np.dstack([c, al])), [cv2.IMWRITE_WEBP_QUALITY, quality])


def noise(shape, s, seed):                    # smooth, repeats in x; s across and down
    s = s if isinstance(s, tuple) else (s, s); v = np.random.default_rng(seed).normal(size=shape).astype(np.float32); v = np.hstack([v, v, v]); v = cv2.GaussianBlur(v, (0, 0), sigmaX=s[0], sigmaY=s[1]); v = v[:, shape[1]:2 * shape[1]]; return v / v.std()


class Slope:
    def __init__(self, x, y, h, col, air, far, solid=None):
        """x, y: metres along and away; h, col: height and colour of every spot; far(b): how much of the colour of the
        air lies over what is b metres away; solid: less than 1 where the sky is to shine through, as in water"""
        self.x, self.y, self.dx, self.P, self.air, self.far = x, y, x[1] - x[0], (x[1] - x[0]) * len(x), air, far; ny, nx = h.shape; w, hh = W * OV, H * OV
        # from the front to the back: whatever rises above what is already there gets seen
        self.sy = sy = (FOOT - FOCUS * (h - EYE) / y[:, None]) * OV; top_ = np.minimum.accumulate(sy, 0); img, dep = np.zeros((hh, w, 3), np.float32), np.full((hh, w), 1e9, np.float32); sky = np.zeros(w); rows = -np.arange(hh)[::-1].astype(np.float32); so = np.ones((hh, w), np.float32)
        for c in range(w):
            t = top_[:, c // 2]; i = np.minimum(np.searchsorted(-t, rows), ny - 1)[::-1]; img[:, c] = col[i, c // 2]; dep[:, c] = y[i]; sky[c] = t[-1]
            if solid is not None: so[:, c] = solid[i, c // 2]
        al = np.clip(np.arange(hh)[:, None] - sky[None] + .5, 0, 1).astype(np.float32); dep[al < .5] = 1e9; v = far(np.minimum(dep, y[-1]))[..., None]; al *= so
        self.img, self.al, self.dep, self.lit = (img * (1 - v) + air * v) * al[..., None], al, dep, np.zeros_like(img)

    def at(self, a, b): return min(int(np.searchsorted(self.y, b)), len(self.y) - 1), int((a % self.P) / self.dx) % len(self.x)

    def put(self, q, n, a, b, metres, sink=.4, flip=False, wide=1.):
        """a picture (premultiplied) and its lights at a metres along and b metres away, so many metres high"""
        w, hh = W * OV, H * OV; i, j = int(np.searchsorted(self.y, b)), int(a / self.dx) % len(self.x); foot = int(self.sy[i, j] + sink * FOCUS / b * OV); ht = max(3, int(metres * FOCUS / b * OV)); wd = max(2, int(q.shape[1] * ht / q.shape[0] * wide))
        q = cv2.resize(q, (wd, ht), interpolation=cv2.INTER_AREA); n = None if n is None else cv2.resize(n, (wd, ht), interpolation=cv2.INTER_AREA)
        if foot - ht < 6: return              # no room above it: its crown would be cut off
        if flip:
            q = q[:, ::-1]; n = None if n is None else n[:, ::-1]
        xs = (np.arange(wd) + int(a / self.P * w) - wd // 2) % w; ys = np.arange(foot - ht, foot); ok = (ys >= 0) & (ys < hh); I = np.ix_(ys[ok], xs); see = (self.dep[I] >= b * .985)[..., None]; q = q[ok] * see; m = q[..., 3:]; v = self.far(b)
        self.img[I] = self.img[I] * (1 - m) + q[..., :3] * (1 - v) + self.air * v * m; self.al[I] = self.al[I] * (1 - m[..., 0]) + m[..., 0]; self.lit[I] *= 1 - m
        if n is not None: self.lit[I] += n[ok] * see

    def write(self, name, light):
        q = cv2.resize(np.dstack([self.img, self.al]).astype(np.float32), (W, H), interpolation=cv2.INTER_AREA); m = q[..., :3].mean(2).sum() / q[..., 3].sum(); q[..., :3] = np.minimum(q[..., :3] * light / m, q[..., 3:])
        save(name + '_near.webp', q, 86); cv2.imwrite(TEX + name + '_lights.webp', to(cv2.resize(self.lit, (W, H), interpolation=cv2.INTER_AREA)), [cv2.IMWRITE_WEBP_QUALITY, 84])


def trees():
    t = read(HERE + '/trees.png'); return [pre(t[160 - b:, a:a + c] * np.float32((.42, .66, .62, 1))) for a, c, b in ((0, 90, 68), (90, 128, 80), (218, 75, 76), (293, 90, 84), (383, 109, 72))]


def house(work, name):                        # by day, and its lights
    d, l = [read(f'{work}/{name}_{s}.png') for s in ('day', 'night')]; return pre(d), l[..., :3] * l[..., 3:]
