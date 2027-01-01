import sys,time,bpy,math,mathutils
from city import *
t0=time.time();bpy.ops.wm.read_factory_settings(use_empty=True);S=bpy.context.scene
ARG=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else sys.argv[1:]
VIEW=ARG[0] if ARG else 'city';SCALE=float(ARG[1]) if len(ARG)>1 else .5;SPP=int(ARG[2]) if len(ARG)>2 else 48;NIGHT='night' in ARG;OUT=ARG[3] if len(ARG)>3 else '/tmp/r'
def link(n,me):o=bpy.data.objects.new(n,me);S.collection.objects.link(o);return o
def mesh(n,v,f,cols=None,pt=None,smooth=False):
    me=bpy.data.meshes.new(n);me.from_pydata(v,[],f);a=me.color_attributes.new('Col','FLOAT_COLOR','CORNER')
    if cols is not None:
        d=np.ones((len(me.loops),4),np.float32);i=0
        for p,c in zip(f,cols):d[i:i+len(p),:3]=c;i+=len(p)
    else:idx=np.zeros(len(me.loops),np.int32);me.loops.foreach_get('vertex_index',idx);d=np.ones((len(idx),4),np.float32);d[:,:3]=np.asarray(pt)[idx]
    a.data.foreach_set('color',d.ravel());me.polygons.foreach_set('use_smooth',[smooth]*len(me.polygons));return me
def mat(n,rough=.9,dirt=0,emit=0,scale=1.4):
    m=bpy.data.materials.new(n);m.use_nodes=True;N=m.node_tree.nodes;L=m.node_tree.links;b=N.get('Principled BSDF') or N.new('ShaderNodeBsdfPrincipled');b.inputs['Roughness'].default_value=rough
    c=N.new('ShaderNodeVertexColor');c.layer_name='Col';out=c.outputs['Color']
    if dirt:
        g=N.new('ShaderNodeNewGeometry');last=out
        for s,q,k in(((scale,)*3,.42,dirt),((3.2,3.2,.32),.5,dirt*.8)):
            mp=N.new('ShaderNodeMapping');mp.inputs['Scale'].default_value=s;n_=N.new('ShaderNodeTexNoise');n_.inputs['Detail'].default_value=7;n_.inputs['Scale'].default_value=1;r=N.new('ShaderNodeValToRGB');r.color_ramp.elements[0].position=q-.13;r.color_ramp.elements[1].position=q+.16;r.color_ramp.elements[0].color=(1-k,(1-k)*.9,(1-k)*.78,1);mx=N.new('ShaderNodeMix');mx.data_type='RGBA';mx.blend_type='MULTIPLY';mx.inputs[0].default_value=1
            L.new(g.outputs['Position'],mp.inputs['Vector']);L.new(mp.outputs[0],n_.inputs['Vector']);L.new(n_.outputs['Fac'] if 'Fac' in n_.outputs else n_.outputs[0],r.inputs[0]);L.new(last,mx.inputs[6]);L.new(r.outputs[0],mx.inputs[7]);last=mx.outputs[2]
        out=last
    L.new(out,b.inputs['Base Color'])
    if emit:L.new(c.outputs['Color'],b.inputs['Emission Color']);b.inputs['Emission Strength'].default_value=emit
    return m
M=mat('solid',.85,.36);ML=mat('ground',.95,.34,scale=.5);MG=mat('lit',.5,0,5 if NIGHT else 1.6);MT=mat('leaf',.95,.25,scale=1.2)
# ---------- The land ----------
nx,ny=330,420;X=np.linspace(-95,95,nx);Y=np.linspace(-12,150,ny);XX,YY=np.meshgrid(X,Y);Z=height(XX,YY);dr=near(RIVER,XX,YY);n1=noise(XX,YY,5);n2=noise(XX+50,YY,1.7);sl=np.hypot(*np.gradient(Z,Y,X))
lin=lambda h:np.array(rgb(h));g=lin('#6F7547')[None,None]*(1-n1[...,None])+lin('#948655')[None,None]*n1[...,None];g=g*(.82+.36*n2[...,None])
def over(mask,h):
    global g;m=np.clip(mask,0,1)[...,None];g=g*(1-m)+lin(h)[None,None]*(.85+.3*n2[...,None])*m
