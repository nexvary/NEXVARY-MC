"""Compare generated inputs with EngineLab copies using independent decoders."""
from pathlib import Path
from hashlib import sha256
import json, sys
from PIL import Image
import pikepdf, fitz

Image.MAX_IMAGE_PIXELS=210000000
src,dst=map(Path,sys.argv[1:3])
results={}
for path in sorted(src.iterdir()):
    copy=dst/path.name
    if path.suffix=='.png':
        for f in (path,copy):
            with Image.open(f) as image: image.verify()
        with Image.open(path) as a, Image.open(copy) as b:
            assert a.mode==b.mode=='RGB' and a.size==b.size and not b.info
            for y in range(0,a.height,64):
                box=(0,y,a.width,min(y+64,a.height))
                assert a.crop(box).tobytes()==b.crop(box).tobytes()
    else:
        with pikepdf.open(copy,attempt_recovery=False) as doc:
            assert '/Info' not in doc.trailer and '/ID' not in doc.trailer
            assert '/Metadata' not in doc.Root and not doc.check_pdf_syntax()
        with fitz.open(path) as a, fitz.open(copy) as b:
            assert len(a)==len(b)
            for left,right in zip(a,b):
                assert left.get_text()==right.get_text()
                assert left.rect==right.rect
                assert left.get_pixmap().samples==right.get_pixmap().samples
    results[path.name]=[sha256(f.read_bytes()).hexdigest() for f in (path,copy)]
print(json.dumps(results,indent=2))
