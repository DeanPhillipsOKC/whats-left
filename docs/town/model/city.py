from world import *
OCC=[]
def taken(x,y,r):return any((x-a)**2+(y-b)**2<(r+c)**2 for a,b,c in OCC)
def claim(x,y,r):OCC.append((x,y,r))
MAIN=road([(70,20),(48,17),(34,18.5),(21,16.5),(9,18.5),(-3,15.5),(-13,17.5),(-15.5,25),(-13,32),(-14,39),(-17,46),(-22,53),(-26,62),(-29,72),(-36,79)],1.9)
LOOP=road([(9,18.5),(11.5,24.5),(3,28.3),(-7,25.5),(-15.2,24)],1.5)
CROSS=road([(-62,44),(-42,47),(-30,47.5),(-17,46),(-6,49.5),(2,50.5),(11,50),(19,47),(25,43),(34,41.5),(41,46),(40,54),(33,57.5),(25,53.5)],1.8)
NORTH=road([(-46,57),(-36,57.5),(-24,57.5),(-13,58.5),(-6,56),(-6,49.5)],1.6)
WEST=road([(-37,79),(-37.5,70),(-36,57.5),(-35,48),(-37,38),(-50,33)],1.6)
UP=road([(34,18.5),(43,27),(42,36),(34,41.5)],1.5)
YARD=road([(-60,76),(-47,78),(-36,79),(-25,76),(-14,78),(-11,70),(-13,58.5)],1.6)
FARM=road([(25,53.5),(18,60),(19,70),(23,76),(33,82.5),(45,83),(66,79)],1.4,False,'#8A7350')
LANE=road([(23,76),(20,86),(23,95),(17.5,101)],1.2,False,'#8A7350')
RAIL=spline([(-80,88),(-52,87),(-34,84.5),(-18,85.5),(-5,90.5),(8,93),(28,92.5),(48,97),(80,101)],20)
onroad=lambda x,y,m=0:any(near(Q,np.array([x]),np.array([y]))[0]<w/2+m for Q,w,_,_ in ROADS)
wet=lambda x,y,m=3.6:near(RIVER,np.array([x]),np.array([y]))[0]<m
rail=lambda x,y,m=1.6:near(RAIL,np.array([x]),np.array([y]))[0]<m
def facing(x,y):
    """Turn a building so that its front looks at the nearest road."""
    b=(1e9,0)
    for Q,w,_,_ in ROADS:
        d=np.hypot(Q[:,0]-x,Q[:,1]-y);i=int(d.argmin())
        if d[i]<b[0]:b=(d[i],math.degrees(math.atan2(Q[i,1]-y,Q[i,0]-x))+90)
    return b[1]
PLACE={}
def put(id,x,y,r=1.9):PLACE[id]=(x,y);claim(x,y,r);return x,y
C=rgb
# ---------- Willow Bend ----------
x,y=put('home',2.5,22.4,2.6);o=house(x,y,-8,C('#E2B04E'),C('#8C3B26'),2.7,2.1,1.5,lit=True);
for i in range(15):
    a=math.radians(i*24+10);u,v=3.1*math.cos(a),2.6*math.sin(a)
    if not(-2.1<a-4.7<.25 and abs(u)<.8):o.box(u,v,-.3,.12,.5,1.05,C('#C9BB98'))
