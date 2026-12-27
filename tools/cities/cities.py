"""Puts the cities together: python3 cities.py <work folder> (with the landmarks in it, see make.sh)

Writes assets/tex/city.webp and city_lights.webp (all buildings, by day and their lights), assets/tex/hills_*.webp (the
mountains around each city), assets/cities.json (where the cities are) and assets/cities/*.json (what stands where in
each: picture, x, height above the ground, size in percent, negative = mirrored). The app draws a city from those lists, so changing a number below and running this again is all it takes to change a skyline."""
import json, os, sys, cv2, numpy as np
import bridges, panorama, towers

HERE = os.path.dirname(os.path.abspath(__file__)); ASSETS = HERE + '/../../app/src/main/assets/'
FAR_W, NEAR_W, SIDE = 2048, 4096, 256

# tall:  towers in the skyline (0..1), and high: how tall the tallest are
# mid:   buildings of 5 to 20 floors among the houses near the road
# glow:  how bright the lights are at night
# busway: the bus stops are the big ones in the middle of the road
# rail:  the trains on a viaduct behind the buildings, one after the other
# hills: direction to look for the mountains, how much higher than in reality they are shown, and, if one of them should
#        be in view at the start, the direction of that one
# green: big trees among the houses (0..1)
# marks: landmarks near the road, in this order
CITIES = {
    #            latitude, longitude, km around it
    'jakarta':     dict(at=(-6.200, 106.820, 14), name='Jakarta', tall=1.00, high=1.00, mid=.95, glow=1.35, busway=True, rail=['mrt', 'lrt', 'krl'], marks=['monas', 'gbk', 'selamat', 'dpr', 'pancoran', 'istiqlal']),
    'bodetabek':   dict(at=(-6.260, 106.830, 42), name='Bodetabek', tall=.50, high=.70, mid=.60, glow=1.05, rail=['lrt', 'krl']),
    'bandung':     dict(at=(-6.915, 107.620, 17), name='Bandung', tall=.24, high=.52, mid=.40, glow=.95, hills=(18, 1.75), marks=['sate', 'pasupati']),
    'surabaya':    dict(at=(-7.270, 112.740, 18), name='Surabaya', tall=.68, high=.80, mid=.70, glow=1.15, hills=(204, 1.0), marks=['pahlawan', 'suramadu']),
    'yogya':       dict(at=(-7.790, 110.370, 13), name='Yogyakarta', tall=.12, high=.42, mid=.28, glow=.85, hills=(5, 1.5), marks=['tugu', 'prambanan']),
    'semarang':    dict(at=(-6.990, 110.420, 12), name='Semarang', tall=.34, high=.60, mid=.45, glow=.95, hills=(205, 1.4), marks=['sewu']),
    'solo':        dict(at=(-7.565, 110.820, 10), name='Solo', tall=.20, high=.50, mid=.35, glow=.90, hills=(110, 1.5)),
    'malang':      dict(at=(-7.970, 112.630, 10), name='Malang', tall=.18, high=.48, mid=.35, glow=.90, hills=(305, 1.15)),
    'bogor':       dict(at=(-6.595, 106.800, 9), name='Bogor', tall=.22, high=.52, mid=.32, glow=.90, hills=(180, 1.2, 214), green=1., marks=['kujang', 'istana']),
    'cirebon':     dict(at=(-6.725, 108.555, 9), name='Cirebon', tall=.14, high=.44, mid=.30, glow=.85, hills=(212, 1.2)),
    'tasik':       dict(at=(-7.330, 108.220, 9), name='Tasikmalaya', tall=.08, high=.38, mid=.25, glow=.80, hills=(320, 1.4)),
    'kediri':      dict(at=(-7.820, 112.015, 8), name='Kediri', tall=.08, high=.38, mid=.25, glow=.80, hills=(270, 1.3)),
    'denpasar':    dict(at=(-8.670, 115.210, 14), name='Denpasar', tall=.0, high=.30, mid=.12, glow=.85, hills=(20, 1.7), marks=['bentar'], palms=.5),
    'mataram':     dict(at=(-8.585, 116.110, 9), name='Mataram', tall=.08, high=.38, mid=.22, glow=.80, hills=(27, 1.4), palms=.4),
    'medan':       dict(at=(3.590, 98.675, 14), name='Medan', tall=.46, high=.70, mid=.55, glow=1.05, hills=(203, 1.2), palms=.3),
    'padang':      dict(at=(-0.930, 100.370, 11), name='Padang', tall=.12, high=.42, mid=.28, glow=.85, hills=(75, 1.5), marks=['rumahgadang'], palms=.4),
    'bukittinggi': dict(at=(-0.305, 100.370, 6), name='Bukittinggi', tall=.05, high=.34, mid=.20, glow=.80, hills=(195, .85), marks=['gadang', 'rumahgadang']),
    'pekanbaru':   dict(at=(0.510, 101.450, 12), name='Pekanbaru', tall=.30, high=.58, mid=.42, glow=.95, palms=.4),
    'palembang':   dict(at=(-2.980, 104.760, 12), name='Palembang', tall=.30, high=.56, mid=.42, glow=.95, rail=['lrt'], marks=['ampera'], palms=.4),
    'lampung':     dict(at=(-5.410, 105.260, 10), name='Bandar Lampung', tall=.16, high=.48, mid=.32, glow=.85, hills=(255, 1.4), palms=.4),
    'pontianak':   dict(at=(-0.030, 109.335, 9), name='Pontianak', tall=.16, high=.46, mid=.32, glow=.85, palms=.4),
    'banjarmasin': dict(at=(-3.320, 114.590, 9), name='Banjarmasin', tall=.18, high=.46, mid=.32, glow=.85, palms=.4),
    'balikpapan':  dict(at=(-1.250, 116.850, 11), name='Balikpapan', tall=.30, high=.56, mid=.40, glow=.95, palms=.4),
    'samarinda':   dict(at=(-0.500, 117.145, 10), name='Samarinda', tall=.20, high=.50, mid=.35, glow=.90, palms=.4),
    'makassar':    dict(at=(-5.150, 119.435, 13), name='Makassar', tall=.44, high=.68, mid=.52, glow=1.00, hills=(95, 1.4), palms=.4),
    'manado':      dict(at=(1.480, 124.850, 9), name='Manado', tall=.22, high=.52, mid=.38, glow=.90, hills=(190, 1.2), palms=.6),
    'ambon':       dict(at=(-3.695, 128.180, 8), name='Ambon', tall=.10, high=.40, mid=.26, glow=.85, hills=(166, .75), palms=.6),
    'ternate':     dict(at=(0.790, 127.380, 7), name='Ternate', tall=.05, high=.34, mid=.20, glow=.80, hills=(286, .55), palms=.7),
    'jayapura':    dict(at=(-2.560, 140.700, 9), name='Jayapura', tall=.10, high=.40, mid=.26, glow=.80, hills=(315, .85), palms=.5),
    # everywhere else
    'kota':        dict(at=None, name='Kota lain', tall=.26, high=.55, mid=.40, glow=.90),
}


