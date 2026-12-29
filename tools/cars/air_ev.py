"""The Wuling Air ev Long Range for the launcher, out of the pictures air_ev_render.py makes of the model in air_ev_body.py.

python3 -m venv v && v/bin/pip install bpy opencv-python-headless scikit-image     (Python 3.13)
v/bin/python air_ev_body.py <workdir> 5
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/car.png view=launcher turn=290 power=.95 samples=48 paint=orange places=<workdir>/places.json
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/paint.png view=launcher look=paint samples=12
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/gloss.png view=launcher look=gloss samples=6
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/wheel.png view=face only=wheel size=640 turn=290 power=.95
python3 air_ev.py <workdir> ../../app/src/main/assets

The environment is potsdamer_platz_2k.hdr of Poly Haven (CC0). air_ev.py writes the four textures and the places in cars.json.
"""
import json
import re
import sys
import cv2
import numpy as np

W, H = 2048, 1024
VIEW = (722, 128, 900, 559.5)      # the picture in design pixels
SCALE = .925                        # as in air_ev_render.py
here = lambda im: cv2.resize(im, (W, H), interpolation=cv2.INTER_AREA)
linear = lambda c: np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)
screen = lambda c: np.where(c <= .0031308, c * 12.92, 1.055 * np.maximum(c, 0) ** (1 / 2.4) - .055)


def read(path):
    im = cv2.imread(path, cv2.IMREAD_UNCHANGED).astype(np.float32) / 65535
    return im


def fill(alpha):
    """All within the outline of the car: the launcher's cars have no holes where one sees through two panes."""
    m = (alpha > .5).astype(np.uint8)
    c, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    inside = cv2.drawContours(np.zeros_like(m), c, -1, 1, -1)
    core = cv2.erode(inside, np.ones((5, 5), np.uint8))
    return np.where(core > 0, 1, alpha)


def fit(points):
    (x, y), (a, b), t = cv2.fitEllipse(np.array(points, np.float32))
    t = (t + 90) % 180 - 90
    return x, y, a / 2, b / 2, np.radians(t)


