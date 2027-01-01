# Harrow Falls, built from code. One model, and every picture of the city is taken of it.
import math,random,numpy as np
R=random.Random(7)
def lerp(a,b,t):return a+(b-a)*t
def ss(a,b,x):
    t=np.clip((np.asarray(x,float)-a)/(b-a),0,1);return t*t*(3-2*t)
def spline(P,n=24):
    P=[np.array(p,float) for p in P];Q=[2*P[0]-P[1]]+P+[2*P[-1]-P[-2]];o=[]
    for i in range(1,len(Q)-2):
        a,b,c,d=Q[i-1:i+3]
        for k in range(n):
            t=k/n;o.append(.5*((2*b)+(c-a)*t+(2*a-5*b+4*c-d)*t*t+(3*b-a-3*c+d)*t**3))
    o.append(P[-1]);return np.array(o)
RIVER=spline([(3,135),(3,119),(5,108),(-3,96),(-6,86),(4,74),(7,62),(2,50),(4,40),(-6,33.5),(-21,30),(-28,21),(-22,11),(-6,7),(14,9),(34,7),(60,12),(90,10)])
def near(P,x,y):
    x=np.asarray(x,float);y=np.asarray(y,float);d=np.full(x.shape,1e9)
    for a,b in zip(P[:-1],P[1:]):
        v=b-a;L=v@v+1e-9;t=np.clip(((x-a[0])*v[0]+(y-a[1])*v[1])/L,0,1);d=np.minimum(d,np.hypot(x-a[0]-t*v[0],y-a[1]-t*v[1]))
    return d
G=np.random.RandomState(3).rand(64,64)
def noise(x,y,s):
    x=np.asarray(x,float)/s+100;y=np.asarray(y,float)/s+100;i=np.floor(x).astype(int);j=np.floor(y).astype(int);u=x-i;v=y-j;u=u*u*(3-2*u);v=v*v*(3-2*v);g=lambda a,b:G[a%64,b%64]
    return (g(i,j)*(1-u)+g(i+1,j)*u)*(1-v)+(g(i,j+1)*(1-u)+g(i+1,j+1)*u)*v
CLIFF=lambda x,y:np.asarray(y)+(noise(x,np.zeros_like(np.asarray(x,float)),9)-.5)*9+np.abs(np.asarray(x)-3)*-.10
def height(x,y,river=True):
    x=np.asarray(x,float);y=np.asarray(y,float)
    z=1.3+1.5*(noise(x,y,13)-.35)
    z=z+10.5*np.exp(-((x-31)**2/210+(y-50)**2/170))
    z=z+3.4*ss(12,24,x)*ss(66,80,y)*(.45+noise(x+40,y,16))
    flat=np.exp(-(((x+22)/17)**4+((y-50)/14)**4));z=z*(1-flat)+1.5*flat
    flat=np.exp(-(((x+33)/20)**4+((y-83)/13)**4));z=z*(1-flat)+1.6*flat
    z=z+21*ss(109,115,CLIFF(x,y))+5*ss(112,140,y)*noise(x,y,11)
    z=z+14*ss(44,75,np.abs(x))*(.3+noise(x,y,21))*ss(25,60,y)
    if river:
        d=near(RIVER,x,y);top=ss(112,116,y);bed=np.where(y>114.5,20.2,-1.8);z=bed+(z-bed)*ss(2.0,5.2,d)
    return z
H=lambda x,y:float(height(np.array([x]),np.array([y]))[0])
class Mesh:
    def __init__(s):s.v=[];s.f=[];s.c=[]
    def face(s,P,col):
        i=len(s.v);s.v+=[tuple(map(float,p)) for p in P];s.f.append(tuple(range(i,i+len(P))));s.c.append(col)
SOLID=Mesh();LIT=Mesh()
def rgb(h,k=1):
    h=h.lstrip('#');return tuple(min(1,(int(h[i:i+2],16)/255)**2.2*k) for i in(0,2,4))
