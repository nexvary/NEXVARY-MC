"""Generate synthetic frame sequences and independently compare each composited frame."""
import json,sys,hashlib,struct
from pathlib import Path
from PIL import Image,PngImagePlugin,ImageDraw

def generate(root):
    root.mkdir(exist_ok=True,parents=True)
    images=[]
    for i in range(4):
        frame=Image.new('RGBA',(48,36),(0,0,0,0))
        ImageDraw.Draw(frame).rectangle((4+6*i,5,22+6*i,26),fill=(210-i*25,20+i*30,90,255))
        images.append(frame)
    common=dict(save_all=True,append_images=images[1:],loop=3,duration=[80,150,200,90])
    images[0].save(root/'motion.gif',comment=b'SyntheticPrivate',disposal=2,**common)
    images[0].save(root/'still.gif',comment=b'SyntheticPrivate')
    png=PngImagePlugin.PngInfo()
    png.add_itxt('Comment','SyntheticPrivate')
    images[0].save(root/'motion.png',pnginfo=png,disposal=[0,1,2,0],blend=[0,1,0,1],**common)
    images[0].save(root/'poster.png',pnginfo=png,default_image=True,**common)
    for lossless,name in [(True,'motion'),(False,'lossy')]:
        images[0].save(root/(name+'.webp'),lossless=lossless,xmp=b'SyntheticPrivate',**common)
    # TIFF, orientation 1 inside EXIF, animation background and a non-default loop count.
    exif=Image.Exif()
    exif[274]=1
    exif[315]='SyntheticPrivate'
    images[0].save(root/'exif.webp',exif=exif,lossless=True,background=(10,20,30,50),**common)
    for path in root.iterdir():
        assert b'SyntheticPrivate' in path.read_bytes(),path

def fingerprint(path):
    with Image.open(path) as im:
        fields=[im.format,im.size,im.info.get('loop'),im.info.get('background'),im.info.get('default_image')]
        frames=[]
        for i in range(im.n_frames):
            im.seek(i)
            pixels=im.convert('RGBA').tobytes()
            frames.append([hashlib.sha256(pixels).hexdigest(), im.info.get('duration'),
                           im.info.get('disposal'),im.info.get('blend'),getattr(im,'disposal_method',None)])
        return fields,frames

if __name__=='__main__':
    root=Path('app/src/androidTest/assets/motion')
    if sys.argv[1]=='generate':
        generate(root)
    else:
        out=Path(sys.argv[1])
        report={}
        for path in sorted(root.iterdir()):
            cleaned=out/path.name
            assert b'SyntheticPrivate' not in cleaned.read_bytes()
            before=fingerprint(path)
            assert before==fingerprint(cleaned),path.name
            report[path.name]=dict(properties=before[0],frames=before[1],source=hashlib.sha256(path.read_bytes()).hexdigest(),
                   output=hashlib.sha256(cleaned.read_bytes()).hexdigest())
        print(json.dumps(report,indent=2))
