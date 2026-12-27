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
# emblem: centre, half its width and height, and how far the line across the car falls to the right; in its own picture, in the photo.
# match: (photo) -> (our picture): lamps, bonnet, the seams at the front wheel and the ends of the lip
AGYA_2017 = dict(
    seam=[(947, 632), (985, 657), (1025, 697), (1062, 743)],
    corner=(0, 420), white=True, sticker=True, moulding=True,
    match=[((1005, 490), (1051, 395)), ((950, 480), (985, 383)), ((947, 632), (985, 508)), ((733, 722), (766, 574)), ((639, 672), (656, 535)), ((689, 607), (702, 478)), ((185, 580), (195, 456)), ((394, 603), (390, 467)), ((128, 675), (138, 538)), ((195, 455), (212, 366)), ((175, 520), (190, 415)), ((1062, 743), (1109, 607)), ((1019, 1002), (1046, 880)), ((21, 924), (18, 775))],
    far_lamp=[(194, 456), (161, 477), (133, 505), (111, 538), (103, 580), (106, 608), (114, 647), (128, 676), (147, 666), (166, 649), (172, 619), (181, 580), (177, 541), (177, 513), (186, 480)],
    lamp=[(639, 673), (658, 638), (689, 607), (733, 576), (800, 541), (867, 509), (922, 486), (954, 479), (989, 481), (1003, 487), (1006, 502), (983, 563), (947, 631), (911, 649), (833, 683), (778, 708), (747, 721), (731, 722), (686, 702)],
    nose=[(183, 578), (233, 591), (294, 604), (350, 609), (367, 606), (394, 602), (417, 606), (433, 615), (500, 614), (600, 611), (689, 604), (733, 576), (800, 541), (867, 509), (922, 486), (954, 479), (989, 481), (1003, 487), (1006, 502), (983, 563), (947, 631), (985, 657), (1025, 697), (1062, 743), (1047, 774), (1036, 802), (1028, 840), (1022, 902), (1019, 952), (1019, 1002), (986, 1036), (889, 1062), (800, 1061), (706, 1059), (622, 1046), (500, 1033), (356, 1016), (300, 1008), (222, 994), (150, 983), (94, 977), (44, 958), (25, 936), (21, 919), (33, 863), (53, 819), (67, 794), (75, 763), (72, 697), (71, 652), (92, 619), (106, 602), (103, 580), (111, 538), (133, 505), (161, 477), (194, 456), (186, 480), (177, 513), (177, 541), (181, 580)],
    other=[[(178, 578), (233, 591), (294, 604), (350, 609), (394, 602), (428, 616), (500, 616), (689, 606), (658, 638), (656, 647), (533, 653), (467, 657), (444, 669), (422, 691), (400, 701), (367, 699), (339, 691), (322, 669), (308, 652), (256, 638), (177, 607)]],
    hide=[[(351, 966), (386, 969), (386, 981), (351, 979)]],
    paint=[[(69, 791), (58, 841), (64, 869), (94, 902), (150, 924), (239, 936), (356, 955), (500, 972), (600, 980), (678, 982), (750, 977), (833, 961), (883, 938), (917, 883), (1028, 841), (1022, 902), (1019, 1002), (986, 1036), (889, 1062), (706, 1059), (500, 1033), (300, 1008), (150, 983), (44, 958), (21, 919), (33, 863)], [(71, 652), (92, 619), (106, 602), (114, 647), (128, 676), (147, 666), (169, 644), (177, 613), (250, 644), (311, 663), (311, 674), (183, 669), (161, 677), (139, 719), (125, 763), (118, 830), (106, 827), (89, 786), (75, 758), (72, 697)]],
    plate=[(232, 783), (496, 811), (499, 912), (236, 880)],
    emblem=((78, 60.5, 41.5, 32, .06), (375, 654, 38.5, 31.5, .09)),
    rim=dict(corner=(1060, 765), centre=(1141.8, 920.5), half=(74.2, 145.5), lean=9.5, hub=(-.043, -.024), best=90, white=78, contrast=1.05),
)

