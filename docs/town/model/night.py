import numpy as np
from PIL import Image,ImageFilter
d=np.asarray(Image.open('out/city.jpg'),np.float32)/255;n=np.asarray(Image.open('out/city-night_a.png').convert('RGB'),np.float32)/255
L=d.mean(-1,keepdims=True);m=(L*.75+d*.25)*np.array([.24,.34,.56])*.92
glow=np.clip(n-np.array([.05,.06,.10]),0,1);b=np.asarray(Image.fromarray((glow*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(16)),np.float32)/255
o=np.clip(m+glow*1.05+b*.55,0,1);Image.fromarray((o*255).astype(np.uint8)).save('out/city-night.jpg',quality=86)