o.beam((1.9,1.2,0),(1.9,1.2,3.6),.09,C('#4A3A2A'));o.box(2.3,1.2,2.9,.8,.04,.55,C('#B8361D'))
x,y=put('miller',-8.5,20.7);house(x,y,10,C('#C4CDB9'),C('#5B4A42'),2.4,1.9,1.35)
x,y=put('bell',6.5,31.0,1.7);house(x,y,facing(x,y),C('#9FB0BB'),C('#7A3B2C'),2.3,1.8,1.35)
def diner(x,y,rot,name):
    o=At(x,y,rot);o.z-=.1;o.box(0,0,-1,3.3,1.9,2.15,dirty(C('#C7CEC6'),.1));o.box(0,0,1.15,3.5,2.1,.2,C('#B03A26'));o.wall(0,3.3,1.9,-.35,.38,2.3,.6,C('#2C3B42'));[o.wall(0,3.3,1.9,-1.1+i*.5,.38,.06,.6,C('#C7CEC6'),.05) for i in range(4)];o.wall(0,3.3,1.9,1.25,0,.5,.95,C('#7E2E22'));o.beam((-.9,.3,1.3),(-.9,.3,2.1),.09,DARK);o.beam((.9,.3,1.3),(.9,.3,2.1),.09,DARK);o.box(0,.3,2.0,2.5,.18,.8,C('#E3AE3C'));SIGNS.append((o,.2,2.4,name,.62,2.2,C('#3A1A12')))
def shop(x,y,rot,name,wall,band,w=2.9,d=2,h=1.75):
    o=At(x,y,rot);o.z-=.1;o.box(0,0,-1,w,d,h+1,dirty(wall,.1));o.box(0,0,h,w+.16,d+.16,.16,tuple(c*.5 for c in wall));o.wall(0,w,d,-w*.22,.25,w*.4,.7,C('#2C3B42'));o.wall(0,w,d,w*.28,0,.5,.95,C('#33281F'));o.box(0,-d/2-.1,1.12,w*.96,.12,.5,band);SIGNS.append((o,-d/2-.17,1.37,name,.36,w*.88,C('#F4E9C8')));return o
def cross(o,z,s,col,y=0,plate=C('#E8E6DA')):o.box(0,y,z,s,.16,s,plate);o.box(0,y-.1,z+s*.12,s*.24,.1,s*.76,col);o.box(0,y-.1,z+s*.38,s*.76,.1,s*.24,col)
def church(x,y,rot,wall,roof,s=1.,round_=False):
    o=At(x,y,rot);o.z-=.1;w=dirty(wall,.08);o.box(0,.7*s,-1,2*s,3*s,1+1.7*s,w)
    q=At(*o.p(0,.7*s,0)[:2],rot+90,o.z);q.gable(0,0,1.7*s,3*s,2*s,1.25*s,roof,wall=w);o.box(0,-1.1*s,-1,1.05*s,1.05*s,1+3.1*s,w);o.cyl(0,-1.1*s,3.1*s,.82*s,2.3*s,roof,4 if not round_ else 8,.02);o.beam((0,-1.1*s,5.3*s),(0,-1.1*s,6.1*s),.09,DARK);o.beam((-.25*s,-1.1*s,5.8*s),(.25*s,-1.1*s,5.8*s),.09,DARK);o.box(0,-1.64*s,0,.5*s,.08,.95*s,C('#4A2C1C'));o.box(0,-1.64*s,1.9*s,.36*s,.06,.6*s,DARK)
    for k in(-1,0,1):o.wall(1,2*s,3*s,k*.9*s+.7*s,.6*s,.3,.75,C('#3F5A63'));o.wall(3,2*s,3*s,k*.9*s-.7*s,.6*s,.3,.75,C('#3F5A63'))