AGYA_2020 = dict(
    seam=[(1000, 633), (1040, 658), (1080, 695), (1110, 730), (1125, 755)],
    even=[(784, 916), (840, 913), (907, 958), (965, 974), (973, 1002), (951, 1041), (818, 1041), (802, 1008)],   # lamps of the showroom in the paint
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
    emblem=((78, 60.5, 41.5, 32, .06), (386, 659, 41, 37, .085)),
    rim=dict(corner=(1070, 860), centre=(1186.5, 1045), half=(91.75, 161.25), lean=33, hub=(-.027, -.008), best=120),
)

AYLA_2020 = dict(
    seam=[(859, 586), (899, 619), (932, 652), (963, 691)],
    corner=(40, 420), silver=True,
    match=[((922, 470), (1051, 395)), ((880, 452), (985, 383)), ((858, 585), (985, 508)), ((675, 655), (766, 574)), ((584, 620), (656, 535)), ((625, 560), (702, 478)), ((200, 540), (195, 456)), ((366, 556), (390, 467)), ((155, 622), (138, 538)), ((202, 452), (212, 366)), ((963, 690), (1109, 607)), ((895, 923), (1044, 862)), ((75, 830), (50, 752))],
    far_lamp=[(197, 452), (164, 471), (143, 511), (134, 541), (137, 565), (151, 620), (170, 608), (182, 592), (189, 576), (197, 538), (198, 500), (208, 462)],
    lamp=[(584, 620), (602, 592), (626, 559), (689, 527), (770, 492), (840, 464), (883, 453), (913, 457), (923, 471), (899, 527), (859, 586), (797, 608), (670, 657), (629, 644)],
    nose=[(201, 540), (229, 550), (283, 560), (326, 565), (351, 559), (374, 558), (394, 562), (413, 568), (462, 568), (526, 565), (581, 561), (626, 558), (689, 527), (770, 492), (840, 464), (883, 453), (913, 457), (923, 471), (899, 527), (859, 586), (899, 619), (932, 652), (963, 691), (954, 711), (935, 749), (918, 798), (908, 852), (901, 900), (895, 926), (797, 937), (705, 940), (591, 937), (572, 926), (554, 921), (418, 912), (299, 904), (218, 894), (162, 882), (140, 869), (105, 856), (78, 843), (76, 830), (94, 803), (86, 727), (81, 657), (86, 628), (84, 604), (99, 585), (129, 566), (134, 541), (143, 511), (164, 471), (197, 452), (208, 462), (198, 500), (197, 538)],
    other=[[(151, 620), (189, 592), (201, 541), (418, 565), (626, 558), (584, 620), (670, 657), (626, 668), (602, 689), (567, 765), (521, 868), (521, 889), (535, 919), (175, 889), (178, 885), (214, 849), (163, 646)], [(640, 708), (772, 680), (786, 688), (808, 874), (783, 881), (752, 716), (651, 722)], [(86, 629), (138, 668), (136, 678), (80, 657)], [(129, 725), (144, 738), (146, 765), (140, 784), (126, 787), (115, 776), (110, 752), (116, 733)]],
    hide=[],
    plate=[(226, 699), (463, 719), (461, 820), (229, 799)],
    away=[(196, 608), (252, 616), (253, 661), (199, 654)],   # the slots, on the wrong side in the mirrored photo
    slots=([(607, 697), (616, 698), (581, 739), (571, 738)], 16.2,   # the first of five and the next, in a photo of one that faces our way
           [(447, 656), (728, 682), (285, 745), (582, 765)], [(356, 597), (584, 620), (226, 699), (463, 719)]),
    emblem=(None, (356, 597, 34.5, 30, .084)),
    rim=dict(corner=(940, 710), centre=(1044, 867.4), half=(75.6, 130.8), lean=8.2, hub=(-.012, .005), best=90, contrast=1.7),
)

# the mirror both cars have since 2020: it comes to a point, black below, with a thin indicator
MIRROR = dict(
    corner=(1295, 285),
    cap=[(1351, 396), (1345, 384), (1341, 370), (1340, 350), (1343, 340), (1349, 329), (1358, 317), (1371, 306), (1383, 300.5), (1392, 299), (1420, 299), (1455, 301), (1485, 306), (1510, 312), (1530, 319), (1544, 327),
         (1553, 333.5), (1561, 341.5), (1561.5, 346), (1556, 360), (1549, 374), (1545, 382), (1500, 387), (1450, 392), (1400, 396)],
    under=[(1311, 396), (1351, 394), (1400, 393), (1450, 389), (1500, 384), (1544, 381), (1542, 391), (1538, 399), (1532, 405), (1520, 410), (1480, 416), (1440, 421), (1400, 427), (1376, 431), (1357, 437), (1354, 441), (1340, 447), (1322, 451.5), (1318, 451)],
    signal=[(1443, 396), (1455, 392), (1540, 383), (1539, 389), (1530, 393), (1480, 399), (1453, 402)],
    match=[((1311, 397), (1327.5, 321)), ((1561, 345), (1555, 276)), ((1351, 298), (1363, 241))],
    was=[(1364, 240), (1385, 234), (1500, 234), (1530, 244), (1542, 272), (1542, 296), (1536, 318), (1524, 334), (1490, 338), (1400, 338), (1364, 326)],
)

