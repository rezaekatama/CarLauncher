"""Buildings for the city scenery: towers, flats, shophouses, houses. Each is a picture by day (BGRA, straight alpha)
and its lights at night (BGR on black), drawn at twice the size it is shown."""
import cv2, numpy as np

S = 4            # drawn this much larger, then reduced
GLASS = [(.52, .40, .27), (.50, .43, .28), (.42, .36, .30), (.60, .50, .38), (.36, .28, .20), (.50, .46, .36)]      # BGR
STONE = [(.62, .70, .76), (.74, .78, .80), (.55, .61, .68), (.66, .72, .74), (.50, .58, .68), (.80, .83, .84)]
WARM, WHITE, COOL = (.42, .74, 1.), (.74, .90, 1.), (1., .86, .70)
LED = [(1., .75, .20), (1., .35, .75), (.25, .70, 1.), (.95, .95, .95), (.45, .25, 1.), (.55, 1., .35)]


def tower(r, w, h, kind, crown, split=.6, lit=.5, led=None, sign=None):
    """w, h in shown pixels. The wall on the left has the light."""
    top = 34                                         # room for spires
    W, H = int((w + 8) * S), int((h + top) * S)
    c = np.zeros((H, W, 3), np.float32); a = np.zeros((H, W), np.float32); n = np.zeros((H, W, 3), np.float32)
    base = np.float32((GLASS if kind in ('glass', 'round') else STONE)[r.integers(6)]) * r.uniform(.85, 1.1)

    def block(x0, x1, y0, y1, slant=0.):
        """walls from x0 to x1 (shown px), y0 (roof) to y1; slant: how far the roof drops to the right"""
        X0, X1, Y0, Y1 = [int(round(v * S)) for v in (x0 + 4, x1 + 4, y0 + top, y1 + top)]
        ww, hh = X1 - X0, Y1 - Y0
        yy, xx = np.mgrid[0:hh, 0:ww].astype(np.float32) / S
        wide = x1 - x0; edge = wide * split; left = xx < edge
        fl, cw = 3.2, (2.6 if kind != 'flats' else 3.4)      # a storey, a window
        fy, fx = (yy % fl) / fl, (xx % cw) / cw
        up = 1 - yy / max(h, 1)                              # glass takes its light from the sky: brighter further up
        if kind == 'round':
            u = xx / wide * 2 - 1; shade = .55 + .55 * np.sqrt(np.clip(1 - (u + .35) ** 2 / 1.9, 0, 1))
        else:
            shade = np.where(left, 1., .60)
        t = shade[..., None] * base
        if kind in ('glass', 'round'):
            sheen = .75 + .55 * up ** 1.3 + .10 * np.sin(yy * .11 + xx * .05 + r.uniform(0, 6))
            t = t * sheen[..., None]; t *= (1 - .22 * (fy > .78))[..., None] * (1 - .10 * (fx > .8))[..., None]
            win = (fy < .78) & (fx < .82)
        elif kind == 'ribbon':
            win = fy < .55; t = np.where(win[..., None], t * np.float32((.62, .50, .42)), t)
        elif kind == 'grid':
            win = (fy > .2) & (fy < .8) & (fx > .2) & (fx < .85); t = np.where(win[..., None], t * np.float32((.58, .48, .42)), t)
        else:                                                # flats: columns of balconies
            bay = ((xx / cw).astype(int) % 3) == 2
            win = (fy > .15) & (fy < .8) & (fx > .15) & (fx < .85); t = np.where(win[..., None], t * np.where(bay, .45, .66)[..., None], t); t *= (1 - .12 * bay)[..., None]
        m = (yy >= slant * xx / wide).astype(np.float32)
        cells = r.random((int(hh / S / fl) + 2, int(wide / cw) + 2)); rows = r.random((cells.shape[0], 1)); some = lit * (.55 + .9 * rows)
        if kind in ('ribbon', 'glass'): cells = np.repeat(cells[:, ::3], 3, 1)[:, :cells.shape[1]]
        pick = r.random(cells.shape); tint = np.where(pick[..., None] < .5, WARM, np.where(pick[..., None] < .85, WHITE, COOL)); power = np.where(cells < some, r.uniform(.35, 1., cells.shape), 0)
        iy, ix = (yy / fl).astype(int), (xx / cw).astype(int); g = tint[iy, ix] * (power[iy, ix] * win * np.where(left, 1, .8))[..., None]
        foot = np.clip((yy + y0) / h, 0, 1); t = t * (1 - .15 * foot[..., None])
        if led is not None:                                  # a line of light up every edge
            for e in (.5, edge, wide - .5): g += np.float32(led) * (np.abs(xx - e) < .55)[..., None] * .9
            g += np.float32(led) * (yy - slant * xx / wide < 1.2)[..., None]
        o = m[..., None]; c[Y0:Y1, X0:X1] = c[Y0:Y1, X0:X1] * (1 - o) + t * o; n[Y0:Y1, X0:X1] = n[Y0:Y1, X0:X1] * (1 - o) + g * o; a[Y0:Y1, X0:X1] = np.maximum(a[Y0:Y1, X0:X1], m)

    def rod(x, y0, y1, half, red=True):
        X = (x + 4) * S; q = np.zeros((H, W), np.float32)
        cv2.fillPoly(q, [np.int32([(X - half * S, (y1 + top) * S), (X + half * S, (y1 + top) * S), (X + .3 * S, (y0 + top) * S), (X - .3 * S, (y0 + top) * S)])], 1.)
        c[q > 0] = base * .7 + .1; a[:] = np.maximum(a, q)
        if red: cv2.circle(n, (int(X), int((y0 + top) * S)), int(1.1 * S), (.15, .15, 1.), -1)

    if crown == 'steps':
        block(w * .22, w * .78, 0, h); block(w * .10, w * .90, h * .10, h); block(0, w, h * .24, h); rod(w / 2, -16, 0, 1.)
    elif crown == 'spire':
        block(w * .16, w * .84, h * .04, h); block(0, w, h * .12, h); rod(w / 2, -32, h * .05, w * .10)
    elif crown == 'slant': block(0, w, 0, h, slant=w * .5)
    elif crown == 'pen':                                      # a tip that narrows in curves
        for k in range(9): f = k / 9; block(w * .5 * (1 - f ** .55) * .9, w - w * .5 * (1 - f ** .55) * .9, h * .16 * f, h * .17)
        block(0, w, h * .16, h); rod(w * .5, -30, h * .03, 1.2)
    elif crown == 'twin':
        block(0, w * .44, 0, h); block(w * .56, w, h * .07, h); block(w * .3, w * .7, h * .55, h * .60); block(-0., w, h * .88, h)
    elif crown == 'box':
        block(w * .2, w * .7, -6, 2); block(0, w, 0, h); rod(w * .45, -16, -6, .5)
    elif crown == 'disc':
        block(w * .3, w * .7, -5, 2); block(0, w, 0, h); X0, X1 = int((w * .12 + 4) * S), int((w * .88 + 4) * S); Y = int((top - 6) * S); c[Y:Y + S, X0:X1] = .75; a[Y:Y + S, X0:X1] = 1
    else: block(0, w, 0, h)
    if sign is not None:
        x0, x1 = int((w * split * .22 + 4) * S), int((w * split * .80 + 4) * S); y = int((h * (.13 if crown in ('steps', 'spire') else .03) + 3 + top) * S); y += int(h * .14 * S) if crown in ('steps', 'pen') else 0
        n[y:y + 3 * S, x0:x1] = np.float32(sign) * 1.1; c[y:y + 3 * S, x0:x1] = np.float32(sign) * .6 + .2
    return pack(c, a, n)