def atlas(work):
    B = dict(towers.all_buildings()); B.update(bridges.all_bridges()); t = cv2.imread(HERE + '/trees.png', -1).astype(np.float32) / 255
    for k, (x, w, h) in {'tree0': (0, 90, 68), 'tree1': (90, 128, 80), 'tree2': (218, 75, 76), 'tree3': (293, 90, 84), 'tree4': (383, 109, 72), 'palm0': (492, 90, 152), 'palm1': (582, 76, 140), 'palm2': (658, 64, 132), 'palm3': (722, 86, 160)}.items():
        s = t[160 - h:, x:x + w]; q = cv2.resize(np.dstack([s[..., :3] * s[..., 3:], s[..., 3]]), (w // 2, h // 2), interpolation=cv2.INTER_AREA); B[k] = np.dstack([q[..., :3] / np.maximum(q[..., 3:], 1e-3), q[..., 3]]), np.zeros((h // 2, w // 2, 3), np.float32)
    for f in sorted(os.listdir(work)):
        if not f.endswith('_day.png') or f.startswith(('attaawun', 'villa', 'kampung', 'saung', 'musala')): continue      # those stand among the tea and the paddies
        d, n = [cv2.imread(f'{work}/{f[:-7]}{s}.png', -1).astype(np.float32) / 255 for s in ('day', 'night')]; h, w = d.shape[0] // 3, d.shape[1] // 3; q = lambda v: cv2.resize(v[:h * 3, :w * 3], (w, h), interpolation=cv2.INTER_AREA)
        a = q(d[..., 3]); B[f[:-8]] = np.dstack([q(d[..., :3] * d[..., 3:]) / np.maximum(a, 1e-3)[..., None], a]), q(n[..., :3] * n[..., 3:]) * .66     # floodlit walls are large: less bright than windows
    # shelves, tallest first; two pixels between, so that nothing bleeds into its neighbour
    W, x, y, row, at = 1024, 0, 0, 0, {}
    for k in sorted(B, key=lambda k: -B[k][1].shape[0]):
        h, w = B[k][1].shape[:2]
        if x + w > W: x, y, row = 0, y + row + 2, 0
        at[k] = [x, y, w, h]; x += w + 2; row = max(row, h)
    H = y + row; day, night = np.zeros((H, W, 4), np.float32), np.zeros((H, W, 3), np.float32)
    for k, (x, y, w, h) in at.items(): day[y:y + h, x:x + w] = B[k][0]; night[y:y + h, x:x + w] = B[k][1]
    f = cv2.blur(np.dstack([day[..., :3] * day[..., 3:], day[..., 3]]), (7, 7)); day[..., :3] = np.where(day[..., 3:] > .02, day[..., :3], f[..., :3] / np.maximum(f[..., 3:], 1e-3))
    to = lambda v: (v * 255).clip(0, 255).round().astype(np.uint8); cv2.imwrite(ASSETS + 'tex/city.webp', to(day), [cv2.IMWRITE_WEBP_QUALITY, 90]); cv2.imwrite(ASSETS + 'tex/city_lights.webp', to(night), [cv2.IMWRITE_WEBP_QUALITY, 86]); return at


def compose(key, c, at, order):
    r = np.random.default_rng(sum(map(ord, key)) * 7 + 3); tall, high, mid, palms = c['tall'], c['high'], c['mid'], c.get('palms', .12)
    size = lambda k: at[k]; T = sorted((k for k in at if k.startswith('tower')), key=lambda k: -at[k][3]); shops, houses = [k for k in at if k.startswith('shops')], [k for k in at if k.startswith('houses')]; trees = [k for k in at if k.startswith('tree')]; palm = [k for k in at if k.startswith('palm')]
    put = lambda L, k, x, up, s=1., flip=False: L.append([order.index(k), int(x), int(up), int(round(s * 100)) * (-1 if flip else 1)])
    def pick(want):                                     # a tower about this tall, scaled within reason
        k = min(T, key=lambda k: abs(np.log(at[k][3] / (want + 34))) + r.uniform(0, .45)); return k, float(np.clip((want + 34) / at[k][3], .55, 1.05))
    # the skyline: business districts are where the envelope is high
    ph = r.uniform(0, 6.28, 3); env = lambda x: np.clip(.52 + .34 * np.sin(2 * np.pi * 2 * x / FAR_W + ph[0]) + .22 * np.sin(2 * np.pi * 5 * x / FAR_W + ph[1]), .08, 1.)
    pale, far, near = [], [], []; top = 206 * high
    for n, L, k0, lo in ((int(66 * tall), pale, .96, .45), (int(48 * tall + 5 * (tall > 0)), far, 1.0, .32)):
        for i in r.permutation(n): x = (i + r.uniform(-.45, .45)) * FAR_W / n; k, s = pick(max(26, top * k0 * (lo + (1 - lo) * r.random() ** 1.15) * (.48 + .60 * env(x)))); put(L, k, x, 0, s)
    n = int(16 + 14 * mid)
    for i in r.permutation(n): x = (i + r.uniform(-.4, .4)) * FAR_W / n; k, s = pick(r.uniform(18, 20 + 42 * mid + 24 * high * env(x))); put(far, k, x, -4, s)
    for i in range(22): put(far, shops[r.integers(3)] if r.random() < .3 + .5 * mid else houses[r.integers(3)], (i + r.uniform(-.3, .3)) * FAR_W / 22, -3, r.uniform(.7, .95))
    for i in range(int(34 * (1.1 - mid))): put(far, trees[r.integers(5)], r.uniform(0, FAR_W), -4, r.uniform(.55, .85), r.random() < .5)
    # beside the road
    marks = c.get('marks', []); m = marks * max(1, round((6 if len(marks) > 2 else 4) / max(len(marks), 1))) if marks else []; free = []
    for i, k in enumerate(m): x = (i + .5) * NEAR_W / len(m); free.append((x, at[k][2] / 2, k))
    room = lambda x, w: all(abs((x - a + NEAR_W / 2) % NEAR_W - NEAR_W / 2) > b * .80 + w / 2 for a, b, _ in free)
    n = int(30 * mid)
    for i in r.permutation(n):
        x = (i + r.uniform(-.4, .4)) * NEAR_W / n; k, s = pick(r.uniform(30, 40 + 62 * mid * (.4 + high)))
        if room(x, at[k][2] * s): put(near, k, x, 2, s * 1.05)
    for i in r.permutation(40):
        x = (i + r.uniform(-.35, .35)) * NEAR_W / 40; k = shops[r.integers(3)] if r.random() < .30 + .55 * mid else houses[r.integers(3)]
        if room(x, at[k][2] * .7): put(near, k, x, 3, r.uniform(1.0, 1.25))
    for i in range(int(56 * (1.25 - .75 * mid))):
        x = r.uniform(0, NEAR_W); k = palm[r.integers(4)] if r.random() < palms else trees[r.integers(5)]
        if room(x, 30): put(near, k, x, 2, r.uniform(.8, 1.15), r.random() < .5)
    for i in range(int(70 * c.get('green', 0))):
        x = r.uniform(0, NEAR_W)
        if room(x, 24): put(near, trees[r.integers(5)], x, 1, r.uniform(1.4, 2.4), r.random() < .5)
    for x, _, k in free: put(near, k, x, 6)
    for i in range(96): put(near, trees[r.integers(5)], (i + r.uniform(-.5, .5)) * NEAR_W / 96, -12, r.uniform(.55, .85), r.random() < .5)      # a row of bushes along the kerb
    return {'pale': pale, 'far': far, 'near': near}


def main(work):
    os.makedirs(ASSETS + 'cities', exist_ok=True); at = atlas(work); order = list(at); out = {'sprites': list(at.values()), 'cities': {}}
    for k, c in CITIES.items():
        o = {'name': c['name'], 'glow': c['glow']}
        if c.get('busway'): o['busway'] = True
        if 'rail' in c: o['rail'] = c['rail']
        if c['at']: o['at'] = c['at']
        with open(ASSETS + f'cities/{k}.json', 'w') as f: json.dump(compose(k, c, at, order), f, separators=(',', ':'))
        if 'hills' in c:
            img, hi = panorama.draw(work + '/dem', *c['at'][:2], c['hills'][0])
            if len(c['hills']) > 2: img = np.roll(img, int(430 - (c['hills'][2] - c['hills'][0] + 50) / 100 * 2048), 1)
            cv2.imwrite(ASSETS + f'tex/hills_{k}.webp', img, [cv2.IMWRITE_WEBP_QUALITY, 82]); o['hills'] = int(min(236, hi * 25.7 * c['hills'][1]))
            print(k, 'hills', round(hi, 1), 'degrees,', o['hills'], 'px')
        out['cities'][k] = o
    with open(ASSETS + 'cities.json', 'w') as f:
        f.write('{"sprites":' + json.dumps(out['sprites'], separators=(',', ':')) + ',\n"cities":{\n' + ',\n'.join(json.dumps(k) + ':' + json.dumps(v, separators=(',', ':')) for k, v in out['cities'].items()) + '\n}}\n')


if __name__ == '__main__': main(sys.argv[1])   # the elevation tiles are kept in <work folder>/dem