over(ss(1.02,.85,((XX+22)/17)**2+((YY-50)/12.5)**2+(n1-.5)*.3)*.92,'#8C887A');over(ss(1.,.8,((XX+32)/20)**2+((YY-83)/13)**2+(n1-.5)*.5)*.85,'#8A7A5A');over(ss(1.1,.6,((XX-31)/8)**2+((YY-50.5)/5)**2)*.7,'#96907C');over(ss(5.6,3.4,dr)*.8*(YY<113),'#A79468');over(ss(.9,1.7,sl),'#7C7362')
for(x,y,a,b,r_,c1,c2)in[(33,75.5,4.6,3.4,10,'#B7923C','#8F7230'),(46,90,6,4.4,-12,'#A8893A','#7C6A30'),(28,88,3.4,3.6,15,'#6E7A34','#8C6A3A'),(35,98,6,3,5,'#B99A48','#94783A'),(52,76,5,3.4,8,'#7B8438','#9A7A3C'),(16,91,3.4,3,0,'#B7923C','#8F7230')]:
    t=math.radians(r_);u=(XX-x)*math.cos(t)+(YY-y)*math.sin(t);v=-(XX-x)*math.sin(t)+(YY-y)*math.cos(t);m=ss(a+.3,a-.1,np.abs(u))*ss(b+.3,b-.1,np.abs(v))*(dr>5);k=.5+.5*np.sign(np.sin(u*5));over(m*k,c1);over(m*(1-k),c2)
V=np.stack([XX,YY,Z],-1).reshape(-1,3);I=np.arange(nx*ny).reshape(ny,nx);F=np.stack([I[:-1,:-1],I[:-1,1:],I[1:,1:],I[1:,:-1]],-1).reshape(-1,4);land=link('land',mesh('land',V.tolist(),F.tolist(),pt=g.reshape(-1,3),smooth=True));land.data.materials.append(ML)
# far hills
fx=np.linspace(-420,420,120);fy=np.linspace(150,520,70);A,B=np.meshgrid(fx,fy);hz=26+46*noise(A,B,60)*ss(145,260,B)+26*noise(A,B,22)*ss(150,250,B)+20*ss(40,200,np.abs(A))-6;v=np.stack([A,B,hz],-1).reshape(-1,3);I=np.arange(120*70).reshape(70,120);F=np.stack([I[:-1,:-1],I[:-1,1:],I[1:,1:],I[1:,:-1]],-1).reshape(-1,4);o=link('far',mesh('far',v.tolist(),F.tolist(),pt=np.tile(np.array(rgb('#66733F')),(len(v),1)),smooth=True));o.data.materials.append(ML)
# ---------- Roads, rails, bridges ----------
RD=Mesh()
def ribbon(Q,w,col,dz,level=None,m=RD,wob=0):
    T=np.gradient(Q,axis=0);T/=np.linalg.norm(T,axis=1)[:,None]+1e-9;N=np.stack([-T[:,1],T[:,0]],1);us=np.linspace(-.5,.5,5);P=[[Q+N*(u*w)][0] for u in us];hh=[height(p[:,0],p[:,1]) for p in P];br=near(RIVER,Q[:,0],Q[:,1])<5.4
    for i in range(len(Q)-1):
        for k in range(4):
            z=lambda a,b:(max(2.3,hh[a][b]) if br[b] and Q[b][1]<114 else hh[a][b])+dz
            m.face([(*P[k][i],z(k,i)),(*P[k][i+1],z(k,i+1)),(*P[k+1][i+1],z(k+1,i+1)),(*P[k+1][i],z(k+1,i))][::-1],col)
def fine(Q,step=.5):
    L=np.r_[0,np.cumsum(np.hypot(*np.diff(Q,axis=0).T))];d=np.arange(0,L[-1],step);return np.stack([np.interp(d,L,Q[:,0]),np.interp(d,L,Q[:,1])],1)
for Q,w,line,c in ROADS:
    q=fine(Q);line and ribbon(q,w+.5,rgb('#9A9483'),.09);ribbon(q,w,c,.13)
    if line:
        for i in range(0,len(q)-3,5):ribbon(q[i:i+3],.09,rgb('#D8C98E'),.16)
q=fine(RAIL);ribbon(q,1.5,rgb('#6E6352'),.1)
for s in(-.4,.4):T=np.gradient(q,axis=0);T/=np.linalg.norm(T,axis=1)[:,None];ribbon(q+np.stack([-T[:,1],T[:,0]],1)*s,.1,rgb('#3C3632'),.3)
for i in range(0,len(q),2):
    x,y=q[i];t=q[min(i+1,len(q)-1)]-q[max(i-1,0)];o=At(x,y,math.degrees(math.atan2(t[1],t[0])));o.z=max(o.z,2.3 if near(RIVER,np.array([x]),np.array([y]))[0]<5.4 else -9);o.box(0,0,.12,.2,1.3,.09,rgb('#4E3E2E'))