def pack(c, a, n):
    q = lambda v: cv2.resize(v, (v.shape[1] // S * 2 // 2, v.shape[0] // S), interpolation=cv2.INTER_AREA)
    al = q(a); col = q(c * a[..., None]) / np.maximum(al, 1e-3)[..., None]
    return np.dstack([col, al]).clip(0, 1).astype(np.float32), q(n * a[..., None]).clip(0, 1).astype(np.float32)


def shops(r, w, h):
    """A row of shophouses: narrow fronts, each its own colour, with signs."""
    W, H = int(w * S), int((h + 6) * S); c = np.zeros((H, W, 3), np.float32); a = np.zeros((H, W), np.float32); n = c.copy(); x = 0
    while x < w - 5:
        ww = min(w - x, r.uniform(9, 15)); hh = h * r.uniform(.72, 1.); y0 = h + 6 - hh; col = np.float32([(.72, .80, .84), (.60, .72, .80), (.70, .74, .70), (.55, .66, .80), (.80, .82, .84)][r.integers(5)]) * r.uniform(.8, 1.05)
        X0, X1, Y0 = int(x * S), int((x + ww) * S), int(y0 * S); c[Y0:, X0:X1] = col; a[Y0:, X0:X1] = 1
        if r.random() < .55: c[Y0:Y0 + int(2.5 * S), X0:X1] = np.float32((.24, .32, .56)) * r.uniform(.8, 1.1)      # tiles
        for s in range(int(hh // 6)):
            y = int((y0 + 3.2 + s * 6) * S); ground = s == int(hh // 6) - 1
            for k in range(3):
                u = int((x + 1 + k * (ww - 2) / 3) * S); e = int(u + (ww - 2) / 3 * S * .72); c[y:y + int(3 * S), u:e] = col * .4
                if r.random() < (.95 if ground else .45): n[y:y + int(3 * S), u:e] = np.float32(WARM if r.random() < .6 else WHITE) * r.uniform(.5, 1.)
            if ground: g = np.float32(LED[r.integers(6)]); c[y - S * 2:y - S // 2, X0 + S:X1 - S] = g * .5 + .2; n[y - S * 2:y - S // 2, X0 + S:X1 - S] = g
        c[Y0:, X1 - S // 2:X1] *= .6; x += ww
    return pack(c, a, n)


def houses(r, w, h):
    """Low roofs of clay tiles behind each other."""
    W, H = int(w * S), int(h * S); c = np.zeros((H, W, 3), np.float32); a = np.zeros((H, W), np.float32); n = c.copy()
    for i in range(int(w / 7)):
        ww = r.uniform(18, 30); x = r.uniform(ww * .5, w - ww * .5); y = h * (.30 + .62 * i / (w / 7)); rh = ww * .28
        P = lambda *p: np.int32([(int((x + u * ww) * S), int((y + v * rh) * S)) for u, v in p]); m = np.zeros((H, W), np.uint8)
        cv2.fillPoly(m, [P((-.42, 0), (.42, 0), (.42, 3), (-.42, 3))], 1); wall = np.float32((.66, .74, .78)) * r.uniform(.75, 1.05); c[m > 0] = wall; a[m > 0] = 1; n[m > 0] = 0
        for u in (-.28, .02):
            q = np.zeros_like(m); cv2.fillPoly(q, [P((u, .3), (u + .2, .3), (u + .2, 1.1), (u, 1.1))], 1); c[q > 0] = wall * .4
            if r.random() < .6: n[q > 0] = np.float32(WARM) * r.uniform(.5, 1.)
        m[:] = 0; cv2.fillPoly(m, [P((-.5, .08), (-.24, -1), (.24, -1), (.5, .08))], 1); yy = np.arange(H)[:, None] / S; t = np.float32((.17, .24, .42)) * r.uniform(.75, 1.15)
        c[m > 0] = (np.broadcast_to((.86 + .14 * np.sin(yy * 5))[..., None], c.shape) * t)[m > 0]; a[m > 0] = 1; n[m > 0] = 0
    return pack(c, a, n)


def all_buildings():
    r = np.random.default_rng(42); o = {}
    # name: (width, height, kind, crown, split, lit, led, sign)
    T = [(46, 210, 'glass', 'pen', .55, .62, LED[3], None), (40, 196, 'glass', 'spire', .6, .55, LED[0], None), (52, 178, 'glass', 'slant', .62, .60, None, LED[2]), (44, 186, 'glass', 'steps', .58, .55, LED[1], None),
         (58, 160, 'glass', 'none', .7, .62, None, LED[4]), (42, 168, 'round', 'disc', .6, .58, LED[2], None), (60, 172, 'glass', 'twin', .6, .55, None, None), (38, 150, 'ribbon', 'box', .6, .58, None, LED[0]),
         (48, 142, 'glass', 'box', .55, .60, LED[0], None), (54, 128, 'ribbon', 'disc', .66, .52, None, LED[2]), (40, 158, 'flats', 'box', .6, .48, None, None), (46, 138, 'flats', 'none', .55, .50, None, None),
         (62, 112, 'grid', 'box', .68, .46, None, LED[1]), (36, 120, 'round', 'none', .6, .55, None, LED[3]), (50, 100, 'ribbon', 'none', .6, .55, None, LED[4]), (44, 108, 'glass', 'slant', .5, .55, LED[4], None),
         (56, 86, 'grid', 'box', .62, .42, None, LED[2]), (64, 74, 'ribbon', 'box', .7, .42, None, LED[0]), (44, 80, 'flats', 'box', .6, .42, None, None), (52, 62, 'grid', 'none', .66, .38, None, LED[4]),
         (70, 52, 'ribbon', 'none', .72, .40, None, LED[2]), (46, 48, 'grid', 'box', .6, .36, None, None)]
    for i, (w, h, k, cr, sp, lit, led, sg) in enumerate(T): o[f'tower{i:02d}'] = tower(r, w, h, k, cr, sp, lit, led, sg)
    for i, (w, h) in enumerate([(120, 30), (96, 24), (140, 27)]): o[f'shops{i}'] = shops(r, w, h)
    for i, (w, h) in enumerate([(130, 26), (150, 32), (110, 22)]): o[f'houses{i}'] = houses(r, w, h)
    return o


if __name__ == '__main__':
    import sys
    B = all_buildings(); day = np.ones((2 * 250, 1500, 3), np.float32) * np.float32((.92, .80, .66)); night = np.ones_like(day) * np.float32((.16, .08, .05)); x, y = 5, 248
    for k, (c, n) in B.items():
        h, w = n.shape[:2]
        if x + w > 1495: x, y = 5, 498
        s = np.s_[y - h:y, x:x + w]; al = c[..., 3:]; day[s] = day[s] * (1 - al) + c[..., :3] * al; night[s] = night[s] * (1 - al) + c[..., :3] * al * .10 + n; x += w + 2
    cv2.imwrite(sys.argv[1], (np.vstack([day, night]) * 255).clip(0, 255).astype(np.uint8))
