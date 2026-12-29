"""The Wuling Air ev Long Range for the launcher: a photograph of the real car, brought into the launcher's perspective.

The photograph (air_ev.webp) is "2023 Wuling Air EV Long Range" by Chanokchon, CC BY-SA 4.0, Wikimedia Commons. A model of the car
tells how to bend it, see air_ev_view.py; nothing of the model itself is seen. Here the photograph is cut out, cleaned and unpainted.

python3 -m venv v && v/bin/pip install bpy opencv-python-headless scikit-image     (Python 3.13)
v/bin/python air_ev_body.py <workdir> 5
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/paint.png view=launcher look=paint samples=12 places=<workdir>/places.json blend=<workdir>/air_ev.blend
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/gloss.png view=launcher look=gloss samples=6
v/bin/python air_ev_view.py <workdir>
python3 air_ev.py <workdir> ../../app/src/main/assets

Any environment will do, it only lights the model. Writes the four textures and the places in cars.json.
"""
import json
import os
import sys
import cv2
import numpy as np
from scipy.ndimage import median_filter

W,H=2048,1273
VIEW=(722,128,900,559.5)      # the picture in design pixels
SCALE=.925                     # as in air_ev_render.py
work,assets=sys.argv[1:3]
places=json.load(open(f'{work}/places.json')); view=np.load(f'{work}/view.npz')
big=cv2.imread(os.path.join(os.path.dirname(os.path.abspath(__file__)),'air_ev.webp'))
Y,X=np.mgrid[0:H,0:W].astype(np.float32)
sheet=view['sheet']; uv=(cv2.resize(sheet,(W,H),interpolation=cv2.INTER_CUBIC)+np.stack([X/1000,Y/1000,np.ones_like(X)],2)@view['flat']).astype(np.float32)
# the sill before the rear wheel runs on straight
bot=np.interp(X[0],[1590,1600,1625,1640,1650,1660,1672,1700],[0,7,21,25,24,21,14,0]).astype(np.float32); bot=cv2.GaussianBlur(bot[None],(0,0),5)[0]
fall=np.where(Y<878,np.clip((Y-770)/108,0,1),np.clip((925-Y)/47,0,1)); fall=fall*fall*(3-2*fall)
dy=bot[None]*fall; uv=cv2.remap(uv,X,Y+dy,cv2.INTER_LINEAR)
o=cv2.remap(cv2.GaussianBlur(big,(0,0),.7),uv[...,0],uv[...,1],cv2.INTER_CUBIC)
# ---- the mirror: taken off the door it was bent over, the door closed behind it, and put back stiff
MIRROR=np.array([(2668,1030),(2700,985),(2725,940),(2748,905),(2765,880),(2778,856),(2775,830),(2779,790),(2789,755),(2805,725),(2830,703),(2865,692),(2920,690),(2990,695),(3050,706),(3096,720),(3124,741),(3138,765),(3142,795),(3138,832),(3125,862),(3102,887),(3073,901),(3035,914),(2988,924),(2930,936),(2880,943),(2856,949),(2840,967),(2800,1005),(2750,1057),(2700,1105),(2680,1120),(2668,1124)],np.float32)
flag=np.zeros(big.shape[:2],np.uint8); cv2.fillPoly(flag,[np.round(MIRROR*16).astype(np.int32)],255,cv2.LINE_AA,4)
was=cv2.dilate(cv2.remap(flag,uv[...,0],uv[...,1],cv2.INTER_LINEAR),cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(15,15)))>0
was&=X>1291
belt=391.5+(X-1322)*(368.5-391.5)/219      # where the window ends and the paint begins
from scipy.sparse import coo_matrix; from scipy.sparse.linalg import spsolve
def close(im,hole,use):
    """Fill the hole with what lies round it, as smooth as a stretched skin."""
    n=np.zeros((H,W),int); n[hole]=np.arange(1,hole.sum()+1); y,x=np.nonzero(hole); m=len(y); r,c_,v=[],[],[]; b=np.zeros((m,3)); deg=np.zeros(m)
    for dy_,dx_ in((0,1),(0,-1),(1,0),(-1,0)):
        j=n[y+dy_,x+dx_]; inn=j>0; r.append(np.flatnonzero(inn)); c_.append(j[inn]-1); v.append(-np.ones(inn.sum())); k=(~inn)&use[y+dy_,x+dx_]; b[k]+=im[y[k]+dy_,x[k]+dx_]; deg+=inn|k
    A=coo_matrix((np.concatenate(v+[deg]),(np.concatenate(r+[np.arange(m)]),np.concatenate(c_+[np.arange(m)]))),(m,m)).tocsc(); im[hole]=np.clip(np.stack([spsolve(A,b[:,i]) for i in range(3)],1),0,255)
