"""Bridges for the city scenery, drawn flat: Pasupati (Bandung), Suramadu (Surabaya), Ampera (Palembang)."""
import cv2, numpy as np
S = 6
BIG = 1.28       # as in landmarks.html


class Sheet:
    def __init__(s, w, h): s.w, s.h = w, h; s.c = np.zeros((h * S, w * S, 3), np.float32); s.a = np.zeros((h * S, w * S), np.float32); s.n = np.zeros_like(s.c)

    def poly(s, pts, col, glow=(0, 0, 0), al=1.):
        m = np.zeros(s.a.shape, np.uint8); cv2.fillPoly(m, [np.int32([(x * S, y * S) for x, y in pts])], 1); m = m > 0
        s.c[m] = col; s.n[m] = glow; s.a[m] = np.maximum(s.a[m], al)

    def line(s, p, q, width, col, glow=(0, 0, 0), al=1.):
        d = np.float32(q) - np.float32(p); k = np.float32((-d[1], d[0])) / max(np.hypot(*d), 1e-6) * width / 2; s.poly([p + k, q + k, q - k, p - k], col, glow, al)

    def done(s):
        q = lambda v: cv2.resize(v, (int(s.w * BIG), int(s.h * BIG)), interpolation=cv2.INTER_AREA)
        al = q(s.a); return np.dstack([q(s.c * s.a[..., None]) / np.maximum(al, 1e-3)[..., None], al]).clip(0, 1), q(s.n).clip(0, 1)


GREY, DARK = (.78, .80, .82), (.52, .55, .57)


def deck(b, y, t, lamp, col=GREY):
    b.poly([(0, y), (b.w, y), (b.w, y + t), (0, y + t)], col, tuple(.16 * v for v in lamp)); b.poly([(0, y + t * .6), (b.w, y + t * .6), (b.w, y + t), (0, y + t)], DARK)
    for x in np.arange(4, b.w, 9.): b.line((x, y - 4.5), (x, y), .5, DARK); b.poly([(x - .9, y - 5.4), (x + .9, y - 5.4), (x + .9, y - 4.3), (x - .9, y - 4.3)], (.9, .9, .9), lamp)


def pasupati():
    b = Sheet(270, 118); y, warm = 80, (.45, .78, 1.); X = 135
    for x in (22, 78, 192, 248): b.poly([(x - 3, y + 4), (x + 3, y + 4), (x + 2.4, 118), (x - 2.4, 118)], GREY, (.10, .13, .16))
    for i in range(12):                              # the stays, red at night
        for s in (-1, 1): b.line((X, 10 + i * 2.6), (X + s * (112 - i * 8), y), .7, (.60, .62, .86), (.18, .18, .95), .95)
    deck(b, y, 6, warm); b.poly([(X - 2.2, 3), (X + 2.2, 3), (X + 4.6, 118), (X - 4.6, 118)], (.86, .88, .90), (.62, .42, .95)); b.poly([(X + .6, 3), (X + 2.2, 3), (X + 4.6, 118), (X + 1.2, 118)], (.66, .68, .71), (.48, .30, .75)); return b.done()


def suramadu():
    b = Sheet(400, 128); y, warm = 92, (.55, .82, 1.)
    for X in (118, 282):
        for i in range(14):
            for s in (-1, 1): b.line((X, 12 + i * 2.4), (X + s * (82 - i * 5.0), y), .6, (.88, .88, .90), (1., .62, .25), .95)
    for x in (16, 384): b.poly([(x - 3, y), (x + 3, y), (x + 3, 128), (x - 3, 128)], GREY, (.1, .1, .1))
    deck(b, y, 5, warm)
    for X in (118, 282):
        for s in (-1, 1): b.poly([(X + s * 1.6 - 1.7, 4), (X + s * 1.6 + 1.7, 4), (X + s * 6 + 2.2, 128), (X + s * 6 - 2.2, 128)], (.88, .88, .87) if s < 0 else (.70, .70, .70), (.95, .60, .35) if s < 0 else (.70, .42, .25))
        for v in (14, 56, 98): b.poly([(X - 6, v), (X + 6, v), (X + 6, v + 3), (X - 6, v + 3)], (.80, .80, .80), (.8, .5, .3))
        cv2.circle(b.n, (int(X * S), 4 * S), S, (.2, .2, 1.), -1)
    return b.done()


def ampera():
    b = Sheet(330, 118); y, warm, red, dim = 84, (.42, .74, 1.), (.17, .17, .72), (.12, .12, .50)
    for x in (12, 60, 270, 318): b.poly([(x - 5, y + 4), (x + 5, y + 4), (x + 5, 118), (x - 5, 118)], GREY, (.1, .12, .14))
    for i in range(8):                               # girders of the approaches
        for x0 in (0, 226): u = x0 + i * 13; b.line((u, y - 7), (u + 6.5, y), .9, red, (.05, .08, .45)); b.line((u + 6.5, y), (u + 13, y - 7), .9, red, (.05, .08, .45))
    deck(b, y, 6, warm, red)
    for X in (112, 218):
        for s in (-1, 1): b.poly([(X + s * 9 - 3.4, 12), (X + s * 9 + 3.4, 12), (X + s * 9 + 3.4, 118), (X + s * 9 - 3.4, 118)], red if s < 0 else dim, (.16, .20, 1.) if s < 0 else (.10, .13, .72))
        for v in (12, 40, 62): b.poly([(X - 12, v), (X + 12, v), (X + 12, v + 6), (X - 12, v + 6)], red, (.14, .18, .9))
        b.poly([(X - 14, 5), (X + 14, 5), (X + 14, 12), (X - 14, 12)], (.80, .84, .86), (.35, .70, 1.)); b.poly([(X - 6, 21), (X + 6, 21), (X + 6, 33), (X - 6, 33)], (.86, .88, .88), (.7, .9, 1.))
    b.poly([(125, 14), (205, 14), (205, 18), (125, 18)], red, (.14, .18, .9)); return b.done()


def all_bridges(): return {'pasupati': pasupati(), 'suramadu': suramadu(), 'ampera': ampera()}


if __name__ == '__main__':
    import sys
    o = []
    for bg, k in ((np.float32((.92, .80, .66)), 0), (np.float32((.16, .08, .05)), 1)):
        o.append(np.hstack([np.vstack([np.ones((164 - c.shape[0], c.shape[1], 3)) * bg, c[..., :3] * c[..., 3:] * (1 - .9 * k) + bg * (1 - c[..., 3:]) + n * k]) for c, n in all_bridges().values()]))
    cv2.imwrite(sys.argv[1], cv2.resize((np.vstack(o) * 255).clip(0, 255).astype(np.uint8), None, fx=1.5, fy=1.5))
