"""Where every point of the launcher's picture of the Wuling Air ev lies in the photograph air_ev.webp.

The model of air_ev_body.py and air_ev_render.py is only a guide to the perspective: the camera of the photograph is found from points
measured on the car, rays from the launcher's camera meet the model, and where they meet it the photograph is looked up. A sheet
as smooth as possible is laid through those places, so that the photograph is bent but never torn.

v/bin/python air_ev_view.py <workdir>        <workdir>/air_ev.blend comes from air_ev_render.py; writes <workdir>/view.npz
"""
import sys
import bpy
import cv2
import numpy as np
from mathutils import Vector as V
from mathutils.bvhtree import BVHTree
from scipy.optimize import least_squares
from scipy.sparse import coo_matrix, diags
from scipy.sparse.linalg import splu
from scipy.spatial.transform import Rotation

W, H = 2048, 1273
PHOTO = (1920, 1440)      # the points below are in a picture of this size; air_ev.webp is twice as large
# metres on the car: from the front axle back, from the middle to its left, up
CAR = dict(hubF=(0.000, 0.701, 0.247),
             hubR=(2.010, 0.701, 0.247),
             doorbar=(0.345, 0.698, 0.951),
             doorbot=(0.368, 0.712, 0.306),
             boxbot=(1.384, 0.695, 0.979),
             belt=(1.381, 0.670, 1.121),
             qbot=(1.892, 0.652, 1.014),
             qtop=(1.876, 0.564, 1.538),
             pbase=(0.017, 0.644, 1.054),
             ptop=(0.690, 0.550, 1.554),
             lamptip=(-0.241, 0.665, 0.780),
             lampout=(-0.402, 0.665, 0.567),
             lampin=(-0.502, 0.461, 0.562),
             badge=(-0.425, 0.000, 0.820),
             camdot=(-0.430, 0.000, 0.912),
             fbot=(-0.381, 0.665, 0.206),
             gapT=(-0.088, 0.663, 0.986),
             gapB=(-0.128, 0.661, 0.917),
             roofR=(2.139, 0.549, 1.557),
             sillF=(0.353, 0.641, 0.198),
             sillR=(1.743, 0.588, 0.213),
             skT=(-0.502, 0.493, 0.331),
             skB=(-0.457, 0.492, 0.208))
# the same points in the photograph, on the left side and on the right
LEFT = dict(hubF=(1180, 1195), hubR=(1716, 818), doorbar=(1316, 571), doorbot=(1328, 1053), boxbot=(1609, 458), belt=(1600, 375),
            qbot=(1690, 413), qtop=(1650, 102), pbase=(1143, 523), ptop=(1335, 88), lamptip=(1037, 799), lampout=(960, 1038),
            lampin=(747, 1023), badge=(482, 722), camdot=(480, 645), fbot=(985, 1330), gapT=(1113, 585), gapB=(1088, 660),
            roofR=(1693, 95), sillF=(1277, 1132), sillR=(1662, 830), skT=(787, 1222), skB=(810, 1312))
RIGHT = dict(pbase=(352, 468), ptop=(728, 102), lampin=(203, 897), skT=(203, 1058))


def project(c, p):
    q = p * [1, -1, 1] @ Rotation.from_rotvec(c[:3]).as_matrix().T + c[3:6]
    p = q[:, :2] / q[:, 2:]
    return p * (1 + c[7] * (p ** 2).sum(1, keepdims=True)) * np.exp(c[6]) * PHOTO[0] + np.array(PHOTO) / 2


def camera():
    p = np.array([CAR[n] for n in LEFT] + [CAR[n] * np.array([1, -1, 1]) for n in RIGHT])
    u = np.array(list(LEFT.values()) + list(RIGHT.values()), float)
    r = least_squares(lambda c: np.r_[(project(c, p) - u).ravel(), c[7] * 60], [1.590, -0.769, 0.695, -0.356, 0.693, 3.471, 0.325, 0], loss='soft_l1', f_scale=6, max_nfev=500)
    print('points are', np.abs(r.fun[:-1]).mean().round(1), 'pixels off')
    return r.x


