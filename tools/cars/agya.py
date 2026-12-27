"""Draws the nose of the 2017 Toyota Agya 1.2 TRD S on the picture of its twin, the Daihatsu Ayla 1.2 R Deluxe.

Body, glass, lamps and wheels are the same. Everything here is drawn; the outlines were measured in a photo of the
real car taken from the same angle (mirrored), in its own pixels, and are bent into place by the points both show.
"""
import subprocess
import sys
import cv2
import numpy as np
from scipy.interpolate import RBFInterpolator
from scipy.sparse import lil_matrix
from scipy.sparse.linalg import spsolve
import paint

# (outline pixels) -> (picture pixels): lamps, badge, fog lamps, wheel arch and lip
MATCH = [((122, 388), (195, 458)), ((427, 451), (662, 533)), ((488, 481), (764, 573)), ((668, 330), (1050, 398)), ((632, 421), (988, 509)),
         ((250, 436), (390, 512)), ((580, 589), (874, 737)), ((643, 491), (972, 648)), ((685, 562), (1048, 752)), ((82, 450), (142, 540)),
         ((44, 560), (82, 640)), ((30, 612), (76, 700)), ((100, 614), (200, 716)), ((425, 654), (640, 790)), ((520, 652), (800, 792)), ((588, 624), (905, 778)),
         ((460, 402), (706, 482)), ((330, 411), (510, 492)), ((679, 665), (1044, 862)), ((708, 495), (1108, 606))]
_a, _b = (np.array([m[i] for m in MATCH], float) for i in (0, 1))
_warp = RBFInterpolator(_a, _b, kernel='thin_plate_spline', smoothing=40)


def pts(*p):
    """Outline points, given in the enlarged crop they were read from."""
    return _warp(np.array(p, float) / 2 + [0, 280])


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


def dbl(p, *corners):
    out = []
    for i, q in enumerate(p):
        out += [tuple(q)] * (2 if i in corners else 1)
    return out


HOOD = [(195, 459), (250, 466), (320, 473), (355, 474), (385, 468), (420, 474), (450, 483), (560, 485), (640, 483), (712, 478)]   # as on the Ayla
GRILLE = pts((235, 335), (330, 337), (430, 347), (500, 360), (580, 352), (680, 358), (750, 365), (785, 380), (812, 425), (958, 634), (928, 690), (852, 748), (600, 725), (400, 700), (200, 670), (168, 610), (160, 550), (164, 480), (175, 430), (205, 370))
# around the fog lamp of the Ayla, which is the same one
_CORNER = [(973, 647), (946, 662), (922, 681), (896, 692), (858, 693), (826, 703), (806, 717)]
_OUTER = [(796, 792), (858, 788), (902, 772), (930, 742), (950, 702)]
BAND = _CORNER + [tuple(q) for q in pts((958, 634), (840, 600), (760, 700), (850, 748))] + _OUTER
LEFT = pts((92, 505), (122, 512), (160, 550), (190, 560), (240, 600), (260, 680), (200, 669), (120, 640), (88, 598), (82, 560))
BAR_L = pts((238, 219), (320, 241), (400, 259), (452, 268), (470, 300), (430, 345), (408, 310), (370, 289), (300, 269), (236, 246))
BAR_R = pts((560, 276), (700, 277), (800, 273), (896, 262), (880, 291), (860, 299), (760, 306), (660, 315), (606, 323), (580, 345), (545, 340))
CUP = pts((410, 310), (424, 343), (445, 364), (500, 377), (548, 371), (576, 346), (606, 322), (570, 280), (500, 262), (440, 270))


_door = cv2.getPerspectiveTransform(np.float32([(865, 575), (842, 290), (1068, 497), (1048, 208)]), np.float32([(1366, 738), (1336, 365), (1676, 665), (1655, 290)]))


def door(*p):
    return cv2.perspectiveTransform(np.float32([p]), _door)[0]