for Q,w,*_ in ROADS+[(RAIL,1.6)]:
    q=fine(Q,.5);d=near(RIVER,q[:,0],q[:,1]);run=[i for i in range(len(q)) if d[i]<5.2 and q[i][1]<114]
    for i in run:
        x,y=q[i];t=q[min(i+1,len(q)-1)]-q[max(i-1,0)];o=At(x,y,math.degrees(math.atan2(t[1],t[0])),z=2.3);o.box(0,0,-.32,.52,w+.5,.34,rgb('#8C7F68'))
        for s in(-1,1):o.box(0,s*(w/2+.2),.05,.52,.1,.5 if i%4 else .8,rgb('#A08F70') if w>1.6 else rgb('#7A4A32'))
        if i%8==0 and d[i]<3.6:o.box(0,0,-4,.8,w+.2,3.8,rgb('#7C705C'))
# ---------- Green on walls, trees ----------
TR=Mesh()
def blob(x,y,z,r,col,k=1.,m=TR):
    me=blob.b
    a=R.random()*6.3;ca,sa=math.cos(a),math.sin(a);q=[(x+(v[0]*ca-v[1]*sa)*r*R.uniform(.86,1.14),y+(v[0]*sa+v[1]*ca)*r*R.uniform(.86,1.14),z+v[2]*r*k*R.uniform(.88,1.12)) for v in me[0]];i=len(m.v);m.v+=q
    for f in me[1]:m.f.append(tuple(i+j for j in f));m.c.append(tuple(c*(.9+.12*(me[0][f[0]][2])) for c in col))
bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=2,radius=1);b=bpy.context.object;blob.b=([tuple(v.co) for v in b.data.vertices],[tuple(p.vertices) for p in b.data.polygons]);bpy.data.objects.remove(b)
LEAF=[rgb(h) for h in('#58653A','#66713F','#4A5733','#727545','#525F3E','#7C7440','#8E6A35','#99562C','#616B41','#56613A')]
def tree(x,y,s=1.,pine=False):
    z=H(x,y);o=At(x,y,0,z,TR)
    if pine:
        c=C(R.choice(['#3F5336','#46593A','#39492F']));o.cyl(0,0,-.2,.09*s,.7*s,rgb('#4A3828'),5)
        for i in range(3):o.cyl(0,0,(.45+i*.62)*s,(.78-.2*i)*s,1.0*s,c,7,.02)
        return
    c=R.choice(LEAF);o.cyl(0,0,-.3,.1*s,1.1*s,rgb('#4F3C2A'),5);blob(x,y,z+1.35*s,.74*s,c,.92)
    for _ in range(2):a=R.random()*6.3;blob(x+math.cos(a)*.42*s,y+math.sin(a)*.42*s,z+(1.0+R.random()*.55)*s,.48*s,c)
for o,w,d,h,i in IVY:
    sd=R.choice((-1,1))
    for _ in range(int(h*9)):
        t=R.random();u=sd*(w/2-abs(R.gauss(0,.3))*w*.6*(1.1-t));p=o.p(u,-d/2-.03,t*h);blob(*p,.13+R.random()*.16,C(R.choice(['#46582E','#56683A','#3C4C28'])),1)
        if t>.5 and R.random()<.5:p=o.p(sd*(w/2+.03),-d/2+R.random()*d*.7,t*h);blob(*p,.2,C('#4A5C30'))
r=random.Random(5);cnt=0;occ=np.array(OCC)
for _ in range(26000):
    x,y=r.uniform(-78,78),r.uniform(2,128)
    if cnt>3000:break
    forest=noise(np.array([x]),np.array([y]),17)[0];wild=(abs(x)>47)+(y>99)*.7+(y<9)*.5+(13<y<33 and abs(x-4)<22)*.22+(abs(x-31)<15 and abs(y-50)<15)*.28+((x+3)**2/60+(y-70)**2/200<1)*.5
    down=((x+22)/16.5)**2+((y-50)/12)**2<1;yard=((x+32)/20)**2+((y-83)/13)**2<.9;p=.05 if down or yard else min(1,wild+(.75 if forest>.56 else .1))
    if r.random()>p or((occ[:,0]-x)**2+(occ[:,1]-y)**2<(occ[:,2]*.86+.5)**2).any() or onroad(x,y,.75) or wet(x,y,4.1) or rail(x,y,1.3):continue
    s=r.uniform(.75,1.35)*(1.15 if wild>.9 else 1);far=y>100 or abs(x)>50
    if any((a-x)**2+(b-y)**2<(.95 if far else 1.35)**2 for a,b in TREES[-260:]):continue
    TREES.append((x,y));tree(x,y,s,pine=(y>100 and r.random()<.75) or(abs(x)>50 and y>60 and r.random()<.55) or r.random()<.08);cnt+=1