x,y=put('ruby',-9.5,13.2,2.1);diner(x,y,facing(x,y),'DINER')
x,y=put('corner',5.3,14.6);o=shop(x,y,facing(x,y),'PHARMACY',C('#D6D5C6'),C('#2F7D54'));cross(o,1.9,.95,C('#2F7D54'),-.3)
x,y=put('nails',15.0,20.9);shop(x,y,facing(x,y),'NAILS & MORE',C('#B27B3E'),C('#4E3926'))
x,y=put('anne',14.6,27.2,2.6);church(x,y,facing(x,y),C('#DCD6C2'),C('#4C4F5C'))
# ---------- Copper Square ----------
PL=(-22.6,47.9)
x,y=put('bank',-26.0,51.6,2.5);o=tower(x,y,-12,4.3,3.6,9,C('#98A3A2'),name='FIRST BANK')
x,y=put('office',-14.3,51.4,2.4);tower(x,y,-18,3.7,3.6,12,C('#BDAF8C'),ruin=3,name='THE MERIDIAN')
x,y=put('hotel',-31.4,45.0,2.5);tower(x,y,4,4.3,3.5,8,C('#A5523A'),C('#CDBE9C'),ivy=1,name='HOTEL ASTOR')
x,y=put('store',-26.6,38.8,2.9);tower(x,y,facing(x,y),5.0,3.2,3,C('#86998F'),name='HALE\u2019S')
x,y=put('police',-10.6,42.9,2.3);o=shop(x,y,-70,'POLICE',C('#8793A3'),C('#26385A'),3.5,2.6,2.2);o.beam((1.3,0,2.2),(1.3,0,4.3),.07,DARK);o.box(1.75,0,3.7,.85,.04,.5,C('#B8361D'))
x,y=put('grill',-20.2,42.3,2.2);diner(x,y,facing(x,y),'GRILL')
# the clock tower in the middle of the square
x,y=-22.4,47.4
claim(-21.3,48.6,1.5);o=At(-21.0,49.0,20);o.box(0,0,-.5,2,2,.8,C('#8D8672'));o.box(0,0,.3,1.25,1.25,6.4,C('#A4603F'));o.box(0,0,6.6,1.6,1.6,1.7,C('#B9AE93'));[o.cyl(0,0,0,0.001,.001,DARK,3)]
for sd in range(4):o.wall(sd,1.6,1.6,0,6.8,1.25,1.25,C('#F0E4BE'),.03);o.wall(sd,1.6,1.6,.02,7.35,.09,.6,DARK,.06);o.wall(sd,1.6,1.6,.2,7.38,.42,.09,DARK,.06)
o.cyl(0,0,8.3,1.2,2.2,C('#4F8A78'),4,.02)
for _x,_y in list(PLACE.values()):claim(_x,_y-2.6,1.25)
NAMES=['CAFE','BOOKS','LOANS','SHOES','LAW','TAX','RADIO','HATS','MUSIC','TAILOR','FLOWERS','CIGARS']
r=random.Random(21)
cells=[(-22+ (i*1.7+(j%2)*.9)*math.cos(.2)-j*1.8*math.sin(.2),50.5+(i*1.7+(j%2)*.9)*math.sin(.2)+j*1.8*math.cos(.2)) for i in range(-14,15) for j in range(-10,11)];r.shuffle(cells)
for x,y in cells:
    x+=r.uniform(-.5,.5);y+=r.uniform(-.5,.5);w=r.uniform(2.2,3.2);d=r.uniform(2.1,2.8);e=math.hypot((x+21.5)/19,(y-51)/13.5)
    if e>1.05 or taken(x,y,w*.52) or onroad(x,y,w*.47) or wet(x,y,5.0):continue
    near_=near(MAIN,np.array([x]),np.array([y]))[0];n=max(2,int(min(r.gauss(12*(1-e)+2.4,2.),1.6+max(0,y-39)*.5)));
    claim(x,y,w*.52);tower(x,y,facing(x,y) if e<.9 else facing(x,y),w,d,n,C(r.choice(['#8C8878','#8B6450','#74807E','#9A5A44','#A89B7B','#6F7B84','#B3A17A','#7E6B58'])),ruin=(r.randint(1,3) if n>5 and r.random()<.33 else 0),ivy=1 if r.random()<.28 else 0,name=r.choice(NAMES) if n<7 else None)
# ---------- Mercy Hill ----------
x,y=put('mercy',31.5,50.6,4.2);o=tower(x,y,-3,6.2,3.6,7,C('#D3CDB8'),C('#8B8676'),name='MERCY HOSPITAL',roof=False);o.box(-4.3,.3,-1.5,2.6,3,5.2,C('#C6BFA8'));o.box(4.3,.3,-1.5,2.6,3,4.3,C('#C6BFA8'));cross(o,o.top+.2,2.1,C('#B8281A'),-.9);o.beam((-.7,-.6,o.top),(-.7,-.8,o.top+1),.1,DARK);o.beam((.7,-.6,o.top),(.7,-.8,o.top+1),.1,DARK)
for k in(-1,1):
    for f in range(3):
        for i in range(3):o.wall(0,10.9,3,k*4.3+(i-1)*.75,.4+f*1.05,.42,.5,DARK if R.random()<.6 else GLASS,.02+.0)
