"""Generate synthetic editable content, validate with Poppler, MuPDF and pikepdf."""
import io, json, sys, subprocess
from pathlib import Path
from hashlib import sha256
import fitz, pikepdf
from PIL import Image

assets = Path('app/src/androidTest/assets')
def stream(header, body):
    return b"<< "+header+b" /Length %d >>\nstream\n"%len(body)+body+b"\nendstream"

def form():
    bodies = [
        b"<< /Type /Catalog /Pages 2 0 R /AcroForm 4 0 R >>",
        b"<< /Type /Pages /Count 1 /Kids [3 0 R] >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Resources << /Font << /F1 7 0 R >> >> /Contents 8 0 R /Annots [5 0 R] >>",
        b"<< /Fields [5 0 R] /DA (/F1 12 Tf 0 g) /NeedAppearances false /DR << /Font << /F1 7 0 R >> >> >>",
        b"<< /Type /Annot /Subtype /Widget /FT /Tx /T (reference) /V (ORDER-135) /DV (DEFAULT) /P 3 0 R /F 4 /Rect [30 130 230 160] /AP << /N 6 0 R >> >>",
        stream(b"/Type /XObject /Subtype /Form /BBox [0 0 200 30] /Resources << /Font << /F1 7 0 R >> >>",
               b"q 0 0 200 30 re W n BT /F1 12 Tf 0 g 4 9 Td (ORDER-135) Tj ET Q"),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        stream(b"",b"BT /F1 12 Tf 30 190 Td (Reference) Tj ET"),
        b"<< /Author <FEFF062706440645062406440641> /Custom 10 0 R >>",
        b"<< /Label (PRIVATE) /History [true 4 <FEFF06330644> 11 0 R] >>",
        b"[(PRIVATE) /Internal null]"]
    data = bytearray(b"%PDF-1.7\n")
    xref = bytearray(b"xref\n0 12\n0000000000 65535 f \n")
    for i,obj in enumerate(bodies,1):
        xref += b"%010d 00000 n \n"%len(data)
        data += b"%d 0 obj\n"%i+obj+b"\nendobj\n"
    return data+xref+b"trailer\n<< /Root 1 0 R /Info 9 0 R /Size 12 >>\nstartxref\n%d\n%%%%EOF\n"%len(data)

def generate():
    (assets/'editable.pdf').write_bytes(form())
    doc=fitz.open()
    page=doc.new_page(width=200,height=200)
    for i,mode in enumerate(('RGBA','CMYK')):
        raw=bytes([(i+1)*45,45,145,170])*45*65
        pic=Image.frombytes(mode,(45,65),raw)
        buf=io.BytesIO()
        pic.save(buf,format='PNG' if not i else 'TIFF')
        page.insert_image((25+i*90,30,95+i*90,130),stream=buf.getvalue())
    doc.set_metadata(dict(author='PRIVATE'))
    doc.save(assets/'planes.pdf',deflate=True,no_new_id=True)
    doc.close()
    image=Image.frombytes("RGB",(128,96),bytes([40,45,210])*128*48+bytes([240,8,6])*128*48)
    exif=Image.Exif()
    exif[315]="Synthetic Name"
    exif[274]=1
    image.save(assets/'avif-still.avif',quality=78,exif=exif,xmp=b'<x:xmpmeta>Synthetic Name</x:xmpmeta>')

def compare(out):
    report={}
    for name in ['editable.pdf','planes.pdf','avif-still.avif']:
        a,b=assets/name,out/name
        entry=dict(source=sha256(a.read_bytes()).hexdigest(),output=sha256(b.read_bytes()).hexdigest())
        if name.endswith('pdf'):
            with pikepdf.open(b,attempt_recovery=False) as pdf:
                assert not pdf.check_pdf_syntax() and '/Info' not in pdf.trailer
                assert b'PRIVATE' not in b.read_bytes()
            with fitz.open(a) as left,fitz.open(b) as right:
                assert left[0].get_pixmap(dpi=150).samples==right[0].get_pixmap(dpi=150).samples
                assert left[0].get_text()==right[0].get_text()
                if name=='editable.pdf':
                    assert left.is_form_pdf==right.is_form_pdf==1
                    page=right[0]
                    w=next(page.widgets())
                    assert w.field_name=='reference' and w.field_value=='ORDER-135'
                    w.field_value="QA-edited"
                    w.update()
                    with fitz.open(stream=right.tobytes(),filetype='pdf') as reopened:
                        assert next(reopened[0].widgets()).field_value=='QA-edited'
                    entry['field_survived_edit_and_reopen']=True
                else:
                    assert len(right[0].get_images())==2
                    entry['planes']=[(item[3],item[4],item[5],bool(item[1])) for item in right[0].get_images()]
            assert subprocess.check_output(['pdftotext',a,'-'])==subprocess.check_output(['pdftotext',b,'-'])
        else:
            with Image.open(a) as left, Image.open(b) as right:
                assert left.info.get('xmp') and left.info.get('exif')
                assert not right.info.get('xmp') and not right.info.get('exif')
                assert left.size==right.size and left.tobytes()==right.tobytes()
                assert b'Synthetic Name' not in b.read_bytes()
        report[name]=dict(**entry,pixels_equal=True,metadata_removed=True)
    print(json.dumps(report,indent=2))

if __name__=='__main__':
    generate() if sys.argv[1]=='generate' else compare(Path(sys.argv[1]))