print('trees',cnt)
for n_,m_,ma,sm in(('solid',SOLID,M,0),('lit',LIT,MG,0),('road',RD,M,0),('trees',TR,MT,1)):
    if m_.f:o=link(n_,mesh(n_,m_.v,m_.f,m_.c,smooth=bool(sm)));o.data.materials.append(ma)
# ---------- Water ----------
w=bpy.data.materials.new('water');w.use_nodes=True;b=w.node_tree.nodes.get('Principled BSDF');b.inputs['Base Color'].default_value=(*rgb('#4A6A62'),1);b.inputs['Roughness'].default_value=.16;nt=w.node_tree;nz=nt.nodes.new('ShaderNodeTexNoise');nz.inputs['Scale'].default_value=1.1;nz.inputs['Detail'].default_value=3;g_=nt.nodes.new('ShaderNodeNewGeometry');mp=nt.nodes.new('ShaderNodeMapping');mp.inputs['Scale'].default_value=(.6,1.5,1);nt.links.new(g_.outputs['Position'],mp.inputs[0]);nt.links.new(mp.outputs[0],nz.inputs['Vector']);bu=nt.nodes.new('ShaderNodeBump');bu.inputs['Strength'].default_value=.28;nt.links.new(nz.outputs[0],bu.inputs['Height']);nt.links.new(bu.outputs[0],b.inputs['Normal'])
me=bpy.data.meshes.new('w');me.from_pydata([(-120,-20,.15),(120,-20,.15),(120,115.5,.15),(-120,115.5,.15),(.9,114.4,21.1),(5.1,114.4,21.1),(8,122,21.15),(-2,122,21.15),(14,150,21.3),(-8,150,21.3)],[],[(0,1,2,3),(4,5,6,7),(7,6,8,9)]);link('water',me).data.materials.append(w)
fm=Mesh();wr=random.Random(3)
for i in range(210):
    u=wr.gauss(0,.42);u=max(-1,min(1,u));yy=114.3-wr.random()*1.1;ww=wr.uniform(.04,.2);k=wr.uniform(.5,1);zs=[21.25,20.4,15,9,4,.1];z9=0 if wr.random()<.6 else wr.randrange(0,3);col=(k*.84,k*.94,k*.95)
    X_=lambda z:3+u*(2.0+1.5*((21.3-z)/21)**.8)+.12*math.sin(z*.7+i)
    i==i and fm.face([(3+u*2-ww,yy+2.4,21.3),(3+u*2+ww,yy+2.4,21.3),(X_(21)+ww,yy,21.2),(X_(21)-ww,yy,21.2)][::-1],col)
    for a,b in zip(zs[z9:-1],zs[z9+1:]):
        f=1+.5*(21-a)/21;g2=1+.5*(21-b)/21;oa,ob=(21.2-a)*.085,(21.2-b)*.085;fm.face([(X_(b)-ww*g2,yy-ob,b),(X_(b)+ww*g2,yy-ob,b),(X_(a)+ww*f,yy-oa,a),(X_(a)-ww*f,yy-oa,a)],col)
for i in range(90):a=wr.uniform(0,6.3);q=wr.random()**.6*4.2;blob(3+math.cos(a)*q,111.6+math.sin(a)*q*.55,.1+wr.random()*1.2*(1-q/4.4),.35+wr.random()*.6,(.86,.93,.95),.7,fm)
for i in range(190):
    k=wr.randrange(20,len(RIVER)-30);x,y=RIVER[k]+np.array([wr.gauss(0,1),wr.gauss(0,1)])
    if y<108:t=RIVER[k+1]-RIVER[k];t/=np.linalg.norm(t);l=wr.uniform(.2,.75);n=np.array([-t[1],t[0]])*.022;fm.face([(*(np.array([x,y])-t*l-n),.19),(*(np.array([x,y])+t*l-n),.19),(*(np.array([x,y])+t*l+n),.19),(*(np.array([x,y])-t*l+n),.19)],(.42,.56,.52))