x,y=put('lincoln',19.6,42.3,2.9);o=At(x,y,facing(x,y));o.z-=.1;w=C('#A04A33');o.box(0,0,-1.5,4.8,2.3,3.7,w);o.box(0,0,2.2,5,2.5,.18,C('#CDBE9C'));o.box(0,-.25,-1,1.5,2.4,4.2,C('#AE5840'));o.cyl(0,-.2,3.2,1.25,.9,C('#CDBE9C'),4,.02);o.box(0,-1.5,0,.6,.06,1,C('#2F4F3A'));SIGNS.append((o,-1.49,2.35,'SCHOOL',.5,1.4,C('#F4E9C8')))
for f in(0,1):
    for u in(-2,-1.35,1.35,2):window(o,0,4.8,2.3,u,.35+f*.95,.42,.5)
x,y=put('well',39.4,40.3);o=shop(x,y,facing(x,y),'DRUGS',C('#D6D5C6'),C('#2F7D54'));cross(o,1.9,.95,C('#2F7D54'),-.3)
x,y=put('trinity',22.3,57.4,2.6);church(x,y,facing(x,y),C('#9D9688'),C('#3E5A52'),1.15,True)
x,y=put('garage',44.4,50.5,2.2);o=house(x,y,facing(x,y),C('#B4C0B6'),C('#5E4A40'),2.3,1.9,1.35);o.box(2.05,.1,-1,1.7,1.8,2.2,C('#A9B3A8'));o.wall(0,1.4,1.8,2.05,0,1.3,1,C('#D9D3C2'),-.08+.02);o.box(2.05,-.85,0,1.3,.1,1.02,C('#D9D3C2'))
# ---------- Ironside ----------
x,y=put('depot',-41.2,81.6,2.3);shop(x,y,facing(x,y),'DEPOT',C('#A3552F'),C('#3A2C22'),3.7,2.2,1.8)
x,y=put('mill',-19.5,79.3,3.);o=At(x,y,facing(x,y));o.box(0,0,-1,4.2,2.8,5.2,C('#8C5A3C'));o.gable(0,0,4.2,4.2,2.8,1.1,C('#4D4B48'),wall=C('#8C5A3C'));[o.cyl(u,2.3,-.5,.95,5.6,C('#A9A595'),14) for u in(-1.2,.9)];SIGNS.append((o,-1.46,3.55,'MILL',.8,2.6,C('#F0DDA8')))
for f in(0,1,2):
    for u in(-1.5,-.5,.5,1.5):window(o,0,4.2,2.8,u,.35+f*1.0,.5,.55)
x,y=put('freight',-29.8,80.0,3.4);o=At(x,y,facing(x,y));o.box(0,0,-1,6,2.7,3,C('#7B7E77'));[o.gable(-2+i*2,0,2,0.02,2.7,.02,C('#4C4F4E')) for i in range(0)];[o.gable(-2+2*i,0,2,1.96,2.7,.95,C('#4C4F4E'),.02,C('#6A6D66')) for i in range(3)];[o.wall(0,6,2.7,u,0,1.3,1.35,C('#A35A32')) for u in(-2,-.2,1.6)];SIGNS.append((o,-1.4,1.68,'FREIGHT',.42,3,C('#F0E2BC')))
x,y=put('truck',-22.4,71.9,2.2);diner(x,y,facing(x,y),'EAT')
for i,(x,y,h) in enumerate([(-46,92,9),(-43.2,93.2,11),(-40.3,92.4,7.5)]):o=At(x,y);o.cyl(0,0,-1,.85,h+1,C('#9A4F38'),12,.55);o.cyl(0,0,h-.6,.64,.25,C('#D9CFB4'),12);claim(x,y,1.5);CHIM=globals().setdefault('CHIM',[]);CHIM.append((x,y,o.z+h))
o=At(-36.5,92.5,4);claim(-36.5,92.5,3.6);claim(-32,93,3);o.box(0,0,-1,5,3.4,4.6,C('#8A4A34'));[o.gable(-1.7+1.7*i,0,3.6,1.66,3.4,1.1,C('#50534F'),.02,C('#7A4330')) for i in range(3)];[window(o,0,5,3.4,-2+i*.8,1.2,.5,1) for i in range(6)]
o=At(-27,90.4,10);claim(-27,90.4,3)
for u in(-2.2,2.2):
    for v in(-1.2,1.2):o.beam((u,v,-.5),(u*.9,0,5),.18,C('#C08A2C'))