def shade():
    """Light and shadow on the paint: white and black, half transparent."""
    under = pts((60, 640), (120, 668), (200, 694), (400, 726), (600, 751), (850, 776), (960, 772), (1050, 762), (1140, 738), (1195, 700))
    edge = pts((96, 618), (125, 648), (200, 675), (400, 706), (600, 731), (850, 754), (960, 751), (1042, 744), (1134, 720), (1186, 684), (1218, 622))
    line = lambda p, c, w, o, f='fine': f'<path d="{path(p, False)}" fill="none" stroke="{c}" stroke-width="{w}" stroke-opacity="{o}" stroke-linecap="round" filter="url(#{f})"/>'
    m1, m2 = door((882, 472), (930, 452), (1066, 384)), door((882, 483), (930, 464), (1066, 400))
    n1, n2 = door((1076, 379), (1120, 358), (1172, 336)), door((1076, 394), (1120, 370), (1172, 341))
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="2048" height="1024" viewBox="0 0 2048 1024"><defs>
<filter id="soft" x="-20%" y="-40%" width="140%" height="180%"><feGaussianBlur stdDeviation="8"/></filter><filter id="fine" x="-5%" y="-20%" width="110%" height="140%"><feGaussianBlur stdDeviation="1.3"/></filter></defs>
{line(pts((250, 300), (330, 318), (400, 328)), '#fff', 13, .20, 'soft')}{line(pts((610, 340), (700, 338), (800, 338), (850, 350)), '#fff', 14, .24, 'soft')}
{line(pts((880, 420), (960, 500), (1060, 530), (1160, 500)), '#fff', 26, .10, 'soft')}
{line(pts((845, 455), (900, 535), (985, 618)), '#000', 16, .20, 'soft')}
{line(pts((817, 424), (886, 524), (962, 630)), '#fff', 3, .42)}{line(pts((330, 333), (240, 331), (201, 366), (170, 428)), '#fff', 2.4, .4)}{line(pts((585, 348), (680, 353), (752, 360), (790, 377)), '#fff', 2.4, .45)}
{line(edge, '#fff', 4, .62)}{line(under, '#fff', 15, .16, 'soft')}
{line(pts((70, 690), (130, 715), (250, 738), (400, 757), (600, 780), (850, 806), (960, 804), (1100, 790), (1240, 765)), '#000', 20, .2, 'soft')}
{line(pts((850, 792), (960, 768), (1080, 752), (1150, 730), (1205, 690), (1232, 625)), '#000', 2.4, .35)}{line(pts((850, 796), (960, 772), (1082, 756), (1154, 734), (1210, 693), (1238, 627)), '#fff', 2.4, .35)}
{line(m1, '#fff', 3, .42)}{line(m2, '#000', 4.5, .40)}{line(n1, '#fff', 3, .42)}{line(n2, '#000', 4.5, .40)}
{line(door((881, 473), (881, 483)), '#000', 2, .3)}
</svg>'''


def svg(fog):
    bx, by = _warp(np.array([[250, 436]]))[0]
    def slat(a, b, n, s):
        at = lambda i, d: path(pts(*[(x, a(x) + (b(x) - a(x)) * i / (n - 1) + d) for x in s]), False)
        return ''.join(f'<path d="{at(i, 5)}" fill="none" stroke="#1d1e21" stroke-width="8"/><path d="{at(i, 0)}" fill="none" stroke="url(#lit)" stroke-width="1.8"/>' for i in range(n))
    top = lambda x: 372 + (x - 230) * 0.055
    mid = lambda x: 452 + (x - 230) * 0.045
    low = lambda x: 540 + (x - 230) * 0.075
    end = lambda x: 650 + (x - 230) * 0.095
    fx, fy = fog
    o, u, v = door((884, 496), (934, 478), (885, 510))   # along and down the door
    stick = [*((u - o) / 86), *((v - o) / 21), *o]
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="2048" height="1024" viewBox="0 0 2048 1024">
<defs>
<linearGradient id="chrome" x1="0" y1="0" x2="0.03" y2="1"><stop offset="0" stop-color="#8d9298"/><stop offset=".16" stop-color="#f4f7fa"/><stop offset=".42" stop-color="#c3c9cf"/><stop offset=".56" stop-color="#3b3f44"/><stop offset=".74" stop-color="#7e8489"/><stop offset="1" stop-color="#dfe3e7"/></linearGradient>
<linearGradient id="chrome2" x1="0" y1="0" x2=".2" y2="1"><stop offset="0" stop-color="#fff"/><stop offset=".45" stop-color="#d5dae0"/><stop offset=".62" stop-color="#8a9097"/><stop offset="1" stop-color="#eef1f4"/></linearGradient><linearGradient id="lit" gradientUnits="userSpaceOnUse" x1="150" y1="0" x2="720" y2="0"><stop offset="0" stop-color="#1c1d20"/><stop offset=".22" stop-color="#46484d"/><stop offset=".6" stop-color="#393b3f"/><stop offset="1" stop-color="#1a1b1e"/></linearGradient><linearGradient id="black" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1b1c1f"/><stop offset=".35" stop-color="#0c0c0e"/><stop offset="1" stop-color="#131416"/></linearGradient>
<linearGradient id="plastic" x1="0" y1="0" x2=".25" y2="1"><stop offset="0" stop-color="#3b3c40"/><stop offset=".5" stop-color="#26272a"/><stop offset="1" stop-color="#191a1c"/></linearGradient>
<radialGradient id="well"><stop offset="0" stop-color="#060607"/><stop offset=".72" stop-color="#121214"/><stop offset="1" stop-color="#37383c"/></radialGradient>
<clipPath id="corner"><path d="{path(dbl(BAND, 0))}"/></clipPath><clipPath id="in"><path d="{path(dbl(GRILLE, 9))}"/></clipPath>
<filter id="soft" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="5"/></filter>
<filter id="fine"><feGaussianBlur stdDeviation="1.1"/></filter>
<style>.slat{{fill:none;stroke:#34363a;stroke-width:2.6}}</style>
</defs>
<path d="{path(HOOD, False)}" fill="none" stroke="#060607" stroke-width="10" stroke-linecap="round"/>
<path d="{path(dbl(BAND, 0))}" fill="url(#plastic)"/>
<path d="{path(_CORNER, False)}" fill="none" stroke="#606267" stroke-width="1.8"/>
<g clip-path="url(#corner)"><ellipse cx="{fx - 13}" cy="{fy + 4}" rx="53" ry="46" fill="url(#well)"/><ellipse cx="{fx - 13}" cy="{fy + 4}" rx="52" ry="45" fill="none" stroke="#55575c" stroke-width="1.6"/></g><ellipse cx="{fx}" cy="{fy}" rx="37" ry="35" fill="#0a0a0b"/>
<path d="{path(dbl(LEFT, 2))}" fill="url(#plastic)"/>
<path d="{path(dbl(GRILLE, 9))}" fill="url(#black)"/>
<g clip-path="url(#in)">
{slat(top, mid, 3, (170, 260, 400, 560, 700, 850))}
<path d="{path(pts((160, 478), (300, 492), (500, 505), (700, 512), (880, 512), (890, 556), (700, 552), (500, 540), (300, 522), (150, 505)))}" fill="#1d1e21"/>
<path d="{path(pts((160, 478), (300, 492), (500, 505), (700, 512), (880, 512)), False)}" fill="none" stroke="#4a4c51" stroke-width="2.4"/>
{slat(low, end, 4, (150, 260, 400, 560, 700, 950))}
<path d="{path(pts((208, 372), (180, 430), (168, 480), (160, 560)), False)}" fill="none" stroke="#3d3f43" stroke-width="5" filter="url(#fine)"/>
<path d="{path(pts((775, 384), (800, 428), (946, 640), (968, 700)), False)}" fill="none" stroke="#45474c" stroke-width="5" filter="url(#fine)"/>
<path d="M226 574L522 602 524 724 230 696Z" fill="#141518" stroke="#303236" stroke-width="2"/>
</g>
<g stroke="#101113" stroke-width="2" stroke-opacity=".75"><path d="{path(dbl(BAR_L, 0, 9))}" fill="url(#chrome)"/><path d="{path(dbl(BAR_R, 3))}" fill="url(#chrome)"/><path d="{path(CUP)}" fill="url(#chrome)"/></g>
<g fill="none" stroke="#24272b" filter="url(#fine)" stroke-linecap="round"><path d="{path(pts((250, 236), (320, 257), (375, 272), (418, 296)), False)}" stroke-width="5.5"/><path d="{path(pts((600, 303), (660, 297), (760, 292), (872, 280)), False)}" stroke-width="5.5"/><path d="{path(pts((432, 338), (456, 358), (500, 368), (546, 362), (572, 338)), False)}" stroke-width="4"/></g>
<g fill="none" stroke="#fff" stroke-opacity=".8" filter="url(#fine)"><path d="{path(pts((250, 228), (320, 248), (390, 264)), False)}" stroke-width="2.6"/><path d="{path(pts((600, 284), (700, 283), (800, 279), (885, 269)), False)}" stroke-width="2.6"/></g>
<g transform="translate({bx:.1f} {by:.1f}) rotate(3)">
<ellipse rx="45" ry="36" fill="#0b0c0e"/>
<g fill="none" stroke="#0a0a0b" stroke-width="10"><ellipse rx="39" ry="30"/></g>
<g fill="none" stroke="url(#chrome2)" stroke-width="6.2"><ellipse rx="39" ry="30"/></g>
<g fill="none" stroke="url(#chrome2)" stroke-width="5"><ellipse cy="-11" rx="25" ry="10.5"/><ellipse cx="0" cy="1.5" rx="11" ry="26"/></g>
<path d="M-38 6A39 30 0 0 0 38 6" fill="none" stroke="#8d939a" stroke-width="2.4"/>
</g>
<g transform="matrix({' '.join(f'{v:.4f}' for v in stick)})"><g fill="#141517" stroke="#fff" stroke-opacity=".28" stroke-width=".9"><path d="M0 0H19V4.4H12V21H7V4.4H0Z"/><path fill-rule="evenodd" d="M21 0H35Q40 0 40 5V8Q40 12.4 36 13L41 21H35L30.6 13.4H26V21H21ZM26 4.4V9.2H33.4Q35 9.2 35 7.6V6Q35 4.4 33.4 4.4Z"/><path fill-rule="evenodd" d="M43 0H57Q63 0 63 6V15Q63 21 57 21H43ZM48 4.4V16.6H56Q58 16.6 58 14.6V6.4Q58 4.4 56 4.4Z"/></g><path d="M86 2Q74 0 73 6Q72.500 10 79 11Q84 12 82 15.500Q79 19 70 17" fill="none" stroke="#fff" stroke-opacity=".28" stroke-width="6"/><path d="M86 2Q74 0 73 6Q72.500 10 79 11Q84 12 82 15.500Q79 19 70 17" fill="none" stroke="#c8202a" stroke-width="4.6"/></g>
</svg>'''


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