o=link('foam',mesh('foam',fm.v,fm.f,fm.c,smooth=True));o.data.materials.append(mat('foam',.9))
# ---------- Signs ----------
FT=bpy.data.fonts.load('/root/.fonts/newsreader.ttf');
for(o,v,z,text,sz,ww,ink)in SIGNS:
    cu=bpy.data.curves.new('s','FONT');cu.body=text;cu.font=FT;cu.size=sz*1.35;cu.align_x='CENTER';cu.align_y='CENTER';cu.offset=.012;cu.extrude=.01;t=link('s',cu);t.location=o.p(0,v,z);t.rotation_euler=(math.pi/2,0,o.a);bpy.context.view_layer.update();k=min(1,ww/max(.01,t.dimensions.x));t.scale=(k,k,k);m=bpy.data.materials.new('i');m.use_nodes=True;bb=m.node_tree.nodes.get('Principled BSDF');bb.inputs['Base Color'].default_value=(*ink,1);bb.inputs['Roughness'].default_value=1;cu.materials.append(m)
# ---------- Light and camera ----------
W=bpy.data.worlds.new('w');S.world=W;W.use_nodes=True;bg=W.node_tree.nodes.get('Background');sun=bpy.data.lights.new('sun','SUN');so=link('sun',sun);so.rotation_euler=(math.radians(54),0,math.radians(-38) if not NIGHT else math.radians(40));sun.angle=.03
if NIGHT:bg.inputs[0].default_value=(.035,.06,.16,1);bg.inputs[1].default_value=.55;sun.color=(.45,.6,1);sun.energy=.35
else:bg.inputs[0].default_value=(.66,.7,.74,1);bg.inputs[1].default_value=.95;sun.color=(1,.8,.56);sun.energy=5.2
if NIGHT:
    for id in('home','light'):
        x,y=PLACE[id];l=bpy.data.lights.new('l','POINT');l.energy=900 if id=='light' else 600;l.color=(1,.6,.22);l.shadow_soft_size=.4;q=link('l',l);a=math.radians(facing(x,y));q.location=(x+math.sin(a)*2.2,y-math.cos(a)*2.2,H(x,y)+1.6)
cd=bpy.data.cameras.new('c');co=link('c',cd);S.camera=co;cd.clip_end=900;cd.sensor_fit='HORIZONTAL'
VIEWS={'city':((1,-31,66),(0.5,55.5,0),46,(1080,1440)),'bend':((2.5,-8.5,23),(2.6,25.4,0),37,(1080,1300)),'copper':((-20.5,11,27),(-21,49.5,5.4),41,(1080,1300)),'mercy':((31,15,29),(31.6,51.5,4),39,(1080,1300)),'iron':((-30,46,26),(-30.5,84,2),41,(1080,1300)),'orchard':((28.5,50,29),(29,91,2),37,(1080,1300))}
loc,tgt,lens,res=VIEWS[VIEW];co.location=loc;cd.shift_y=0;co.rotation_euler=(mathutils.Vector(tgt)-mathutils.Vector(loc)).to_track_quat('-Z','Y').to_euler();cd.lens=lens
S.render.resolution_x,S.render.resolution_y=res;S.render.resolution_percentage=int(SCALE*100);S.render.engine='CYCLES';S.cycles.samples=SPP;S.cycles.use_denoising=True;S.cycles.max_bounces=4;S.view_settings.view_transform='AgX' if 'AgX' in [i.identifier for i in S.view_settings.bl_rna.properties['view_transform'].enum_items] or 1 else 'Standard'
try:S.view_settings.look='AgX - Medium High Contrast'
except Exception as e:print(e)
S.render.filepath=OUT+'_a.png';print('build',round(time.time()-t0));t1=time.time();bpy.ops.render.render(write_still=True);print('beauty',round(time.time()-t1))
# the same again as directions and distance, for the ink lines
im=bpy.data.materials.new('ink');im.use_nodes=True;nt=im.node_tree;nt.nodes.clear();ou=nt.nodes.new('ShaderNodeOutputMaterial');em=nt.nodes.new('ShaderNodeEmission');ge=nt.nodes.new('ShaderNodeNewGeometry');a=nt.nodes.new('ShaderNodeVectorMath');a.operation='MULTIPLY_ADD';a.inputs[1].default_value=(.5,.5,.5);a.inputs[2].default_value=(.5,.5,.5);nt.links.new(ge.outputs['Normal'],a.inputs[0]);nt.links.new(a.outputs[0],em.inputs[0]);nt.links.new(em.outputs[0],ou.inputs[0])
S.view_layers[0].material_override=im;S.cycles.samples=6;S.cycles.use_denoising=False;S.view_settings.view_transform='Raw';S.view_settings.look='None';bg.inputs[0].default_value=(0,0,0,1);S.render.image_settings.color_depth='16';S.render.filepath=OUT+'_n.png';bpy.ops.render.render(write_still=True)
nt.nodes.remove(a);cdn=nt.nodes.new('ShaderNodeCameraData');dv=nt.nodes.new('ShaderNodeMath');dv.operation='DIVIDE';dv.inputs[1].default_value=300;nt.links.new(cdn.outputs['View Distance'],dv.inputs[0]);nt.links.new(dv.outputs[0],em.inputs[0]);bg.inputs[0].default_value=(1,1,1,1);S.render.image_settings.color_mode='BW';S.render.filepath=OUT+'_d.png';bpy.ops.render.render(write_still=True)
import json,heapq
HOODS={'bend':['home','miller','bell','ruby','corner','nails','anne'],'copper':['store','office','bank','hotel','police','grill'],'mercy':['mercy','lincoln','well','trinity','garage'],'iron':['depot','mill','freight','truck'],'orchard':['farm','barn','chapel','light']}
MID={'bend':(3,23.5),'copper':(-21,49),'mercy':(31.5,50.6),'iron':(-30,82),'orchard':(31,84)}
pts=[];adj={}
for Q,w,*_ in ROADS:
    q=fine(Q,1.);i0=len(pts);pts+=[tuple(p) for p in q]
    for i in range(i0,len(pts)-1):adj.setdefault(i,[]).append(i+1);adj.setdefault(i+1,[]).append(i)
