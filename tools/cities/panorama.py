"""The mountains around a city as seen from its centre, drawn from open elevation data (Terrain Tiles). Tiles in x."""
import math, os, subprocess, cv2, numpy as np
Z = 10


def ground(folder, lat, lon, deg=.62):
    n = 2 ** Z; xy = lambda la, lo: ((lo + 180) / 360 * n, (1 - math.asinh(math.tan(math.radians(la))) / math.pi) / 2 * n)
    X0, Y0 = map(int, xy(lat + deg, lon - deg)); X1, Y1 = map(int, xy(lat - deg, lon + deg)); os.makedirs(folder, exist_ok=True)
    names = [(x, y, f'{folder}/{x}_{y}.png') for x in range(X0, X1 + 1) for y in range(Y0, Y1 + 1)]; want = [t for t in names if not os.path.exists(t[2])]
    if want:
        cfg = '\n'.join(f'url="https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{Z}/{x}/{y}.png"\noutput="{f}"' for x, y, f in want)
        subprocess.run(['curl', '-sSf', '-m', '60', '--retry', '3', '-Z', '--parallel-max', '10', '-K', '-'], input=cfg.encode(), check=True)
    G = np.zeros(((Y1 - Y0 + 1) * 256, (X1 - X0 + 1) * 256), np.float32)
    for x, y, f in names: a = cv2.imread(f)[..., ::-1].astype(np.float32); G[(y - Y0) * 256:(y - Y0 + 1) * 256, (x - X0) * 256:(x - X0 + 1) * 256] = a[..., 0] * 256 + a[..., 1] + a[..., 2] / 256 - 32768
    def at(F, la, lo):
        X = ((lo + 180) / 360 * n - X0) * 256 - .5; Y = ((1 - np.arcsinh(np.tan(np.radians(la))) / math.pi) / 2 * n - Y0) * 256 - .5
        return cv2.remap(F, X.astype(np.float32), Y.astype(np.float32), cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE), X, Y
    return cv2.GaussianBlur(np.maximum(G, 0), (0, 0), .8), at


def draw(folder, lat, lon, mid, span=100., near=4500, W=2048, H=256, high=None):
    """mid: the direction to look, degrees from north; span: how much of the horizon. Returns BGRA and the degrees it is high."""
    G, at = ground(folder, lat, lon); ov = W // 8; N = W; da = span / N; az = mid - span / 2 + da * np.arange(N + ov)
    r = np.geomspace(near, 62000, 1500)[:, None]; a = np.radians(az)[None]; La = lat + r * np.cos(a) / 110570; Lo = lon + r * np.sin(a) / (111320 * math.cos(math.radians(lat)))
    z, X, Y = at(G, La, Lo); eye = float(np.median(at(G, lat + np.linspace(-.02, .02, 9)[:, None] + 0 * np.ones((9, 9)), lon + np.ones((9, 9)) * np.linspace(-.02, .02, 9)[None])[0])) + 25
    el = np.degrees(np.arctan2(z - eye - r * r / 1.48e7, r)).astype(np.float32); m = 156543 * math.cos(math.radians(lat)) / 2 ** Z
    gx, gy = cv2.Sobel(G, cv2.CV_32F, 1, 0) / 8 / m, cv2.Sobel(G, cv2.CV_32F, 0, 1) / 8 / m; sx, sy = at(gx, La, Lo)[0], at(gy, La, Lo)[0]
    # the light comes from the left of whoever looks
    lx, ly = -math.cos(math.radians(mid)), -math.sin(math.radians(mid)); k = np.sqrt(1 + (1.7 * sx) ** 2 + (1.7 * sy) ** 2); light = (-.62 * 1.7 * (sx * lx + sy * ly) + .72) / k
    nz = np.random.default_rng(2).normal(size=(2048, 2048)).astype(np.float32); f = sum(cv2.GaussianBlur(nz, (0, 0), s) * s * q for s, q in ((.8, .6), (2, .8), (6, 1.))); tx = cv2.remap(f, ((X * 9) % 2047).astype(np.float32), ((Y * 9) % 2047).astype(np.float32), cv2.INTER_LINEAR); tx /= tx.std()
    top = np.maximum.accumulate(el, 0); hi = high or max(3.2, float(top[-1].max()) * 1.05); rows = np.linspace(hi, 0, H * 2); img = np.zeros((H * 2, N + ov, 3), np.float32); sky = np.zeros(N + ov)
    for c in range(N + ov):
        i = np.minimum(np.searchsorted(top[:, c], rows), r.shape[0] - 1); d = r[i, 0]; l = light[i, c] * (1 + .10 * tx[i, c]); mist = (1 - np.exp(-(d - near) / 26000))[:, None]
        img[:, c] = np.float32((.125, .200, .150)) * (.35 + 1.15 * np.clip(l, 0, 1.2))[:, None] * (1 - mist) + np.float32((.50, .42, .34)) * mist; sky[c] = (hi - top[-1, c]) / hi * H * 2
    sky = cv2.GaussianBlur(sky[None].astype(np.float32), (0, 0), 1.3)[0].clip(0, H * 2 - 2); k = np.linspace(0, 1, ov); k = k * k * (3 - 2 * k); T = sky.copy(); T[:ov] = sky[N:] * (1 - k) + sky[:ov] * k
    def warp(I, s, t): yy = np.arange(H * 2)[:, None].astype(np.float32); y = H * 2 - (H * 2 - yy) * (H * 2 - s[None]) / (H * 2 - t[None]); return cv2.remap(I, np.tile(np.arange(I.shape[1])[None], (H * 2, 1)).astype(np.float32), y.astype(np.float32), cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    o = img[:, :N].copy(); o[:, :ov] = warp(img[:, N:], sky[N:], T[:ov]) * (1 - k)[None, :, None] + warp(img[:, :ov], sky[:ov], T[:ov]) * k[None, :, None]; T = T[:N]
    A = np.clip(np.arange(H * 2)[:, None] - T[None] + .5, 0, 1); o *= .32 / max((o.mean(2) * A).sum() / A.sum(), 1e-3); q = cv2.resize(np.dstack([o * A[..., None], A]).astype(np.float32), (W, H), interpolation=cv2.INTER_AREA); al = q[..., 3:]; c = q[..., :3] / np.maximum(al, 1e-3)
    fb = cv2.blur(q, (31, 31)); c = np.where(al > .02, c, fb[..., :3] / np.maximum(fb[..., 3:], 1e-3)); return (np.dstack([c, al]).clip(0, 1) * 255).astype(np.uint8), hi


def horizon(folder, lat, lon, near=4500):
    """how high the land stands in every direction, in degrees"""
    G, at = ground(folder, lat, lon); r = np.geomspace(near, 62000, 400)[:, None]; a = np.radians(np.arange(360.))[None]; La = lat + r * np.cos(a) / 110570; Lo = lon + r * np.sin(a) / (111320 * math.cos(math.radians(lat)))
    e = float(at(G, np.full((1, 1), lat), np.full((1, 1), lon))[0][0, 0]) + 25; return np.degrees(np.arctan2(at(G, La, Lo)[0] - e - r * r / 1.48e7, r)).max(0)