def rays(s, want):
    """For every pixel: the point met, what it belongs to (1 body, 3 and 4 near wheels, 6 far front wheel)."""
    s.render.resolution_x, s.render.resolution_y = W, H
    bpy.context.view_layer.update()
    deps = bpy.context.evaluated_depsgraph_get()
    vs, fs, ids, n = [], [], [], 0
    for o in s.objects:
        b = o.name.split('.')[0]
        if o.type != 'MESH' or b not in ('body', 'tyre', 'rim', 'hub', 'petal', 'spoke'):
            continue
        me = o.evaluated_get(deps).to_mesh()
        v = np.empty(len(me.vertices) * 3)
        me.vertices.foreach_get('co', v)
        v = v.reshape(-1, 3) @ np.array(o.matrix_world.to_3x3()).T + np.array(o.matrix_world.translation)
        mid = (v.min(0) + v.max(0)) / 2
        k = 1 if b == 'body' else (3 if mid[0] < 1 else 4) if mid[1] < 0 else 6 if mid[0] < 1 else 0
        if k not in want:
            continue
        me.calc_loop_triangles()
        t = np.empty(len(me.loop_triangles) * 3, int)
        me.loop_triangles.foreach_get('vertices', t)
        vs.append(v); fs.append(t.reshape(-1, 3) + n); ids.append(np.full(len(t) // 3, k)); n += len(v)
    ids = np.concatenate(ids)
    tree = BVHTree.FromPolygons(np.vstack(vs).tolist(), np.vstack(fs).tolist(), all_triangles=True)
    m = s.camera.matrix_world
    tr, br, bl, tl = s.camera.data.view_frame(scene=s)
    eye, a = m.translation, m @ tl
    dx, dy = (m @ tr - a) / W, (m @ bl - a) / H
    P, I = np.full((H, W, 3), np.nan, np.float32), np.zeros((H, W), np.uint8)
    for j in range(H):
        r = a + dy * (j + .5) - eye
        for i in range(W):
            h = tree.ray_cast(eye, (r + dx * (i + .5)).normalized())
            if h[0] is not None:
                P[j, i], I[j, i] = h[0], ids[h[2]]
    return P, I, np.array(eye)


work = sys.argv[1]
c = camera()
where = lambda p: project(c, p.reshape(-1, 3) * [1, -1, 1]).reshape(p.shape[:-1] + (2,)) * 2 + .5
bpy.ops.wm.open_mainfile(filepath=f'{work}/air_ev.blend')
P, I, eye = rays(bpy.context.scene, (1,))
Pw, Iw, eye = rays(bpy.context.scene, (3, 4, 6))

# ---- what the sheet is laid through: the body outside the wheel arches, and the flank with the wheels
rad=lambda P,x0:np.hypot(P[...,0]-x0,P[...,2]-.248)
Y_,X_=np.mgrid[0:H,0:W]; ok=(I==1); side=np.nan_to_num(P[...,1])<-.45
for x0,r0 in((0,.335),(2.01,.335)): ok&=~((rad(P,x0)<r0)&side)
ok&=~((np.nan_to_num(P[...,2],nan=1)<.200)|(np.nan_to_num(P[...,0],nan=0)>2.36))
free=np.isnan(P[...,0])|(np.linalg.norm(np.nan_to_num(P)-eye,axis=2)>np.linalg.norm(np.nan_to_num(Pw)-eye,axis=2))
for k in(3,4): ok&=~(cv2.dilate(((Iw==k)&free).astype(np.uint8),np.ones((9,9)))>0)
ok&=~((np.nan_to_num(P[...,1])>-.45)&((X_>1180)&(Y_>790)|(X_>1650)&(Y_>640)|(X_>960)&(X_<1240)&(Y_>770)))
S=4; h,wd=H//S+1,W//S+1
val=np.zeros((H,W,2),np.float32); wt=np.zeros((H,W),np.float32)
val[ok]=where(P[ok]); wt[ok]=1
# low on the side, sill, wheels and wheel arches, the car is all but flat: a plane keeps straight edges straight, also beyond the edge of the model
m = s_view = bpy.context.scene.camera.matrix_world
tr, br, bl, tl = bpy.context.scene.camera.data.view_frame(scene=bpy.context.scene)
o_, dx, dy = (np.array(v) for v in (m @ tl, (m @ tr - m @ tl) / W, (m @ bl - m @ tl) / H))
d = o_ + dx * (X_[..., None] + .5) + dy * (Y_[..., None] + .5) - eye
t = (-.722 - eye[1]) / d[..., 1]
flank = eye + d * t[..., None]
low = (t > 0) & (flank[..., 2] < np.where(np.abs(flank[..., 0] - 1.0) < .62, .30, .56)) & (flank[..., 2] > .10) & (flank[..., 0] > np.where(flank[..., 2] < .40, -.39, -.335)) & (flank[..., 0] < 2.30)
val[low] = where(flank[low]); wt[low] = 1
Y,X=np.mgrid[0:H,0:W].astype(np.float32); G=np.stack([X/1000,Y/1000,np.ones_like(X)],2); g=np.linalg.lstsq(G[wt>0],val[wt>0],rcond=None)[0]; flat=G@g
r=np.where(wt[...,None]>0,val-flat,0)
small=lambda a:cv2.resize(a,(wd,h),interpolation=cv2.INTER_AREA)
sw=small(wt); sr=small(r.astype(np.float32))/np.maximum(sw,1e-3)[...,None]; known=sw>.5
# as smooth as a bent sheet: curvature smallest, held where the model tells
n=h*wd; ii=np.arange(n).reshape(h,wd)
def dif(a,b_,c_): 
    m=a.size; return coo_matrix((np.r_[np.ones(m),-2*np.ones(m),np.ones(m)],(np.tile(np.arange(m),3),np.r_[a.ravel(),b_.ravel(),c_.ravel()])),(m,n)).tocsr()
A=dif(ii[:,:-2],ii[:,1:-1],ii[:,2:]); B=dif(ii[:-2],ii[1:-1],ii[2:])
k=known.ravel().astype(float); L=A.T@A+B.T@B; M=(L*3.+diags(k*.02+1e-7)).tocsc()
from scipy.sparse.linalg import splu
s=splu(M); f=np.stack([s.solve(k*.02*sr[...,i].ravel().astype(float)) for i in(0,1)],1).reshape(h,wd,2).astype(np.float32)
e=np.abs(f-sr)[known]; print('sheet differs px (photo)',np.percentile(e,[50,90,99,100]).round(1))
uv=(cv2.resize(f,(W,H),interpolation=cv2.INTER_CUBIC)+flat).astype(np.float32)

# the far front wheel shows below the bumper; its inner side looks as the outer side of the near one does
far = np.zeros((H, W, 2), np.float32)
m_far = Iw == 6
far[m_far] = where(Pw[m_far] - np.array([0, 1.234, 0], np.float32))
# the near wheels are drums, not part of the flat side. Their skin is unrolled: the angle round the axle, and the way s from the rim
# over the side and across the tread to the inner edge; for every place of it, where it lies in the photograph and how it faces us there
ring_ = lambda p, x0: (np.arctan2(p[..., 2] - .248, p[..., 0] - x0), np.hypot(p[..., 0] - x0, p[..., 2] - .248) - .165 + .7206 - np.abs(p[..., 1]))
turned = np.zeros((H, W, 2), np.float32)
for k, x0 in ((3, 0.), (4, 2.01)):
    q = Iw == k
    turned[q] = np.stack(ring_(Pw[q], x0), 1)
hw = .072
prof = np.array([(hw * .80, .165), (hw, .185), (hw * 1.05, .215), (hw * .98, .238), (hw * .82, .250), (hw * .50, .2535), (0, .254), (-hw * .50, .2535), (-hw * .82, .250), (-hw * .98, .238)])
way = prof[:, 1] - .165 + .7206 - (.645 + prof[:, 0])
th, ss = np.meshgrid(np.linspace(-np.pi, np.pi, 361), np.linspace(way[0], way[-1], 97), indexing='ij')
py, pr = np.interp(ss, way, prof[:, 0] + .645), np.interp(ss, way, prof[:, 1])
ny, nr = np.gradient(pr, axis=1), -np.gradient(py, axis=1)      # outwards: across the profile
nn = np.hypot(ny, nr)
Rc = Rotation.from_rotvec(c[:3]).as_matrix()
lens = -Rc.T @ c[3:6] * [1, -1, 1]                              # the photographer, with the left side positive
drum = np.zeros((2, 361, 97, 3), np.float32)
for k, x0 in enumerate((0., 2.01)):
    p = np.stack([x0 + pr * np.cos(th), py, .248 + pr * np.sin(th)], 2)
    nv = np.stack([nr * np.cos(th), ny, nr * np.sin(th)], 2) / nn[..., None]
    to = lens - p
    drum[k, ..., :2] = where(p * [1, -1, 1])
    drum[k, ..., 2] = (nv * to).sum(2) / np.linalg.norm(to, axis=2)
# the edge of a wheel as the model has it in the photograph, to set it right by the photograph itself
rim_seen = np.array([where(np.stack([x0 + .1645 * np.cos(t), np.full(72, -.7045), .247 + .1645 * np.sin(t)], 1)) for x0 in (0, 2.01) for t in [np.linspace(0, 2 * np.pi, 72, endpoint=False)]])
# the mirror stands clear of the body: it moves as one stiff piece, so the turn from one view to the other is one affine map
from bpy_extras.object_utils import world_to_camera_view
piece = np.array([(.525 + a * .059, .880 + b * .1025, 1.128 + c_ * .064) for a in (-1, 1) for b in (-1, 1) for c_ in (-1, 1)]
                 + [(.400, .690, .978), (.440, .735, 1.012), (.470, .775, 1.050), (.500, .810, 1.075)]) * [1, -1, 1]
s = bpy.context.scene
seen = np.array([[v.x * W, (1 - v.y) * H] for v in (world_to_camera_view(s, s.camera, V(q)) for q in piece)])
mirror = np.linalg.lstsq(np.c_[seen, np.ones(len(seen))], where(piece), rcond=None)[0].T
print('the mirror as one piece is off by', np.abs(np.c_[seen, np.ones(len(seen))] @ mirror.T - where(piece)).max().round(1), 'pixels of the photograph')
np.savez_compressed(f'{work}/view.npz', mirror=mirror, sheet=f, flat=g, far=far[::2, ::2], is_far=m_far, turned=turned, wheel=Iw, rim_seen=rim_seen, drum=drum, way=way[[0, -1]])