PA=np.array(pts)
for i in range(len(pts)):
    for j in np.nonzero(np.hypot(*(PA-PA[i]).T)<1.5)[0]:
        if abs(j-i)>2:adj[i].append(int(j))
def way(a,b):
    s=int(np.hypot(*(PA-a).T).argmin());e=int(np.hypot(*(PA-b).T).argmin());D={s:0};P={};h=[(0,s)]
    while h:
        d,i=heapq.heappop(h)
        if i==e:break
        if d>D[i]:continue
        for j in adj[i]:
            n=d+math.dist(pts[i],pts[j])
            if n<D.get(j,1e9):D[j]=n;P[j]=i;heapq.heappush(h,(n,j))
    o=[e]
    while o[-1]!=s:o.append(P[o[-1]])
    return[pts[i] for i in o[::-1]]
from bpy_extras.object_utils import world_to_camera_view as wc
pr=lambda x,y,h=0:[round(v,4) for v in(lambda q:(q[0],1-q[1]))(wc(S,co,mathutils.Vector((x,y,(2.3 if near(RIVER,np.array([x]),np.array([y]))[0]<5.2 and y<113 else H(x,y))+h))))]
paths={};L=[(k,MID[k]) for k in MID] if VIEW=='city' else [(k,PLACE[k]) for k in HOODS[VIEW]]
for i,(a,p) in enumerate(L):
    for b,q in L[i+1:]:paths[a+'|'+b]=[pr(*p)]*0+[pr(*t,.15) for t in way(np.array(p),np.array(q))]
json.dump({'places':{k:pr(*PLACE[k])+pr(*PLACE[k],3.2) for k in(PLACE if VIEW=='city' else HOODS[VIEW])},'hoods':{k:pr(*v)+pr(*v,4) for k,v in MID.items()},'paths':paths,'falls':pr(3,112,-2),'smoke':[pr(*CHIM[1][:2],CHIM[1][2]-H(*CHIM[1][:2])),pr(-9,60,4),pr(40,58,1),pr(20,25,1),pr(-36,66,2)]},open(OUT+'_w.json','w'))
json.dump({k:[*(wc(S,co,mathutils.Vector((x,y,H(x,y)+h)))[i] for h in(0,2) for i in(0,1))] for k,(x,y) in list(PLACE.items())+[('smoke%d'%i,(a,b)) for i,(a,b) in enumerate([(-46,92),(-40.3,92.4),(-25,57),(-9,60),(39,55),(20,25),(-36,66)])]},open(OUT+'_p.json','w'));print('all',round(time.time()-t0))
