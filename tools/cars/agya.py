"""Puts the nose of a 2017 Toyota Agya 1.2 TRD S on the picture of its twin, the Daihatsu Ayla 1.2 R Deluxe.

Body, glass and wheels of the two are the same. The nose comes from a photo of a real one (agya_trds_nose.webp, mirrored,
so that it looks the same way), bent to our camera by the points both cars share and cut where the real panels end.
Its white paint becomes the orange of our picture, so that the launcher can give it any colour.
"""
import subprocess
import sys
import cv2
import numpy as np
from scipy.interpolate import RBFInterpolator
from scipy.sparse import lil_matrix
from scipy.sparse.linalg import spsolve
import paint

LEFT, TOP = 60, 500   # the corner of the crop in the whole photo; the places below are in the whole photo
# (photo) -> (our picture): lamps, bonnet, the seams at the front wheel and the ends of the lip
MATCH = [((998, 625), (1053, 398)), ((950, 610), (992, 381)), ((940, 752), (985, 506)), ((752, 822), (766, 574)), ((665, 775), (656, 535)), ((702, 712), (702, 478)),
         ((252, 640), (192, 452)), ((437, 684), (390, 467)), ((330, 672), (290, 465)), ((560, 706), (545, 481)), ((207, 720), (138, 541)), ((1033, 852), (1108, 606)),
         ((1000, 936), (1050, 751)), ((104, 922), (70, 765)), ((988, 1075), (1044, 862)), ((437, 1048), (370, 832)), ((250, 1003), (180, 803)), ((640, 1092), (610, 868)), ((858, 1128), (872, 893))]
FAR_LAMP = [(252, 540), (246, 600), (256, 640), (249, 690), (241, 702), (207, 722), (192, 700), (183, 660), (185, 610), (210, 560)]
LAMP = [(664, 775), (702, 711), (745, 694), (800, 669), (870, 639), (950, 607), (985, 611), (1001, 627), (975, 690), (941, 753), (850, 792), (752, 824), (720, 807)]
HOOD = [(256, 636), (300, 654), (350, 670), (400, 684), (420, 684), (437, 682), (460, 685), (480, 694), (560, 705), (620, 709), (702, 711)]
NOSE = HOOD + LAMP[2:10] + [(980, 780), (1010, 815), (1035, 852), (1020, 890), (1002, 935), (996, 1000), (989, 1075), (930, 1106), (860, 1127), (780, 1124), (700, 1115), (610, 1082),
                            (520, 1064), (437, 1046), (340, 1023), (250, 1001), (170, 970), (104, 921), (110, 890), (128, 850), (138, 815), (147, 780), (153, 745), (155, 700), (165, 670)] + FAR_LAMP[7:] + FAR_LAMP[:3]
CHROME = [(252, 640), (300, 662), (350, 678), (400, 690), (437, 684), (480, 698), (560, 712), (702, 716), (694, 726), (674, 748), (600, 749), (540, 751), (512, 756), (490, 770), (470, 780), (440, 781), (410, 771),
          (394, 754), (384, 737), (368, 724), (330, 708), (280, 683), (248, 670)]
LABEL = [(398, 1002), (430, 1006), (430, 1022), (398, 1017)]          # a sticker on the lip
WRITING = [(374, 930), (456, 948), (456, 970), (374, 953)]            # under the plate
# paint for certain, though it lies in the shade
LIP = [(134, 868), (160, 902), (188, 914), (250, 949), (330, 979), (430, 1009), (500, 1027), (600, 1049), (700, 1057), (800, 1051), (856, 1041), (888, 1018), (914, 982), (1000, 945), (1000, 1080), (858, 1140), (600, 1100), (250, 1020), (90, 940), (100, 900)]
CHEEK = [(140, 700), (180, 690), (207, 730), (246, 709), (252, 694), (300, 712), (345, 727), (250, 720), (220, 748), (200, 798), (189, 846), (172, 806), (161, 768), (140, 760)]
PLATE = [(296, 828), (538, 878), (534, 972), (297, 918)]
EMBLEM = (75, 60, 47, 35), (432, 732, 35, 30)                         # centre and radii: in agya_emblem.webp, in the photo


