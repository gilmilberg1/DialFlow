# Draws the foregrounds of the app icons from docs/design/icons. The visible part of an adaptive icon is two thirds of it. Needs resvg-py and pillow.
import re,io,resvg_py
from PIL import Image
S='docs/design/icons/'
names={1:'handset',2:'ball',3:'bridge',5:'ring'}
out=[]
for n,name in names.items():
    s=open(S+f'{n}.svg').read(); s=re.sub(r'<metadata>.*?</metadata>','',s,flags=re.S)
    s=s.replace('viewBox="0 0 1024 1024" width="100%" height="100%"','viewBox="-256 -256 1536 1536" width="432" height="432"')
    paper='<rect width="1024" height="1024" fill="url(#pap)"/>'
    assert paper in s; fg=s.replace(paper,'',1)
    b=bytes(resvg_py.svg_to_bytes(svg_string=fg,width=864,height=864))
    im=Image.open(io.BytesIO(b)).convert('RGBA').resize((432,432),Image.LANCZOS)
    im.save(f'app/src/main/res/drawable-xxxhdpi/icon_{name}.webp',quality=94,method=6,alpha_quality=100); import os
    print(name,os.path.getsize(f'app/src/main/res/drawable-xxxhdpi/icon_{name}.webp'),im.getbbox()); out.append(im)
