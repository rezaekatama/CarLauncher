"""Puts the noses of other cars on our picture of the Daihatsu Ayla 1.2 R Deluxe of 2017.

Body, glass and tyres of the Ayla and its twin, the Toyota Agya, are the same from 2017 to 2022. A nose comes from a photo
of a real car, mirrored where it looked the other way, turned to our camera as a whole by the points all these cars share, and cut
where the real panels end. Nothing in the nose is bent, or grille and badge come out crooked: our bonnet and wing give way
to it. That needs a photo taken from nearly the same side, height and distance as our picture. Its paint becomes the orange of our picture, so that the launcher can give it any colour.
"""
import subprocess
import sys
import cv2
import numpy as np
from scipy.interpolate import RBFInterpolator
from scipy.optimize import least_squares
from scipy.sparse import lil_matrix
from scipy.sparse.linalg import spsolve
import paint

# places are in the whole photo; the picture here is a piece of it that begins at [corner].
# match: (photo) -> (our picture): lamps, bonnet, the seams at the front wheel and the ends of the lip
AGYA_2017 = dict(
    corner=(0, 420), white=True, sticker=True, moulding=True,
    match=[((1005, 490), (1051, 395)), ((950, 480), (985, 383)), ((947, 632), (985, 508)), ((733, 722), (766, 574)), ((639, 672), (656, 535)), ((689, 607), (702, 478)), ((185, 580), (195, 456)), ((394, 603), (390, 467)), ((128, 675), (138, 538)), ((195, 455), (212, 366)), ((175, 520), (190, 415)), ((1062, 743), (1109, 607)), ((1019, 1002), (1046, 880)), ((21, 924), (18, 775))],
    far_lamp=[(194, 456), (161, 477), (133, 505), (111, 538), (103, 580), (106, 608), (114, 647), (128, 676), (147, 666), (166, 649), (172, 619), (181, 580), (177, 541), (177, 513), (186, 480)],
    lamp=[(639, 673), (658, 638), (689, 607), (733, 576), (800, 541), (867, 509), (922, 486), (954, 479), (989, 481), (1003, 487), (1006, 502), (983, 563), (947, 631), (911, 649), (833, 683), (778, 708), (747, 721), (731, 722), (686, 702)],
    nose=[(183, 578), (233, 591), (294, 604), (350, 609), (367, 606), (394, 602), (417, 606), (433, 615), (500, 614), (600, 611), (689, 604), (733, 576), (800, 541), (867, 509), (922, 486), (954, 479), (989, 481), (1003, 487), (1006, 502), (983, 563), (947, 631), (985, 657), (1025, 697), (1062, 743), (1047, 774), (1036, 802), (1028, 840), (1022, 902), (1019, 952), (1019, 1002), (986, 1036), (889, 1062), (800, 1061), (706, 1059), (622, 1046), (500, 1033), (356, 1016), (300, 1008), (222, 994), (150, 983), (94, 977), (44, 958), (25, 936), (21, 919), (33, 863), (53, 819), (67, 794), (75, 763), (72, 697), (71, 652), (92, 619), (106, 602), (103, 580), (111, 538), (133, 505), (161, 477), (194, 456), (186, 480), (177, 513), (177, 541), (181, 580)],
    other=[[(178, 578), (233, 591), (294, 604), (350, 609), (394, 602), (428, 616), (500, 616), (689, 606), (658, 638), (656, 647), (533, 653), (467, 657), (444, 669), (422, 691), (400, 701), (367, 699), (339, 691), (322, 669), (308, 652), (256, 638), (177, 607)]],
    hide=[[(351, 966), (386, 969), (386, 981), (351, 979)]],
    paint=[[(69, 791), (58, 841), (64, 869), (94, 902), (150, 924), (239, 936), (356, 955), (500, 972), (600, 980), (678, 982), (750, 977), (833, 961), (883, 938), (917, 883), (1028, 841), (1022, 902), (1019, 1002), (986, 1036), (889, 1062), (706, 1059), (500, 1033), (300, 1008), (150, 983), (44, 958), (21, 919), (33, 863)], [(71, 652), (92, 619), (106, 602), (114, 647), (128, 676), (147, 666), (169, 644), (177, 613), (250, 644), (311, 663), (311, 674), (183, 669), (161, 677), (139, 719), (125, 763), (118, 830), (106, 827), (89, 786), (75, 758), (72, 697)]],
    lip=[(69, 791), (58, 841), (64, 869), (94, 902), (150, 924), (239, 936), (356, 955), (500, 972), (600, 980), (678, 982), (750, 977), (833, 961), (883, 938), (917, 883), (1028, 841), (1022, 902), (1019, 1002), (986, 1036), (889, 1062), (706, 1059), (500, 1033), (300, 1008), (150, 983), (44, 958), (21, 919), (33, 863)],
    plate=[(232, 783), (496, 811), (499, 912), (236, 880)],
    emblem=((75, 60, 47, 35), (375, 652, 37, 33)),   # centre and radii: in its own picture, in the photo
)

