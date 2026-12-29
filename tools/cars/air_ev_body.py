"""The Wuling Air ev (four seats) as a solid, in metres: x from the front axle to the rear, y across from the middle, z up.

The sizes are the maker's (2974 x 1505 x 1631 mm, wheelbase 2010 mm); the places of pillars, glass, lamps, light bar, door and
arches were measured in five photographs of real cars whose cameras were solved together from the same points in each.

python3 air_ev_body.py <workdir> [cell in mm]    writes body.npz (the surface) and side_*.png / front_*.png (what is where on it)
"""
import sys
import cv2
import numpy as np

_tables = {}


def lerp(v, at, to, soft=.022):
    """Through these values, without corners."""
    k = (tuple(at), tuple(to))
    if k not in _tables:
        x = np.arange(at[0] - .12, at[-1] + .12, .001)
        y = np.interp(x, at, to)
        # the ends go on straight
        y += np.minimum(x - at[0], 0) * (to[1] - to[0]) / (at[1] - at[0]) + np.maximum(x - at[-1], 0) * (to[-1] - to[-2]) / (at[-1] - at[-2])
        n = int(soft * 3000)
        w = np.exp(-.5 * (np.arange(-n, n + 1) / (soft * 1000)) ** 2)
        y = np.convolve(np.pad(y, n, mode='edge'), w / w.sum(), 'valid')
        _tables[k] = x[n:-n], y[n:-n]
    return np.interp(v, *_tables[k])


def smooth(a, b, v):
    k = np.clip((v - a) / (b - a), 0, 1)
    return k * k * (3 - 2 * k)


def both(a, b, r):
    k = np.maximum(r - np.abs(a - b), 0) / r
    return np.maximum(a, b) + k * k * r / 4


# ---------------------------------------------------------------- the four sides and the top
def width(x, z):
    """Half the width: full at the doors, narrower towards the roof, the sills and both ends."""
    s = lerp(z, [.13, .17, .2, .25, .306, .38, .45, .52, .6, .68, .75, .85, .95, 1.05, 1.121, 1.3, 1.45, 1.54, 1.68],
             [.625, .65, .665, .692, .713, .729, .739, .745, .748, .747, .742, .725, .703, .686, .673, .628, .588, .562, .522])
    # the corners of the bumpers go straight down, only the sill between the wheels tucks in
    k = np.maximum(smooth(-.15, -.33, x), smooth(2.25, 2.38, x))
    s = np.where(z < .5, s + k * (.744 - s), s)
    return s - .16 * np.maximum(.3 - x, 0) ** 2 - .13 * np.maximum(x - 1.35, 0) ** 2


def nose(y, z):
    y = np.abs(y)
    b = lerp(z, [.10, .17, .22, .3, .45, .54, .60, .65, .70, .757, .80, .84, .90, 1.0], [-.46, -.495, -.51, -.515, -.515, -.513, -.500, -.478, -.449, -.418, -.402, -.394, -.387, -.38])
    k = lerp(z, [.2, .56, .8, 1.], [1., 1., 1.6, 2.])
    return b - .03 + .15 * y * y + 1.2 * k * np.maximum(y - .45, 0) ** 2


def tail(y, z):
    y = np.abs(y)
    b = lerp(z, [.12, .24, .45, .636, .727, .817, .92, 1.01, 1.11, 1.3, 1.542, 1.7], [2.36, 2.40, 2.43, 2.422, 2.404, 2.367, 2.332, 2.318, 2.300, 2.278, 2.245, 2.22])
    return b + .02 - .08 * y * y - 1.6 * np.maximum(y - .42, 0) ** 2


def screen(x, y):
    """Height of the windscreen; it bows forward in the middle."""
    return 1.066 + .705 * (x - .017 + .115 * (1 - (y / .62) ** 2))


def hood(x, y):
    return 1.066 - .76 * np.maximum(-.01 - x, 0) ** 2 - .05 * y * y


def roof(x, y):
    return 1.633 - .055 * y * y - .5 * np.maximum(np.abs(y) - .45, 0) ** 2 - .10 * np.maximum(1.35 - x, 0) ** 2 - .053 * np.maximum(x - 1.4, 0) ** 2


# ---------------------------------------------------------------- the light bar runs around the nose to the mirrors
def bar_top(x):
    return lerp(x, [-.60, -.40, -.204, -.09, -.026, .2, .396], [.977, .977, .984, .993, 1.003, 1.011, 1.015])


def bar_low(x):
    return lerp(x, [-.60, -.40, -.204, -.12, -.026, .2, .396], [.910, .911, .915, .919, .929, .946, .956])


