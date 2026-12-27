"""Independent offline checks after testDebugUnitTest. Requires poppler-utils."""
import base64
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
REPORTS = ROOT/'app/build/reports/pdf'
ASSETS = ROOT/'app/src/androidTest/assets'


def run(*args):
    return subprocess.check_output(args, env={**os.environ, 'LC_ALL': 'C'}, timeout=30)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def signatures(samples, work):
    results = {}
    for name, count in [('signed', 1), ('double', 2)]:
        pdf = work/(name + '.pdf')
        data = samples.read(name)
        pdf.write_bytes(data)
        # Verify CMS bytes only, without checking trust or making network calls.
        output = run('pdfsig', '-nocert', pdf).decode()
        assert output.count('Signature #') == count
        assert output.count('Signature Validation: Signature is Valid.') == count
        assert 'Total document signed' in output
        assert pdf.read_bytes() == data
        results[name] = {'sha256': digest(data), 'valid_signatures': count}
        print(f'PASS {name}: {count} CMS signatures, no trust assertion')
    assert samples.read('double').startswith(samples.read('signed'))
    return results


def inspect(pdf, pages, target):
    info = run('pdfinfo', '-box', '-f', '1', '-l', str(pages), pdf).decode()
    assert int(re.search(r'^Pages:\s+(\d+)$', info, re.M)[1]) == pages
    dimensions = [line for line in info.splitlines() if re.match(r'Page\s+\d+ ', line)]
    assert sum(' size:' in line for line in dimensions) == pages
    text = run('pdftotext', '-enc', 'UTF-8', pdf, '-')
    assert text.strip()
    run('pdftoppm', '-r', '96', pdf, target)
    frames = sorted(target.parent.glob(target.name + '-*.ppm'))
    assert len(frames) == pages
    hashes = [digest(frame.read_bytes()) for frame in frames]
    return info, dimensions, text, hashes


def compare(name, pages, work):
    src = REPORTS/f'{name}.input.pdf'
    clean = REPORTS/f'{name}.clean.pdf'
    if name.startswith('bytes'):
        assert src.stat().st_size == int(name[5:])
    before, sizes1, text1, pixels1 = inspect(src, pages, work/(name + '-before'))
    after, sizes2, text2, pixels2 = inspect(clean, pages, work/(name + '-after'))
    assert sizes1 == sizes2 and text1 == text2 and pixels1 == pixels2
    if name == 'arabic':
        assert 'باب' in text1.decode()
    assert 'Author:' in before
    assert not re.search(r'^(Author|Title|Subject|Keywords|Creator|Producer|CreationDate|ModDate):',
                         after, re.M)
    assert not run('pdfinfo', '-meta', clean).strip()
    for marker in [b'SYNTHETIC-', b'LAB-ARABIC-', b'LAB-PAGES-', b'/ID', b'/Info', b'/Metadata']:
        assert marker not in clean.read_bytes()
    print(f'PASS {name}: {pages} pages, geometry, extracted text, pixels, properties')
    return {'pages': pages, 'input': digest(src.read_bytes()), 'clean': digest(clean.read_bytes()),
            'text': digest(text2), 'page_hashes': pixels2}


def main():
    assert __debug__, 'Checks require Python assertions'
    archive = base64.b64decode((ASSETS/'pdf-lab.b64').read_bytes())
    result = {'archive_sha256': digest(archive)}
    with tempfile.TemporaryDirectory() as tmp, ZipFile(io.BytesIO(archive)) as samples:
        work = Path(tmp)
        result['signatures'] = signatures(samples, work)
        for name in ['encrypted', 'password', 'form', 'attachment', 'revised', 'annotation']:
            data = samples.read(name)
            f = work/f'{name}.pdf'
            f.write_bytes(data)
            if name == 'password':
                assert b'/Encrypt' in data
                check = subprocess.run(['pdfinfo', f], capture_output=True, timeout=15,
                                       env={**os.environ, 'LC_ALL': 'C'})
                assert check.returncode and b'Incorrect password' in check.stderr
            elif name == 'encrypted':
                assert re.search(rb'Encrypted:\s+yes .*AES-256', run('pdfinfo', f))
            elif name == 'form':
                assert re.search(rb'Form:\s+AcroForm', run('pdfinfo', f))
            elif name == 'attachment':
                assert b'sample.txt' in run('pdfdetach', '-list', f)
            elif name == 'revised':
                assert data.count(b'%%EOF') >= 2 and b'SECOND-REVISION' in run('pdfinfo', f)
            else:
                assert b'/Annots' in data
            print(f'PASS {name} fixture')
        counts = {'arabic': 1, 'pages31': 31, 'pages32': 32, 'bytes8388607': 2, 'bytes8388608': 2, 'bytes8388609': 2, 'pages33': 33, 'revised': 2, 'modern': 1, 'linear': 1, 'hybrid': 1}
        result['copies'] = {key: compare(key, n, work) for key, n in counts.items()}
    (REPORTS/'independent.json').write_text(json.dumps(result, indent=2) + '\n')
    print('PASS independent PDF validation')


if __name__ == '__main__':
    main()