o.beam((-4,0,5),(4.4,0,5),.34,C('#C08A2C'));o.beam((1.2,0,5),(1.2,0,2.4),.05,DARK);o.box(1.2,0,1.7,1.1,.8,.7,C('#7A4A2E'))
# a train that never left
def along(Q,d):
    L=np.r_[0,np.cumsum(np.hypot(*np.diff(Q,axis=0).T))];i=min(len(Q)-2,int(np.searchsorted(L,d)-1));t=(d-L[i])/(L[i+1]-L[i]);p=Q[i]+(Q[i+1]-Q[i])*t;v=Q[i+1]-Q[i];return p[0],p[1],math.degrees(math.atan2(v[1],v[0]))
for k,d in enumerate([44,47.7,51.4,55.1,58.8]):
    x,y,a=along(RAIL,d);o=At(x,y,a+(9 if k==4 else 0));o.z+=.15;o.box(0,0,.25,3.2,1.1,1.25 if k%2 else 1.0,C(['#7A3A2A','#5A6650','#8A6A3A','#4F5B66','#7A3A2A'][k]));o.box(0,0,.05,3,.8,.2,DARK);claim(x,y,2)
# ---------- Orchard Hollow ----------
def barn(x,y,rot,col=C('#8F3222'),s=1.):
    o=At(x,y,rot);o.box(0,0,-1,2.9*s,2.5*s,1+1.7*s,dirty(col,.08));q=At(x,y,rot+90,o.z);q.gable(0,0,1.7*s,2.5*s,2.9*s,1.35*s,C('#5A4C44'),.2,col);o.box(0,-1.27*s,0,1.15*s,.06,1.25*s,C('#6A2418'));o.beam((-.55*s,-1.33*s,.05),(.55*s,-1.33*s,1.2*s),.09,C('#D9CDB4'));o.beam((.55*s,-1.33*s,.05),(-.55*s,-1.33*s,1.2*s),.09,C('#D9CDB4'));o.box(0,-1.27*s,1.9*s,.5*s,.06,.5*s,DARK);return o