AGYA_2020 = dict(
    corner=(0, 420), red=True, moulding=True,
    match=[((1062, 490), (1051, 395)), ((1003, 475), (985, 383)), ((1000, 633), (985, 508)), ((762, 729), (766, 574)), ((663, 683), (656, 535)), ((715, 605), (702, 478)), ((211, 590), (195, 456)), ((389, 602), (390, 467)), ((160, 688), (138, 538)), ((230, 489), (212, 366)), ((212, 550), (190, 415)), ((1125, 755), (1109, 607)), ((1051, 1053), (1044, 862))],
    far_lamp=[(230, 489), (200, 503), (175, 522), (152, 548), (140, 580), (138, 605), (146, 650), (154, 680), (160, 688), (178, 672), (196, 648), (196, 632), (200, 612), (208, 592), (212, 560), (213, 535), (219, 510)],
    lamp=[(663, 683), (679, 652), (715, 605), (768, 572), (840, 537), (907, 507), (973, 480), (1007, 473), (1040, 476), (1058, 483), (1062, 494), (1037, 552), (1000, 633), (973, 630), (907, 669), (818, 708), (762, 729), (726, 716)],
    nose=[(211, 589), (223, 599), (262, 607), (307, 612), (340, 615), (368, 609), (396, 605), (423, 609), (440, 620), (484, 623), (568, 621), (651, 615), (715, 608), (768, 572), (840, 537), (907, 507), (973, 480), (1007, 473), (1040, 476), (1058, 483), (1062, 494), (1037, 552), (1000, 633), (1040, 658), (1080, 695), (1110, 730), (1125, 755), (1110, 785), (1100, 815), (1090, 850), (1080, 890), (1072, 930), (1066, 975), (1062, 1015), (1058, 1049), (1046, 1055), (984, 1068), (907, 1081), (818, 1084), (715, 1091), (596, 1094), (501, 1081), (401, 1063), (301, 1039), (240, 1023), (201, 1001), (159, 973), (134, 973), (101, 958), (73, 941), (63, 927), (79, 902), (102, 869), (98, 836), (93, 802), (86, 758), (82, 688), (83, 664), (112, 641), (136, 626), (138, 605), (140, 580), (152, 548), (175, 522), (200, 503), (230, 489), (219, 510), (213, 535), (212, 560), (208, 592)],
    other=[[(207, 601), (307, 616), (368, 610), (396, 607), (429, 613), (484, 624), (715, 610), (679, 652), (596, 651), (484, 653), (454, 661), (429, 691), (396, 699), (362, 694), (343, 680), (334, 641), (223, 628), (201, 629)]],
    hide=[[(513, 961), (590, 961), (590, 984), (513, 982)], [(779, 998), (800, 998), (800, 1017), (779, 1017)]],
    paint=[[(201, 630), (223, 629), (334, 641), (343, 691), (296, 694), (207, 687), (173, 719), (154, 719), (156, 708), (83, 690), (84, 664), (112, 641), (136, 626), (139, 630), (148, 663), (157, 684), (193, 655)], [(158, 705), (173, 720), (150, 783), (136, 841), (128, 899), (133, 924), (151, 952), (148, 971), (101, 958), (73, 941), (63, 927), (79, 902), (102, 872), (109, 863), (123, 797), (143, 736)], [(154, 901), (173, 924), (207, 941), (262, 952), (373, 970), (512, 991), (601, 1005), (651, 1005), (729, 988), (748, 987), (718, 1013), (640, 1041), (634, 1061), (540, 1049), (401, 1027), (318, 1013), (223, 988), (187, 966), (168, 936)]],
    blank=[(262, 805), (512, 824), (512, 927), (262, 899)],
    plate=[(253, 798), (515, 819), (517, 931), (256, 904)],
    emblem=((61, 69, 36, 40), (385, 659, 39, 36)),
    rim=dict(corner=(1070, 860), centre=(1186.5, 1045), half=(91.75, 161.25), lean=33, hub=(-.027, -.008), best=120),
)

