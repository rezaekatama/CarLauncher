"""The Wuling Air ev Long Range for the launcher: a photograph of the real car, brought into the launcher's perspective.

The photograph (air_ev.webp) is "2023 Wuling Air EV Long Range" by Chanokchon, CC BY-SA 4.0, Wikimedia Commons. A model of the car
tells how to bend it, see air_ev_view.py; nothing of the model itself is seen. Here the photograph is cut out, cleaned and unpainted.

python3 -m venv v && v/bin/pip install bpy opencv-python-headless scikit-image     (Python 3.13)
v/bin/python air_ev_body.py <workdir> 5
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/paint.png view=launcher look=paint samples=12 places=<workdir>/places.json blend=<workdir>/air_ev.blend
v/bin/python air_ev_render.py <workdir> <environment.hdr> <workdir>/gloss.png view=launcher look=gloss samples=6
v/bin/python air_ev_view.py <workdir>
python3 air_ev.py <workdir> ../../app/src/main/assets
python3 tread.py ../../app/src/main/assets

Any environment will do, it only lights the model. Writes the four textures, the pattern of the turning tyres (tread.png) and the places in cars.json.
"""
import json
import os
import sys
import cv2
import numpy as np
from scipy.ndimage import median_filter,gaussian_filter1d

W,H=2048,1273
VIEW=(722,128,900,559.5)      # the picture in design pixels
SCALE=.925                     # as in air_ev_render.py
work,assets=sys.argv[1:3]
places=json.load(open(f'{work}/places.json')); view=np.load(f'{work}/view.npz')
big=cv2.imread(os.path.join(os.path.dirname(os.path.abspath(__file__)),'air_ev.webp'))
Y,X=np.mgrid[0:H,0:W].astype(np.float32)
sheet=view['sheet']; uv=(cv2.resize(sheet,(W,H),interpolation=cv2.INTER_CUBIC)+np.stack([X/1000,Y/1000,np.ones_like(X)],2)@view['flat']).astype(np.float32)
# where black meets colour behind the side window: in line with the belt before it, as on the car
smooth=lambda t:np.clip(t,0,1)**2*(3-2*np.clip(t,0,1))
lift=(11.+(np.clip(X,1660,1760)-1682)*.155)*smooth((X-1632)/50)*np.where(Y<356,smooth((Y-255)/85),smooth((520-Y)/140)); uv=cv2.remap(uv,X,Y+lift,cv2.INTER_LINEAR)
def there(p):
    """Points of the photograph, in our picture."""
    out=[]
    for q in np.array(p,float):
        k=np.unravel_index(np.argmin(((uv[::8,::8]-q)**2).sum(2)),uv[::8,::8].shape); at=np.array([k[1]*8.,k[0]*8.])
        for _ in range(6):
            x,y=np.clip(np.round(at),2,(W-3,H-3)).astype(int); J=np.stack([(uv[y,x+2]-uv[y,x-2])/4,(uv[y+2,x]-uv[y-2,x])/4],1); at=np.array([x,y])+np.linalg.solve(J,q-uv[y,x])
        out.append(at)
    return np.array(out)
