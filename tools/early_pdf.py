"""Verify early PDF variants, classic xref, numbered pages and uncompressed images."""
import sys, tempfile,json,hashlib,subprocess,fitz,pikepdf
from pathlib import Path
def make(v,pages,kind):
    ids=[3+i*3 for i in range(pages)]
    objects=[b'<< /Type /Catalog /Pages 2 0 R >>',
         b'<< /Type /Pages /Count %d /Kids [ '%pages+b' '.join(b'%d 0 R'%i for i in ids)+b' ] >>']
    def stream(h,d):
        return b'<< '+h+b' /Length %d >>\nstream\n'%len(d)+d+b'\nendstream'
    rgb=kind=='RGB'
    for i,page in enumerate(ids):
        objects.append(b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 240] /Contents %d 0 R '%(page+1)+
           b'/Resources << /ProcSet [/PDF /Text /ImageB /ImageC] /Font << /F %d 0 R >> '%(3+pages*3)+
           b'/XObject << /Img %d 0 R >> >> >>'%(page+2))
        objects.append(stream(b'',b'BT /F 11 Tf 15 215 Td (Public page %d) Tj ET q 210 0 0 150 25 25 cm /Img Do Q'%i))
        objects.append(stream(b'/Type /XObject /Subtype /Image /Width 37 /Height 29 /BitsPerComponent 8 /ColorSpace /Device'+kind.encode(),
             bytes((k+i)%255 for k in range(37*29*(3 if rgb else 1)))))
    objects +=[b'<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>',b'<< /Author (SyntheticPrivate) /Custom (SyntheticPrivate) >>']
    data=bytearray(b'%PDF-'+v.encode()+b'\n%\xca\xfe\xba\xbe\n')
    xref=bytearray(b'xref\n0 %d\n0000000000 65535 f \n'%(len(objects)+1))
    for i,obj in enumerate(objects,1):
        xref+=b'%010d 00000 n \n'%len(data)
        data+=b'%d 0 obj\n'%i+obj+b'\nendobj\n'
    return data+xref+b'trailer\n<< /Size %d /Root 1 0 R /Info %d 0 R >>\nstartxref\n%d\n%%%%EOF\n'%(len(objects)+1,len(objects),len(data))
rows=[]
with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp)
    out=root/'out'
    out.mkdir()
    for v in ('1.0','1.1','1.2','1.3','1.4','1.5','1.6','1.7'):
        for kind in ('Gray','RGB'):
            for count in (1,7,33):
                p=root/f'{v}-{kind}-{count}.pdf'
                p.write_bytes(make(v,count,kind))
                d=out/p.name
                subprocess.run(['java','-Xmx128m','-cp',sys.argv[1],'com.nexvary.mc.EngineLab',out,p],check=True,stdout=subprocess.DEVNULL)
                assert make(v,count,kind)==p.read_bytes() and b'SyntheticPrivate' not in d.read_bytes()
                with pikepdf.open(d,attempt_recovery=False) as pdf:
                    assert not pdf.check_pdf_syntax() and pdf.pdf_version==v and '/Info' not in pdf.trailer
                with fitz.open(p) as a,fitz.open(d) as b:
                    assert len(a)==len(b)==count
                    for i in range(count):
                        assert a[i].get_pixmap(dpi=120).samples==b[i].get_pixmap(dpi=120).samples
                        assert a[i].get_text()==b[i].get_text() and str(i) in b[i].get_text()
                assert subprocess.check_output(['pdftotext',p,'-'])==subprocess.check_output(['pdftotext',d,'-'])
                rows.append(dict(version=v,pages=count,plane=kind,pixels_equal=True,text_equal=True,metadata_removed=True,status='PASS'))
print(json.dumps(rows,indent=2))