AYLA_2020 = dict(
    corner=(40, 420), silver=True,
    match=[((922, 470), (1051, 395)), ((880, 452), (985, 383)), ((858, 585), (985, 508)), ((675, 655), (766, 574)), ((584, 620), (656, 535)), ((625, 560), (702, 478)), ((200, 540), (195, 456)), ((366, 556), (390, 467)), ((155, 622), (138, 538)), ((202, 452), (212, 366)), ((963, 690), (1109, 607)), ((895, 923), (1044, 862)), ((75, 830), (50, 752))],
    far_lamp=[(197, 452), (164, 471), (143, 511), (134, 541), (137, 565), (151, 620), (170, 608), (182, 592), (189, 576), (197, 538), (198, 500), (208, 462)],
    lamp=[(584, 620), (602, 592), (626, 559), (689, 527), (770, 492), (840, 464), (883, 453), (913, 457), (923, 471), (899, 527), (859, 586), (797, 608), (670, 657), (629, 644)],
    nose=[(201, 540), (229, 550), (283, 560), (326, 565), (351, 559), (374, 558), (394, 562), (413, 568), (462, 568), (526, 565), (581, 561), (626, 558), (689, 527), (770, 492), (840, 464), (883, 453), (913, 457), (923, 471), (899, 527), (859, 586), (899, 619), (932, 652), (963, 691), (954, 711), (935, 749), (918, 798), (908, 852), (901, 900), (895, 926), (797, 937), (705, 940), (591, 937), (572, 926), (554, 921), (418, 912), (299, 904), (218, 894), (162, 882), (140, 869), (105, 856), (78, 843), (76, 830), (94, 803), (86, 727), (81, 657), (86, 628), (84, 604), (99, 585), (129, 566), (134, 541), (143, 511), (164, 471), (197, 452), (208, 462), (198, 500), (197, 538)],
    other=[[(151, 620), (189, 592), (201, 541), (418, 565), (626, 558), (584, 620), (670, 657), (626, 668), (602, 689), (567, 765), (521, 868), (521, 889), (535, 919), (175, 889), (178, 885), (214, 849), (163, 646)], [(640, 708), (772, 680), (786, 688), (808, 874), (783, 881), (752, 716), (651, 722)], [(86, 629), (138, 668), (136, 678), (80, 657)], [(129, 725), (144, 738), (146, 765), (140, 784), (126, 787), (115, 776), (110, 752), (116, 733)]],
    hide=[],
    plate=[(226, 699), (463, 719), (461, 820), (229, 799)],
    slats=([(198, 609), (252, 609), (198, 657)], [(535, 626), (470, 626), (535, 668)], [(200, 612), (250, 619), (251, 657), (201, 651)]),   # on the other side than in the mirrored photo: from, to, and what goes
    emblem=(None, (356, 596, 36, 31)),
    rim=dict(corner=(940, 710), centre=(1044, 867.4), half=(75.6, 130.8), lean=8.2, hub=(-.012, .005), best=90, contrast=1.7),
)

