import sys,json,numpy as np
from PIL import Image,ImageFilter
import imageio.v3 as iio
def load(p):
    a=np.asarray(Image.open(p));m=65535 if a.dtype!=np.uint8 else 255;return a.astype(np.float32)/m
def noise(h,w,s,seed,oct=4):
    r=np.random.RandomState(seed);o=np.zeros((h,w),np.float32);a=1;t=0
    for k in range(oct):
        g=r.rand(max(2,int(h/s*2**k)+2),max(2,int(w/s*2**k)+2)).astype(np.float32);o+=a*np.asarray(Image.fromarray(g).resize((w,h),Image.BICUBIC));t+=a;a*=.5
    return o/t
def post(src,dst,night=False,ink=1.,haze=(.80,.77,.66),near=.30,far=.62,q=88):
    A=load(src+'_a.png')[...,:3];N=load(src+'_n.png')[...,:3];D=load(src+'_d.png');D=(D if D.ndim==2 else D[...,0])*300;h,w,_=A.shape
    k=max(1,round(w/1080));e=np.zeros((h,w),np.float32);z=np.maximum(D,1)
    for dy,dx in((0,k),(k,0),(k,k),(k,-k)):
        n=np.abs(np.roll(N,(dy,dx),(0,1))-N).sum(-1);d=np.abs(np.roll(D,(dy,dx),(0,1))+np.roll(D,(-dy,-dx),(0,1))-2*D)/z;e=np.maximum(e,np.clip((n-.42)/.5,0,1)*.5);e=np.maximum(e,np.clip((d-.006)/.02,0,1))
    e[:3]=e[-3:]=0;e[:,:3]=e[:,-3:]=0
    e=np.asarray(Image.fromarray((e*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(.55*k)),np.float32)/255;e=np.clip(e*1.35,0,1)*ink*np.clip(1.25-D/(210 if w else 1),.12,1)
    # a little like paint: flatten small differences
    im=Image.fromarray((np.clip(A,0,1)*255).astype(np.uint8));im=im.filter(ImageFilter.MedianFilter(3));B=np.asarray(im,np.float32)/255;A=A*.45+B*.55
    L=A.mean(-1,keepdims=True);A=L+(A-L)*(.84 if not night else .8);A=np.clip((A-.5)*1.1+.5,0,1)
    if not night:A=A*np.array([1.02,.995,.93])
    A=A*(1-e[...,None]*.86)+np.array([.09,.085,.09])*e[...,None]*.86
    lo,hi=np.percentile(D[D<290],[2,98]) if (D<290).any() else (0,1);f=np.clip((D-lo)/(hi-lo),0,1)[...,None];f=np.clip((f-near)/(1-near),0,1)**1.35*far
    hz=np.array(haze if not night else (.07,.10,.2))*(.86+.28*noise(h,w,w/3,4)[...,None]);A=A*(1-f)+hz*f;sky=(D>=295)[...,None];A=np.where(sky,hz,A)
    p=noise(h,w,w/5,8)[...,None];A=A*(.90+.2*p);A+= (np.random.RandomState(1).rand(h,w,1)-.5)*.022
    y,x=np.mgrid[0:h,0:w];v=np.hypot((x-w/2)/(w*.72),(y-h*.47)/(h*.66));A=A*(1-.42*np.clip(v-.68,0,1)[...,None])
    Image.fromarray((np.clip(A,0,1)*255).astype(np.uint8)).save(dst,quality=q)
if __name__=='__main__':post(sys.argv[1],sys.argv[2],'night' in sys.argv)