class At:
    """A place to build on: its own axes, turned and put on the ground."""
    def __init__(s,x,y,rot=0,z=None,m=SOLID):s.x,s.y,s.a,s.m=x,y,math.radians(rot),m;s.z=H(x,y) if z is None else z
    def p(s,u,v,w):c,q=math.cos(s.a),math.sin(s.a);return(s.x+u*c-v*q,s.y+u*q+v*c,s.z+w)
    def box(s,u,v,w,a,b,h,col,top=None,m=None):
        m=m or s.m;A,B=a/2,b/2;q=[s.p(u-A,v-B,w),s.p(u+A,v-B,w),s.p(u+A,v+B,w),s.p(u-A,v+B,w),s.p(u-A,v-B,w+h),s.p(u+A,v-B,w+h),s.p(u+A,v+B,w+h),s.p(u-A,v+B,w+h)]
        for f in((0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)):m.face([q[i] for i in f],col)
        m.face([q[i] for i in(4,5,6,7)],top or col)
    def gable(s,u,v,w,a,b,h,col,over=.18,wall=None):
        """A roof with its ridge along u."""
        A,B=a/2+over,b/2+over;e=w-over*h/(b/2);P=[s.p(u-A,v-B,e),s.p(u+A,v-B,e),s.p(u+A,v+B,e),s.p(u-A,v+B,e),s.p(u-A,v,w+h),s.p(u+A,v,w+h)];t=.12
        s.m.face([P[0],P[1],P[5],P[4]],col);s.m.face([P[2],P[3],P[4],P[5]],tuple(c*.82 for c in col))
        for k in(-1,1):
            x=u+k*a/2;s.m.face([s.p(x,v-b/2,w),s.p(x,v+b/2,w),s.p(x,v,w+h*.97)][::k],wall or col)
        s.m.face([P[0],P[4],P[3]],tuple(c*.5 for c in col));s.m.face([P[1],P[2],P[5]],tuple(c*.5 for c in col))
    def cyl(s,u,v,w,r,h,col,n=12,r2=None,top=None):
        r2=r if r2 is None else r2;a=[(math.cos(i*2*math.pi/n),math.sin(i*2*math.pi/n)) for i in range(n)]
        for i in range(n):
            j=(i+1)%n;s.m.face([s.p(u+a[i][0]*r,v+a[i][1]*r,w),s.p(u+a[j][0]*r,v+a[j][1]*r,w),s.p(u+a[j][0]*r2,v+a[j][1]*r2,w+h),s.p(u+a[i][0]*r2,v+a[i][1]*r2,w+h)],col)
        if r2>.02:s.m.face([s.p(u+q[0]*r2,v+q[1]*r2,w+h) for q in a],top or col)
    def wall(s,side,a,b,x,w,ww,hh,col,out=.03,m=None):
        """A flat piece on one of the four walls. x runs along that wall."""
        A,B=a/2+out,b/2+out;f={0:lambda t,z:s.p(t,-B,z),1:lambda t,z:s.p(A,t,z),2:lambda t,z:s.p(-t,B,z),3:lambda t,z:s.p(-A,-t,z)}[side]
        (m or s.m).face([f(x-ww/2,w),f(x+ww/2,w),f(x+ww/2,w+hh),f(x-ww/2,w+hh)],col)
    def beam(s,p,q,t,col):
        p,q=np.array(p,float),np.array(q,float);d=q-p;L=np.linalg.norm(d)+1e-9;d/=L;up=np.array([0,0,1.]) if abs(d[2])<.9 else np.array([1.,0,0]);a=np.cross(d,up);a/=np.linalg.norm(a);b=np.cross(d,a);o=[(-1,-1),(1,-1),(1,1),(-1,1)];P=[p+(a*i+b*j)*t/2 for i,j in o];Q=[q+(a*i+b*j)*t/2 for i,j in o]
        for i in range(4):
            j=(i+1)%4;s.m.face([s.p(*P[i]),s.p(*P[j]),s.p(*Q[j]),s.p(*Q[i])],col)
DARK=rgb('#1E2226');BOARD=[rgb('#8A6A42'),rgb('#6F5335'),rgb('#9A7C52')];GLASS=rgb('#4C646C');PALE=rgb('#8FA3A6');GLOW=(1,.62,.2)
def window(o,side,a,b,x,w,ww=.3,hh=.42,lit=False):
    if lit:o.wall(side,a,b,x,w,ww,hh,GLOW,.04,LIT);return
    k=R.random();o.wall(side,a,b,x,w,ww+.08,hh+.08,tuple(c*.55 for c in rgb('#4A4238')),.02);o.wall(side,a,b,x,w+.04,ww,hh,DARK if k<.45 else GLASS,.035)
    if k<.22:
        for i in range(2):o.wall(side,a,b,x,w+.07+i*.18,ww+.16,.1,R.choice(BOARD),.06)
    elif k>.85:o.wall(side,a,b,x-ww*.2,w+hh*.45,ww*.4,hh*.5,PALE,.045)
