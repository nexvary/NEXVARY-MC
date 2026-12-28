"""Generate synthetic single-page PDFs, exercise EngineLab and verify independently."""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

import fitz
import pikepdf


def make(version):
    drawing = b"BT /F1 16 Tf 16 120 Td (NEXVARY /Author visible text) Tj ET"
    author = ("\ufeffاختبار خاص".encode("utf-8" if version == "2.0" else "utf-16-be")
              if version >= "1.2" else b"private")
    objects = [b"<< /Type /Catalog /Pages 2 0 R >>",
               b"<< /Type /Pages /Count 1 /Kids [3 0 R] >>",
               b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 340 240] /Contents 4 0 R "
               b"/Resources << /ProcSet [/PDF /Text] /Font << /F1 5 0 R >> >> >>",
               b"<< /Length %d >>\nstream\n" % len(drawing) + drawing + b"\nendstream",
               b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
               b"<< /Author 7 0 R /InternalNote (PRIVATE-MARKER) >>", b"<%s>" % author.hex().encode()]
    data = bytearray(b"%PDF-" + version.encode() + b"\n")
    xref = bytearray(b"xref\n0 8\n0000000000 65535 f \n")
    for i, body in enumerate(objects, 1):
        xref += b"%010d 00000 n \n" % len(data)
        data += b"%d 0 obj\n" % i + body + b"\nendobj\n"
    return data + xref + b"trailer\n<< /Size 8 /Root 1 0 R /Info 6 0 R >>\nstartxref\n%d\n%%%%EOF\n" % len(data)


def compare(src, dst):
    with pikepdf.open(src, attempt_recovery=False) as a, pikepdf.open(dst, attempt_recovery=False) as b:
        assert "/Author" in a.trailer.Info and "/Info" not in b.trailer
        assert a.pdf_version == b.pdf_version and "/Metadata" not in b.Root
        assert not b.check_pdf_syntax() and b"PRIVATE-MARKER" not in dst.read_bytes()
        assert len(a.pages) == len(b.pages) == 1
        assert a.pages[0].Contents.read_raw_bytes() == b.pages[0].Contents.read_raw_bytes()
    with fitz.open(src) as a, fitz.open(dst) as b:
        assert a[0].get_text() == b[0].get_text() and "/Author visible" in b[0].get_text()
        assert a[0].get_pixmap(dpi=144).samples == b[0].get_pixmap(dpi=144).samples


def main(cp):
    with tempfile.TemporaryDirectory() as d:
        out = Path(d) / "out"
        out.mkdir()
        cases = {}
        for version in [f"1.{n}" for n in range(8)] + ["2.0"]:
            src = Path(d) / (version + ".pdf")
            src.write_bytes(make(version))
            cases[src] = version
        subprocess.run(["java", "-Xmx128m", "-cp", cp, "com.nexvary.mc.EngineLab", out, *cases],
                       check=True, stdout=sys.stderr)
        for src, version in cases.items():
            assert src.read_bytes() == make(version)
            compare(src, out / src.name)
        print(json.dumps(dict(versions=list(cases.values()), fixture="classic, single page, indirect Info",
                              pikepdf=pikepdf.__version__, pymupdf=fitz.VersionBind,
                              syntax=True, metadata_removed=True, content_bytes_equal=True,
                              pixels_144dpi_equal=True, text_equal=True, originals_unchanged=True), indent=2))


if __name__ == "__main__":
    main(sys.argv[1])