CARS = dict(agya_2017=AGYA_2017, agya_2020=AGYA_2020, ayla_2020=AYLA_2020)


# what the wheel and the edge of our picture leave no choice about: WHEEL. What stays where it is in our picture: windscreen, door, wing above the wheel
STILL = [(330, 300), (480, 296), (700, 303), (900, 310), (1140, 303), (1180, 380), (1220, 480), (1200, 530), (1240, 300), (1100, 870), (1140, 700)]
WHEEL = [(1109, 607), (1044, 862), (50, 752)]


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
    """From our picture to the photo and back: turned as a whole, nothing in it is bent."""

    def __init__(self, shape, match, corner):
        self.corner = corner
        photo, ours = (np.array([m[i] for m in match], float) for i in (0, 1))
        flat, _ = cv2.findHomography(photo, ours, 0)
        # the wheel cannot give way, the bonnet can
        weight = np.array([4. if o in WHEEL else 1. for _, o in match])[:, None]
        miss = lambda h: ((cv2.perspectiveTransform(photo[None], np.append(h, 1).reshape(3, 3))[0] - ours) * weight).ravel()
        flat = np.append(least_squares(miss, (flat / flat[2, 2]).ravel()[:8], x_scale=np.maximum(np.abs(flat).ravel()[:8], 1e-5), loss='soft_l1', f_scale=6).x, 1).reshape(3, 3)
        self.flat = flat
        self.moved = ours, cv2.perspectiveTransform(photo[None], flat)[0]
        print('off by', (self.moved[1] - ours).round().astype(int).tolist())
        y, x = np.mgrid[0:shape[0], 0:shape[1]].astype(np.float32)
        self.map = cv2.perspectiveTransform(np.dstack([x, y]).reshape(1, -1, 2), np.linalg.inv(flat)).reshape(*shape[:2], 2).astype(np.float32)

    def follow(self, *pictures):
        """Our bonnet and wing give way to the edges of the new nose, over so long a way that it does not show."""
        ours, new = self.moved
        bonnet = ours[:, 1] < 620
        ours, new = ours[bonnet], new[bonnet]
        still = np.float32(STILL)
        at, by = np.vstack([new, still]), np.vstack([ours - new, still * 0])
        shape = pictures[0].shape
        y, x = np.mgrid[0:shape[0] // 8 + 1, 0:shape[1] // 8 + 1] * 8.0
        d = RBFInterpolator(at, by, kernel='thin_plate_spline', smoothing=5)(np.c_[x.ravel(), y.ravel()]).reshape(*x.shape, 2).astype(np.float32)
        yy, xx = np.mgrid[0:shape[0], 0:shape[1]].astype(np.float32)
        d = cv2.remap(d, xx / 8, yy / 8, cv2.INTER_LINEAR)
        d *= np.clip((1230 - xx) / 60, 0, 1)[..., None] * np.clip((yy - 290) / 30, 0, 1)[..., None]
        d *= np.clip((700 - yy) / 80, 0, 1)[..., None]
        # not the tyre
        d *= 1 - cv2.GaussianBlur(cv2.ellipse(np.zeros(shape[:2], np.float32), (1195, 770), (130, 215), 0, 0, 360, 1, -1), (0, 0), 6)[..., None]
        return [cv2.remap(p, xx + d[..., 0], yy + d[..., 1], cv2.INTER_CUBIC if p.ndim == 3 else cv2.INTER_LINEAR) for p in pictures]

    def picture(self, im):
        return cv2.remap(im, self.map[..., 0] - self.corner[0], self.map[..., 1] - self.corner[1], cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)

    def area(self, p, soft=0.8):
        """The inside of an outline given in the photo."""
        big = cv2.fillPoly(np.zeros((1400, 1200), np.uint8), [np.round(np.array(p) * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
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
    crease = np.clip(even / np.maximum(near(even, m, 26), 1), .3, 1.02) ** 2.2

    # the bumper: as bright as that of the Ayla at the same place
    known = (cv2.erode((ayla > .97).astype(np.uint8), np.ones((9, 9), np.uint8)) == 1) & (np.arange(m.shape[0])[:, None] < 745)
    grille = cv2.fillPoly(np.zeros(m.shape, np.uint8), [np.int32([(150, 455), (700, 480), (770, 580), (690, 690), (980, 640), (985, 700), (950, 770), (60, 800), (40, 590), (120, 560)])], 1) == 1
    known &= ~grille
    flat = fill(bgr, ((m > 0) | grille) & ~known, known)
    flat = cv2.GaussianBlur(np.where(known[..., None], bgr, flat).astype(np.float32), (0, 0), 24)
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


def from_red(new, m):
    """Red paint to orange: what is white in it was mirrored, the rest is paint and stays as bright as it is."""
    b, g, r = (new[..., i] / 255 for i in range(3))
    s = np.clip((np.minimum(g, b) - 0.10 * r) / 0.9, 0, 1)
    d = np.clip(r - s, 0, 1) / 0.80
    d = np.minimum(d, 1.15) ** 1.15
    # a bright floor or lamp leaves nothing of the colour in the photo
    lost = np.clip((s - .06) / .16, 0, 1)
    d = d * (1 - lost) + np.maximum(d, .92) * lost
    s = np.minimum(s, .06 + .24 * s)
    # no dark line around what was mirrored
    beside = cv2.GaussianBlur(cv2.dilate(lost, np.ones((15, 15), np.uint8)), (0, 0), 2)
    d = d * (1 - beside) + cv2.morphologyEx(d, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (11, 11))) * beside
    return (np.dstack([d * .075, d * .275, d * .80]) + 0.85 * s[..., None]) * 255


def from_silver(light, m):
    d = np.clip(light / 172, 0, 1) ** 1.5
    s = np.clip((light - 165) / 90, 0, 1)
    d, s = (cv2.GaussianBlur(v.astype(np.float32), (0, 0), .8) for v in (d, s))
    return (np.dstack([d * .055, d * .285, d * .90]) * (1 - .15 * s[..., None]) + (.015 * d + .13 * s)[..., None]) * 255


def small_away(white, least):
    """Small lights in the grille and the fog lamps are not paint."""
    n, lab, stat, _ = cv2.connectedComponentsWithStats((white > .5).astype(np.uint8))
    for i in range(1, n):
        if stat[i, cv2.CC_STAT_AREA] < least:
            white[cv2.dilate((lab == i).astype(np.uint8), np.ones((7, 7), np.uint8)) == 1] = 0


def build(name, here, work):
    car = CARS[name]
    corner = np.array(car['corner'])
    im, m = paint.ayla(here)
    bgr, alpha = im[..., :3].astype(np.float32), im[..., 3].astype(np.float32) / 255
    bend = Bend(m.shape, car['match'], car['corner'])
    whole, was = np.dstack([bgr * alpha[..., None], alpha]), m
    photo = cv2.imread(f'{here}/{name}_nose.webp')
    hide = np.zeros(photo.shape[:2], np.uint8)
    for p in car['hide']:
        cv2.fillPoly(hide, [np.array(p) - corner], 1)
    photo = cv2.inpaint(photo, hide, 5, cv2.INPAINT_TELEA)
    if 'slats' in car:
        src, dst, gone = car['slats']
        size = (photo.shape[1], photo.shape[0])
        t = cv2.getAffineTransform(np.float32(src) - np.float32(corner), np.float32(dst) - np.float32(corner))
        moved = cv2.warpAffine(photo, t, size, flags=cv2.INTER_CUBIC)
        box = cv2.fillPoly(np.zeros(photo.shape[:2], np.float32), [np.int32([dst[0], dst[1], (dst[1][0], dst[2][1]), dst[2]]) - corner], 1)
        box = cv2.GaussianBlur(cv2.erode(box, np.ones((7, 7))), (0, 0), 2)[..., None]
        photo = photo * (1 - box) + np.minimum(photo, moved) * box
        photo = photo.astype(np.uint8)
        away = cv2.fillPoly(np.zeros(photo.shape[:2], np.uint8), [np.array(gone) - corner], 1)
        photo = cv2.inpaint(photo, away, 7, cv2.INPAINT_TELEA)
    photo = cv2.fastNlMeansDenoisingColored(photo, None, 5 if 'white' in car else 3, 9 if 'white' in car else 5, 5, 15)
    if 'blank' in car:
        cv2.fillPoly(photo, [np.array(car['blank']) - corner], (22, 21, 21), cv2.LINE_AA)
    new = bend.picture(photo).astype(np.float32)
    light = new @ np.array([0.11, 0.59, 0.30], np.float32)

    nose = bend.area(car['nose'])
    lamps = np.maximum(bend.area(car['lamp']), bend.area(car['far_lamp']))
    other = lamps
    for p in car['other']:
        other = np.maximum(other, bend.area(p))
    round_ = lambda n: cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (n, n))
    if 'white' in car:
        white = np.clip((cv2.GaussianBlur(light, (0, 0), 1.2) - 70) / 24, 0, 1)
        white = cv2.morphologyEx(white, cv2.MORPH_CLOSE, round_(9)) * (other < .5)
        small_away(white, 3500)
        sure = np.max([bend.area(p) for p in car['paint']], 0)
        white = np.maximum(white, sure) * (1 - other)
        paint_ = orange(light, white * (nose > .5), bend.area(car['lip']) * nose, bgr, m)
    elif 'red' in car:
        b, g, r = (cv2.GaussianBlur(new[..., i], (0, 0), .7) for i in range(3))
        white = np.clip((r - np.maximum(g, b) - 26) / 22, 0, 1) * (other < .5)
        small_away(white, 1500)
        # white mirrored in the paint
        white = cv2.morphologyEx(white, cv2.MORPH_CLOSE, round_(5))
        n, lab, stat, _ = cv2.connectedComponentsWithStats(((white < .5) & (nose > .5)).astype(np.uint8))
        for i in range(1, n):
            if stat[i, cv2.CC_STAT_AREA] < 1200 and np.median(light[lab == i]) > 110:
                white[cv2.dilate((lab == i).astype(np.uint8), np.ones((3, 3), np.uint8)) == 1] = 1
        white = np.max([white] + [bend.area(p) for p in car['paint']], 0) * (1 - other)
        soft = new.astype(np.float32)
        for _ in range(2):
            soft = cv2.bilateralFilter(soft, 7, 22, 3)
        down = np.clip((np.arange(m.shape[0]) - 560) / 320, 0, 1)[:, None, None]
        paint_ = from_red(soft, white) * (1.10 - .26 * down)
    else:
        white = np.clip((cv2.GaussianBlur(light, (0, 0), .8) - 84) / 26, 0, 1) * (other < .5)
        small_away(white, 2500)
        white *= 1 - other
        paint_ = from_silver(light, white)

    # black plastic, lamps and chrome: no rim of the old paint where they meet the new
    rest = np.where(cv2.dilate(white, np.ones((5, 5), np.uint8))[..., None] > .05, cv2.erode(new, np.ones((5, 5), np.uint8)), new)
    rest = rest * (1 - other[..., None]) + new * other[..., None]
    grey = (rest @ np.array([0.11, 0.59, 0.30], np.float32))[..., None]
    if 'white' in car:   # it stood in the shade
        rest = grey + (rest - grey) * 0.4
        rest = 255 * np.clip(rest / 255 * (1.12 + 0.22 * lamps[..., None]), 0, 1) ** (0.94 + 0.12 * lamps[..., None])
        rest = np.clip(rest * (1 + .35 * bend.area(car['far_lamp'])[..., None]), 0, 255)
    else:   # no trace of the paint in what is black
        tint = np.clip(1 - (rest[..., 2:] - rest[..., 1:2] - 30) / 25, 0, 1)   # the old paint seen in the lamps
        rest = grey + (rest - grey) * (.35 + .4 * lamps[..., None]) * tint
        if 'white' not in car:   # the black parts mirror a white sky
            black = np.clip((190 - grey) / 60, 0, 1) * (1 - lamps[..., None])
            rest = rest * (1 - black) + 255 * (rest / 255) ** 1.4 * black
    front = rest * (1 - white[..., None]) + paint_ * white[..., None]

    # the emblem as it is, not mirrored
    size = (m.shape[1], m.shape[0])
    own, (px, py, prx, pry) = car['emblem']
    c, r, d = bend.place(px, py), bend.place(px + prx, py), bend.place(px, py + pry)
    if own:
        e = cv2.imread(f'{here}/{name}_emblem.webp')
        ex, ey, erx, ery = own
        t = cv2.getAffineTransform(np.float32([(ex, ey), (ex + erx, ey), (ex, ey + ery)]), np.float32([c, r, d]))
    else:
        e, (ex, ey, erx, ery) = photo, (px - car['corner'][0], py - car['corner'][1], prx, pry)
        t = cv2.getAffineTransform(np.float32([(ex, ey), (ex - erx, ey), (ex, ey + ery)]), np.float32([c, r, d]))
    if 'red' in car:
        e = np.clip(cv2.merge([cv2.cvtColor(e, cv2.COLOR_BGR2GRAY)] * 3) * 1.2, 0, 255).astype(np.uint8)
    disc = cv2.ellipse(np.zeros(e.shape[:2], np.uint8), (ex, ey), (erx - 1, ery - 1), 0, 0, 360, 255, -1, cv2.LINE_AA)
    disc = cv2.GaussianBlur(cv2.warpAffine(disc, t, size).astype(np.float32) / 255, (0, 0), .8)[..., None]
    front = front * (1 - disc) + cv2.warpAffine(e, t, size, flags=cv2.INTER_AREA).astype(np.float32) * disc

    # away with the nose of the Ayla, up to its bonnet, lamps, seams and wheel; the dark under the car stays
    old = cv2.fillPoly(np.zeros(m.shape, np.float32), [np.int32([(0, 380), (150, 395), (190, 455), (300, 474), (390, 474), (545, 490), (700, 484), (985, 388), (1048, 400), (985, 512), (1100, 612), (1050, 751),
                                                                 (1046, 880), (900, 884), (600, 880), (370, 846), (180, 818), (0, 818)])], 1)
    whole, m, old = bend.follow(whole, was.astype(np.float32), old)
    alpha, old = np.clip(whole[..., 3], 0, 1), old > .5
    bgr = np.clip(whole[..., :3] / np.maximum(alpha, 1e-3)[..., None], 0, 255)
    m = np.clip(m, 0, 1)
    along, down_ = np.arange(m.shape[1]), np.arange(m.shape[0])[:, None]
    # the dark under the car: nothing at the far end of the lip, more towards the wheel
    there = (nose > .5).any(0)
    low = np.where(there, m.shape[0] - 1 - (nose > .5)[::-1].argmax(0), 0)
    low = np.interp(along, along[there], low[there])
    edge = cv2.GaussianBlur((low + 46 * np.clip((along - 330) / 420, 0, 1)).astype(np.float32).reshape(1, -1), (0, 0), 6)[0]
    alpha = np.where((along < 1000) & (down_ > 700) & (nose < .5), np.minimum(alpha, np.clip((edge - down_) / 3 + 1, 0, 1)), alpha)
    below = np.cumsum(nose > .5, 0) > 0
    left = (along < 200) & (nose < .98) & ~below & (down_ > 380)
    alpha = np.where((old & ~below & (along < 200)) | left, alpha * 0, alpha)
    print('begins at', int(along[there].min()))
    dark = cv2.GaussianBlur((old & below).astype(np.float32), (0, 0), 1.5)[..., None]
    bgr = bgr * (1 - dark) + np.float32([12, 11, 11]) * dark
    m = m * (1 - dark[..., 0])
    keep = alpha
    a = keep * (1 - nose) + nose
    out = (bgr * (keep * (1 - nose))[..., None] + front * nose[..., None]) / np.maximum(a, 1e-3)[..., None]
    m = m * (1 - nose) + white * nose
    alpha = a

    moulding, sticker = (render(s, work).astype(np.float32) * (what in car) for s, what in zip(drawn(), ('moulding', 'sticker')))
    la = moulding[..., 3:] / 255 * m[..., None]
    out = out * (1 - la) + moulding[..., :3] * la
    la = sticker[..., 3:] / 255
    out = out * (1 - la) + sticker[..., :3] * la
    m = m * (1 - la[..., 0] ** 4)
    red = np.clip((sticker[..., 2] - sticker[..., 0]) / 60, 0, 1) * la[..., 0]
    res = np.dstack([np.clip(out, 0, 255), alpha * 255]).round().astype(np.uint8)
    print('plate', [round(v * k) for p in car['plate'] for v, k in zip(bend.place(*p), (1800 / 2048, 1119 / 1024))])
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


def rim(name, here):
    """The wheel seen straight on, sharp and turned by 10, 24 and 45 degrees while the shutter was open."""
    r = CARS[name]['rim']
    im = cv2.imread(f'{here}/{name}_wheel.webp').astype(np.float32).mean(2)
    (cx, cy), (a, b), lean, hub = (np.subtract(r['centre'], r['corner'])), r['half'], r['lean'], r['hub']
    n = 512
    y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2.16 - 1.08
    x = -x   # the photo is mirrored
    far = np.hypot(x, y)
    # an ellipse with these half sizes, its top moved sideways by [lean]; the hub lies deeper than the ring
    k = np.sqrt(a * a - lean * lean)
    deep = np.clip(1 - far, 0, 1)
    x, y = x - hub[0] * deep, y + hub[1] * deep
    flat = cv2.remap(im, (cx + k * x - lean * y).astype(np.float32), (cy + b * y).astype(np.float32), cv2.INTER_CUBIC)
    turn = lambda p, deg: cv2.warpAffine(p, cv2.getRotationMatrix2D((n / 2 - .5, n / 2 - .5), deg, 1), (n, n), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    # it looks the same after every quarter turn: the quarter around [best] shows no brake, nor a shadow
    v, u = np.mgrid[0:n, 0:n] - (n / 2 - .5)
    off = np.abs((np.degrees(np.arctan2(-v, u)) - r['best'] + 180) % 360 - 180)
    w = np.clip((47 - off) / 4, 0, 1).astype(np.float32)
    cap = np.clip((.125 - far) / .02, 0, 1)
    middle = flat
    flat = sum(turn(flat * w, 90 * i) for i in range(4)) / np.maximum(sum(turn(w, 90 * i) for i in range(4)), 1e-3)
    flat = flat * (1 - cap) + middle * cap
    lo, hi = np.percentile(flat[far < .95], (12, 97))
    flat = np.clip((flat - lo) / (hi - lo), 0, 1.05)
    flat = 14 + 196 * (flat ** r.get('contrast', 1.15))
    ring = np.exp(-((far - .985) / .018) ** 2)
    flat = np.where(far > 1.0, 20 + 190 * ring, np.maximum(flat, 205 * ring))
    cells = []
    for blur in (0, 10, 24, 45):
        steps = np.linspace(-blur / 2, blur / 2, 1 + blur * 2)
        cells.append(cv2.resize(np.mean([turn(flat.astype(np.float32), s) for s in steps], 0), (256, 256), interpolation=cv2.INTER_AREA))
    return cv2.merge([np.clip(np.hstack(cells), 0, 255).astype(np.uint8)] * 3)


if __name__ == '__main__':
    here, tex, work = sys.argv[1:4]
    for name in sys.argv[4:] or CARS:
        im, m, red, g = build(name, here, work)
        paint.write(name, im, m, tex, red)
        cv2.imwrite(f'{tex}/gloss_{name}.png', g, [cv2.IMWRITE_PNG_COMPRESSION, 9])
        if 'rim' in CARS[name]:
            cv2.imwrite(f'{tex}/rim_{name}.png', rim(name, here), [cv2.IMWRITE_PNG_COMPRESSION, 9])
