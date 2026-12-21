"""Generate entirely synthetic Android instrumented test inputs with Pillow."""
from pathlib import Path
from PIL import Image,ImageCms,ImageDraw
p=Path(__file__).resolve().parents[1]/'app/src/androidTest/assets'
p.mkdir(parents=True,exist_ok=True)
im=Image.new('RGB',(96,64),'red')
d=ImageDraw.Draw(im)
d.rectangle((0,0,47,31),'blue')
d.rectangle((48,32,95,63),'green')
icc=ImageCms.ImageCmsProfile(ImageCms.createProfile('sRGB')).tobytes()
for i in range(1,9):
 e=Image.Exif()
 e[315]='Synthetic'
 e[274]=i
 e[272]='TestCamera'
 e[306]='2026:01:01 01:01:01'
 e[34853]={1:'N',2:(30,0,0),3:'E',4:(31,0,0)}
 im.save(p/f'{i}.jpg',exif=e,quality=98,progressive=i%2==0,icc_profile=icc,comment=b'Synthetic')
im.save(p/'other.png')
im.save(p/'other.webp')