x,y=put('barn',27.8,76.3,2.7);o=barn(x,y,facing(x,y),s=1.15);o.cyl(2.7,1,-.5,.8,5,C('#B5B1A0'),14);o.cyl(2.7,1,4.5,.82,.7,C('#7C7B72'),14,.05)
x,y=put('farm',37.6,86.3,2.4);house(x,y,facing(x,y),C('#D8D2BE'),C('#7A3B2C'),2.7,2.1,1.9);barn(42.3,87.6,facing(42.3,87.6),s=.8);claim(42.3,87.6,2)
x,y=put('chapel',42.5,79.2,2.5);church(x,y,facing(x,y),C('#D5CFBA'),C('#4E4A4C'),.95)
x,y=put('light',14.8,102.6,2.4);o=house(x,y,20,C('#C9BE9F'),C('#4B4A55'),2.5,2,1.7,lit=True)
o=At(33,93.8,-20);claim(33,93.8,1.6)
for a in range(4):o.beam((math.cos(a*1.571+.8)*.8,math.sin(a*1.571+.8)*.8,-.5),(0,0,5.4),.1,C('#8A7B62'))
for a in range(8):t=a*math.pi/4+.2;o.beam((0,-.25,5.4),(1.5*math.cos(t),-.25,5.4+1.5*math.sin(t)),.2,C('#C8BC9A'))
# the wheel by the river, where nobody rides
FX,FY=12.2,41.2;claim(FX,FY,2.6);o=At(FX,FY,8);RR=4.1;HZ=5.1
for v in(-.45,.45):
    for i in range(24):
        a,b=i*math.pi/12,(i+1)*math.pi/12;o.beam((RR*math.cos(a),v,HZ+RR*math.sin(a)),(RR*math.cos(b),v,HZ+RR*math.sin(b)),.13,C('#B8452E'))
    for i in range(12):a=i*math.pi/6;o.beam((0,v,HZ),(RR*math.cos(a),v,HZ+RR*math.sin(a)),.06,C('#D9CBA6'))
    for k in(-1,1):o.beam((0,v*1.9,HZ),(k*2.2,v*2.6,-.6),.2,C('#6A5A48'))
for i in range(12):
    if i==4:continue
    a=i*math.pi/6;o.box(RR*math.cos(a),0,HZ+RR*math.sin(a)-.75,.72,.72,.55,C(['#D9A53A','#4F8A8A','#B8452E'][i%3]))
for _k in('mercy','lincoln','well','trinity','garage','depot','mill','freight','truck','farm','barn','chapel','light'):claim(PLACE[_k][0],PLACE[_k][1]-2.9,1.5)
claim(13.6,97,2.6);claim(12.4,93.5,2.2);claim(31.5,45.5,2.6)
# ---------- Houses along the roads ----------
def row(Q,a,b,step,side,off,p=1.,**k):
    L=np.hypot(*np.diff(Q,axis=0).T).sum();d=a*L
    while d<b*L:
        x,y,t=along(Q,d);d+=step*R.uniform(.85,1.25);u=math.radians(t);s=off*R.uniform(.95,1.18)*side;x-=math.sin(u)*s;y+=math.cos(u)*s
        if R.random()>p or taken(x,y,1.45) or onroad(x,y,1.35) or wet(x,y,4.6) or rail(x,y,2.4) or(abs(x+21)<15 and abs(y-50)<9):continue
        claim(x,y,1.5);house(x,y,facing(x,y)+R.uniform(-8,8),**k)
for s in(-1,1):
    row(MAIN,.12,.58,3.3,s,2.5);row(LOOP,0,1,3.2,s,2.3);row(UP,.05,.95,3.6,s,2.6,.85);row(CROSS,.52,1,3.2,s,2.5,.95);row(CROSS,0,.2,3.4,s,2.6,.8);row(WEST,.3,1,3.4,s,2.5,.8);row(MAIN,.84,.97,3.3,s,2.6,.7);row(YARD,0,.4,3.6,s,2.5,.6);row(FARM,.06,.35,4,s,2.5,.6);row(MAIN,0,.14,4,s,2.6,.6)
for _ in range(900):
    x,y=R.uniform(-17,27),R.uniform(11,31)
    if not(taken(x,y,1.6) or onroad(x,y,1.5) or wet(x,y,4.9)):claim(x,y,1.55);house(x,y,facing(x,y)+R.uniform(-12,12),w=R.uniform(1.8,2.3),d=R.uniform(1.5,1.9))
for _ in range(1500):
    x,y=R.uniform(20,47),R.uniform(37,60)
    if sum(1 for a in OCC if (a[0]-x)**2+(a[1]-y)**2<60)>9:continue
    if not(taken(x,y,1.7) or onroad(x,y,1.5) or wet(x,y,4.9)):claim(x,y,1.6);house(x,y,facing(x,y)+R.uniform(-12,12))
