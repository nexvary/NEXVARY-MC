"""Offline source and archive policy checks. Never emit matched secret values."""
from pathlib import Path
import hashlib,re,subprocess,zipfile,sys
root=Path(__file__).resolve().parents[1]
for row in (root/'tools/icons.sha256').read_text().splitlines():
    expected,name=row.split('  ')
    assert hashlib.sha256((root/name).read_bytes()).hexdigest()==expected,name
def check(name,data):
    assert not re.search(r'(?i)(\.(p12|jks|pkcs12|pem|pfx|keystore|key)|(?:signing|keystore)\.properties)$',name),name
    assert not re.search(rb'-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----|gh[pousr]_[0-9a-zA-Z]{36}|github_pat_[a-zA-Z0-9_]{70,}|AKIA[A-Z0-9]{16}',data),name
for p in subprocess.check_output(['git','ls-files','-z'],cwd=root).decode().split('\0'):
    if p: check(p,(root/p).read_bytes())
# Require an explicit license review when production dependencies change.
deps=re.findall(r"\b(?:api|implementation|runtimeOnly)\s+'([^']+)'",(root/'app/build.gradle').read_text())
assert sorted(deps)==['androidx.core:core:1.13.1!!','com.drewnoakes:metadata-extractor:2.19.0']
for apk in sys.argv[1:]:
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        for name in z.namelist(): check(name,z.read(name))
        assert any(n.startswith('assets/licenses/') for n in z.namelist())
        assert not any(n.endswith('.so') for n in z.namelist())
print('PASS icon hashes, secret patterns and dependency policy')
# Pin the original list itself and its two indirect dependencies, even if
# someone regenerates the working list along with changed launcher files.
for name, digest in {
    'tools/icons.sha256':'dfa8197134864d3f02be0c9bdff7d1d9371d87d335eaacf181681143e332cbe6',
    'app/src/main/res/drawable/mono.xml':'9727d8b1104ab1b5301820e4bad1bb988e53f46aa5ec305b358e6c998807962b',
    'app/src/main/res/values/colors.xml':'8acde6a855c782424473159a6044ecf415e3594e368b242d4d7b985e812a771d',
}.items():
    assert hashlib.sha256((root/name).read_bytes()).hexdigest()==digest,name
res=root/'app/src/main/res'
approved={line.split('  ')[1] for line in (root/'tools/icons.sha256').read_text().splitlines()}
approved.add('app/src/main/res/drawable/mono.xml')
for p in res.rglob('*'):
    if p.is_file() and (p.parent.name.startswith('mipmap') or p.stem in ('lens','mono','ic_launcher')):
        assert p.relative_to(root).as_posix() in approved,p
manifest=(root/'app/src/main/AndroidManifest.xml').read_text()
assert manifest.count('android:icon="@mipmap/ic_launcher"')==1 and 'android:roundIcon' not in manifest
assert 'android:fullBackupContent="false"' in manifest
assert 'android:dataExtractionRules="@xml/data_extraction_rules"' in manifest
print('PASS original launcher artwork and backup policy')
