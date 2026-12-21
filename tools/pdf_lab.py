"""Regenerate the public A15 corpus. Desktop only, never imported by Android.
The disposable signing identities exist only in this process. No production
credential, key file or network service participates.
"""
import base64
import datetime as dt
import io
import secrets
import tempfile
import zipfile
from pathlib import Path

import fitz
from asn1crypto import keys, x509 as asn1
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as ser
from cryptography.hazmat.primitives.asymmetric import ec
from pyhanko.pdf_utils.incremental_writer import IncrementalPdfFileWriter
from pyhanko.sign import signers
from pyhanko_certvalidator.registry import SimpleCertificateStore

ASSETS = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets'


def sign(pdf, index):
    identity = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME,
                                             f'MC disposable PDF lab {index}')])
    key = ec.generate_private_key(ec.SECP256R1())
    now = dt.datetime.now(dt.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(identity).issuer_name(identity)
            .public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(now - dt.timedelta(days=1))
            .not_valid_after(now + dt.timedelta(days=30)).sign(key, hashes.SHA256()))
    signer = signers.SimpleSigner(
        asn1.Certificate.load(cert.public_bytes(ser.Encoding.DER)),
        keys.PrivateKeyInfo.load(key.private_bytes(
            ser.Encoding.DER, ser.PrivateFormat.PKCS8, ser.NoEncryption())),
        SimpleCertificateStore())
    result = signers.sign_pdf(
        IncrementalPdfFileWriter(io.BytesIO(pdf)),
        signers.PdfSignatureMetadata(field_name=f'Lab{index}', md_algorithm='sha256'),
        signer=signer)
    return result.getvalue()


def arabic():
    # Self-drawn Type 3 glyphs and an explicit Unicode mapping for باب.
    def stream(body):
        return f'<< /Length {len(body)} >>\nstream\n{body}\nendstream'
    objs = [
        '<< /Type /Catalog /Pages 2 0 R >>',
        '<< /Type /Pages /Count 1 /Kids [3 0 R] >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 240 120] '
        '/Resources << /Font << /F 4 0 R >> >> /Contents 5 0 R >>',
        '<< /Type /Font /Subtype /Type3 /FontBBox [0 0 600 800] '
        '/FontMatrix [0.001 0 0 0.001 0 0] /CharProcs << /b 6 0 R /a 7 0 R /i 8 0 R >> '
        '/Encoding << /Type /Encoding /Differences [65 /b /a /i] >> /FirstChar 65 '
        '/LastChar 67 /Widths [600 200 300] /Resources << >> /ToUnicode 9 0 R >>',
        stream('BT /F 100 Tf 65 24 Td (ABC) Tj ET'),
        stream('600 0 d0 42 w 60 400 m 60 200 l 540 200 l 540 400 l S 275 60 50 50 re f'),
        stream('200 0 d0 42 w 130 750 m 130 200 l 200 200 l S'),
        stream('300 0 d0 42 w 0 200 m 200 200 l 200 400 l S 150 60 50 50 re f'),
        stream('/CIDInit /ProcSet findresource begin 12 dict begin begincmap\n'
               '/CIDSystemInfo << /Registry (MC) /Ordering (Lab) /Supplement 0 >> def\n'
               '/CMapName /MC def /CMapType 2 def 1 begincodespacerange <00> <FF> endcodespacerange\n'
               '3 beginbfchar <41> <0628> <42> <0627> <43> <0628> endbfchar\n'
               'endcmap CMapName currentdict /CMap defineresource pop end end'),
        '<< /Author (LAB-ARABIC-AUTHOR) /Title <FEFF062806270628> >>'
    ]
    out = '%PDF-1.4\n'
    offsets = []
    for num, obj in enumerate(objs, 1):
        offsets.append(len(out))
        out += f'{num} 0 obj\n{obj}\nendobj\n'
    xref = len(out)
    out += 'xref\n0 11\n0000000000 65535 f \n'
    out += ''.join(f'{off:010} 00000 n \n' for off in offsets)
    out += f'trailer\n<< /Size 11 /Root 1 0 R /Info 10 0 R >>\nstartxref\n{xref}\n%%EOF\n'
    return out.encode('ascii')


def generate():
    simple = (ASSETS/'metadata.pdf').read_bytes()
    signed = sign(arabic(), 1)
    yield 'signed', signed
    yield 'double', sign(signed, 2)
    yield 'arabic', arabic()
    yield 'damaged', simple[:-34]
    with fitz.open(stream=simple, filetype='pdf') as doc:
        for kind, user in [('encrypted', ''), ('password', secrets.token_hex(16))]:
            yield kind, doc.tobytes(encryption=fitz.PDF_ENCRYPT_AES_256,
                                    owner_pw=secrets.token_hex(16), user_pw=user, permissions=0)
    with tempfile.TemporaryDirectory() as tmp:
        f = Path(tmp)/'revision.pdf'
        f.write_bytes(simple)
        with fitz.open(f) as doc:
            doc.set_metadata({'author': 'SECOND-REVISION'})
            doc.saveIncr()
        yield 'revised', f.read_bytes()
    for name in ['form', 'attachment', 'annotation']:
        with fitz.open(stream=simple, filetype='pdf') as doc:
            page = doc[0]
            if name == 'form':
                widget = fitz.Widget()
                widget.field_name = 'lab'
                widget.field_type = fitz.PDF_WIDGET_TYPE_TEXT
                widget.rect = fitz.Rect(12, 20, 100, 44)
                page.add_widget(widget)
            elif name == 'attachment':
                doc.embfile_add('sample.txt', b'sample attachment')
            else:
                page.add_text_annot((80, 120), 'Visible annotation')
            yield name, doc.tobytes()
    with fitz.open() as doc:
        doc.set_metadata({'author': 'LAB-PAGES-AUTHOR'})
        for page in range(1, 34):
            doc.new_page(width=180, height=240).insert_text((24, 56), f'Page {page}')
            if page >= 31:
                yield f'pages{page}', doc.tobytes()


if __name__ == '__main__':
    archive = io.BytesIO()
    with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED) as z:
        for name, data in generate():
            z.writestr(name, data)
    (ASSETS/'pdf-lab.b64').write_bytes(base64.encodebytes(archive.getvalue()))
