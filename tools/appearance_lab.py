"""Independent checks for appearance streams and row-filtered PDF images."""
from pathlib import Path
import sys,json,zlib,hashlib
import pikepdf,fitz
from PIL import Image
root=Path('app/src/androidTest/assets')
kinds=['Highlight','Underline','StrikeOut','Squiggly','Square','Circle','Line','Polygon','PolyLine']

def generate():
    with pikepdf.open(root/'markup.pdf') as doc:
        page=doc.pages[0]
        for i,kind in enumerate(kinds):
            if i<4:
                a=page.Annots[i+1]
                code=[b'0.95 0.9 0.2 rg 0 0 200 12 re f',b'0 1 m 200 1 l S',b'0 9 m 200 9 l S',b'0 2 m 5 5 l 10 2 l 15 5 l 20 2 l S'][i]
                bbox=[0,0,200,20]
            else:
                x=8+(i-4)*55
                a=doc.make_indirect(pikepdf.Dictionary(Type=pikepdf.Name.Annot,Subtype=pikepdf.Name('/'+kind),
                      P=page.obj,Rect=[x,25,x+45,60],F=4,C=[1,0,0]))
                if kind=='Line':a.L=[x,25,x+45,60]
                if kind in ('Polygon','PolyLine'):a.Vertices=[x,25,x+25,60,x+45,25]
                page.Annots.append(a)
                code=[b'2 2 40 30 re S',b'4 17 m 4 37 41 37 41 17 c 41 -3 4 -3 4 17 c S',
                      b'0 0 m 45 35 l S',b'0 0 m 25 35 l 45 0 l h S',b'0 0 m 25 35 l 45 0 l S'][i-4]
                bbox=[0,0,45,35]
            stream=doc.make_stream(b'q 1 0 0 RG '+code+b' Q')
            stream.Type=pikepdf.Name.XObject
            stream.Subtype=pikepdf.Name.Form
            stream.BBox=bbox
            stream.Resources=pikepdf.Dictionary()
            a.AP=pikepdf.Dictionary(N=stream)
        doc.save(root/'appearance20.pdf',force_version='2.0',compress_streams=False,deterministic_id=True)
    with pikepdf.Pdf.new() as pdf:
        page=pdf.add_blank_page(page_size=(220,180))
        w,h=256,150
        def row(y):
            # Exercise all PNG row selectors. The compressed stream crosses 16 KiB blocks.
            return bytes([y%5])+bytes((x*19+y*13)%256 for x in range(3*w))
        image=pdf.make_stream(zlib.compress(b''.join(row(y) for y in range(h))))
        image.Type=pikepdf.Name.XObject
        image.Subtype=pikepdf.Name.Image
        image.Width=w
        image.Height=h
        with Image.open(root/'display-p3.jpg') as original:
            profile=pdf.make_stream(original.info['icc_profile'])
        profile.N=3
        image.ColorSpace=pikepdf.Array([pikepdf.Name.ICCBased,profile])
        image.BitsPerComponent=8
        image.Filter=pikepdf.Name.FlateDecode
        image.DecodeParms=pikepdf.Dictionary(Colors=3,Columns=w,BitsPerComponent=8,Predictor=15)
        page.Resources=pikepdf.Dictionary(XObject=pikepdf.Dictionary(Im=image))
        page.Contents=pdf.make_stream(b'q 200 0 0 150 10 10 cm /Im Do Q')
        pdf.docinfo['/Author']='SyntheticPrivate'
        pdf.save(root/'filtered.pdf',deterministic_id=True)

def verify(out):
    results={}
    for name in ['appearance20.pdf','filtered.pdf']:
        source,dest=root/name,out/name
        with pikepdf.open(dest,attempt_recovery=False) as pdf, pikepdf.open(source) as org:
            assert not pdf.check_pdf_syntax() and '/Info' not in pdf.trailer and '/Info' in org.trailer
            assert b'SyntheticPrivate' not in dest.read_bytes()
            if name=='filtered.pdf':
                a,b=org.pages[0].Resources.XObject.Im,pdf.pages[0].Resources.XObject.Im
                assert a.ColorSpace[1].read_bytes()==b.ColorSpace[1].read_bytes()
                assert a.read_raw_bytes()==b.read_raw_bytes()
                assert a.read_bytes()==b.read_bytes() and len(b.read_bytes())==256*150*3
            else:
                assert pdf.pdf_version=='2.0'
                for a,b in zip(org.pages[0].Annots[1:],pdf.pages[0].Annots[1:]):
                    assert a.AP.N.read_bytes()==b.AP.N.read_bytes()
        with fitz.open(source) as a, fitz.open(dest) as b:
            for left,right in zip(a,b):
                assert left.get_pixmap(dpi=144).samples==right.get_pixmap(dpi=144).samples
                assert left.get_text()==right.get_text()
            if name=='appearance20.pdf':
                assert [x.type[1] for x in b[0].annots()]==kinds
                assert a[0].get_links()==b[0].get_links()
        results[name]=dict(output=hashlib.sha256(dest.read_bytes()).hexdigest(),pixels=True,metadata_removed=True,
                           preserved=kinds if name=='appearance20.pdf' else 'all decoded RGB samples and exact Flate stream')
    print(json.dumps(results,indent=2))
if __name__=='__main__':
    generate() if sys.argv[1]=='generate' else verify(Path(sys.argv[1]))
