"""What stands beside a road in the city: python3 street.py <work folder> (with the pictures of street.js in it, see make.sh)

Writes to assets: street.json (where everything is in the picture of things, and its size in metres) and, in tex/,
street_hedge.webp (24 m of planter), street_metro.webp and street_town.webp (288 m of buildings across the street) and
street_things.webp (trees, a bus stop, a banner), the last three with _lights."""
import json, sys, cv2, numpy as np
from slope import TEX, pre, read, save, to

AT = {'tree1': (0, 0, 480, 512, 7.5, 8), 'tree2': (480, 0, 448, 512, 7, 8), 'palm1': (928, 0, 288, 512, 4.5, 8), 'halte1': (1216, 0, 640, 168, 10, 2.625), 'halte2': (1216, 176, 640, 192, 10, 3), 'banner': (1868, 4, 62, 170, .62, 1.7)}
ROOF = (1216, 384, 128, 64)                   # the ceiling of the bus stop: one plain colour


# what grows along the road, one every 12 m; as many as go into the 192 places of a street
TREES = ['tree1', 'palm1', 'palm1', 'tree2', 'palm1', 'tree1', '', 'palm1', 'palm1', 'tree2', '', 'tree1']


def load(work, n, w, h):
    d, l = [cv2.resize(q, (w, h), interpolation=cv2.INTER_AREA) for q in (pre(read(f'{work}/street_{n}_day.png')), read(f'{work}/street_{n}_night.png')[..., :3])]; return d, l


def lights(name, l): cv2.imwrite(TEX + name + '_lights.webp', to(cv2.resize(l, (l.shape[1] // 2, l.shape[0] // 2), interpolation=cv2.INTER_AREA)), [cv2.IMWRITE_WEBP_QUALITY, 84])


def main(work):
    save('street_hedge.webp', load(work, 'hedge', 2048, 128)[0], 86)
    for n in ('metro', 'town'): d, l = load(work, n, 4096, 256); save(f'street_{n}.webp', d, 84); lights('street_' + n, l)
    d, l = np.zeros((512, 2048, 4), np.float32), np.zeros((512, 2048, 3), np.float32)
    for n, (x, y, w, h, *_) in AT.items(): d[y:y + h, x:x + w], l[y:y + h, x:x + w] = load(work, n, w, h)
    x, y, w, h = ROOF; d[y:y + h, x:x + w] = (.34, .33, .32, 1); l[y:y + h, x:x + w] = (.45, .66, .85)
    save('street_things.webp', d, 86); lights('street_things', l)
    at = {n: [x / 2048, y / 512, w / 2048, h / 512, a, b] for n, (x, y, w, h, a, b) in AT.items()}; at['roof'] = [(x + 32) / 2048, (y + 16) / 512, (w - 64) / 2048, (h - 32) / 512, 10, 0]
    open(TEX + '../street.json', 'w').write('{\n' + ',\n'.join(f'  "{k}": {json.dumps([round(v, 5) for v in q])}' for k, q in at.items()) + ',\n  "trees": ' + json.dumps(TREES) + '\n}\n')


if __name__ == '__main__': main(sys.argv[1])