VALVE=there([(2387.2,2656.5)])[0]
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
strip=np.clip((Y-(belt-13))/2,0,1)*np.clip((belt-Y)/1.5,0,1)*was; work_*=(1-strip*.2)[...,None]      # the black strip under the window
work_[was]+=np.random.default_rng(1).normal(0,1.2,(was.sum(),1))
A=view['mirror'].copy(); at=np.array([1292.,447.]); A[:,2]+=uv[447,1292]-(A[:,:2]@at+A[:,2])
mu=np.stack([X,Y,np.ones_like(X)],2)@A.T.astype(np.float32); mm=cv2.remap(cv2.GaussianBlur(flag,(0,0),1.6),mu[...,0],mu[...,1],cv2.INTER_LINEAR).astype(np.float32)/255; mm=np.clip((mm-.35)/.55,0,1)
mi=cv2.remap(cv2.GaussianBlur(big,(0,0),.7),mu[...,0],mu[...,1],cv2.INTER_CUBIC).astype(np.float32)
o=np.clip(work_*(1-mm[...,None])+mi*mm[...,None],0,255).astype(np.uint8)
if len(sys.argv)>3: cv2.imwrite(sys.argv[3],o)
OUT=there([(755.5,914.1),(811.2,843.5),(866.9,782.3),(921.5,718.6),(976.2,654.6),(1026.6,597.6),(1085.6,530.8),(1140.1,469.4),(1194.4,410.8),(1243.7,372.9),(1308.5,310.1),(1381.5,247.9),(1430.8,217.3),(1488.5,192.4),(1568,163.5),(1684.2,137.1),(1829.3,119),(1993.2,101.7),(2175.9,89.3),(2362.1,83.8),(2547,82.2),(2724.1,78.7),(2866.2,75),(2983.2,79.3),(3097,89.8),(3203.7,111.4),(3286.5,133.4),(3335.8,155.9),(3363.9,180.2),(3379,207.1),(3390.9,260.7),(3408.3,351.3),(3424,445.8),(3433,507.7),(3438.7,566),(3447.2,616.6),(3453.7,654.7),(3458.5,697.1),(3464.8,757.8),(3474.1,806.6),(3488.6,862.7),(3504.7,917.9),(3516,974.2),(3522.6,1032),(3526.6,1091.1),(3529.3,1151),(3532.6,1211.4),(3533.6,1274.2),(3531.6,1338.1),(3523.3,1411.3),(3512.8,1481.1),(3200.5,1761.6),(3179.7,1779.3),(3137.1,1810.7),(3093.2,1842.9),(3048.8,1877.8),(2981.3,1926.3),(2924.6,1971.3),(2867.8,2012),(2792.1,2076.5),(2729.1,2128),(2653,2189.8),(2583.6,2247.1),(2557,2266.6),(2538,2273.3),(2008.7,2664.3),(1991,2665.7),(1973.3,2663.9),(1960,2658.8),(1942.4,2662.4),(1915.7,2664.3),(1881.8,2663.1),(1838.3,2658.3),(1746.5,2647.3),(1622.5,2624.8),(1551.6,2612),(1525.9,2595.9),(1437.5,2580.5),(1324.9,2556.6),(1246.4,2536.6),(1157.2,2512.7),(1046.7,2481.9),(937.2,2446.7),(829.2,2410.7),(722.3,2370.3),(616.5,2321.8),(553.8,2291.6),(513.3,2279.7),(482.4,2262.9),(451.1,2239.6),(428.2,2217.1),(404.8,2198.6),(381.8,2174.6),(358.6,2143.6),(340,2106.9),(329.2,2066.4),(320.7,2012.4),(313,1948.8),(305.2,1864),(296.9,1754.4),(296.8,1695.9),(299.6,1636.3),(306.7,1591.6),(323.2,1547),(352.7,1501.4),(384.1,1458.8),(411.4,1423.4),(434.7,1397.3),(441.5,1373.1),(451.2,1344),(463,1322.6),(467.6,1279.3),(475.6,1242.7),(480.8,1215.8),(472.1,1195.3),(462.2,1175.8),(464.6,1152.9),(471.9,1129.5),(477.5,1112.5),(485.6,1092.9),(496.2,1072.6),(524.8,1046.5),(561.2,1016.2),(620.9,975.7),(669.5,942.7),(692.9,932.8)])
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
region&=~((Y<395)&(X<1270)&(X>440)); region&=~(np.hypot(X-VALVE[0],Y-VALVE[1])<16)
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
door=np.zeros((H,W),np.float32); cv2.fillPoly(door,[np.array(there([(2682.7,1507.2),(3395.2,1101.6),(3379.9,1370.5),(3272,1700.6),(2555.1,2271.7),(2666.6,2094.8)])).astype(np.int32)],1.); door=cv2.GaussianBlur(door,(0,0),14)
low=cv2.GaussianBlur(cv2.erode(cv2.GaussianBlur(s_,(0,0),3),np.ones((45,45))),(0,0),16); s_=s_*(1-door)+np.minimum(s_,low+.012)*door; d=R-s_
sill=np.zeros((H,W),np.float32); cv2.fillPoly(sill,[np.array(there([(2602.3,2165.2),(2684.6,2093.6),(3019.6,1837.2),(3225.2,1663.2),(3322.7,1544.3),(3327.3,1635.6),(3290.7,1687.9),(3247.7,1722.6),(3204,1756.6),(3049.1,1874.3),(2868.2,2009),(2659,2181.7),(2561,2262.7)])).astype(np.int32)],1.); pm=np.maximum(pm,cv2.GaussianBlur(sill,(0,0),1.2)*(R>.12))
fine=lambda a,sg:cv2.bilateralFilter(a.astype(np.float32),9,sg,3.)
d=fine(d,.06); s_=fine(s_,.05)
# a parking line mirrored across the hollow of the door: carried on along the hollow
sh_=cv2.getAffineTransform(np.float32([(1300,835),(1600,735),(1300,900)]),np.float32([(1300,835),(1600,835),(1300,900)]))
t_=cv2.warpAffine(d,sh_,(W,H),flags=cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
box=t_[640:1010,1180:1760]; t2=t_.copy(); t2[640:1010,1180:1760]=median_filter(box[::1,::2],size=(3,101),mode='nearest').repeat(2,1)
back=cv2.warpAffine(t2,sh_,(W,H),flags=cv2.INTER_LINEAR|cv2.WARP_INVERSE_MAP); hol=np.zeros((H,W),np.float32)
cv2.fillPoly(hol,[np.array(there([(2789.8,1492.1),(3216.5,1267.8),(3212.8,1521),(3162.4,1689.6),(2772.5,1970.7)])).astype(np.int32)],1.); hol=cv2.GaussianBlur(hol,(0,0),12); d=d*(1-hol)+cv2.GaussianBlur(back,(0,0),1.5)*hol
# the same line mirrored in the sill, and in the corner behind the door
def patch(p,sg): m=np.zeros((H,W),np.float32); cv2.fillPoly(m,[np.array(p,np.int32)],1.); return cv2.GaussianBlur(m,(0,0),sg)
along=patch([(1440,876),(1590,826),(1590,868),(1440,918)],5); d=d*(1-along)+cv2.GaussianBlur(back,(0,0),.7)*along; s_=s_*(1-along)+np.minimum(s_,.02)*along
corner=patch([(1624,752),(1664,744),(1662,800),(1622,808)],3); y0,x0=700,1600
for v_ in(d,s_): v_[y0:860,x0:1690]=v_[y0:860,x0:1690]*(1-corner[y0:860,x0:1690])+cv2.GaussianBlur(median_filter(v_[y0:860,x0:1690],size=(91,5),mode='nearest'),(0,0),2)*corner[y0:860,x0:1690]
dot=np.exp(-((X-VALVE[0])**2+(Y-VALVE[1])**2)/2/7**2)[...,None]; c=c*(1-dot)+np.minimum(c,.10)*dot
# the shape of the doors is to be seen in white too: fine and middling differences of the photograph are drawn out
soft=lambda a,sg:cv2.GaussianBlur(a*pm,(0,0),sg)/np.maximum(cv2.GaussianBlur(pm.astype(a.dtype),(0,0),sg),1e-3)
d=np.maximum(d,np.minimum(d+np.clip(s_-.07,0,1)*1.1,.80))      # where white is mirrored the colour below it is no darker
wide,mean=soft(d,45),soft(d,6)
D=.655*np.clip(wide/.79,.3,1.3)**1.15*np.clip(mean/np.maximum(wide,.05),.3,1.25)**1.7*np.clip(d/np.maximum(mean,.05),.1,1.15)**2.4
base=np.stack([D*.08+s_*.8,D*.34+s_*.8,D*.86+s_*.8],2)
c=np.clip(c*(1-pm[...,None])+base*pm[...,None],0,1)

# ---- wheels: where the rims are, and the front one seen straight on
def ell(p): (x,y),(a,b),t=cv2.fitEllipse(np.array(p,np.float32)); return x,y,a/2,b/2,np.radians(t)
PF=[(2220.9,2502.8),(2232,2601),(2263.7,2642),(2301.3,2669.9),(2342.5,2667.1),(2383.3,2638.7),(2430.2,2554.5),(2464.9,2474.1),(2485.5,2399.3),(2496.4,2306.4),(2493.1,2230.4),(2477.4,2164.5),(2422.6,2097.9),(2381.2,2105.6),(2237.6,2375.9)]; F=ell(there(PF))
PR=[(3373,1664.2),(3370.4,1722),(3379.6,1769.2),(3389.2,1798.4),(3410.4,1814.9),(3441,1773.7),(3462.3,1706.9),(3477.6,1640.8),(3486.7,1551.3),(3480.4,1506.3),(3466.9,1472.2),(3447.3,1462.9),(3412.4,1496.3),(3394.5,1539.5),(3374.6,1624.3)]; Rr=ell(there(PR))
root=lambda e:(lambda c_,s_:np.array([[c_,-s_],[s_,c_]])@np.diag(e[2:4])@np.array([[c_,s_],[-s_,c_]]))(np.cos(e[4]),np.sin(e[4]))
RIMS=[np.array(q)*(W,H) for q in places['rims']]; rims=places['rims']; ring=np.array(rims[0])*(W,H); a=np.linspace(0,2*np.pi,72,endpoint=False); M=np.linalg.lstsq(np.c_[np.cos(a),np.sin(a)],ring-ring.mean(0),rcond=None)[0].T
M=root(F)@np.linalg.inv(root(ell(ring)))@M
n=512; y,x=(np.mgrid[0:n,0:n]+.5)/n*2-1; q=np.stack([x,-y],2)*1.08@M.T+np.array(F[:2])
fu=cv2.remap(uv,q[...,0].astype(np.float32),q[...,1].astype(np.float32),cv2.INTER_LINEAR); w0=cv2.remap(big,fu[...,0],fu[...,1],cv2.INTER_AREA).astype(np.float32)/255
g=np.minimum(w0[...,1],(w0[...,0]+w0[...,2])/2)*.4+w0.mean(2)*.6
yy,xx=np.mgrid[0:n,0:n]-(n-1)/2.; an=np.degrees(np.arctan2(yy,xx)); sm=cv2.GaussianBlur(g,(0,0),60)
wt=lambda k:np.clip((52-np.abs((an-45-k*-90+180)%360-180))/14,0,1)
q4=sum(np.rot90(g,k)*wt(k) for k in range(4))/np.maximum(sum(wt(k) for k in range(4)),1e-3)

# ---- the near tyres: drums behind the body, their skin unrolled from the photograph; what the car hides of it is carried on from what shows
turned,wheel,drum,way=(view[k] for k in('turned','wheel','drum','way')); NT,NS=2160,240
tyre=np.zeros((H,W,3),np.float32); TM=[]; SHIFT=[(0,0),(-20,-6)]      # the rear one stands a little further forward in the photograph
def unroll(k,seen,real):
    u=cv2.resize(drum[k],(NS,NT),interpolation=cv2.INTER_LINEAR); E,Q=ell(seen),ell(real); u2=(u[...,:2]-E[:2])@(root(Q)@np.linalg.inv(root(E))).T+np.array(Q[:2])
    t=cv2.remap(cv2.GaussianBlur(big,(0,0),.7),u2[...,0].astype(np.float32),u2[...,1].astype(np.float32),cv2.INTER_LINEAR).astype(np.float32)/255
    dark=t.mean(2); hue=t.max(2)-t.min(2); ok=(u[...,2]>.10)&(hue<.13)&(dark<.52)&(cv2.GaussianBlur(dark,(0,0),9)>.085); ok=cv2.erode(cv2.morphologyEx(ok.astype(np.uint8),cv2.MORPH_OPEN,np.ones((25,9))),np.ones((31,9)),borderValue=0)>0
    out=t.copy(); rows=ok.sum(0)>60
    for j in range(NS):
        jj=j if rows[j] else np.flatnonzero(rows)[np.argmin(abs(np.flatnonzero(rows)-j))]
        g=np.flatnonzero(ok[:,jj]); cut=np.flatnonzero(np.diff(g)>1); runs=np.split(g,cut+1); run=max(runs,key=len); n=len(run); at=np.arange(NT)
        d_=(at-run[0]+NT//2+n//2)%NT-NT//2-n//2+0; d_=np.where(d_<-(NT-n)//2,d_+NT,d_); f_=np.abs((d_+n-1)%(2*n-2)-(n-1)) if n>1 else 0*d_
        out[:,j]=np.where(ok[:,j,None],t[:,j],t[run[0]+f_,jj])
    g_=out.mean(2,keepdims=True); return g_*np.array([1.02,1.,.98]),ok
def turning(skin,ok):
    """The pattern of the tread, 1/16 of a turn without a seam: red as in the photograph, green what is left of it at speed."""
    s_=np.log(np.maximum(skin.mean(2),.01)); w=ok.astype(np.float32)
    d=s_-gaussian_filter1d(s_*w,36,axis=0,mode='wrap')/np.maximum(gaussian_filter1d(w,36,axis=0,mode='wrap'),1e-3)
    n,lap,at=130,12,95      # three grooves of the photograph
    d=np.where(ok,np.clip(d,-1.2,.35),0)[at:at+n+lap]; k=np.linspace(0,1,lap)[:,None]; d[:lap]=d[:lap]*k+d[n:n+lap]*(1-k); d=d[:n]
    d-=d.mean(0); way_=np.interp(np.linspace(0,1,128),[0,.4,1],[0,(.095-way[0])/(way[1]-way[0]),1])*(NS-1)
    d=cv2.remap(d.astype(np.float32),np.tile(way_[None],(n,1)).astype(np.float32),np.tile(np.arange(n)[:,None],(1,128)).astype(np.float32),cv2.INTER_LINEAR).T
    d=cv2.resize(np.hstack([d]*3),(768,128),interpolation=cv2.INTER_AREA)[:,256:512]*np.interp(np.arange(128),[8,30,46,54],[0,.4,.5,1])[:,None]
    g=np.random.default_rng(5).normal(0,1,(128,256)); g=gaussian_filter1d(gaussian_filter1d(g,17,axis=1,mode='wrap'),26,axis=0,mode='nearest'); g-=g.mean(1,keepdims=True); g=g/g.std()*.22*np.interp(np.arange(128),[0,40,60],[.25,.35,1])[:,None]
    e=lambda v:np.clip(.502+(np.exp(v)-1)/2,0,1)
    cv2.imwrite(f'{assets}/tex/tread.png',(np.dstack([np.full_like(d,.502),e(g),e(d*1.4)])*255).round().astype(np.uint8),[cv2.IMWRITE_PNG_COMPRESSION,9])
for k,real in((0,PF),(1,PR)):
    skin_,ok_=unroll(k,view['rim_seen'][k].astype(np.float32),real)
    if k: turning(skin_,ok_)
    skin_=np.exp(gaussian_filter1d(np.log(np.maximum(skin_,.01)),70,axis=0,mode='wrap'))      # the pattern turns in a layer of its own
    if len(sys.argv)>3: cv2.imwrite(sys.argv[3]+f'.skin{k}.png',np.hstack([skin_*255,ok_[...,None]*np.full(3,255.)]))
    mv=np.float32([[1,0,SHIFT[k][0]],[0,1,SHIFT[k][1]]]); mask=(wheel==3+k).astype(np.uint8); mask=cv2.morphologyEx(mask,cv2.MORPH_CLOSE,np.ones((25,25)))
    big_=cv2.GaussianBlur(cv2.resize(mask.astype(np.float32),(W*2,H*2),interpolation=cv2.INTER_LINEAR),(0,0),2.4); soft_=cv2.resize(np.clip((big_-.5)*3.2+.35,0,1),(W,H),interpolation=cv2.INTER_AREA)
    t_=turned.copy(); hole=(wheel!=3+k)
    for _ in range(4):      # a few pixels beyond the edge, for a clean one
        for ax,sg in((0,1),(0,-1),(1,1),(1,-1)): n_=np.roll(t_,sg,ax); h_=np.roll(hole,sg,ax); go=hole&~h_; t_[go]=n_[go]; hole=hole&~go
    u=(t_[...,0]+np.pi)/(2*np.pi)*(NT-1); v=(t_[...,1]-way[0])/(way[1]-way[0])*(NS-1)
    im=cv2.remap(skin_.astype(np.float32),v.astype(np.float32),u.astype(np.float32),cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
    under=np.clip(-np.sin(t_[...,0])-.80,0,.2)/.2*np.clip((v/(NS-1)-.42)/.12,0,1); im=im*(1-.45*under)[...,None]      # the tread turns to the road
    E=ell(RIMS[k].astype(np.float32)); q=np.stack([X-E[0],Y-E[1]],2)@np.linalg.inv(root(E)).T; rr=np.hypot(q[...,0],q[...,1]); im=im*np.clip((rr-.99)/.05,0,1)[...,None]+.045*(1-np.clip((rr-.99)/.05,0,1))[...,None]
    im=cv2.warpAffine(im,mv,(W,H)); m_=cv2.warpAffine(soft_,mv,(W,H)); tyre=np.where(m_[...,None]>0,im,tyre); TM.append(m_)
# the wheel houses are dark where the tyre of the flat picture stood
for k in(0,1):
    E=ell(places['tyres'][k]*np.array([W,H])); q=np.stack([X-E[0]-SHIFT[k][0],Y-E[1]-SHIFT[k][1]],2)@np.linalg.inv(root(E)).T; well=np.clip((1.45-np.hypot(q[...,0],q[...,1]))/.05,0,1)*(1-pm)*(q[...,0]>-1.6)*(cv2.GaussianBlur(al,(0,0),2)>.02)
    c=c*(1-well[...,None])+np.minimum(c,.045)*well[...,None]; front_=al*(1-well)
    T=TM[k]*(1-front_); a_=np.maximum(al,T); c=(c*(al*(1-T))[...,None]+tyre*T[...,None])/np.maximum(al*(1-T)+T,1e-3)[...,None]; al=np.maximum(al*(1-T)+T,0)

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
for i_ in(1,2): gl[...,i_]=cv2.GaussianBlur(gl[...,i_],(0,0),7)      # no steps where the model has an edge
put('gloss_air_ev.png',half(gl,512,256))
turn=lambda p,deg:cv2.warpAffine(p,cv2.getRotationMatrix2D((n/2-.5,n/2-.5),deg,1),(n,n),flags=cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
q4=q4.astype(np.float32)*1.25
put('rim_air_ev.png',cv2.merge([np.hstack([half(np.mean([turn(q4,t) for t in np.linspace(-b/2,b/2,1+2*b)],0),256,256) for b in(0,10,24,45)])]*3))

# ---- the places
p = places
spot = lambda q: [round(q[0] * 1800), round(q[1] * 1119)]
design = lambda q: np.array([VIEW[0] + q[0] * VIEW[2], VIEW[1] + q[1] * VIEW[3]])
on = lambda e: [round(float(v), 3 if i == 4 else 1) for i, v in enumerate((e[0] * 1800 / W, e[1] * 1119 / H, e[2] * 1800 / W, e[3] * 1119 / H, e[4]))]
rims = [on(ell(q.astype(np.float32) + d)) for q, d in zip(RIMS, np.float32(SHIFT))]
# outer faces of the tyres
face = [np.array([design((x + d[0] / W, y + d[1] / H)) for x, y in t]) for t, d in zip(places['tyres'], SHIFT)]
middle, half = [(f.max(0) + f.min(0)) / 2 for f in face], [(f.max(0) - f.min(0)) / 2 for f in face]
tread = ((-38.4, 61.4, 37, 23), (-31.4, 35.1, 25, 20))   # of the part that touches the road, from the middle of the face
tyres = [round(float(v), 1) for f, h, t in zip(middle, half, tread) for v in (*f, *h, f[0] + t[0], f[1] + t[1], t[2], t[3])]
a = cv2.resize(al.astype(np.float32), (900, 560))
edge = lambda y: np.flatnonzero(a[int(y - VIEW[1])] > .5)[[0, -1]] + VIEW[0]
outline = [int(edge(286)[0]), int(edge(350)[0]), int(max(edge(y)[1] for y in (280, 300, 320)))]
entry = dict(
    plate=[v for x, y in plate for v in spot((x / W, y / H))], headlights=[[782, 636, 140, 1], [232, 588, 85, .8]],
    daylights=[spot((x / W, y / H)) + [46, .21] for x, y in zip(np.linspace(328, 945, 27), np.interp(np.linspace(328, 945, 27), (318, 350, 400, 450, 500, 550, 600, 700, 800, 950), (476, 480, 486, 490, 493, 495, 496, 497, 495, 488)))],
    stance=dict(wheelbase=round(2.01 * SCALE, 3), radius=round(.254 * SCALE, 3), rolls=.254, outside=.02, inside=round(1.29 * SCALE, 3), tread=round(.144 * SCALE, 3),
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
