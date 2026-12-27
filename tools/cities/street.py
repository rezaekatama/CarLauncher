"""What stands beside a road in the city: python3 street.py <work folder> (with the pictures of street.js in it, see make.sh)

Writes to assets: street.json (where everything is in the picture of things, and its size in metres) and, in tex/,
street_hedge.webp (24 m of planter), street_metro.webp and street_town.webp (256 m of buildings across the street) and
street_things.webp (trees, bus stops, a bus, traffic lights, a railway), the last three with _lights."""
import json, sys, cv2, numpy as np
from slope import TEX, pre, read, save, to

AT = {'tree1': (0, 0, 480, 512, 7.5, 8), 'tree2': (480, 0, 448, 512, 7, 8), 'palm1': (928, 0, 288, 512, 4.5, 8), 'halte1': (1216, 0, 640, 168, 10, 2.625), 'halte2': (1216, 176, 640, 192, 10, 3),
      'stop': (1862, 4, 88, 476, .65, 3.5), 'go': (1956, 4, 88, 476, .65, 3.5), 'station': (0, 520, 1844, 282, 36, 5.5), 'stationend': (1856, 520, 174, 282, 3.4, 5.5), 'bus': (4, 816, 720, 192, 12, 3.2),
      'pillar': (1360, 380, 80, 122, 5, 7.6), 'deck': (1456, 380, 16, 40, 1, 2.5), 'railstation': (1392, 816, 640, 136, 40, 8.5)}
for i, n in enumerate(('mrt', 'lrt', 'krl')): AT[n + '1'], AT[n + '2'] = (732, 816 + i * 64, 320, 60, 20, 3.9), (1060, 816 + i * 64, 320, 60, 20, 3.9)
W, H = 2048, 1024
ROOF = (1216, 384, 128, 64)                   # the ceiling of the bus stop: one plain colour
# what grows along the road, one every 12 m; as many as go into the 192 places of a street
TREES = ['tree1', 'palm1', '', 'tree2', 'palm1', '', 'tree1', '', 'palm1', 'palm1', '', 'tree2']
# where a building begins in the 256 m of the picture, how deep and how high it is: its end wall shows when it comes by
ENDS = {'metro': [[22, 15, 20.4], [66, 24, 14.2], [180, 15, 21], [204, 9, 8]], 'town': [[20, 11, 9.9], [61, 12, 14.9], [102, 18, 9.6], [186, 11, 6.8], [208.5, 9, 8]]}

# the picture is drawn up to the first height all along, and higher only between these places: empty air costs time too
TALL = {'metro': [10.3, [21.7, 49.5, 22.6], [65.6, 92, 14.4], [92, 112, 17], [112, 138.4, 14.4], [179.6, 201.4, 21.2]], 'town': [11.2, [60.7, 81.8, 17.2], [116, 132, 12.4]]}


def load(work, n, w, h):
    d, l = [cv2.resize(q, (w, h), interpolation=cv2.INTER_AREA) for q in (pre(read(f'{work}/street_{n}_day.png')), read(f'{work}/street_{n}_night.png')[..., :3])]; return d, l


def lights(name, l):
    # the glow around the lights is in the picture, so the shader has to look only once
    wide = lambda q, x: cv2.GaussianBlur(q, (0, 0), x, borderType=cv2.BORDER_CONSTANT)
    l = np.clip(l + .4 * wide(l, 5), 0, 1)
    cv2.imwrite(TEX + name + '_lights.webp', to(cv2.resize(l, (l.shape[1] // 2, l.shape[0] // 2), interpolation=cv2.INTER_AREA)), [cv2.IMWRITE_WEBP_QUALITY, 84])


def main(work):
    save('street_hedge.webp', load(work, 'hedge', 2048, 128)[0], 86)
    for n in ('metro', 'town'): d, l = load(work, n, 4096, 512); save(f'street_{n}.webp', d, 84); lights('street_' + n, l)
    d, l = np.zeros((H, W, 4), np.float32), np.zeros((H, W, 3), np.float32)
    for n, (x, y, w, h, *_) in AT.items(): d[y:y + h, x:x + w], l[y:y + h, x:x + w] = load(work, n, w, h)
    x, y, w, h = ROOF; d[y:y + h, x:x + w] = (.34, .33, .32, 1); l[y:y + h, x:x + w] = (.45, .66, .85)
    save('street_things.webp', d, 86); lights('street_things', l)
    at = {n: [x / W, y / H, w / W, h / H, a, b] for n, (x, y, w, h, a, b) in AT.items()}; at['roof'] = [(x + 32) / W, (y + 16) / H, (w - 64) / W, (h - 32) / H, 10, 0]
    row = lambda k, q: f'  "{k}": {json.dumps(q)}'
    open(TEX + '../street.json', 'w').write('{\n' + ',\n'.join([row(k, [round(v, 5) for v in q]) for k, q in at.items()] + [row('trees', TREES), row('ends', ENDS), row('tall', TALL)]) + '\n}\n')


if __name__ == '__main__': main(sys.argv[1])