def dirty(c,k=.16):q=1-R.random()*k;return tuple(v*q*(1-R.random()*.05) for v in c)
WALLS=[rgb(h) for h in('#C9B58E','#B7A48A','#9DA79C','#B98F6A','#A3AAB0','#C7A56B','#A86F55','#8E9A86','#D0C6AC')];ROOFS=[rgb(h) for h in('#6E3B2C','#54463D','#454C52','#75492F','#565648','#5C4338','#4B4740','#62584A')]
def house(x,y,rot,wall=None,roof=None,w=2.1,d=1.7,h=1.25,lit=False,porch=True,chim=True):
    if wall is None and R.random()<.17:return burnt(x,y,rot,w,d,h)
    hole=wall is None and R.random()<.3
    o=At(x,y,rot);o.z-=.15;wall=dirty(wall or R.choice(WALLS));roof=dirty(roof or R.choice(ROOFS));o.box(0,0,-1.2,w,d,h+1.35,wall);o.gable(0,0,h+.15,w,d,.95,roof,wall=wall)
    for u in(-.55,.55):window(o,0,w,d,u*w/2.1,.62,lit=lit)
    o.wall(0,w,d,0,.15,.36,.72,rgb('#3A261A'))
    for q in(1,3):window(o,q,w,d,0,.62,lit=lit and q==1)
    if hole:
        u=R.uniform(-.3,.3)*w;f=lambda a,t:o.p(u+a,-d/2*(1-t),h+.19+.95*t)
        o.m.face([f(-.36,.2),f(.3,.14),f(.42,.66),f(.05,.82),f(-.3,.62)],DARK)
        for k in(-.18,.12):o.beam((u+k,-d/2*.86,h+.19+.95*.14+.04),(u+k+.04,-d/2*.22,h+.19+.95*.78+.04),.06,rgb('#5A4028'))
    if R.random()<.35 and wall is not None:o.wall(0,w,d,0,.1,.5,.85,R.choice(BOARD),.05)
    if chim:o.box(w*.28,d*.18,h+.3,.26,.26,1.0,rgb('#6A4436'))
    if porch:o.box(0,-d/2-.28,.05,w*.62,.5,.1,rgb('#7A6246'));o.box(0,-d/2-.28,.95,w*.66,.6,.08,roof);[o.box(k*w*.28,-d/2-.5,.1,.07,.07,.9,rgb('#B9AC92')) for k in(-1,1)]
    return o
def burnt(x,y,rot,w=2.1,d=1.7,h=1.25):
    o=At(x,y,rot);o.z-=.1;c=rgb('#2C2622');o.box(0,0,-1,w+.2,d+.2,1.06,rgb('#3A332C'))
    for u,v,a,b in((0,-d/2,w,.12),(0,d/2,w,.12),(-w/2,0,.12,d),(w/2,0,.12,d)):
        for k in range(4):t=(k-1.5)/4;o.box(u+(a*t if a>b else 0),v+(b*t if b>a else 0),0,a/4 if a>b else a,b/4 if b>a else b,h*R.uniform(.25,1.1),tuple(q*R.uniform(.8,1.4) for q in c))
    for i in range(5):o.beam((R.uniform(-1,1)*w*.5,R.uniform(-1,1)*d*.5,.05),(R.uniform(-1,1)*w*.5,R.uniform(-1,1)*d*.5,h*R.uniform(.5,1.3)),.1,rgb('#1E1A18'))
    o.box(w*.28,d*.18,0,.3,.3,h+1.1,rgb('#5A4038'));return o
def dead(x,y,s=1.):
    o=At(x,y,R.uniform(0,360));c=rgb(R.choice(['#4A4C44','#5A4038','#3E4650','#5C5A46','#6A3A34']));k=.62*s;o.z+=.12
    for u in(-.07,.07):o.box(u*k*1.4,0,0,.1*k,.12*k,.45*k,rgb('#2C2A28'))
    o.box(0,0,.42*k,.36*k,.2*k,.5*k,c);o.box(0,0,.94*k,.24*k,.24*k,.27*k,rgb('#93A075'));o.box(0,0,1.17*k,.26*k,.26*k,.08*k,rgb('#3A3028'))
    for u in(-.2,.2):o.box(u*k,-.2*k,.74*k,.09*k,.42*k,.09*k,rgb('#93A075'))