def path(p, closed=True, k=0.16):
    """A smooth line through the points. A point given twice is a corner."""
    p = [tuple(q) for q in p]
    n = len(p)
    out = [f'M{p[0][0]:.1f} {p[0][1]:.1f}']
    at = lambda i: p[i % n] if closed else p[min(max(i, 0), n - 1)]
    for i in range(n if closed else n - 1):
        a, b, c, d = at(i - 1), at(i), at(i + 1), at(i + 2)
        if b == c:
            continue
        out.append('C%.1f %.1f %.1f %.1f %.1f %.1f' % (b[0] + (c[0] - a[0]) * k, b[1] + (c[1] - a[1]) * k, c[0] - (d[0] - b[0]) * k, c[1] - (d[1] - b[1]) * k, *c))
    return ' '.join(out) + ('Z' if closed else '')


_door = cv2.getPerspectiveTransform(np.float32([(865, 575), (842, 290), (1068, 497), (1048, 208)]), np.float32([(1366, 738), (1336, 365), (1676, 665), (1655, 290)]))


def door(*p):
    return cv2.perspectiveTransform(np.float32([p]), _door)[0]


def drawn():
    """Door moulding and sticker, which the Ayla does not have."""
    line = lambda p, c, w, o: f'<path d="{path(p, False)}" fill="none" stroke="{c}" stroke-width="{w}" stroke-opacity="{o}" stroke-linecap="round" filter="url(#fine)"/>'
    m1, m2 = door((882, 472), (930, 452), (1066, 384)), door((882, 483), (930, 464), (1066, 400))
    n1, n2 = door((1076, 379), (1120, 358), (1172, 336)), door((1076, 394), (1120, 370), (1172, 341))
    head = '<svg xmlns="http://www.w3.org/2000/svg" width="2048" height="1024" viewBox="0 0 2048 1024"><defs><filter id="fine" x="-5%" y="-20%" width="110%" height="140%"><feGaussianBlur stdDeviation="1.3"/></filter></defs>'
    moulding = line(m1, '#fff', 3, .42) + line(m2, '#000', 4.5, .40) + line(n1, '#fff', 3, .42) + line(n2, '#000', 4.5, .40) + line(door((881, 473), (881, 483)), '#000', 2, .3)
    o, u, v = door((884, 496), (934, 478), (885, 510))   # along and down the door
    stick = [*((u - o) / 86), *((v - o) / 21), *o]
    sticker = f'''<g transform="matrix({' '.join(f'{v:.4f}' for v in stick)})"><g fill="#141517" stroke="#fff" stroke-opacity=".28" stroke-width=".9"><path d="M0 0H19V4.4H12V21H7V4.4H0Z"/><path fill-rule="evenodd" d="M21 0H35Q40 0 40 5V8Q40 12.4 36 13L41 21H35L30.6 13.4H26V21H21ZM26 4.4V9.2H33.4Q35 9.2 35 7.6V6Q35 4.4 33.4 4.4Z"/><path fill-rule="evenodd" d="M43 0H57Q63 0 63 6V15Q63 21 57 21H43ZM48 4.4V16.6H56Q58 16.6 58 14.6V6.4Q58 4.4 56 4.4Z"/></g><path d="M86 2Q74 0 73 6Q72.500 10 79 11Q84 12 82 15.500Q79 19 70 17" fill="none" stroke="#fff" stroke-opacity=".28" stroke-width="6"/><path d="M86 2Q74 0 73 6Q72.500 10 79 11Q84 12 82 15.500Q79 19 70 17" fill="none" stroke="#c8202a" stroke-width="4.6"/></g>'''
    return head + moulding + '</svg>', head + sticker + '</svg>'