def shoulder(x):
    return lerp(x, [-.26, -.182, -.053, .133, .428, .718, 1.032, 1.4], [.745, .760, .806, .851, .893, .916, .935, .945])


AXLE, ARCH = (0, 2.01), ((.0, .27, .305), (2.01, .275, .302))


def arch(x, z, k):
    cx, cz, r = ARCH[k]
    return np.hypot(x - cx, np.maximum(z - cz, 0)) - r


def swell(x, y, z):
    """How far details stand out of the plain surface (negative: sunk in)."""
    out = np.zeros_like(x)
    # the light bar
    t, l = bar_top(x), bar_low(x)
    out += .013 * smooth(l - .004, l + .006, z) * smooth(t + .004, t - .012, z) * smooth(.40, .385, x)
    # the shoulder that runs from the lamp to the door handle, and the fuller body under it
    s = shoulder(x)
    out += .017 * smooth(s + .012, s - .024, z) * smooth(s - .30, s - .10, z) * smooth(1.45, .9, x) * smooth(-.36, -.20, x)
    # lips around the wheels
    for k in (0, 1):
        a = arch(x, z, k)
        out += .011 * smooth(.115, .050, a) * smooth(-.02, .012, a) * smooth(.12, .22, z) * smooth(.0, .012, a + .012)
    # the hollow along the foot of the door: a sharp upper edge, running out at the lower one
    top, low = lerp(x, [.39, 1.49], [.482, .521]), lerp(x, [.39, 1.45], [.318, .353])
    f = np.clip((top - z) / (top - low), 0, 1)
    ends = smooth(.385, .425, x) * smooth(1.505 - .06 * f, 1.43 - .06 * f, x)
    out -= .030 * smooth(top + .002, top - .016, z) * (1 - f) ** .8 * ends * (z > low)
    return np.where(y > .5, out, np.where(x < 0, out * (x < .0), 0))


def lip(x, y, z):
    """The bar goes on around the nose; so do the edge under it and the bumper's joints."""
    return swell(x, np.full_like(x, .7), z)


def parts(x, y, z):
    a = np.abs(y)
    side = a - width(x, z)
    front = (nose(a, z) - x) * .88
    rear = (x - tail(a, z)) * .92
    s = (z - np.maximum(screen(x, y), hood(x, y)))
    s = np.where(screen(x, y) > hood(x, y), s * .817, s * .97)
    return side, front, rear, s, (z - roof(x, y)) * .98, lerp(x, [-.5, 0, 1.7, 2.4], [.203, .198, .222, .205]) - z


def field(x, y, z):
    side, front, rear, s, r, low = parts(x, y, z)
    a = np.abs(y)
    top = both(s, r, .07)
    f = both(side, front, lerp(z, [.72, .95], [.014, .09]))
    f = both(f, rear, .15)
    f = both(f, low, .018)
    f = both(f, top, lerp(z, [.98, 1.02, 1.22, 1.3], [.055, .055, .085, .085]))
    # details of the side also go around the nose, but only the bar does so on the front
    t, l = bar_top(x), bar_low(x)
    band = .013 * smooth(l - .004, l + .006, z) * smooth(t + .004, t - .012, z)
    k = smooth(-.03, .03, front - side)
    f = f - np.where(top > np.maximum(side, front) + .02, 0, (1 - k) * swell(x, a, z) + k * band)
    # the opening in the bumper, the lamps beside it
    g = both(np.maximum(a - .475 - .10 * (z - .39), 0), np.maximum(np.abs(z - .388) - .044, 0), .01)
    f = f + .035 * smooth(.012, .0, g) * k
    # wheel arches
    for i in (0, 1):
        f = both(f, -np.maximum(arch(x, z, i), .44 - a), .014)
    return f