def agya(here, work):
    im, m = paint.ayla(here)
    bgr, alpha = im[..., :3].astype(np.float32), im[..., 3]
    size = m.shape
    # what of the Ayla goes: its grille, chrome, black corners and the black part of the lip
    gone = np.zeros(size, np.uint8)
    cv2.fillPoly(gone, [np.array([(194, 455), (330, 472), (390, 466), (440, 479), (560, 482), (714, 474), (664, 535), (765, 577), (752, 602), (700, 645), (980, 634), (990, 660), (962, 762),
                                  (880, 812), (860, 850), (800, 858), (640, 856), (420, 818), (230, 800), (120, 786), (88, 774), (88, 750), (74, 690), (70, 590), (110, 610), (150, 700), (190, 705), (186, 660), (160, 600), (138, 545), (182, 508)], np.int32)], 1)
    known = (m > 0.97) & (gone == 0)
    flat = fill(bgr, gone, known)
    g = cv2.GaussianBlur(gone.astype(np.float32), (0, 0), 1.2)[..., None]
    out = bgr * (1 - g) + flat * g
    m = np.maximum(m, g[..., 0])

    # the lip catches the light, which its black part on the Ayla did not
    lip = np.zeros(size, np.float32)
    cv2.polylines(lip, [np.int32([(84, 730), (200, 762), (330, 790), (480, 812), (640, 830), (780, 832), (900, 812)])], False, 1, 46)
    out *= 1 + 0.42 * (cv2.GaussianBlur(lip, (0, 0), 14)[..., None] * g)
    light = render(shade(), work)
    la = light[..., 3:].astype(np.float32) / 255 * m[..., None]
    out = out * (1 - la) + light[..., :3] * la
    # its lamps are darker inside
    lamp = np.zeros(size, np.uint8)
    for p in paint.LAMPS:
        cv2.fillPoly(lamp, [np.array(p, np.int32)], 1)
    lamp = (cv2.GaussianBlur(cv2.erode(lamp, np.ones((9, 9), np.uint8)).astype(np.float32), (0, 0), 3) * (1 - m))[..., None]
    out = out * (1 - lamp) + 255 * np.clip(out / 255, 0, 1) ** 1.55 * 0.74 * lamp

    layer = render(svg((874, 737)), work)
    a = layer[..., 3:].astype(np.float32) / 255
    cover = a[..., 0]
    # soft shade of the parts on the paint around them
    near = np.clip(cv2.GaussianBlur(cover, (0, 0), 7) * 1.1, 0, 1)[..., None] * g
    out *= 1 - 0.30 * near
    out = out * (1 - a) + layer[..., :3] * a
    m = m * (1 - cover ** 4)
    # the fog lamp is the same one
    fog = np.zeros(size, np.float32)
    cv2.ellipse(fog, (874, 737), (32, 30), 0, 0, 360, 1, -1)
    fog = cv2.GaussianBlur(fog, (0, 0), 1.2)[..., None]
    out = out * (1 - fog) + bgr * fog
    out = np.nan_to_num(out)
    res = np.dstack([np.clip(out, 0, 255), alpha]).astype(np.uint8)
    red = np.clip((layer[..., 2].astype(np.float32) - layer[..., 0]) / 60, 0, 1) * cover
    return res, m, red, gloss(here, gone, m)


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