CARS = dict(agya_2017=AGYA_2017, agya_2020=AGYA_2020, ayla_2020=AYLA_2020)


# what the wheel and the edge of our picture leave no choice about: WHEEL. What stays where it is in our picture: windscreen, door, wing above the wheel
STILL = [(330, 300), (480, 296), (700, 303), (900, 310), (1140, 303), (1180, 380), (1220, 480), (1200, 530), (1240, 300), (1100, 870), (1140, 700)]
SEAM = [985, 1040, 1109], [508, 548, 607]   # between nose and wing
OLD = [(0, 380), (150, 395), (190, 455), (300, 474), (390, 474), (545, 490), (700, 484), (985, 388), (1048, 400), (985, 512), (1112, 612), (1050, 751), (1046, 900), (0, 900)]
EMBLEM = (386.5, 514, 41.5, 30, .076)   # of the Ayla in our picture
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


def slots(photo, corner, first, step, a, b):
    """The five slots beside the badge."""
    turn = cv2.getPerspectiveTransform(np.float32(a), np.float32(b) - np.float32(corner))
    k = 8
    x, y = 420 - corner[0], 580 - corner[1]
    part = cv2.resize(photo[y:y + 100, x:x + 180], None, fx=k, fy=k, interpolation=cv2.INTER_CUBIC)
    for i in range(5):
        p = cv2.perspectiveTransform((np.float32(first) + np.float32([step * i, 0]))[None], turn)[0]
        p = np.round((p - (x, y)) * k).astype(np.int32)
        cv2.polylines(part, [p + (9, 5)], True, (112, 108, 106), 8, cv2.LINE_AA)
        cv2.fillPoly(part, [p], (9, 8, 8), cv2.LINE_AA)
        cv2.polylines(part, [p], True, (9, 8, 8), 5, cv2.LINE_AA)
    out = photo.copy()
    out[y:y + 100, x:x + 180] = cv2.resize(part, (180, 100), interpolation=cv2.INTER_AREA)
    return out