def mesh(cell):
    from skimage.measure import marching_cubes
    ax = [np.arange(a, b, cell, dtype=np.float32) for a, b in ((-.62, 2.52), (-.80, .80 + cell), (.12, 1.68))]
    v = np.empty([len(a) for a in ax], np.float32)
    for i in range(0, len(ax[0]), 40):
        v[i:i + 40] = field(*np.meshgrid(ax[0][i:i + 40], ax[1], ax[2], indexing='ij'))
    p, q, _, _ = marching_cubes(v, 0)
    p = p * cell + [a[0] for a in ax]
    e = .0015

    def slope(p):
        return np.stack([field(*(p + d).T) - field(*(p - d).T) for d in np.eye(3) * e], 1) / (2 * e)
    for _ in range(2):
        n = slope(p)
        p = p - n * (field(*p.T) / np.maximum((n * n).sum(1), .2))[:, None]
    # points that all but coincide become one: a triangle without area has no direction and shows as a speck
    from scipy.sparse import coo_matrix
    from scipy.sparse.csgraph import connected_components
    from scipy.spatial import cKDTree
    two = cKDTree(p).query_pairs(cell * .12, output_type='ndarray')
    _, one = connected_components(coo_matrix((np.ones(len(two)), two.T), (len(p), len(p))), directed=False)
    _, first = np.unique(one, return_index=True)
    p, q = p[first], one[q]
    q = q[(q[:, 0] != q[:, 1]) & (q[:, 1] != q[:, 2]) & (q[:, 2] != q[:, 0])]
    n = slope(p)
    return p, q[:, ::-1], n / (np.linalg.norm(n, axis=1, keepdims=True) + 1e-9)


# ---------------------------------------------------------------- what is where: pictures of 1 mm, seen from the side and the front
SIDE, FRONT, TALL = (-.7, 3.3), (-.9, 1.8), 1.75   # from, how far
K = 1000


def area(points, start, wide, soft=1.0, round_=0, both_sides=False):
    m = np.zeros((int(TALL * K), int(wide * K)), np.float32)
    for s in ((1, -1) if both_sides else (1,)):
        q = np.array([((s * a - start) * K, (TALL - b) * K) for a, b in points])
        cv2.fillPoly(m, [np.round(q * 16).astype(np.int32)], 1., cv2.LINE_AA, 4)
    if round_:
        m = cv2.GaussianBlur(m, (0, 0), round_)
        m = np.clip((m - .5) * round_ * 1.6 + .5, 0, 1)
    return cv2.GaussianBlur(m, (0, 0), soft)


def line(points, start, wide, thick, soft=.8, closed=False, both_sides=False):
    m = np.zeros((int(TALL * K), int(wide * K)), np.uint8)
    for s in ((1, -1) if both_sides else (1,)):
        q = np.array([((s * a - start) * K, (TALL - b) * K) for a, b in points])
        cv2.polylines(m, [np.round(q * 16).astype(np.int32)], closed, 255, 1, cv2.LINE_AA, 4)
    d = cv2.distanceTransform((m < 128).astype(np.uint8), cv2.DIST_L2, 5)
    return cv2.GaussianBlur(np.clip(thick / 2 - d + .5, 0, 1).astype(np.float32), (0, 0), soft)


def curve(points, n=24):
    """A smooth line through the points."""
    p = np.array(points, float)
    q = np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    t = np.linspace(0, 1, n, endpoint=False)[:, None]
    r = [.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3) for a, b, c, d in zip(q, q[1:], q[2:], q[3:])]
    return np.vstack(r + [p[-1:]])


def block(a0, a1, b0, b1, r):
    c = [(a1 - r, b1 - r, 0), (a0 + r, b1 - r, 90), (a0 + r, b0 + r, 180), (a1 - r, b0 + r, 270)]
    return [(x + r * np.cos(np.radians(t + d)), y + r * np.sin(np.radians(t + d))) for x, y, t in c for d in range(0, 91, 10)]


DOOR = [(1.533, 1.539), (1.537, .977), (1.540, .70), (1.535, .556), (1.519, .465), (1.494, .401), (1.459, .358), (1.410, .343), (.86, .324), (.385, .309), (.357, .316), (.345, .345),
        (.342, .394), (.341, .52), (.341, .672), (.343, .80), (.348, .92), (.355, 1.02), (.361, 1.085)]
FRAME = [(1.375, 1.541), (.873, 1.540), (.815, 1.532), (.73, 1.497), (.587, 1.406), (.502, 1.355), (.431, 1.300), (.275, 1.175), (.125, 1.062)]
QUARTER = [(1.532, 1.539), (1.837, 1.539), (1.878, 1.520), (1.893, 1.481), (1.899, 1.392), (1.902, 1.117), (1.897, 1.042), (1.872, 1.008), (1.822, .996), (1.541, .984)]
BOX = [(1.545, 1.539), (1.375, 1.541), (1.380, 1.113), (1.385, 1.000), (1.402, .977), (1.545, .981)]
WINDOW = [(1.362, 1.503), (.845, 1.498), (.788, 1.488), (.731, 1.461), (.617, 1.387), (.506, 1.304), (.514, 1.096), (.657, 1.092), (1.370, 1.121)]
CORNER = [(.430, 1.268), (.331, 1.202), (.217, 1.115), (.155, 1.070), (.395, 1.087), (.433, 1.096)]
PANE = [(1.590, 1.500), (1.815, 1.500), (1.850, 1.470), (1.862, 1.12), (1.850, 1.055), (1.815, 1.040), (1.592, 1.030)]
LAMP = [(.72, .788), (.687, .783), (.627, .779), (.570, .768), (.518, .738), (.490, .685), (.481, .625), (.480, .566), (.560, .565), (.74, .569), (.74, .65), (.72, .75)]
BELT = [(2.6, 1.10), (1.90, 1.112), (1.545, 1.118), (1.382, 1.116), (.657, 1.087), (.395, 1.080), (.125, 1.062), (.02, 1.053)]


