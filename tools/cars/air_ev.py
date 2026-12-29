"""The Wuling Air ev Long Range, from one photo (see README): cut out, rid of the shopping mall it mirrors, and set on the
launcher's road. The photo is mirrored, so that the car looks to the left like the others.

python3 tools/cars/air_ev.py tools/cars app/src/main/assets/tex <workdir>

What is not the same left and right would be on the wrong side then: the wipers are drawn and the lid over the towing eye is
moved. The windows, the pillars and the light bar are drawn too, as the photo has nothing but the mall in them.

All places are in pixels of the mirrored photo of 1920x1280, of which air_ev.webp is the part from (140, 40).
"""
import sys
import cv2
import numpy as np
import paint

W, H = 1920, 1280
A = lambda *p: np.array(p, np.float32)

OUTLINE = A((284, 468), (279, 485), (272, 499), (280, 512), (271, 560), (260, 588), (251, 601), (236, 617), (220, 637), (204, 660), (192, 684), (186, 708), (183, 740),
            (182, 790), (184, 850), (187, 895), (194, 925), (210, 948), (234, 968), (250, 977), (264, 979), (277, 985), (290, 1002), (310, 1020), (335, 1032),
            (370, 1038), (410, 1039), (440, 1036), (500, 1050), (560, 1063), (600, 1070), (640, 1077), (652, 1082), (680, 1086), (720, 1091), (780, 1096), (822, 1099),
            (848, 1099), (855, 1118), (870, 1140), (888, 1160), (905, 1171), (935, 1183), (970, 1189), (1003, 1190), (1034, 1181), (1059, 1162), (1081, 1135),
            (1101, 1096), (1119, 1050), (1132, 1012), (1146, 994), (1163, 986), (1185, 983), (1250, 963), (1350, 930), (1450, 892), (1548, 853), (1553, 880),
            (1563, 903), (1580, 918), (1602, 925), (1630, 927), (1655, 922), (1675, 902), (1690, 870), (1699, 835), (1704, 800), (1710, 765), (1715, 725), (1717, 690),
            (1715, 645), (1711, 600), (1707, 560), (1699, 520), (1689, 490), (1679, 462), (1672, 432), (1663, 378), (1654, 330), (1644, 285), (1632, 232), (1622, 194),
            (1611, 174), (1590, 156), (1550, 139), (1500, 124), (1450, 109), (1400, 98), (1350, 90), (1300, 86), (1260, 84), (1230, 86), (1200, 90), (1150, 93),
            (1100, 95), (1050, 98), (1000, 103), (950, 109), (900, 117), (850, 128), (800, 140), (770, 148), (745, 155), (735, 162), (715, 177), (690, 195),
            (660, 217), (610, 255), (560, 294), (500, 346), (470, 373), (440, 400), (422, 419), (390, 420), (375, 424), (350, 432), (320, 447), (300, 457))
# roof, pillars, glass and the mirror: black on every one of them
BLACK = A((415, 422), (505, 424), (600, 424), (700, 424), (800, 421), (880, 419), (960, 414), (1003, 411), (1058, 409), (1170, 402), (1226, 399), (1210, 425), (1197, 434),
          (1197, 481), (1207, 476), (1221, 461), (1240, 437), (1263, 414), (1290, 405), (1330, 403), (1370, 398), (1394, 389), (1400, 385), (1500, 377), (1503, 420), (1508, 448), (1515, 459),
          (1527, 461), (1560, 455), (1600, 446), (1612, 436), (1616, 420), (1615, 378), (1655, 378), (1668, 410), (1674, 432), (1700, 380), (1660, 60), (700, 60), (400, 400))
# where the light bar is in the photo; it is drawn anew along BAR_TOP and BAR_LOW
BAR_PHOTO = A((284, 468), (400, 472), (500, 475), (620, 477), (720, 477), (800, 474), (860, 468), (900, 465), (960, 459), (1060, 449), (1170, 436), (1200, 432),
          (1207, 476), (1170, 484), (1060, 498), (960, 513), (900, 521), (850, 525), (780, 528), (650, 529), (560, 528), (472, 527), (462, 532), (446, 530), (430, 522),
          (380, 522), (320, 517), (268, 508), (262, 490))
LAMP_FAR = A((253, 598), (257, 612), (254, 630), (242, 655), (229, 685), (221, 715), (219, 750), (160, 750), (160, 640))
LAMP = A((889, 621), (880, 640), (855, 672), (832, 703), (815, 735), (807, 765), (803, 812), (626, 812), (626, 780), (631, 752), (645, 720), (660, 696), (685, 672), (715, 656), (760, 643), (820, 631), (860, 625))
BUMPER = A((160, 740), (219, 749), (275, 763), (400, 782), (500, 799), (560, 804), (625, 810), (803, 811), (800, 850), (799, 900), (799, 1000), (801, 1050), (806, 1072), (823, 1100), (780, 1110), (680, 1088),
           (668, 1070), (656, 1045), (650, 1020), (649, 996), (600, 988), (500, 968), (420, 949), (340, 930), (270, 912), (211, 896), (212, 920), (219, 945), (236, 970), (160, 970))
ARCH = A((873, 1093), (880, 1080), (886, 1040), (893, 990), (905, 930), (925, 880), (950, 840), (985, 803), (1020, 780), (1060, 768), (1095, 772), (1120, 787), (1143, 815),
         (1158, 860), (1166, 910), (1168, 955), (1160, 972), (1145, 995), (1140, 1210), (840, 1210), (846, 1099))
