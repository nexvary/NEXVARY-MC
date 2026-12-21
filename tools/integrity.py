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
assert sorted(deps)==['androidx.core:core:1.13.1','com.drewnoakes:metadata-extractor:2.19.0']
for apk in sys.argv[1:]:
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        for name in z.namelist(): check(name,z.read(name))
        assert any(n.startswith('assets/licenses/') for n in z.namelist())
        assert not any(n.endswith('.so') for n in z.namelist())
print('PASS icon hashes, secret patterns and dependency policy')
