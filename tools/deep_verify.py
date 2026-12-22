"""Offline comparison of synthetic PDF fixtures with PyMuPDF, Pillow and piexif.
Use only on the generated lab set. Never emit EXIF values or document text."""
import fitz,io,sys,csv,hashlib,piexif,time
from PIL import Image
from pathlib import Path
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).parent
def digest(z):return hashlib.sha256(z).digest()
def audit(doc):
 ids={im[0] for page in doc for im in page.get_images(full=True)}
 stats=[0]*7;images={}
 for id in sorted(ids):
  jpeg=doc.xref_stream_raw(id)
  assert jpeg.startswith(b'\xff\xd8')
  im=Image.open(io.BytesIO(jpeg));im.load()
  tags=im.getexif()
  stats[0]+=bool(tags)
  stats[1]+=len(tags.get_ifd(34853)) if 34853 in tags else 0
  stats[2]+=int('photoshop' in im.info)
  stats[3]+=int('xmp' in im.info or any(k=='APP1' and v.startswith(b'http://ns.adobe.com/') for k,v in im.applist))
  stats[4]+=int('comment' in im.info)
  stats[5]+=bool(piexif.load(jpeg).get('thumbnail')) if tags else 0
  stats[6]+=sum(len(tags.get_ifd(k)) for k in (34665,34853) if k in tags)+len(tags)
  images[id]=(im.size,digest(im.convert('RGB').tobytes()),digest(jpeg[jpeg.index(b'\xff\xda',jpeg.index(b'\xff\xd9')+2 if b'Exif\0\0' in jpeg and jpeg.count(b'\xff\xd9')>1 else 0):jpeg.rindex(b'\xff\xd9')]))
 return images,stats
def run(p):
 with fitz.open(p) as a,fitz.open(root/'outputs'/p.name) as b,fitz.open(root/'deep'/p.name) as c:
  assert len(a)==len(b)==len(c) and a.get_toc()==b.get_toc()==c.get_toc()
  for doc in (b,c):
   assert not doc.is_repaired and not doc.get_xml_metadata()
   assert not any(doc.metadata.get(k) for k in ('title','creator','producer','author','subject','creationDate','modDate','keywords'))
  for x,y,z in zip(a,b,c):
   assert x.rect==y.rect==z.rect and x.get_text()==y.get_text()==z.get_text()
   assert x.get_pixmap().samples==y.get_pixmap().samples==z.get_pixmap().samples
   assert x.get_fonts()==y.get_fonts()==z.get_fonts()
  original,pre=audit(a);standard,mid=audit(b);deep,post=audit(c)
  assert original==standard==deep and pre==mid and not any(post)
  if p.stem.startswith('privacy'):assert min(pre)>0,pre
  assert b'MC-PRIVATE' not in (root/'deep'/p.name).read_bytes()
  return [p.name,len(a),sum(len(q.get_images()) for q in a),len(original),len(deep),pre[0],0,*pre,*mid,*post,'PASS','PASS','PASS']
columns='exif gps_fields iptc xmp comment thumbnail ifd_fields'.split()
with (root/'privacy.csv').open('w') as f:
 w=csv.writer(f);w.writerow(['fixture','pages','image_references','unique','checked','images_cleaned','unsupported']+[k+'_'+c for k in ('input','standard','deep') for c in columns]+['visual','structure','privacy'])
 for n in sorted((root/'deep').glob('*.pdf')):w.writerow(run(root/'inputs'/n.name))