ARCH_REAR = A((1545, 854), (1575, 846), (1590, 826), (1598, 795), (1604, 750), (1615, 700), (1632, 668), (1650, 655), (1672, 649), (1690, 660), (1700, 690), (1704, 725), (1704, 800), (1700, 940), (1540, 940))
UNDER = A((264, 979), (277, 985), (340, 1009), (440, 1036), (440, 1060), (260, 1060))

# up to the seam of the roof and to the pillar; within it what the printed rim leaves clear
SEAM = A((739, 158), (800, 145), (900, 129), (1011, 120), (1120, 112), (1226, 107))
PILLAR_A = A((1003, 412), (1017, 389), (1122, 253), (1194, 154), (1226, 107), (1275, 95), (1310, 113), (1292, 114), (1275, 123), (1250, 151), (1212, 196), (1175, 249), (1062, 402), (1058, 410))
WINDSCREEN = np.vstack([SEAM, PILLAR_A[3::-1], A((960, 414), (880, 419), (800, 421), (600, 424), (424, 420), (470, 374), (500, 347), (560, 295), (610, 256), (660, 218), (690, 196), (735, 163))])
CLEAR = A((484, 388), (520, 354), (580, 303), (640, 255), (700, 210), (744, 180), (765, 169), (790, 163), (900, 146), (1011, 136), (1110, 129), (1158, 127), (1168, 130), (1166, 141), (1150, 165), (1085, 255),
          (1008, 356), (994, 371), (976, 377), (940, 379), (800, 386), (640, 389))

# The side windows are one black band, flush with the doors: clear glass only within the printed rims
QUARTER = A((1119, 359), (1160, 299), (1167, 299), (1174, 359))
DOOR = A((1220, 384), (1206, 240), (1213, 222), (1236, 189), (1262, 165), (1285, 145), (1302, 139), (1322, 141), (1450, 165), (1480, 374), (1400, 381))
REAR = A((1521, 188), (1530, 188), (1555, 194), (1567, 206), (1580, 250), (1592, 310), (1602, 385), (1602, 405), (1596, 414), (1580, 418), (1567, 418), (1557, 410), (1552, 390), (1537, 300), (1519, 200))
BAND = A((1066, 396), (1175, 250), (1212, 197), (1250, 152), (1275, 124), (1292, 115), (1310, 114), (1430, 137), (1494, 149), (1551, 163), (1567, 171), (1577, 187), (1590, 235),
         (1605, 310), (1615, 375), (1615, 420), (1611, 437), (1602, 444), (1546, 454), (1515, 459), (1499, 377), (1400, 384), (1220, 388))
PILLAR = A((1450, 143), (1457, 144), (1497, 374), (1481, 376), (1451, 166))
# the end of the door: along the glass, past the handle and down to the sill
SHUT = A((1494, 150), (1516, 262), (1537, 380), (1546, 454), (1551, 466), (1560, 510), (1564, 575), (1566, 640), (1561, 710), (1550, 760), (1541, 785), (1530, 801), (1515, 815), (1480, 828), (1390, 860), (1300, 891),
         (1215, 921), (1203, 923), (1196, 915), (1194, 890), (1194, 800), (1193, 700), (1191, 630), (1186, 570), (1178, 515), (1174, 487), (1173, 470))
MIRROR = A((1196, 481), (1196, 433), (1210, 424), (1228, 405), (1245, 386), (1248, 365), (1242, 345), (1250, 325), (1265, 311), (1290, 303), (1330, 302), (1360, 305), (1387, 314),
           (1401, 330), (1409, 348), (1404, 375), (1392, 392), (1370, 399), (1330, 404), (1288, 406), (1263, 415), (1239, 439), (1220, 462), (1207, 476))
HANDLE = A((1512, 382), (1522, 381), (1525, 386), (1532, 388), (1538, 436), (1532, 447), (1523, 450), (1519, 447))

# centre and half size of the bright rings
WHEELS = ((1033, 1011), (78, 129)), ((1662, 807), (36, 87))

# where a crease of the body is worth keeping although the mall shows in it
CREASED = [A((1205, 790), (1550, 700), (1555, 850), (1190, 990), (1140, 1000), (1190, 930)), ARCH_REAR]


def smooth(p, n=6):
    """A closed line through the points, without corners where they are not meant: those are sharper than 50 degrees."""
    q = []
    for i in range(len(p)):
        a, b, c, d = (p[(i + k) % len(p)] for k in (-1, 0, 1, 2))
        turn = lambda u, v: np.dot(u, v) / (np.linalg.norm(u) * np.linalg.norm(v) + 1e-6)
        m0 = (c - a) / 2 if turn(b - a, c - b) > .64 else c - b
        m1 = (d - b) / 2 if turn(c - b, d - c) > .64 else c - b
        # a short step beside a long one must not overshoot
        long = np.linalg.norm(c - b)
        m0, m1 = (m * min(1, long / (np.linalg.norm(m) + 1e-6)) for m in (m0, m1))
        for t in np.arange(n) / n:
            q.append((2 * t ** 3 - 3 * t * t + 1) * b + (t ** 3 - 2 * t * t + t) * m0 + (3 * t * t - 2 * t ** 3) * c + (t ** 3 - t * t) * m1)
    return np.array(q)