def rim(wheel):
    """The front wheel seen straight on, sharp and turned by 10, 24 and 45 degrees while the shutter was open."""
    a = wheel[..., 3:]
    grey = (screen(linear(wheel[..., :3])) * a + .05 * (1 - a)).mean(2) * 255
    n, size = 512, grey.shape[0]
    k = .1645 * 1.08 / .18 * size / 2      # from the picture, .36 m wide, to 1.08 times the rim
    y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2 - 1
    flat = cv2.remap(grey.astype(np.float32), (size / 2 + x * k - .5).astype(np.float32), (size / 2 + y * k - .5).astype(np.float32), cv2.INTER_AREA)
    turn = lambda p, deg: cv2.warpAffine(p, cv2.getRotationMatrix2D((n / 2 - .5, n / 2 - .5), deg, 1), (n, n), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    cells = []
    for blur in (0, 10, 24, 45):
        steps = np.linspace(-blur / 2, blur / 2, 1 + blur * 2)
        cells.append(cv2.resize(np.mean([turn(flat, d) for d in steps], 0), (256, 256), interpolation=cv2.INTER_AREA))
    return cv2.merge([np.clip(np.hstack(cells), 0, 255).astype(np.uint8)] * 3)


if __name__ == '__main__':
    work, assets = sys.argv[1:3]
    tex = f'{assets}/tex'
    car, paint, gloss = (read(f'{work}/{n}.png') for n in ('car', 'paint', 'gloss'))
    alpha = fill(car[..., 3])
    m = np.clip(paint[..., 2] * (paint[..., 3] > 0), 0, 1)
    # through two panes one sees a street without detail
    low = np.linspace(0, 1, car.shape[0])[:, None, None]
    behind = np.array([.34, .33, .31]) * (1.1 - .5 * low)
    c = screen(linear(car[..., :3]) * car[..., 3:] + behind * np.maximum(alpha - car[..., 3], 0)[..., None])
    c = np.where(alpha[..., None] > 1e-3, c / np.maximum(alpha, 1e-3)[..., None], 0)
    # the flank is in the shade of the street the light comes from: the launcher counts on full light in the middle of the door
    lit = linear(np.clip(c, 0, 1)) * .95
    lit = np.where(lit > .6, .6 + .4 * (1 - np.exp(-(lit - .6) / .4)), lit)
    c = c * (1 - m[..., None]) + screen(lit) * m[..., None]
    # what is not painted throws back some of the orange beside it; it is to be grey under any other colour
    grey = c @ np.array([.11, .59, .30])
    tinted = np.clip((c[..., 2] - c[..., 0]) / .02, 0, 1)[..., None] * (1 - m[..., None])
    c = c * (1 - tinted) + np.minimum(grey, c[..., 1] * 1.1)[..., None] * tinted
    # colour runs on under the soft edge
    known = (alpha > .98).astype(np.float32)
    near = cv2.GaussianBlur(c * known[..., None], (0, 0), 2.) / np.maximum(cv2.GaussianBlur(known, (0, 0), 2.), 1e-4)[..., None]
    c = np.where((alpha > .98)[..., None], c, near)
    bgra = here(np.dstack([c, alpha]).astype(np.float32))
    cv2.imwrite(f'{tex}/car_air_ev.webp', (np.clip(bgra, 0, 1) * 255).round().astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 94])
    # half as large as the picture, so it reaches a little over the edge; black stays black in any colour
    m = cv2.dilate(m.astype(np.float32), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (5, 5)))
    m = np.where(alpha > .98, m, cv2.dilate(m.astype(np.float32), np.ones((9, 9), np.uint8)))
    cv2.imwrite(f'{tex}/paint_air_ev.png', (cv2.resize(m.astype(np.float32), (W // 2, H // 2), interpolation=cv2.INTER_AREA) * 255).round().astype(np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])
    cv2.imwrite(f'{tex}/gloss_air_ev.png', (np.clip(cv2.resize(gloss[..., :3], (512, 256), interpolation=cv2.INTER_AREA), 0, 1) * 255).round().astype(np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])
    cv2.imwrite(f'{tex}/rim_air_ev.png', rim(read(f'{work}/wheel.png')), [cv2.IMWRITE_PNG_COMPRESSION, 9])

    # ---- the places
    p = json.load(open(f'{work}/places.json'))
    spot = lambda q: [round(q[0] * 1800), round(q[1] * 1119)]
    design = lambda q: np.array([VIEW[0] + q[0] * VIEW[2], VIEW[1] + q[1] * VIEW[3]])
    rims = [[round(float(v), 3 if i == 4 else 1) for i, v in enumerate(fit([(x * 1800, y * 1119) for x, y in q]))] for q in p['rims']]
    face = [np.array([design(q) for q in t]) for t in p['tyres']]
    middle, half = [(f.max(0) + f.min(0)) / 2 for f in face], [(f.max(0) - f.min(0)) / 2 for f in face]
    tread = ((-38.4, 61.4, 37, 23), (-31.4, 35.1, 25, 20))   # of the part that touches the road, from the middle of the face
    tyres = [round(float(v), 1) for f, h, t in zip(middle, half, tread) for v in (*f, *h, f[0] + t[0], f[1] + t[1], t[2], t[3])]
    a = cv2.resize(alpha.astype(np.float32), (900, 560))
    edge = lambda y: np.flatnonzero(a[int(y - VIEW[1])] > .5)[[0, -1]] + VIEW[0]
    outline = [int(edge(286)[0]), int(edge(350)[0]), int(max(edge(y)[1] for y in (280, 300, 320)))]
    entry = dict(
        plate=[v for q in p['plate'] for v in spot(q)], headlights=[spot(p['lamps'][0]) + [140, 1], spot(p['lamps'][1]) + [85, .8]],
        daylights=[spot(q) + [46, .21] for q in p['led']],
        stance=dict(wheelbase=round(2.01 * SCALE, 3), radius=round(.254 * SCALE, 3), rolls=.254, inside=round(1.29 * SCALE, 3), tread=round(.144 * SCALE, 3),
                    rims=rims, shadow=[-.66, 2.62, 1.55], outline=outline, tyres=tyres))
    text = open(f'{assets}/cars.json').read()
    i = text.index('"key": "air_ev"')
    for k, v in entry.items():
        j = text.index(f'"{k}": ', i) + len(k) + 4
        e, depth = j, 0
        while True:
            depth += (text[e] in '[{') - (text[e] in ']}')
            e += 1
            if depth == 0:
                break
        text = text[:j] + json.dumps(v) + text[e:]
    json.loads(text)
    open(f'{assets}/cars.json', 'w').write(text)
    print(json.dumps(entry))