def sign(o,a,b,w,text,col,ww=None,hh=.5,ink=rgb('#F0E2BC')):
    """A sign on the front. The words are put on later as real letters."""
    ww=ww or a*.8;o.box(0,-b/2-.08,w,ww,.1,hh,col);SIGNS.append((o,-b/2-.15,w+hh/2,text,hh*.66,ww*.9,ink))
SIGNS=[]
def tower(x,y,rot,w,d,n,wall,trim=None,ruin=0,ivy=0,name=None,fh=.95,lit=None,plain=False,roof=True):
    o=At(x,y,rot);o.z-=.1;wall=dirty(wall);trim=trim or tuple(c*.55 for c in wall);g=1.15;o.box(0,0,-1,w,d,g+1,tuple(c*.72 for c in wall));o.box(0,0,g,w+.16,d+.16,.14,trim);top=n
    for f in range(n):
        z=g+.14+f*fh;cut=ruin and f>=n-ruin
        if cut:
            k=(f-(n-ruin)+1)/ruin;ww=w*(1-.55*k);o.box(-(w-ww)/2,0,z,ww,d,fh*(.75 if f==n-1 else 1),wall,rgb('#3A332C'));o.box(0,0,z-.06,w*(1.02-.4*k+.25),d,.12,trim)
            for i in range(4):o.beam((w/2-R.random()*w*.5*k,-d/2+R.random()*d,z),(w/2-R.random()*w*.5*k+.1,-d/2+R.random()*d,z+.4+R.random()*.6),.05,rgb('#5A3A26'))
            a,c=ww,-(w-ww)/2
        else:o.box(0,0,z,w,d,fh,wall,rgb('#4A453C'));a,c=w,0
        for side,L in((0,a),(1,d),(3,d)):
            m=max(1,int(L/.62))
            for i in range(m):
                u=(i+.5)*L/m-L/2+(c if side==0 else 0)
                if not(cut and side==1):window(o,side,w,d,u,z+.24,min(.34,L/m*.6),.5,lit=bool(lit and(f,i,side) in lit))
    z=g+.14+n*fh
    if not ruin and roof:
        o.box(0,0,z,w+.22,d+.22,.18,trim);o.box(0,0,z+.18,w-.1,d-.1,.02,rgb('#57524A'))
        for i in range(R.randint(1,3)):o.box((R.random()-.5)*w*.6,(R.random()-.5)*d*.6,z+.2,.4+R.random()*.5,.4+R.random()*.4,.3+R.random()*.35,rgb('#7C7B72'))
        if R.random()<.4:
            u,v=w*.2,d*.1
            for i,j in((-1,-1),(1,-1),(1,1),(-1,1)):o.beam((u+i*.3,v+j*.3,z+.1),(u+i*.24,v+j*.24,z+1),.06,rgb('#3A2F26'))
            o.cyl(u,v,z+1,.44,.75,rgb('#7A5638'),10);o.cyl(u,v,z+1.75,.48,.35,rgb('#4A3A30'),10,.02)
    nn=max(2,int(w/.9))
    for i in range(nn):o.wall(0,w,d,(i+.5)*w/nn-w/2,.12,w/nn*.72,.72,DARK if R.random()<.5 else GLASS)
    if name:sign(o,w,d,g-.06,name,rgb('#3B2C24'),w*.92,.52)
    if ivy:IVY.append((o,w,d,z*.8,ivy))
    o.top=z;return o
IVY=[];TREES=[];CARS=[]
def car(x,y,rot,col=None,dz=.08):CARS.append((x,y,rot));o=At(x,y,rot);o.z+=dz;c=dirty(col or rgb(R.choice(['#7A4A2E','#5B6A70','#8A7A4A','#6E3A2C','#7F7F76','#4F5B4C'])),.3);o.box(0,0,.12,1.15,.52,.24,c);o.box(-.05,0,.36,.62,.46,.2,DARK,c);[o.cyl(u,v,.02,.13,.1,DARK,8) for u in(-.36,.36) for v in(-.24,.24)]
ROADS=[]
def road(P,w=1.5,line=True,col='#57554E'):Q=spline(P,16);ROADS.append((Q,w,line,rgb(col)));return Q