def pictures(out):
    side = lambda p, **k: area(p, *SIDE, **k)
    front = lambda p, **k: area(p, *FRONT, both_sides=True, **k)
    s = {}
    s['black'] = np.maximum.reduce([side(BELT + [(.02, 1.75), (2.6, 1.75)]), side(QUARTER, round_=7), side(BOX, round_=5)])
    s['glass'] = np.maximum.reduce([side(WINDOW, round_=6), side(CORNER, round_=5), side(PANE, round_=9)])
    s['rubber'] = np.maximum.reduce([line(WINDOW, *SIDE, 11, closed=True), line(CORNER, *SIDE, 9, closed=True), line([(1.38, 1.120), (.657, 1.091), (.395, 1.084), (.14, 1.066)], *SIDE, 9)])
    s['gap'] = np.maximum.reduce([
        line(np.vstack([curve(DOOR), curve(FRAME)[::-1]]), *SIDE, 4.6), line(curve([(-.052, 1.050), (-.098, .985), (-.131, .925), (-.161, .869), (-.197, .823), (-.241, .787)]), *SIDE, 4.2),
        line(curve([(-.234, .787), (-.206, .700), (-.173, .620), (-.137, .551)]), *SIDE, 3.2), line(curve([(2.207, 1.019), (2.239, .949), (2.222, .927), (2.166, .755), (2.097, .574)]), *SIDE, 3.4),
        line([(.337, .312), (.352, .20)], *SIDE, 3.2)])
    f = {}
    f['lamp'] = front(curve(LAMP + LAMP[:1]), round_=2)
    f['black'] = np.maximum(front([(.0, .568), (.480, .566), (.80, .569), (.80, .40), (.80, .16), (.0, .16)]) - front([(0, .334), (.497, .334), (.523, .225), (.50, .10), (0, .10)], round_=2), 0)
    f['drl'] = front([(.634, .440), (.492, .446), (.482, .402), (.624, .394)], round_=4)
    f['drl_in'] = front([(.622, .431), (.500, .436), (.492, .412), (.614, .405)], round_=3)
    f['grille'] = front([(0, .432), (.480, .432), (.468, .345), (0, .345)], round_=3)
    f['gap'] = np.maximum.reduce([line(block(-.139, .139, .757, .888, .018), *FRONT, 2.6, closed=True),
                                  line([(0, .568), (.480, .566)], *FRONT, 4, both_sides=True), line(curve(LAMP + LAMP[:1]), *FRONT, 3.4, both_sides=True)])
    for k, v in s.items():
        cv2.imwrite(f'{out}/side_{k}.png', (np.clip(v, 0, 1) * 255).astype(np.uint8))
    for k, v in f.items():
        cv2.imwrite(f'{out}/front_{k}.png', (np.clip(v, 0, 1) * 255).astype(np.uint8))


if __name__ == '__main__':
    out, cell = sys.argv[1], float(sys.argv[2]) / 1000 if len(sys.argv) > 2 else .006
    pictures(out)
    p, q, n = mesh(cell)
    side, front, rear, s, r, low = parts(*p.T)
    inside = np.minimum(arch(p[:, 0], p[:, 2], 0), arch(p[:, 0], p[:, 2], 1))
    # which of the surfaces each point belongs to, as distances: the picture draws the borders sharply from them
    top = np.maximum(s, r)
    np.savez(f'{out}/body.npz', p=p.astype(np.float32), q=q, n=n.astype(np.float32), front=front - side, rear=rear - side, top=top - np.maximum.reduce([side, front, rear]),
             screen=screen(p[:, 0], p[:, 1]) - hood(p[:, 0], p[:, 1]), roof=r - s, arch=inside)
    print(len(p), 'points', p.min(0).round(3), p.max(0).round(3))