class Bend:
    """From our picture to the photo and back."""

    def __init__(self, shape):
        a, b = (np.array([m[i] for m in MATCH], float) for i in (0, 1))
        flat, _ = cv2.findHomography(b[:12], a[:12], 0)
        rest = RBFInterpolator(b, a - cv2.perspectiveTransform(b[None], flat)[0], kernel='thin_plate_spline', smoothing=30)
        y, x = np.mgrid[0:shape[0] // 8 + 1, 0:shape[1] // 8 + 1] * 8.0
        q = np.c_[x.ravel(), y.ravel()]
        s = (cv2.perspectiveTransform(q[None], flat)[0] + rest(q)).reshape(*x.shape, 2).astype(np.float32)
        yy, xx = np.mgrid[0:shape[0], 0:shape[1]].astype(np.float32) / 8
        self.map = cv2.remap(s, xx, yy, cv2.INTER_LINEAR)

    def picture(self, im):
        return cv2.remap(im, self.map[..., 0] - LEFT, self.map[..., 1] - TOP, cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)

    def area(self, p, soft=0.8):
        """The inside of an outline given in the photo."""
        big = cv2.fillPoly(np.zeros((1300, 1200), np.uint8), [np.round(np.array(p) * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
        m = cv2.remap(big, self.map[..., 0], self.map[..., 1], cv2.INTER_LINEAR).astype(np.float32) / 255
        return cv2.GaussianBlur(m, (0, 0), soft)

    def place(self, x, y):
        d = np.abs(self.map - np.float32([x, y])).sum(2)
        v, u = np.unravel_index(np.argmin(d), d.shape)
        return float(u), float(v)


def fill(im, hole, known):
    """Carries the paint around a hole smoothly across it."""
    q = 4
    small = cv2.resize(im.astype(np.float32), None, fx=1 / q, fy=1 / q, interpolation=cv2.INTER_AREA)
    h = cv2.resize(hole.astype(np.float32), None, fx=1 / q, fy=1 / q, interpolation=cv2.INTER_AREA) > 0
    k = cv2.resize(known.astype(np.float32), None, fx=1 / q, fy=1 / q, interpolation=cv2.INTER_AREA) > 0.97
    ys, xs = np.nonzero(h)
    at = {(y, x): i for i, (y, x) in enumerate(zip(ys, xs))}
    a, b = lil_matrix((len(ys), len(ys))), np.zeros((len(ys), 3))
    for (y, x), i in at.items():
        n = 1e-6
        for v, u in ((y - 1, x), (y + 1, x), (y, x - 1), (y, x + 1)):
            if (v, u) in at:
                a[i, at[v, u]] = -1
                n += 1
            elif k[v, u]:
                b[i] += small[v, u]
                n += 1
        a[i, i] = n
    x = spsolve(a.tocsc(), b)
    small[ys, xs] = x
    return cv2.resize(small, (im.shape[1], im.shape[0]), interpolation=cv2.INTER_CUBIC)


def orange(light, m, lip, bgr, ayla):
    """The paint of our picture, with the creases and edges of the paint in the photo."""
    near = lambda v, w, s: cv2.GaussianBlur(v * w, (0, 0), s) / np.maximum(cv2.GaussianBlur(w, (0, 0), s), 1e-3)
    # patches of sun and shade go
    even = np.where(m > .5, light, near(light, m, 10)).astype(np.float32)
    for _ in range(3):
        even = cv2.bilateralFilter(even, 9, 14, 5)
    crease = np.clip(even / np.maximum(near(even, m, 26), 1), .3, 1.3) ** 2.2

    # the bumper: as bright as that of the Ayla at the same place
    known = (cv2.erode((ayla > .97).astype(np.uint8), np.ones((9, 9), np.uint8)) == 1) & (np.arange(m.shape[0])[:, None] < 745)
    grille = cv2.fillPoly(np.zeros(m.shape, np.uint8), [np.int32([(150, 455), (700, 480), (770, 580), (690, 690), (980, 640), (985, 700), (950, 770), (60, 800), (40, 590), (120, 560)])], 1) == 1
    known &= ~grille
    flat = fill(bgr, ((m > 0) | grille) & ~known, known)
    flat = cv2.GaussianBlur(np.where(known[..., None], bgr, flat).astype(np.float32), (0, 0), 7)
    # the lip bends from facing the sky to facing the road
    y = np.arange(m.shape[0], dtype=np.float32)[:, None]
    x = np.arange(m.shape[1], dtype=np.float32)
    inside = lip > .5
    top = np.where(inside.any(0), inside.argmax(0), np.nan)
    low = np.where(inside.any(0), m.shape[0] - 1 - inside[::-1].argmax(0), np.nan)
    ok = ~np.isnan(top)
    soft = lambda v: cv2.GaussianBlur(np.interp(x, x[ok], v[ok]).astype(np.float32).reshape(1, -1), (0, 0), 14)[0]
    v = np.clip((y - soft(top)) / np.maximum(soft(low) - soft(top), 1), 0, 1)
    at = [0, .05, .12, .3, .50, .54, .8, .93, 1]
    body = np.interp(v, at, [.80, 1.05, 1.08, .98, .88, .70, .62, .52, .34])[..., None]
    sheen = np.interp(v, at, [.03, .15, .11, .04, .02, .01, .01, .02, .01])[..., None] * np.interp(x, [60, 250, 700, 900, 1040], [.6, .8, 1.15, 1, .7])[None, :, None]
    lips = np.float32([14, 58, 188]) * body * (1 - sheen) + 255 * sheen
    w = cv2.GaussianBlur(lip, (0, 0), 2)[..., None]
    out = flat * (1 - w) + lips * w
    crease = np.where(cv2.dilate(lip, np.ones((9, 9), np.uint8)) * (y > soft(top) + 6) > .3, np.clip(crease, .9, 1.06), crease)
    lift = np.clip(crease - 1, 0, .4)[..., None] * .5
    return (out * np.minimum(crease, 1.08)[..., None] * (1 - lift) + 255 * lift).astype(np.float32)


def agya(here, work):
    im, m = paint.ayla(here)
    bgr, alpha = im[..., :3].astype(np.float32), im[..., 3].astype(np.float32) / 255
    bend = Bend(m.shape)
    photo = cv2.imread(f'{here}/agya_trds_nose.webp')
    hide = np.zeros(photo.shape[:2], np.uint8)
    for p in (LABEL, WRITING):
        cv2.fillPoly(hide, [np.array(p) - (LEFT, TOP)], 1)
    photo = cv2.inpaint(photo, hide, 5, cv2.INPAINT_TELEA)
    photo = cv2.fastNlMeansDenoisingColored(photo, None, 5, 9, 5, 15)
    new = bend.picture(photo).astype(np.float32)
    light = new @ np.array([0.11, 0.59, 0.30], np.float32)

    nose = bend.area(NOSE)
    lamps = np.maximum(bend.area(LAMP), bend.area(FAR_LAMP))
    other = np.maximum(lamps, bend.area(CHROME))
    white = np.clip((cv2.GaussianBlur(light, (0, 0), 1.2) - 70) / 24, 0, 1)
    white = cv2.morphologyEx(white, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9))) * (other < .5)
    # small lights in the grille and the fog lamps are not paint
    n, lab, stat, _ = cv2.connectedComponentsWithStats((white > .5).astype(np.uint8))
    for i in range(1, n):
        if stat[i, cv2.CC_STAT_AREA] < 3500:
            white[cv2.dilate((lab == i).astype(np.uint8), np.ones((7, 7), np.uint8)) == 1] = 0
    white = np.maximum(white, np.maximum(bend.area(LIP), bend.area(CHEEK))) * (1 - other)
    paint_ = orange(light, white * (nose > .5), bend.area(LIP) * nose, bgr, m)

    # black plastic, lamps and chrome: a little more light, and no white rim where they meet the paint
    rest = np.where(cv2.dilate(white, np.ones((5, 5), np.uint8))[..., None] > .05, cv2.erode(new, np.ones((5, 5), np.uint8)), new)
    rest = rest * (1 - other[..., None]) + new * other[..., None]
    grey = (rest @ np.array([0.11, 0.59, 0.30], np.float32))[..., None]
    rest = grey + (rest - grey) * 0.75
    rest = 255 * np.clip(rest / 255 * (1.12 + 0.22 * lamps[..., None]), 0, 1) ** (0.94 + 0.12 * lamps[..., None])
    far = bend.area(FAR_LAMP)[..., None]
    rest = np.clip(rest * (1 + .35 * far), 0, 255)
    front = rest * (1 - white[..., None]) + paint_ * white[..., None]

    # the emblem as it is, not mirrored
    (ex, ey, erx, ery), (px, py, prx, pry) = EMBLEM
    c, r, d = bend.place(px, py), bend.place(px + prx, py), bend.place(px, py + pry)
    t = cv2.getAffineTransform(np.float32([(ex, ey), (ex + erx, ey), (ex, ey + ery)]), np.float32([c, r, d]))
    e = cv2.imread(f'{here}/agya_emblem.webp')
    disc = cv2.ellipse(np.zeros(e.shape[:2], np.uint8), (ex, ey), (erx - 1, ery - 1), 0, 0, 360, 255, -1, cv2.LINE_AA)
    size = (m.shape[1], m.shape[0])
    disc = cv2.GaussianBlur(cv2.warpAffine(disc, t, size).astype(np.float32) / 255, (0, 0), .8)[..., None]
    front = front * (1 - disc) + cv2.warpAffine(e, t, size, flags=cv2.INTER_AREA).astype(np.float32) * disc

    # away with the nose of the Ayla, up to its bonnet, lamps, seams and wheel; the dark under the car stays
    old = cv2.fillPoly(np.zeros(m.shape, np.uint8), [np.int32([(0, 380), (150, 395), (190, 455), (300, 474), (390, 474), (545, 490), (700, 484), (985, 388), (1048, 400), (985, 512), (1100, 612), (1050, 751),
                                                                 (1046, 880), (900, 884), (600, 880), (370, 846), (180, 818), (0, 818)])], 1) == 1
    beside = np.arange(m.shape[0])[:, None] > 804 + (np.arange(m.shape[1]) - 235) * .6
    below = np.cumsum(nose > .5, 0) > 0
    under = np.arange(m.shape[1]) < 420
    alpha = np.where(((old & ~below) | (beside & under)) & (nose < .98), 0, alpha)
    dark = cv2.GaussianBlur((old & ~(beside & under) & below).astype(np.float32), (0, 0), 1.5)[..., None]
    bgr = bgr * (1 - dark) + np.float32([12, 11, 11]) * dark
    m = m * (1 - dark[..., 0])
    keep = alpha
    a = keep * (1 - nose) + nose
    out = (bgr * (keep * (1 - nose))[..., None] + front * nose[..., None]) / np.maximum(a, 1e-3)[..., None]
    m = m * (1 - nose) + white * nose
    alpha = a

    moulding, sticker = (render(s, work).astype(np.float32) for s in drawn())
    la = moulding[..., 3:] / 255 * m[..., None]
    out = out * (1 - la) + moulding[..., :3] * la
    la = sticker[..., 3:] / 255
    out = out * (1 - la) + sticker[..., :3] * la
    m = m * (1 - la[..., 0] ** 4)
    red = np.clip((sticker[..., 2] - sticker[..., 0]) / 60, 0, 1) * la[..., 0]
    res = np.dstack([np.clip(out, 0, 255), alpha * 255]).round().astype(np.uint8)
    print('plate', [round(v * k) for p in PLATE for v, k in zip(bend.place(*p), (1800 / 2048, 1119 / 1024))])
    return res, m, red, gloss(here, nose * (1 - lamps), m)


def gloss(here, gone, m):
    """What the car mirrors, for the new nose: painted where the grille of the Ayla was, dull where the new one is."""
    g = cv2.imread(f'{here}/../../app/src/main/assets/tex/gloss.png')
    h = lambda a: cv2.resize(a.astype(np.float32), (g.shape[1], g.shape[0]), interpolation=cv2.INTER_AREA)
    new, paint_ = h(gone), h(m)
    side = float(np.median(g[..., 0][(np.indices(g.shape[:2])[1] > 178) & (np.indices(g.shape[:2])[1] < 215) & (g[..., 0] > 60) & (np.indices(g.shape[:2])[0] > 140) & (np.indices(g.shape[:2])[0] < 200)]))
    g[..., 0] = np.clip(g[..., 0] * (1 - new) + side * paint_ * new, 0, 255)
    return g


def render(text, work):
    open(f'{work}/agya.svg', 'w').write(text)
    js = f"""const {{chromium}}=require('playwright');(async()=>{{const b=await chromium.launch();const p=await b.newPage({{viewport:{{width:2048,height:1024}}}});
await p.setContent('<style>body{{margin:0;background:transparent}}</style>'+require('fs').readFileSync('{work}/agya.svg','utf8'));await p.screenshot({{path:'{work}/agya_layer.png',omitBackground:true}});await b.close()}})()"""
    subprocess.run(['node', '-e', js], check=True)
    return cv2.imread(f'{work}/agya_layer.png', cv2.IMREAD_UNCHANGED)


if __name__ == '__main__':
    here, tex, work = sys.argv[1:4]
    im, m, red, g = agya(here, work)
    paint.write('agya_2017', im, m, tex, red)
    cv2.imwrite(f'{tex}/gloss_agya_2017.png', g, [cv2.IMWRITE_PNG_COMPRESSION, 9])
