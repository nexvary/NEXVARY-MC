"""Local destinations, open and closed outline branches and four types of text markup."""
import sys,json
from pathlib import Path
import fitz,pikepdf

src=Path('app/src/androidTest/assets/markup.pdf')


def generate():
    drawing=b"BT /F1 16 Tf 22 171 Td (NEXVARY test document) Tj ET"
    bodies=[
        b"<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Resources << /Font << /F1 10 0 R >> >> /Contents 11 0 R /Annots [12 0 R 13 0 R 14 0 R 15 0 R 16 0 R] >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Resources << >> >>",
        b"<< /Type /Outlines /Count 2 /First 6 0 R /Last 6 0 R >>",
        b"<< /Title (Chapter) /Parent 5 0 R /Count 1 /First 7 0 R /Last 7 0 R /Dest [3 0 R /Fit] >>",
        b"<< /Title (Section) /Parent 6 0 R /Count -1 /First 8 0 R /Last 8 0 R /Dest [4 0 R /Fit] >>",
        b"<< /Title (Topic) /Parent 7 0 R /A << /S /GoTo /D [3 0 R /XYZ 20 20 1] >> >>",
        b"<< /Author (SyntheticPrivate) /Title (SyntheticPrivate) >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        b"<< /Length %d >>\nstream\n"%len(drawing)+drawing+b"\nendstream",
        b"<< /Type /Annot /Subtype /Link /Rect [10 10 50 20] /Border [0 0 0] /Dest [4 0 R /Fit] >>"]
    for i,kind in enumerate(['Highlight','Underline','StrikeOut','Squiggly']):
        y=169-i*37
        bodies.append((f"<< /Type /Annot /Subtype /{kind} /P 3 0 R /Rect [19 {y-2} 220 {y+18}] "
                       f"/QuadPoints [20 {y+16} 218 {y+16} 20 {y} 218 {y}] /C [1 .5 0] /F 4 >>").encode())
    data=bytearray(b'%PDF-1.7\n')
    xref=bytearray(b'xref\n0 17\n0000000000 65535 f \n')
    for n,body in enumerate(bodies,1):
        xref+=b'%010d 00000 n \n'%len(data)
        data+=b'%d 0 obj\n'%n+body+b'\nendobj\n'
    src.write_bytes(data+xref+b'trailer\n<< /Size 17 /Root 1 0 R /Info 9 0 R >>\nstartxref\n%d\n%%%%EOF\n'%len(data))


def check(dst):
    with pikepdf.open(dst,attempt_recovery=False) as pdf:
        assert '/Info' not in pdf.trailer and not pdf.check_pdf_syntax()
    with fitz.open(src) as a,fitz.open(dst) as b:
        assert a.get_toc()==b.get_toc() and len(a.get_toc())==3
        assert a[0].get_links()==b[0].get_links() and len(b[0].get_links())==1
        assert len(b)==len(a)==2
        for p,q in zip(a,b):
            assert p.get_text()==q.get_text()
            assert p.get_pixmap(dpi=144).samples==q.get_pixmap(dpi=144).samples
        def marks(p):
            return [(x.type[1],x.vertices,x.colors) for x in p.annots()]
        assert marks(a[0])==marks(b[0]) and len(marks(b[0]))==4
        print(json.dumps(dict(outline=b.get_toc(),annotations=marks(b[0]),links=1,
                              pixels_equal=True,text_equal=True,metadata_removed=True),indent=2))


if __name__=='__main__':
    generate() if sys.argv[1]=='generate' else check(Path(sys.argv[1]))