def area(p, soft=.7, curved=True):
    m = np.zeros((H * 2, W * 2), np.uint8)
    cv2.fillPoly(m, [np.round(((smooth(p) if curved else p) * 2 + .5) * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
    return cv2.GaussianBlur(cv2.resize(m, (W, H), interpolation=cv2.INTER_AREA).astype(np.float32) / 255, (0, 0), soft)


def spread(im, known, sigma):
    """A blur that only looks at what is [known]."""
    k = cv2.GaussianBlur(known, (0, 0), sigma)
    # far from anything known it is just grey
    return (cv2.GaussianBlur(im * known, (0, 0), sigma) + .02) / (k + 1e-4)


# ------------------------------------------------------------------ on the road
# of the real one: taller than an Ayla, it would not fit on the screen
SIZE = .925
VIEW = (722, 128, 900, 559.5)


def road(s, t, h):
    """The camera of world.vert: metres to design pixels."""
    x, z = .627 + s * .65 - t * .76, 4.14 + s * .76 + t * .65
    return np.array([1004 + 1473 * x / z, 297 + 1473 * (1.006 - h) / z])


def plane(a, b):
    """The view of a flat side, upright lines staying upright, from two columns: x, y on the ground and above it; and where those go."""
    (x0, c0, h0, X0, C0, H0), (x1, c1, h1, X1, C1, H1) = a, b
    v0, v1 = (C0 - H0) / (c0 - h0), (C1 - H1) / (c1 - h1)
    g = (v0 - v1) / (v1 * x1 - v0 * x0)
    d, w0, w1 = v0 * (g * x0 + 1), g * x0 + 1, g * x1 + 1
    p, q = np.linalg.solve([[x0, 1], [x1, 1]], [X0 * w0, X1 * w1])
    r, s = np.linalg.solve([[x0, 1], [x1, 1]], [C0 * w0 - d * c0, C1 * w1 - d * c1])
    return p, q, r, d, s, g


def column(x, ground, hub, s):
    p, q = road(s, -.045, 0), road(s, -.045, .254 * SIZE)
    return x, ground, hub, p[0], p[1], q[1]


WHEELBASE = 2.01 * SIZE
FRONT, BACK = column(1037, 1188, 1012, 0), column(1658, 930, 808, WHEELBASE)
_t = -.045 + 1.29 * SIZE
_p, _v = road(0, _t, 0), (FRONT[4] - FRONT[5]) / 176 * (4.111 / (4.14 + _t * .65)) / (3.68 / (3.68 + 1.29 * np.sin(.671)))
SIDE, NOSE = plane(FRONT, BACK), plane((355, 1037, 937, _p[0], _p[1], _p[1] - 100 * _v), FRONT)


# The camera of the photo looked up at the roof from closer by, so that all above the belt is too tall for ours. The roof is
# 1.6 m high and begins a metre behind the front wheels; from the belt up to it a row of the picture takes only so much
ROWS = np.arange(-400, 1500.)


def squeeze():
    belt = flat(1200, 402)[1] + 12
    top, want = flat(1230, 86)[1], (road(1.0, .1, 1.6 * SIZE)[1] - VIEW[1]) / VIEW[3] * 1024
    k = np.clip((belt - ROWS) / 30, 0, 1)
    less = (want - top) / np.sum(k[ROWS > top])
    print('belt', belt, 'roof', top, 'to', want, 'by', less)
    rows = np.cumsum(1 - less * k)
    return rows + 1000 - np.interp(1000, ROWS, rows)


def place(x, y):
    """Photo to the 2048x1024 picture."""
    x, y = flat(x, y)
    return x, np.interp(y, ROWS, SQUEEZED)


def flat(x, y):
    """The same before the roof is lowered. The nose and the side meet in the round corner between them."""
    x, y = np.asarray(x, np.float64), np.asarray(y, np.float64)
    k = np.clip((x - 780) / 180, 0, 1)
    k = k * k * (3 - 2 * k)
    out = 0
    for (p, q, r, d, s, g), w in ((NOSE, 1 - k), (SIDE, k)):
        out = out + np.array([(p * x + q) / (g * x + 1), (r * x + d * y + s) / (g * x + 1)]) * w
    return (out[0] - VIEW[0]) / VIEW[2] * 2048, (out[1] - VIEW[1]) / VIEW[3] * 1024


SQUEEZED = squeeze()


def unplace(x, Y):
    """The height in the photo, in the columns x, of what is to be at the height Y of the picture."""
    y0, y1 = flat(x, 0 * x)[1], flat(x, 0 * x + 1000)[1]
    return (np.interp(Y, SQUEEZED, ROWS) - y0) / (y1 - y0) * 1000


# The light bar is one even arc on the real car. The photo is laid flat on two planes, which would bend it in the corner between
# them, so its line is drawn as it is seen in the end: its slope changes evenly from the far end to the door
_x = np.arange(0, W, 1.)
_t = (place(_x, 0 * _x)[0] - 393) / 900
_mid = (467 + 900 * (.055 * _t - .105 * _t ** 2)) / 1.243
_half = (54 - 26 * (_t - .52) ** 2) / 2 / 1.243
BAR_TOP, BAR_LOW = (unplace(_x, _mid + k * _half).astype(np.float32) for k in (-1, 1))
_e = np.arange(272, 1206, 6)
STRIP = np.vstack([np.stack([_e, BAR_TOP[_e]], 1), np.stack([_e, BAR_LOW[_e]], 1)[::-1]]).astype(np.float32)


def warp(*pictures):
    # x goes by itself, so the way back is a table; y is a straight line in each column
    xs = np.arange(0, W, .25)
    X = place(xs, 0 * xs)[0]
    x = np.interp(np.arange(2048), X, xs)
    y0, y1 = flat(x, 0 * x)[1], flat(x, 0 * x + 1000)[1]
    mapx = np.repeat(x[None], 1024, 0).astype(np.float32)
    mapy = ((np.interp(np.arange(1024), SQUEEZED, ROWS)[:, None] - y0) / (y1 - y0) * 1000).astype(np.float32)
    return [cv2.remap(p, mapx, mapy, cv2.INTER_CUBIC, borderMode=cv2.BORDER_CONSTANT) for p in pictures]


# ------------------------------------------------------------------ the picture
def glass(im, p, top, bottom, seat=None):
    """Tinted glass with an even sky in it instead of the mall."""
    m = area(p, .8)[..., None]
    y = np.mgrid[0:H, 0:W][0].astype(np.float32)
    k = np.clip((y - p[:, 1].min()) / np.ptp(p[:, 1]), 0, 1)[..., None]
    c = np.array(top, np.float32) * (1 - k) + np.array(bottom, np.float32) * k
    if seat is not None:
        c = c * (1 - .26 * cv2.GaussianBlur(area(seat), (0, 0), 3)[..., None])
    return im * (1 - m) + c * m


def stroke(p, wide, soft=.6):
    m = np.zeros((H * 2, W * 2), np.uint8)
    cv2.polylines(m, [np.round((np.array(p, np.float32) * 2 + .5) * 16).astype(np.int32)], False, 255, max(1, round(wide * 2)), cv2.LINE_AA, 4)
    return cv2.GaussianBlur(cv2.resize(m, (W, H), interpolation=cv2.INTER_AREA).astype(np.float32) / 255, (0, 0), soft)


def bent(p, n=8):
    """The open line through the points, without corners."""
    p = np.vstack([p[:1] * 2 - p[1:2], p, p[-1:] * 2 - p[-2:-1]])
    t = (np.arange(n) / n)[:, None]
    q = [b + ((c - a) + (2 * a - 5 * b + 4 * c - d + (3 * (b - c) + d - a) * t) * t) * t / 2 for a, b, c, d in zip(p, p[1:], p[2:], p[3:])]
    return np.vstack(q + [p[-2:-1]])


def ink(im, m, c):
    return im * (1 - m[..., None]) + np.array(c, np.float32) * m[..., None]


def tone(g):
    """Grey as black lacquer has it, a little blue."""
    return np.asarray(g, np.float32)[..., None] * np.array([1.06, 1, .95], np.float32)


def curve(*p):
    """The height of a soft line through the points, for each column."""
    px, py = np.array(p, np.float32).T
    at = np.arange(-200, W + 200.)
    a, b = (py[1] - py[0]) / (px[1] - px[0]), (py[-1] - py[-2]) / (px[-1] - px[-2])
    v = np.interp(at, px, py) + np.minimum(at - px[0], 0) * a + np.maximum(at - px[-1], 0) * b
    return cv2.GaussianBlur(v[None], (0, 0), 9)[0, 200:-200].astype(np.float32)


def between(y, top, bottom, x0=0, x1=W, soft=1.):
    """From one height to the other in each column, of the columns x0 to x1."""
    x = np.arange(W, dtype=np.float32)
    ends = np.clip((x - x0) / soft + .5, 0, 1) * np.clip((x1 - x) / soft + .5, 0, 1)
    return np.clip(y - top + .5, 0, 1) * np.clip(bottom - y + .5, 0, 1) * ends


def windscreen(im, x, y):
    """The front edge of the roof, the glass with its printed rim, the wipers and the pillar beside it."""
    glass_, clear = area(WINDSCREEN, .7), area(CLEAR, .8)
    im = ink(im, glass_, (21, 20, 19))
    # sky on it, brighter to the top, and what can be seen behind it
    k = np.clip((y - 125) / 262, 0, 1)
    streak = lambda c, w: np.exp(-np.abs((x + y * .95 - c) / w) ** 4)
    g = 112 - 62 * k ** .75 + (15 * streak(1010, 52) + 9 * streak(1118, 26) + 11 * streak(1262, 40)) * (1 - .5 * k)
    seat = lambda cx, cy, s: A(*[(cx + u * s, cy + v * s) for u, v in ((-56, 120), (-54, 40), (-46, 14), (-20, 4), (-15, -4), (-27, -14), (-29, -44), (-18, -56), (18, -56), (29, -44), (27, -14), (15, -4), (20, 4), (46, 14), (54, 40), (56, 120))])
    for p in (seat(800, 282, .95), seat(985, 268, 1.05)):
        g = g * (1 - .27 * area(p, 1.6))
    g = g * (1 - .55 * area(A((470, 392), (520, 368), (640, 356), (800, 350), (930, 346), (1010, 344), (1000, 392)), 2))
    wheel = np.zeros((H, W), np.uint8)
    cv2.ellipse(wheel, (752, 352), (50, 36), -8, 175, 365, 255, 8, cv2.LINE_AA)
    g = g * (1 - .45 * cv2.GaussianBlur(wheel.astype(np.float32) / 255, (0, 0), 1.2))
    g = g * (1 - .6 * area(A((952, 141), (975, 139), (978, 150), (1004, 150), (1010, 156), (1006, 170), (930, 174), (924, 168), (928, 157), (951, 153)), 1))
    im = ink(im, clear, tone(g))
    # two wipers on the black foot of the glass: arm, knuckle and blade
    foot = curve((415, 422), (505, 424), (600, 424), (700, 424), (800, 421), (880, 419), (960, 414), (1003, 411))
    on = lambda *p: A(*[(415 + 588 * u, np.interp(415 + 588 * u, np.arange(W), foot) - v) for u, v in p])
    im = ink(im, area(on((.10, -2), (.10, 20), (.16, 29), (.45, 30), (.75, 31), (.94, 27), (1, 12), (1, -2)), 1.5) * glass_, (17, 16, 15))
    for blade, arm in ((((.17, 25), (.34, 36), (.60, 27)), ((.19, 9), (.40, 15), (.44, 32))), (((.63, 23), (.79, 39), (.965, 33)), ((.66, 9), (.84, 14), (.88, 34)))):
        im = ink(im, stroke(on(*arm), 9), (30, 29, 27))
        im = ink(im, stroke(on(*[(u, v + 3) for u, v in arm]), 1.6) * .8, (84, 80, 74))
        im = ink(im, stroke(bent(on(*blade)), 7), (8, 8, 8))
        im = ink(im, stroke(bent(on(*[(u, v + 2.4) for u, v in blade])), 1.8) * .8, (96, 91, 84))
    # the seam of the roof
    im = ink(im, stroke(bent(SEAM), 3.4), (6, 6, 6))
    im = ink(im, stroke(bent(SEAM - A((0, 3))), 1.8) * np.clip((x - 745) / 60, 0, 1), (150, 143, 133))
    # the pillar, as wide at the bottom as at the top
    im = ink(im, area(PILLAR_A, .7, False), (18, 17, 16))
    left = PILLAR_A[:5]
    im = ink(im, cv2.GaussianBlur(stroke(left + A((25, 0)), 9), (0, 0), 3) * area(PILLAR_A, .7, False) * .75, (74, 70, 64))
    im = ink(im, stroke(left, 3), (5, 5, 5))
    return ink(im, stroke(left + A((3, 0)), 1.6), (128, 122, 113))


def light_bar(im, x, y):
    """The black band around the nose with its blue line, the bar of light, the chrome that goes on to the mirror."""
    at = lambda k: BAR_TOP + (BAR_LOW - BAR_TOP) * k
    f = (y - BAR_TOP) / (BAR_LOW - BAR_TOP)
    all_ = area(STRIP, .7, False)
    im = ink(im, all_, tone(13 + 34 * np.exp(-((f - .07) / .045) ** 2) + 15 * np.exp(-((f - .74) / .13) ** 2) * (x > 900)))
    # the bar of light, which ends in a slant; its line goes on in chrome
    slant = np.clip((862 - (f - .4) * 72 - x) / 1.5 + .5, 0, 1)
    im = ink(im, between(y, at(.27), at(.52)) * slant * all_, tone(232 - 40 * np.clip(f - .27, 0, .25)))
    im = ink(im, between(y, at(.265), at(.46), 846, 1180, 2) * all_, tone(np.interp(x, (846, 880, 940, 1010, 1100, 1180), (222, 206, 168, 206, 232, 216)) * (1 - .5 * np.clip(f - .3, 0, .2))))
    im = ink(im, between(y, at(.155), at(.262), 262, 905, 14) * all_, (214, 122, 30))
    # the thin line of chrome below, up to the line above in the end, with a small lamp behind it
    im = ink(im, between(y, at(.80), at(.885), 268, 846, 2) * all_, tone(178 + 26 * np.sin(x / 90)))
    P = lambda u, k: (u, float(np.interp(u, np.arange(W), at(k))))
    im = ink(im, area(A(P(858, .80), P(884, .50), P(922, .50), P(900, .84)), .7, False), tone(np.interp(x, (858, 880, 920), (92, 128, 54))))
    im = ink(im, stroke((P(874, .74), P(892, .58)), 3) * .9, (206, 200, 190))
    im = ink(im, area(A(P(836, .80), P(856, .46), P(864, .44), P(884, .44), P(860, .80), P(850, .885), P(830, .885)), .7, False), tone(np.interp(x - (f - .5) * -40, (834, 856, 880), (176, 236, 190))))
    # the eye of the camera
    im = ink(im, area(A(P(434, .98), P(438, 1.16), P(446, 1.28), P(462, 1.30), P(471, 1.18), P(467, 1.0), P(458, .82), P(445, .80)), .7), (12, 12, 12))
    im = ink(im, stroke((P(444, .90), P(457, .90)), 2) * .7, (92, 88, 82))
    arm = area(MIRROR, .7) * np.clip((402 - (x - 1250) * .1 - y) / -3, 0, 1)
    im = ink(im, np.maximum(arm, all_ * (x > 1176)), (16, 15, 14))
    line_ = bent(A(P(1168, .36), P(1180, .36), (1191, 451), (1203, 442), (1228, 416), (1246, 398), (1264, 388), (1292, 383), (1340, 379)))
    im = ink(im, stroke(line_, 8.5) * np.clip((1342 - x) / 50, 0, 1), tone(np.interp(x, (1176, 1200, 1240, 1270, 1340), (214, 236, 176, 226, 90))))
    im = ink(im, stroke(line_[8:-16] + A((9, 9)), 2) * .8, (92, 88, 82))
    for p in ((P(958, 0), P(955, 1)), (P(1174, 0), P(1177, 1))):
        im = ink(im, stroke(p, 2), (6, 6, 6))
    return im


def crop_of(here):
    im = np.full((H, W, 3), 60, np.float32)
    im[40:1240, 140:1760] = cv2.imread(f'{here}/air_ev.webp')[:, ::-1]
    return im


def bridge(im, p, x0, x1, slope):
    """Fills p with what is on its left at x0 and on its right at x1, along lines that go down by slope."""
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    k = np.clip((x - x0) / (x1 - x0), 0, 1)[..., None]
    ends = [cv2.remap(np.median(im[:, c - 2:c + 3], 1)[:, None].astype(np.float32), 0 * x, y - slope * (x - c), cv2.INTER_LINEAR) for c in (x0, x1)]
    m = area(p, .8, False)[..., None]
    return im * (1 - m) + (ends[0] * (1 - k) + ends[1] * k + np.random.default_rng(1).normal(0, 1.2, (H, W, 1))) * m


def build(here, work):
    im = crop_of(here)
    # the lid over the towing eye belongs on the other side
    im = bridge(im, A((560, 854), (613, 860), (613, 896), (560, 890)), 556, 617, .09)
    lid = np.zeros((H, W), np.float32)
    cv2.polylines(lid, [np.int32(np.array([(230, 806), (231, 797), (235, 793), (246, 795), (251, 799), (252, 808)]) * 16)], False, 1, 1, cv2.LINE_AA, 4)
    im = im * (1 - .8 * cv2.GaussianBlur(lid, (0, 0), .7)[..., None])
    # the sign of the show, larger than a number plate and not level: the bumper goes on behind it
    im = bridge(im, A((270, 738), (503, 767), (501, 893), (271, 852)), 264, 509, .15)
    whole = area(OUTLINE, .8)
    black, strip = area(BLACK), area(STRIP)
    dark = np.maximum.reduce([black, strip, area(LAMP), area(LAMP_FAR), area(BUMPER), area(ARCH), area(ARCH_REAR), area(UNDER)])
    light = im.mean(2)
    # the white lip of the wheel arches belongs to the paint
    arches = np.maximum(area(ARCH), area(ARCH_REAR))
    others = np.maximum.reduce([black, strip, area(LAMP), area(LAMP_FAR), area(BUMPER), area(UNDER)])
    lip = cv2.dilate((whole - np.maximum(arches, others) > .5).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (27, 27))) * np.clip((light - 75) / 60, 0, 1)
    dark = np.maximum(arches * (1 - cv2.GaussianBlur(lip.astype(np.float32), (0, 0), .7)), others)

    # ---- black parts: no colours, no lamps of the mall
    grey = im @ np.array([.11, .59, .30], np.float32)
    calm = cv2.GaussianBlur(cv2.morphologyEx(grey, cv2.MORPH_OPEN, np.ones((15, 15), np.uint8)), (0, 0), 7)
    head = black * (1 - np.clip(area(MIRROR) + area(HANDLE), 0, 1))
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    # lacquer: a trace of sky along the edge of the roof
    inside = cv2.distanceTransform((whole > .5).astype(np.uint8), cv2.DIST_L2, 5)
    edge = np.exp(-(inside - 6) ** 2 / 12) * np.clip((x - 760) / 120, 0, 1) * np.clip((250 - y) / 90, 0, 1)
    im = ink(im, head, tone(19 + 62 * edge))
    im = windscreen(im, x, y)
    tint = ((104, 98, 88), (52, 49, 44))
    # the lacquered band around the windows, its parts and the rubber along the glass of the door
    im = glass(im, BAND, (66, 62, 56), (33, 31, 28))
    im = glass(im, QUARTER, (84, 79, 71), (48, 45, 41))
    im = glass(im, DOOR, *tint, seat=A((1330, 395), (1338, 290), (1348, 262), (1366, 256), (1366, 246), (1356, 238), (1358, 212), (1372, 203), (1408, 205), (1419, 214), (1420, 238), (1410, 247), (1410, 257), (1436, 266), (1450, 300), (1462, 395)))
    im = glass(im, REAR, *tint)
    im = ink(im, area(PILLAR, .8), (13, 13, 12))
    im = ink(im, stroke(((1457.5, 150), (1497, 372)), 1) * .5, (92, 88, 82))
    im = ink(im, stroke(np.vstack([bent(BAND[1:16]), BAND[16:19]]), 3), (9, 9, 9))
    for p in (((1180, 250), (1190, 388)), bent(SHUT[:4])):
        im = ink(im, stroke(p, 2), (8, 8, 8))
        im = ink(im, stroke(np.array(p) + (2.2, 0), 1) * .4, (104, 99, 92))
    # the mirror and the door handle, drawn over the glass again
    m = area(MIRROR, .8)[..., None]
    g = 17 + 60 * np.exp(-((y - 321 - ((x - 1320) / 60) ** 2 * 5) / 6) ** 2 - ((x - 1318) / 58) ** 4) + 20 * np.exp(-((y - 392) / 5) ** 2) * (x > 1262)
    im = im * (1 - m) + tone(g) * m
    m = area(HANDLE, .8)[..., None]
    k = np.clip((x - (1512 + (y - 381) * .13)) / 18, 0, 1)
    bar = np.interp(k, (0, .1, .45, .55, .62, .9, 1), (150, 214, 226, 118, 178, 205, 120)) * np.interp(y, (381, 415, 450), (1, .94, .74))
    im = im * (1 - m) + bar[..., None] * np.array([1.03, 1, .97], np.float32) * m
    # chrome, plastic and lamps without the orange of the ceiling
    rest = np.clip(dark - black, 0, 1)[..., None]
    blue = np.clip((im[..., 0] - im[..., 2] - 40) / 40, 0, 1)[..., None] * strip[..., None]
    im = im * (1 - rest * (1 - blue)) + (im * .25 + grey[..., None] * .75) * rest * (1 - blue)

    im = light_bar(im, x, y)

    # the tyres shine a little of the floor at their edge
    tread = arches * np.clip(1 - cv2.distanceTransform((whole > .5).astype(np.uint8), cv2.DIST_L2, 5) / 9, 0, 1)
    im = im * (1 - tread[..., None]) + np.minimum(im, 20) * tread[..., None]

    # rims() draws the wheels; nothing white may look out from under them
    for q in (ellipse(crop_of(here), *w) for w in WHEELS):
        x0, y0, a, b, t = fit(q)
        m = np.zeros((H, W), np.uint8)
        cv2.ellipse(m, ((x0, y0), (2.07 * a, 2.05 * b), float(np.degrees(t))), 1, -1)
        m = cv2.GaussianBlur(m.astype(np.float32), (0, 0), .8)[..., None]
        im = im * (1 - m) + np.minimum(im, 18) * m

    # ---- paint: the photo tells where the car is light and dark, not what it mirrors
    body = np.clip(whole - dark, 0, 1)
    sure = (cv2.erode((body > .97).astype(np.uint8), np.ones((5, 5), np.uint8)) * (light > 125)).astype(np.float32)
    was = cv2.dilate(area(BAR_PHOTO), np.ones((9, 9), np.uint8))
    sure = sure * (was < .02)
    near = spread(light, sure, 5)
    far = spread(light, sure, 26)
    keep = np.maximum.reduce([area(p, 9, False) for p in CREASED])
    front = np.clip((900 - x) / 60, 0, 1)
    detail = np.clip((near - far) / far, -.16, .10) * .77 * front
    # the hollow in the door, without the lamps in it
    soft = (spread(np.minimum(light, far * 1.02), sure, 11) - far) / far
    detail = detail + np.clip(soft, -.2, .03) * .9 * keep * (1 - front)
    base = far * (1 + detail)
    # gaps, the badge and whatever else is really dark on it
    gap = np.clip(1 - light / np.maximum(near, 1), 0, 1)
    gap = np.clip((gap - .16) / .30, 0, 1) * np.clip(1 - light / 190, 0, 1) ** .3
    # drops of water are no gaps
    n, spots, stat, _ = cv2.connectedComponentsWithStats((gap > .02).astype(np.uint8))
    gap = gap * (stat[:, cv2.CC_STAT_AREA] > 260)[spots]
    # the line around the door is drawn, and the shadow of the mirror is none
    gap = gap * (1 - np.clip(stroke(bent(SHUT[3:]), 14, 1.5) + area(A((1200, 484), (1200, 470), (1235, 430), (1262, 400), (1300, 400), (1400, 410), (1400, 520), (1230, 520)), 2), 0, 1))
    # nor is what the photo has of the light bar; the joints that end at it are longer or shorter now
    gap = gap * (1 - np.clip(cv2.GaussianBlur(was, (0, 0), 1) + area(A((405, 415), (450, 418), (450, 434), (405, 434)), 1), 0, 1))
    for p in (((982, 437.5), (963, 458), (952, 470)), ((946, 500), (940, 516), (933, 536)), ((1171, 420), (1171.5, 445))):
        gap = np.maximum(gap, .85 * stroke(p, 2))
    gap = np.maximum(gap, .85 * stroke(bent(SHUT[3:]), 2))
    shade = base / 214
    shade = np.clip(shade, .3, 1.06)
    # what a white car hides: the sky on what looks up, the road on what looks down
    slope = lambda a, b: np.clip((y - a) / (b - a), 0, 1)
    side = np.clip((x - 850) / 120, 0, 1)
    waist = 372 + np.clip(1200 - x, 0, 400) * .11
    down = side * slope(waist + 60, 900 - (x - 1200) * .2) + (1 - side) * slope(560, 1090)
    d = shade ** 1.9 * (1.13 - .30 * down) * (1 - .90 * gap)
    s = .13 * np.exp(-((y - (waist + 78)) / 26) ** 2) * side + .16 * (1 - slope(420, 474)) * (1 - side) + .06 * np.exp(-((y - 560) / 34) ** 2) * (1 - side)
    # above this line the side mirrors the sky, below it the road
    line = 640 - (x - 900) * .075 + 9 * np.sin((x - 900) / 190)
    s = (s + .075 * side * (1 - slope(line - 13, line + 13)) * np.clip((y - 380) / 60, 0, 1) + .035 * side * np.exp(-((y - line + 16) / 9) ** 2)) * (1 - gap)
    d, s = (cv2.GaussianBlur(a.astype(np.float32), (0, 0), .7) for a in (d, s))
    # in the orange that Colour.paint() of the launcher undoes
    orange = np.dstack([.0936 * d + s, .193 * d + s, .72 * d + s]) * 255
    p = np.clip(body * 1.0, 0, 1)[..., None]
    # at the rim of the paint the photo mixes it with what is next to it
    im = im * (1 - p) + orange * p
    out, alpha, m = warp(im, whole, body)
    alpha = np.clip(alpha, 0, 1)
    bgra = np.dstack([np.clip(out, 0, 255), alpha * 255]).round().astype(np.uint8)
    bgra[alpha < .004] = 0
    cv2.imwrite(f'{work}/air_ev.png', bgra)
    # what is paint only in part is still painted whole, or orange stays along the edge; grey stays grey in Colour.paint()
    return bgra, np.clip((m - .04) / .30, 0, 1)


def gloss(m):
    """What each part mirrors, for car.frag: how far along the car, how much it looks up, how shiny."""
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    side = np.clip((x - 850) / 120, 0, 1)
    # metres along the side, from the camera; the nose lies before all of it
    u = (place(x[0], 0 * x[0] + 900)[0] / 2048 * VIEW[2] + VIEW[0] - 1004) / 1473
    s = (u * 4.106 - .661) / (.65 - u * .76)
    along = np.interp(np.arange(W), (183, 860), (.01, .225)).astype(np.float32)
    along = along * (1 - side) + ((s[None] + .86) / 4).astype(np.float32) * side
    up = lambda *p: np.interp(y, *zip(*p)).astype(np.float32)
    up = up((85, 255), (150, 250), (400, 205), (424, 238), (470, 215), (520, 195), (640, 150), (760, 108), (900, 60), (1080, 12)) * (1 - side) \
        + up((85, 255), (130, 235), (160, 178), (395, 158), (420, 178), (640, 112), (780, 62), (900, 22), (990, 0)) * side
    screen, windows = area(WINDSCREEN), np.maximum.reduce([area(QUARTER), area(DOOR), area(REAR)])
    shiny = 202 * area(OUTLINE) * (1 - np.maximum.reduce([area(BUMPER), area(ARCH), area(ARCH_REAR), area(UNDER)]))
    shiny = np.where(area(STRIP) > .5, 60, shiny)
    shiny = np.where(np.maximum(area(LAMP), area(LAMP_FAR)) > .5, 101, shiny)
    shiny = shiny * (1 - screen) + 252 * screen
    shiny = shiny * (1 - windows) + 215 * windows
    out = warp(np.repeat(along, H, 0)[:H] * 255 if along.shape[0] == 1 else along * 255, up, shiny.astype(np.float32))
    return cv2.resize(np.clip(np.dstack(out[::-1]), 0, 255), (512, 256), interpolation=cv2.INTER_AREA).round().astype(np.uint8)


def ellipse(im, centre, half):
    """The outer edge of the bright ring of a wheel near there."""
    light, q = cv2.GaussianBlur(im.mean(2), (0, 0), .8), []
    for a in np.radians(np.arange(0, 360, 3)):
        for k in np.arange(1.13, .85, -.004):
            x, y = centre[0] + half[0] * k * np.cos(a), centre[1] + half[1] * k * np.sin(a)
            if light[int(round(y)), int(round(x))] > 112:
                q.append((x, y))
                break
    return np.array(q, np.float32)


def fit(points):
    """The ellipse through them the way rims() draws it: centre, half width, half height, tilt."""
    (x, y), (a, b), t = cv2.fitEllipse(points)
    a, b = a / 2, b / 2
    t = (t + 90) % 180 - 90
    return x, y, a, b, np.radians(t)


def rim(im, points):
    """The front wheel seen straight on, sharp and turned by 10, 24 and 45 degrees while the shutter was open."""
    x0, y0, a, b, t = fit(points)
    n = 512
    y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2.16 - 1.08
    c, s = np.cos(t), np.sin(t)
    flat = cv2.remap(im, (x0 + x * a * c - y * b * s).astype(np.float32), (y0 + x * a * s + y * b * c).astype(np.float32), cv2.INTER_CUBIC).mean(2)
    far = np.hypot(x, y)
    # the first ones had white covers, the ones that were sold have silver ones
    flat = np.clip((flat - 26) / 190, 0, 1)
    flat = 13 + 158 * flat ** 1.1
    flat = np.where(far > 1, 16, flat)
    turn = lambda p, deg: cv2.warpAffine(p, cv2.getRotationMatrix2D((n / 2 - .5, n / 2 - .5), deg, 1), (n, n), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    cells = []
    for blur in (0, 10, 24, 45):
        steps = np.linspace(-blur / 2, blur / 2, 1 + blur * 2)
        cells.append(cv2.resize(np.mean([turn(flat.astype(np.float32), d) for d in steps], 0), (256, 256), interpolation=cv2.INTER_AREA))
    return cv2.merge([np.clip(np.hstack(cells), 0, 255).astype(np.uint8)] * 3)


if __name__ == '__main__':
    here, tex, work = sys.argv[1:4]
    bgra, m = build(here, work)
    paint.write('air_ev', bgra, m, tex)
    spot = lambda *p: [round(float(v) * k) for v, k in zip(place(*p), (1800 / 2048, 1119 / 1024))]
    crop = crop_of(here)
    front, back = (ellipse(crop, *w) for w in WHEELS)
    final = lambda q: np.stack(place(*q.T), 1).astype(np.float32) * (1800 / 2048, 1119 / 1024)
    cv2.imwrite(f'{tex}/rim_air_ev.png', rim(crop, front), [cv2.IMWRITE_PNG_COMPRESSION, 9])
    cv2.imwrite(f'{tex}/gloss_air_ev.png', gloss(m), [cv2.IMWRITE_PNG_COMPRESSION, 9])
    print('rims', [[round(float(v), 3) for v in fit(final(q).astype(np.float32))] for q in (front, back)], 'photo', fit(front), len(front), len(back))
    in_view = lambda x, y: [round(float(v), 1) for v in np.array(spot(x, y)) / 2 + VIEW[:2]]
    print('treads', in_view(935, 1150), in_view(1592, 885), 'base', WHEELBASE, 'radius', .254 * SIZE)
    corners = np.array([in_view(*q) for q in smooth(OUTLINE)])
    print('extent', corners.min(0), corners.max(0), 'tall / wide', np.divide(*np.ptp(corners, 0)[::-1]), 'in the photo', np.divide(*np.ptp(OUTLINE, 0)[::-1]))
    for y in (236, 286, 350, 392):
        near = corners[np.abs(corners[:, 1] - y) < 4]
        print('edge at', y, near[:, 0].min(), near[:, 0].max())
    print('strip', [spot(u, BAR_TOP[u] * .6 + BAR_LOW[u] * .4) for u in np.linspace(300, 815, 27).astype(int)])
    for n, p in dict(plate=((276, 745), (497, 773), (495, 885), (277, 846)), lamps=((790, 700), (770, 770), (222, 670)), daylights=((695, 925), (205, 835))).items():
        print(n, [spot(*q) for q in p])