def orange(light, m, bgr, ayla, depth, low, high):
    """The paint of our picture, carried on from the wing over the new nose, with the shapes and edges of the one in the photo.

    [light]: how bright the paint is in the photo. [depth]: how much of that counts, at least [low] and at most [high]."""
    near = lambda v, w, s: cv2.GaussianBlur(v * w, (0, 0), s) / np.maximum(cv2.GaussianBlur(w, (0, 0), s), 1e-3)
    known = cv2.erode((ayla > .97).astype(np.uint8), np.ones((9, 9), np.uint8)) == 1
    old = cv2.fillPoly(np.zeros(m.shape, np.uint8), [np.int32(OLD)], 1) == 1
    known &= ~old
    y, x = np.mgrid[0:m.shape[0], 0:m.shape[1]].astype(np.float32)
    # as deep as the bumper that was there and the doors: every other colour is worked out from how bright this one is
    tone = np.median(bgr[(ayla > .97) & (x > 985) & (x < 1090) & (y > 570) & (y < 740)], 0) * np.float32([1, 1.08, 1.03])
    # it turns from the sky to the road, and at its far side away from us
    v = np.clip((y - 440) / 440, 0, 1)
    fall = np.interp(v, [0, .2, .5, .8, 1], [1.26, 1.14, .99, .90, .74])
    side = np.interp(x, [0, 90, 220, 700, 900, 1010, 1100], [.80, .93, 1.02, 1.04, 1.0, .95, .90])
    flat = tone * (fall * side)[..., None]
    even = np.where(m > .5, light, near(light, m, 10)).astype(np.float32)
    shape = np.clip((even / np.maximum(near(even, m, 60), 1)) ** depth, low, high)[..., None]
    # what is turned to the sky mirrors it: lighter, not only brighter
    lift = np.clip(shape - 1, 0, 1)
    out = flat * np.minimum(shape, 1 + (shape - 1) * .5)
    out = out + (np.float32([150, 190, 255]) - out) * np.clip(lift * .75, 0, .6)
    # the sky in the paint under the lamps, down to the line where the road begins, as in the wing
    line = np.interp(x[0], [0, 120, 230, 420, 600, 700, 780, 985, 1109], [560, 575, 560, 552, 575, 628, 632, 556, 566]).astype(np.float32)
    line = cv2.GaussianBlur(line.reshape(1, -1), (0, 0), 16)[0]
    sky = 1 / (1 + np.exp(np.clip((y - line) / 5, -30, 30)))
    sky = sky * np.clip(1.1 - (line - y) / 260, .4, 1) * np.interp(x, [0, 150, 500, 800, 1109], [.45, .75, .8, 1, .9])
    # and once more on the edge of the lip, soft
    low_ = np.exp(-((y - np.interp(x[0], [0, 100, 450, 900, 1050], [715, 745, 815, 822, 775])) / 16) ** 2) * .32
    out = out + (np.float32([150, 185, 250]) - out) * (.17 * np.maximum(sky, low_))[..., None]
    # where it meets the wing it has its colour
    seam = np.clip(1 - np.abs(np.interp(y, SEAM[1], SEAM[0]) - x) / 70, 0, 1) * (y > 495) * (y < 640)
    wing = fill(bgr, (m > 0) & ~known, known)
    w = cv2.GaussianBlur((seam ** 1.5).astype(np.float32), (0, 0), 6)[..., None]
    return np.clip(out * (1 - w) + wing * np.clip(shape, .85, 1.05) * w, 0, 255).astype(np.float32)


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
    if 'away' in car:
        away = cv2.fillPoly(np.zeros(photo.shape[:2], np.uint8), [np.array(car['away']) - corner], 1)
        photo = cv2.inpaint(photo, away, 7, cv2.INPAINT_TELEA)
    photo = cv2.fastNlMeansDenoisingColored(photo, None, 5 if 'white' in car else 3, 9 if 'white' in car else 5, 5, 15)
    if 'blank' in car:
        cv2.fillPoly(photo, [np.array(car['blank']) - corner], (22, 21, 21), cv2.LINE_AA)
    if 'slots' in car:
        photo = slots(photo, corner, *car['slots'])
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
        smooth = light.astype(np.float32)
        for _ in range(4):   # patches of sun and shade go
            smooth = cv2.bilateralFilter(smooth, 9, 16, 5)
        paint_ = orange(smooth, white * (nose > .5), bgr, m, 1.0, .68, 1.12)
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
        b, g, r = (new[..., i] for i in range(3))
        shine = np.clip(np.minimum(g, b) - .30 * r, 0, 255)
        bright = (r + .35 * np.minimum(shine, 90)).astype(np.float32)
        # no dark line around what is mirrored
        bright = cv2.morphologyEx(bright, cv2.MORPH_CLOSE, round_(9))
        for _ in range(2):
            bright = cv2.bilateralFilter(bright, 9, 24, 4)
        bright = cv2.GaussianBlur(bright, (0, 0), 1.2)
        even = cv2.GaussianBlur(bend.area(car['even']), (0, 0), 5) * white
        around = white * (1 - np.clip(bend.area(car['even']) * 1.5, 0, 1))
        calm = cv2.GaussianBlur(bright * around, (0, 0), 22) / np.maximum(cv2.GaussianBlur(around.astype(np.float32), (0, 0), 22), 1e-3)
        bright = bright * (1 - even) + calm * even
        paint_ = orange(bright, white * (nose > .5), bgr, m, 1.5, .50, 1.35)
    else:
        white = np.clip((cv2.GaussianBlur(light, (0, 0), .8) - 84) / 26, 0, 1) * (other < .5)
        small_away(white, 2500)
        white *= 1 - other
        smooth = cv2.bilateralFilter(light.astype(np.float32), 7, 18, 4)
        paint_ = orange(smooth, white * (nose > .5), bgr, m, .75, .62, 1.30)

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

    # the emblem as it is, not mirrored: across and down as the car stands, not as the picture does
    own, (px, py, w, h, fall) = car['emblem']
    c, r, d = bend.place(px, py), bend.place(px + w, py + fall * w), bend.place(px, py + h)
    e, (ex, ey, ew, eh, efall) = (cv2.imread(f'{here}/agya_2017_emblem.webp'), own) if own else (im[..., :3], EMBLEM)
    t = cv2.getAffineTransform(np.float32([(ex, ey), (ex + ew, ey + efall * ew), (ex, ey + eh)]), np.float32([c, r, d]))
    turn = np.linspace(0, 2 * np.pi, 90)[:, None]
    ring = np.array([ex, ey]) + np.cos(turn) * np.array([ew, efall * ew]) + np.sin(turn) * np.array([0, eh])
    disc = cv2.fillPoly(np.zeros(e.shape[:2], np.uint8), [np.round(ring * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
    size = (m.shape[1], m.shape[0])
    disc = cv2.GaussianBlur(cv2.warpAffine(disc, t, size).astype(np.float32) / 255, (0, 0), .7)[..., None]
    e = cv2.warpAffine(e, t, size, flags=cv2.INTER_CUBIC).astype(np.float32)
    e = np.repeat((e @ np.array([0.11, 0.59, 0.30], np.float32))[..., None], 3, 2)
    front = front * (1 - disc) + e * disc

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
    # what is half paint and half black takes the new colour too
    m = m * (1 - nose) + np.clip(white * 3, 0, 1) * (1 - np.clip(lamps * 1.5 - .5, 0, 1)) * nose
    alpha = a

    # one clean gap between nose and wing
    line = np.array([bend.place(*p) for p in car['seam']])
    u = np.linspace(0, 1, 60)
    line = np.c_[[np.interp(u, np.linspace(0, 1, len(line)), line[:, i]) for i in (0, 1)]].T
    line = cv2.GaussianBlur(line.astype(np.float32), (1, 0), 4, borderType=cv2.BORDER_REPLICATE) * .8 + line * .2
    at = [np.round(line * 16).astype(np.int32)]
    band = cv2.polylines(np.zeros(m.shape, np.uint8), at, False, 1, 17, cv2.LINE_8, 4) * (m > .5).astype(np.uint8) * (lamps < .1).astype(np.uint8)
    out = np.clip(out, 0, 255)
    soft = cv2.inpaint(out.astype(np.uint8), band, 9, cv2.INPAINT_TELEA).astype(np.float32)
    w = cv2.GaussianBlur(band.astype(np.float32), (0, 0), 1.5)[..., None]
    out = out * (1 - w) + cv2.GaussianBlur(soft, (0, 0), 3) * w
    m = np.maximum(m, band)
    gap = cv2.GaussianBlur(cv2.polylines(np.zeros(m.shape, np.float32), at, False, 1, 2, cv2.LINE_AA, 4), (0, 0), .8)[..., None] * m[..., None]
    out = out * (1 - .72 * np.clip(gap * 1.4, 0, 1))

    side = None
    moulding, sticker = (render(s, work).astype(np.float32) * (what in car) for s, what in zip(drawn(), ('moulding', 'sticker')))
    la = moulding[..., 3:] / 255 * m[..., None]
    out = out * (1 - la) + moulding[..., :3] * la
    la = sticker[..., 3:] / 255
    out = out * (1 - la) + sticker[..., :3] * la
    m = m * (1 - la[..., 0] ** 4)
    if name.endswith('2020'):
        out, m, side = mirror(here, out, m)
    red = np.clip((sticker[..., 2] - sticker[..., 0]) / 60, 0, 1) * la[..., 0]
    res = np.dstack([np.clip(out, 0, 255), alpha * 255]).round().astype(np.uint8)
    print('plate', [round(v * k) for p in car['plate'] for v, k in zip(bend.place(*p), (1800 / 2048, 1119 / 1024))])
    return res, m, red, gloss(here, nose * (1 - lamps), m, side)


def mirror(here, bgr, m):
    """The pointed mirror in place of the round one: (picture, paint, what the gloss picture gets there and where)."""
    y, x = np.mgrid[0:m.shape[0], 0:m.shape[1]].astype(np.float32)
    # what was behind the old one: window, sill and door go on as they do beside it
    back = 1546 + 38 - np.abs((1546 - x) % 76 - 38)
    sill = 304 - .285 * (x - 1537)   # where the window ends
    down = np.where(y < sill - 5, y, y - .263 * (back - x))
    behind = cv2.remap(bgr.astype(np.float32), back, down.astype(np.float32), cv2.INTER_LINEAR)
    paint_ = cv2.remap(m.astype(np.float32), back, down.astype(np.float32), cv2.INTER_LINEAR)
    shape = lambda p, s=.8: cv2.GaussianBlur(cv2.fillPoly(np.zeros(m.shape, np.float32), [np.round(np.array(p) * 16).astype(np.int32)], 1, cv2.LINE_8, 4), (0, 0), s)
    old = shape(MIRROR['was'], 1.2)
    bgr = bgr * (1 - old[..., None]) + behind * old[..., None]
    m = m * (1 - old) + paint_ * old
    # the new one
    a, b = (np.float32([p[i] for p in MIRROR['match']]) for i in (0, 1))
    t = cv2.getAffineTransform(a - np.float32(MIRROR['corner']), b)
    at = lambda p: (np.array(p, np.float32) - MIRROR['corner']) @ t[:, :2].T + t[:, 2]
    new = cv2.warpAffine(cv2.imread(f'{here}/agya_2020_mirror.webp'), t, (m.shape[1], m.shape[0]), flags=cv2.INTER_AREA, borderMode=cv2.BORDER_REPLICATE).astype(np.float32)
    cap, under, signal = (shape(at(MIRROR[k])) for k in ('cap', 'under', 'signal'))
    grey = new @ np.array([.11, .59, .30], np.float32)
    dark = np.repeat((255 * (grey / 255) ** 1.15)[..., None], 3, 2)
    lit = np.repeat(np.clip(grey * 1.7 + 25, 0, 235)[..., None], 3, 2)
    dark = dark * (1 - signal[..., None]) + lit * signal[..., None]
    red, white = new[..., 2], np.minimum(new[..., 0], new[..., 1])
    deep = np.clip((red - 160) / 65, 0, 1)[..., None]
    top, low = at([(1392, 299)])[0][1], at([(1351, 396)])[0][1]
    sky = np.clip(1 - (y - top) / (low - top) / .62, 0, 1)[..., None]
    colour = np.float32([4, 42, 165]) * (1 - deep) + np.float32([14, 86, 226]) * deep
    colour = colour + (np.float32([150, 185, 250]) - colour) * (.8 * sky ** 1.3)
    colour = colour + (np.float32([215, 230, 255]) - colour) * np.clip((white - 60) / 130, 0, .85)[..., None]
    for part, what, is_paint in ((under, dark, 0), (cap, colour, 1)):
        bgr = bgr * (1 - part[..., None]) + what * part[..., None]
        m = m * (1 - part) + is_paint * part
    g = cv2.resize(cv2.imread(f'{here}/../../app/src/main/assets/tex/gloss.png')[..., 0], (m.shape[1], m.shape[0])).astype(np.float32)
    shine = np.where(y < sill, g[262, 1562], 0) * (1 - np.maximum(under, cap))
    where = cv2.dilate(np.maximum(np.maximum(cap, under), old), np.ones((9, 9), np.uint8))
    return bgr, m, (np.where(m > .5, g[330, 1562], shine), where * (x > 1352))


def gloss(here, gone, m, side_mirror=None):
    """What the car mirrors, for the new nose: painted where the grille of the Ayla was, dull where the new one is."""
    g = cv2.imread(f'{here}/../../app/src/main/assets/tex/gloss.png')
    h = lambda a: cv2.resize(a.astype(np.float32), (g.shape[1], g.shape[0]), interpolation=cv2.INTER_AREA)
    new, paint_ = h(gone), h(m)
    side = float(np.median(g[..., 0][(np.indices(g.shape[:2])[1] > 178) & (np.indices(g.shape[:2])[1] < 215) & (g[..., 0] > 60) & (np.indices(g.shape[:2])[0] > 140) & (np.indices(g.shape[:2])[0] < 200)]))
    g[..., 0] = np.clip(g[..., 0] * (1 - new) + side * paint_ * new, 0, 255)
    if side_mirror:
        shine, where = (h(a) for a in side_mirror)
        g[..., 0] = np.clip(g[..., 0] * (1 - where) + shine * where, 0, 255)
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
    lo, hi = np.percentile(flat[far < .95], (12, r.get('white', 97)))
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