work_=o.astype(np.float32); below=Y>belt
skin,pane=work_.copy(),work_.copy(); more=cv2.dilate(was.astype(np.uint8),np.ones((5,5)))>0
close(skin,more&(Y>belt-3),Y>belt+3); close(pane,more&(Y<belt+3),Y<belt-3); edge=np.clip(Y-belt+.5,0,1)[...,None]
work_=np.where(was[...,None],skin*edge+pane*(1-edge),work_)
strip=np.clip((Y-(belt-13))/2,0,1)*np.clip((belt-Y)/1.5,0,1)*was; work_*=(1-strip*.45)[...,None]      # the black strip under the window
work_[was]+=np.random.default_rng(1).normal(0,1.2,(was.sum(),1))
A=view['mirror'].copy(); at=np.array([1292.,447.]); A[:,2]+=uv[447,1292]-(A[:,:2]@at+A[:,2])
mu=np.stack([X,Y,np.ones_like(X)],2)@A.T.astype(np.float32); mm=cv2.remap(cv2.GaussianBlur(flag,(0,0),1.6),mu[...,0],mu[...,1],cv2.INTER_LINEAR).astype(np.float32)/255; mm=np.clip((mm-.35)/.55,0,1)
mi=cv2.remap(cv2.GaussianBlur(big,(0,0),.7),mu[...,0],mu[...,1],cv2.INTER_CUBIC).astype(np.float32)
o=np.clip(work_*(1-mm[...,None])+mi*mm[...,None],0,255).astype(np.uint8)
if len(sys.argv)>3: cv2.imwrite(sys.argv[3],o)
OUT=[(428,396),(450,373),(475,349),(500,323),(525,297),(548,274),(575,247),(600,222),(625,198),(648,182),(678,156),(712,130),(735,117),(762,106),(799,93.5),(853,81),(920,71),(995,61.5),(1078,54),(1162,49.5),(1245,46.5),(1328,46.5),(1400,50.5),(1462,58),(1525,69),(1587,86),(1637,103),(1667,118),(1684,132),(1693,146),(1700,172),(1710,216),(1719,262),(1724,292),(1727,320),(1732,345),(1736,364),(1739,385),(1743,415),(1749,440),(1759,470),(1770,500),(1778,530),(1783,560),(1786,590),(1788,620),(1790,650),(1790,680),(1788,710),(1783,745),(1778,780),(1774,803),
(1773,830),(1771,860),(1768,890),(1762,915),(1754,938),(1743,956),(1729,969),(1712,978),(1695,982),(1675,981),(1657,976),(1641,968),(1627,954),(1614,935),(1605,915),(1597,895),(1591,877),(1588,870.5),
(1575,875),(1550,883),(1525,892),(1500,902),(1462,914),(1431,927),(1400,937),(1360,957),(1327,972),(1287,987),(1250,996),(1236,998),
(1226,996),(1224,1030),(1221,1060),(1215,1085),(1207,1110),(1196,1135),(1183,1157),(1167,1174),(1149,1188),(1125,1200),(1100,1207),(1080,1208),(1060,1206),(1041,1200),(1024,1191),(1007,1176),(994,1158),(984,1138),(976,1121),(968,1119),
(960,1113),(954,1104),(946,1098),(934,1088),(919,1080),(900,1075),(860,1069.5),(806,1060),(775,1056),(764,1049),(725,1046),(675,1041),(640,1036),(600,1030),(550,1022.5),(500,1013.5),(450,1004.5),(400,994),(350,980),(320,971.5),(300,970),(285,965),(270,957),(259,949),(247,944),(235,937),(223,927),(214,913),(210,895),(208,870),(207,840),(207,800),(207,750),(208,725),(210,700),(214,681),(223,661),(239,639),(256,618),(271,600),(284,586),(288,575),(294,561),(301,550),(305,530),(311,512),(315,499),(311,491),(306,484),(307,475),(310,466),(312,460),(315,453),(319,446),(331,437),(346,427),(371,414),(391,404),(401,401)]
def shape(p,soft=.8):
    p=np.array(p,float); n=len(p); q=[]
    for i in range(n):
        a,b,c,d=p[i-1],p[i],p[(i+1)%n],p[(i+2)%n]
        k=lambda u,v,w:0. if (np.dot(v-u,w-v)/(np.linalg.norm(v-u)*np.linalg.norm(w-v)))<.75 else .5
        L=np.linalg.norm(c-b); ta=(c-a)/np.linalg.norm(c-a)*L*2*k(a,b,c); tb=(d-b)/np.linalg.norm(d-b)*L*2*k(b,c,d)
        for t in np.linspace(0,1,8,endpoint=False):
            h=(2*t**3-3*t*t+1,t**3-2*t*t+t,-2*t**3+3*t*t,t**3-t*t); q.append(h[0]*b+h[1]*ta+h[2]*c+h[3]*tb)
    m=np.zeros((H,W),np.uint8); cv2.fillPoly(m,[np.round((np.array(q)+.5)*256).astype(np.int32)],255,cv2.LINE_AA,8); return cv2.GaussianBlur(m,(0,0),soft).astype(np.float32)/255