for _ in range(500):
    x,y=R.uniform(-52,-12),R.uniform(70,97)
    if not(taken(x,y,1.9) or onroad(x,y,1.6) or wet(x,y,5) or rail(x,y,2.5)) and R.random()<.5:
        claim(x,y,2);o=At(x,y,facing(x,y)+R.uniform(-5,5));w,d,h=R.uniform(2,3.6),R.uniform(1.7,2.4),R.uniform(1.1,1.9);c=dirty(C(R.choice(['#7E7A6C','#8A5F45','#6F7672','#8C7A52','#7A4A38'])));o.box(0,0,-1,w,d,h+1,c,C('#57544C'));R.random()<.6 and o.gable(0,0,h,w,d,.5,C(R.choice(['#55524C','#6A4A3A','#5D6660'])),.1,c)
# cars
for Q,w,l,c in ROADS:
    if not l:continue
    L=np.hypot(*np.diff(Q,axis=0).T).sum();n=int(L/7)
    for _ in range(n):
        x,y,t=along(Q,R.uniform(.02,.98)*L)
        if abs(x)<52 and not wet(x,y,3):s=R.choice((-.42,.42))*(w/1.9);u=math.radians(t);car(x-math.sin(u)*s,y+math.cos(u)*s,t+R.choice((0,180))+R.gauss(0,16))

# ---------- What happened here ----------
def crowd(x,y,n,r,ry=None):
    for _ in range(n):
        for _ in range(8):
            a,b=R.gauss(x,r),R.gauss(y,ry or r)
            if onroad(a,b,.5) and not wet(a,b,4.2):dead(a,b,R.uniform(.95,1.15));break
crowd(-20,46,26,3.4);crowd(-25,57,16,4,1.5);crowd(-14,40,8,1.,2);crowd(31,42.5,24,4,1.5);crowd(39.5,48,16,2,4);crowd(22,45,8,2);crowd(33,57,8,3,1);crowd(-30,78,10,7,1.5);crowd(21,72,10,1.5,5);crowd(30,81,8,4);crowd(10,18,3,8,1);crowd(-36,62,7,1,6)
for x,y in((24.8,49.3),(27.2,46.6),(36.6,46.2),(24.4,46.6),(39,44.2)):
    if not onroad(x,y,.6):
        o=At(x,y,R.uniform(-20,20));o.gable(0,0,0,2.1,1.5,1.05,C('#C9C4AE'),.05,C('#A8A38E'));o.box(0,-.76,.0,.5,.03,.6,DARK);o.box(.0,-.4,.62,.3,.02,.3,C('#B8281A'));claim(x,y,1.4)
# a wall of cars and planks across the bridge into downtown
x,y=-13.2,35.6;o=At(x,y,8,2.35)
for i in range(7):o.beam((-1.1+i*.36,R.uniform(-.2,.2),0),(-1.1+i*.36+R.uniform(-.2,.2),R.uniform(-.2,.2),R.uniform(.7,1.2)),.15,R.choice(BOARD))
o.beam((-1.3,.1,.5),(1.3,.1,.6),.13,R.choice(BOARD));o.beam((-1.3,-.1,.85),(1.3,.1,.75),.13,R.choice(BOARD))
# a bus on its side
x,y,t=along(CROSS,58);o=At(x,y,t+28);o.z+=.1;o.box(0,0,0,3.3,1.1,.95,C('#C08A2C'));[o.box(-1.2+i*.6,0,.95,.42,.62,.03,DARK) for i in range(5)];o.box(0,-.57,.3,3.1,.03,.14,DARK)

# the worst of it is downtown. Its own dice, so that nothing else in the picture moves
_st=R.getstate();R.seed(404)
crowd(-20,47,60,4.2);crowd(-26,56,40,5,2);crowd(-15,42,26,1.4,3);crowd(-33,48,26,4,2);crowd(-9,50,20,3,1.5);crowd(-36,55,14,1.5,5)
for _ in range(70):
    a,b=R.gauss(-20.5,3.4),R.gauss(46.5,2.6)
    if not taken(a,b,.1) and not wet(a,b,5):dead(a,b,R.uniform(.95,1.15))
R.setstate(_st)