al=shape(OUT)
c=o.astype(np.float32)/255
# ---- paint
B,G,R=c[...,0],c[...,1],c[...,2]
P=cv2.imread(f'{work}/paint.png',-1)[...,2]>30000
region=cv2.dilate(P.astype(np.uint8),np.ones((61,61)))>0
region|=(X>1690)&(Y>355)&(Y<820)
region&=~((Y<395)&(X<1270)&(X>440)); region&=~(np.hypot(X-1152,Y-1155)<16)
sat=(np.minimum(R,G*1.32)-B)/np.maximum(R,.04)
pm=np.clip((sat-.20)/.12,0,1)*np.clip((R-.10)/.08,0,1)*np.clip((R*1.13-G)/.04,0,1)*region
front=(X>470)&(X<615)&(Y>532)&(Y<620)
bar=cv2.dilate(((B>.5)&(Y<515)&(X<1330)).astype(np.uint8),np.ones((3,3)))>0
pale=np.clip((R-B-.05)/.05,0,1)*np.clip((R-.86)/.05,0,1)*(cv2.dilate((pm>.6).astype(np.uint8),np.ones((41,41)))>0)*region*~front*~(bar&(Y<508))
body=(X>630)&(X<1260)&(Y>512)&(Y<720)
pm=np.maximum(pm,pale*body)
fl=cv2.morphologyEx((pm>.5).astype(np.uint8),cv2.MORPH_CLOSE,np.ones((9,9)))*body*(R>.6); pm=np.maximum(pm,fl)
# ---- what is not painted: no green of that floor in it
np_=1-pm
g2=np.minimum(G,(R+B)/2*1.0); c[...,1]=G*(1-np_)+g2*np_
blue=np.clip((B-R*1.02)/.06,0,1)*np_*(Y>505)       # nor the blue left by it below
c[...,0]-=blue*(B-R)*.6
# the emblem is black, as on the cars in other colours
W_=np.clip((.75-pm)/.3,0,1)*front; c*= (1-W_*.86)[...,None]
# ---- cabin: the plastic round the seat and the strap go
sh=np.zeros((H,W),np.float32); cv2.fillPoly(sh,[np.array([(1015,180),(1100,175),(1112,205),(1150,235),(1160,270),(1130,330),(1105,366),(930,366),(925,330),(960,240),(1005,215)],np.int32)],1.); sh=cv2.GaussianBlur(sh,(0,0),4)
e=lambda k:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(k,k))
u=c[100:440,680:1260].astype(np.float32); lum=u.mean(2); op=cv2.morphologyEx(lum,cv2.MORPH_OPEN,e(15)); op=cv2.GaussianBlur(cv2.medianBlur((op*255).astype(np.uint8),9).astype(np.float32)/255,(0,0),2.2)
tint=np.array([1.18,1.03,.86]); k=sh[100:440,680:1260,None]; new=(op*.92)[...,None]*tint
c[100:440,680:1260]=u*(1-k)+new*k
st=np.zeros((H,W),np.float32); cv2.fillPoly(st,[np.array([(790,372),(850,330),(915,282),(935,300),(870,360),(840,376)],np.int32)],1.); st=cv2.GaussianBlur(st,(0,0),3)[...,None]
c=c*(1-st)+np.minimum(c,cv2.GaussianBlur(cv2.erode(c,np.ones((13,13))),(0,0),5)+.02)*st
# ---- holder of the plate, a little larger than the plate all round
Q=np.array([(352,741),(618,765),(613,884),(353,846)],np.float32); mid=Q.mean(0); plate=mid+(Q-mid)*np.array([.93,.93]); 
hold=np.zeros((H,W),np.uint8); cv2.fillPoly(hold,[np.round(Q*16).astype(np.int32)],255,cv2.LINE_AA,4); hold=cv2.GaussianBlur(hold,(0,0),.8).astype(np.float32)/255
tone=.085+.05*np.clip((Y-(741+(X-352)*.09))/-6+1,0,1); c=c*(1-hold[...,None])+np.stack([tone*1.03,tone,tone],2)*hold[...,None]; pm*=1-hold
# ---- paint: how much of it is lit colour, how much is mirrored white
B,G,R=c[...,0],c[...,1],c[...,2]; r_=.285
d=np.clip((R-B)/(1-r_),0,1.2); s_=np.clip(B-r_*d,0,1)
door=np.zeros((H,W),np.float32); cv2.fillPoly(door,[np.array([(1290,640),(1690,560),(1690,700),(1640,850),(1235,1000),(1290,930)],np.int32)],1.); door=cv2.GaussianBlur(door,(0,0),14)
low=cv2.GaussianBlur(cv2.erode(cv2.GaussianBlur(s_,(0,0),3),np.ones((45,45))),(0,0),16); s_=s_*(1-door)+np.minimum(s_,low+.012)*door; d=R-s_
sill=np.zeros((H,W),np.float32); cv2.fillPoly(sill,[np.array([(1258,955),(1300,935),(1480,870),(1600,820),(1665,790),(1668,828),(1650,846),(1625,858),(1590,868),(1500,900),(1400,935),(1290,984),(1238,997)],np.int32)],1.); pm=np.maximum(pm,cv2.GaussianBlur(sill,(0,0),1.2)*(R>.12))
fine=lambda a,sg:cv2.bilateralFilter(a.astype(np.float32),9,sg,3.)
d=fine(d,.06); s_=fine(s_,.05)
# a parking line mirrored across the hollow of the door: carried on along the hollow
sh_=cv2.getAffineTransform(np.float32([(1300,835),(1600,735),(1300,900)]),np.float32([(1300,835),(1600,835),(1300,900)]))
t_=cv2.warpAffine(d,sh_,(W,H),flags=cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
box=t_[640:1010,1180:1760]; t2=t_.copy(); t2[640:1010,1180:1760]=median_filter(box[::1,::2],size=(3,101),mode='nearest').repeat(2,1)
back=cv2.warpAffine(t2,sh_,(W,H),flags=cv2.INTER_LINEAR|cv2.WARP_INVERSE_MAP); hol=np.zeros((H,W),np.float32)
cv2.fillPoly(hol,[np.array([(1345,650),(1580,610),(1585,740),(1560,820),(1345,890)],np.int32)],1.); hol=cv2.GaussianBlur(hol,(0,0),12); d=d*(1-hol)+cv2.GaussianBlur(back,(0,0),1.5)*hol
dot=np.exp(-((X-1152)**2+(Y-1155)**2)/2/7**2)[...,None]; c=c*(1-dot)+np.minimum(c,.10)*dot
# the shape of the doors is to be seen in white too: fine and middling differences of the photograph are drawn out
soft=lambda a,sg:cv2.GaussianBlur(a*pm,(0,0),sg)/np.maximum(cv2.GaussianBlur(pm.astype(a.dtype),(0,0),sg),1e-3)
d=np.maximum(d,np.minimum(d+np.clip(s_-.07,0,1)*1.1,.80))      # where white is mirrored the colour below it is no darker
wide,mean=soft(d,45),soft(d,6)
D=.655*np.clip(wide/.79,.3,1.3)**1.15*np.clip(mean/np.maximum(wide,.05),.3,1.25)**1.7*np.clip(d/np.maximum(mean,.05),.1,1.15)**2.4
base=np.stack([D*.08+s_*.8,D*.34+s_*.8,D*.86+s_*.8],2)
c=np.clip(c*(1-pm[...,None])+base*pm[...,None],0,1)

# ---- wheels: where the rims are, and the front one seen straight on
def ell(p): (x,y),(a,b),t=cv2.fitEllipse(np.array(p,np.float32)); return x,y,a/2,b/2,np.radians(t)
F=ell([(1072,1043),(1077,1093),(1092,1120),(1110,1142),(1130,1150),(1150,1145),(1173,1113),(1190,1080),(1200,1047),(1205,1003),(1203,965),(1195,930),(1168,888),(1148,884),(1080,985)])
Rr=ell([(1693,850),(1693,880),(1700,910),(1707,928),(1721,941),(1740,925),(1752,893),(1760,860),(1763,813),(1757,787),(1747,766),(1734,757.6),(1713,770),(1703,790),(1693,830)])
root=lambda e:(lambda c_,s_:np.array([[c_,-s_],[s_,c_]])@np.diag(e[2:4])@np.array([[c_,s_],[-s_,c_]]))(np.cos(e[4]),np.sin(e[4]))
rims=places['rims']; ring=np.array(rims[0])*(W,H); a=np.linspace(0,2*np.pi,72,endpoint=False); M=np.linalg.lstsq(np.c_[np.cos(a),np.sin(a)],ring-ring.mean(0),rcond=None)[0].T
M=root(F)@np.linalg.inv(root(ell(ring)))@M
n=512; y,x=(np.mgrid[0:n,0:n]+.5)/n*2-1; q=np.stack([x,-y],2)*1.08@M.T+np.array(F[:2])
fu=cv2.remap(uv,q[...,0].astype(np.float32),q[...,1].astype(np.float32),cv2.INTER_LINEAR); w0=cv2.remap(big,fu[...,0],fu[...,1],cv2.INTER_AREA).astype(np.float32)/255
g=np.minimum(w0[...,1],(w0[...,0]+w0[...,2])/2)*.4+w0.mean(2)*.6
yy,xx=np.mgrid[0:n,0:n]-(n-1)/2.; an=np.degrees(np.arctan2(yy,xx)); sm=cv2.GaussianBlur(g,(0,0),60)
wt=lambda k:np.clip((52-np.abs((an-45-k*-90+180)%360-180))/14,0,1)
q4=sum(np.rot90(g,k)*wt(k) for k in range(4))/np.maximum(sum(wt(k) for k in range(4)),1e-3)

# ---- the far front wheel, in the dark below the bumper
far=cv2.resize(view['far'],(W,H),interpolation=cv2.INTER_LINEAR); isf=cv2.erode(view['is_far'].astype(np.uint8),np.ones((3,3)))
ft=cv2.remap(big,far[...,0],far[...,1],cv2.INTER_LINEAR).astype(np.float32).mean(2)/255*.3; ft=np.minimum(ft,.06)
af=cv2.GaussianBlur(isf.astype(np.float32),(0,0),.9); af=np.where(X<520,af,0)
c=c*al[...,None]+(1-al[...,None])*ft[...,None]; alpha=np.maximum(al,af)
near=np.clip(al/np.maximum(alpha,1e-3),0,1)

# ---- the textures
half=lambda im,w,h:cv2.resize(im.astype(np.float32),(w,h),interpolation=cv2.INTER_AREA)
put=lambda n,im:cv2.imwrite(f'{assets}/tex/{n}',(np.clip(im,0,1)*255).round().astype(np.uint8),[cv2.IMWRITE_WEBP_QUALITY,95] if n.endswith('webp') else [cv2.IMWRITE_PNG_COMPRESSION,9])
put('car_air_ev.webp',half(np.dstack([c,alpha]),2048,1024))
put('paint_air_ev.png',half(pm*(al>.02),1024,512))
gl=cv2.imread(f'{work}/gloss.png',-1)[...,:3].astype(np.float32)/65535
gl[...,0]=np.where(pm>.5,.79,np.where(np.abs(gl[...,0]-.79)<.03,.24,gl[...,0]))
put('gloss_air_ev.png',half(gl,512,256))
turn=lambda p,deg:cv2.warpAffine(p,cv2.getRotationMatrix2D((n/2-.5,n/2-.5),deg,1),(n,n),flags=cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
q4=q4.astype(np.float32)*1.25
put('rim_air_ev.png',cv2.merge([np.hstack([half(np.mean([turn(q4,t) for t in np.linspace(-b/2,b/2,1+2*b)],0),256,256) for b in(0,10,24,45)])]*3))

# ---- the places
p = places
spot = lambda q: [round(q[0] * 1800), round(q[1] * 1119)]
design = lambda q: np.array([VIEW[0] + q[0] * VIEW[2], VIEW[1] + q[1] * VIEW[3]])
on = lambda e: [round(float(v), 3 if i == 4 else 1) for i, v in enumerate((e[0] * 1800 / W, e[1] * 1119 / H, e[2] * 1800 / W, e[3] * 1119 / H, e[4]))]
rims = [on(F), on(Rr)]
# outer faces of the tyres as they are in the photograph
face = [np.array([design((x / W, y / H)) for x, y in t]) for t in (((1026, 1010), (1226, 1000), (1150, 806), (1090, 1208)), ((1672, 850), (1773, 830), (1735, 706), (1700, 982)))]
middle, half = [(f.max(0) + f.min(0)) / 2 for f in face], [(f.max(0) - f.min(0)) / 2 for f in face]
tread = ((-38.4, 61.4, 37, 23), (-31.4, 35.1, 25, 20))   # of the part that touches the road, from the middle of the face
tyres = [round(float(v), 1) for f, h, t in zip(middle, half, tread) for v in (*f, *h, f[0] + t[0], f[1] + t[1], t[2], t[3])]
a = cv2.resize(al.astype(np.float32), (900, 560))
edge = lambda y: np.flatnonzero(a[int(y - VIEW[1])] > .5)[[0, -1]] + VIEW[0]
outline = [int(edge(286)[0]), int(edge(350)[0]), int(max(edge(y)[1] for y in (280, 300, 320)))]
entry = dict(
    plate=[v for x, y in plate for v in spot((x / W, y / H))], headlights=[[782, 636, 140, 1], [232, 588, 85, .8]],
    daylights=[spot((x / W, y / H)) + [46, .21] for x, y in zip(np.linspace(328, 945, 27), np.interp(np.linspace(328, 945, 27), (318, 350, 400, 450, 500, 550, 600, 700, 800, 950), (476, 480, 486, 490, 493, 495, 496, 497, 495, 488)))],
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
