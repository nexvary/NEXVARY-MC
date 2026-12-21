"""Fail-closed tests with inert placeholders only. Run on Linux with JDK17 and Android build tools."""
from pathlib import Path
import os, tempfile, subprocess, zipfile
root = Path(__file__).resolve().parent
with tempfile.TemporaryDirectory() as tmp:
    d = Path(tmp)
    def reject(mode,env):
        proc = subprocess.run(['bash',root/'offline.sh',mode],env=env,cwd=d,capture_output=True)
        assert proc.returncode != 0 and not list(d.glob('NEXVARY-*.apk'))
        assert not list(d.glob('.mc.*'))
        return proc.stderr
    env = {k: os.environ[k] for k in ['PATH','ANDROID_HOME']}
    reject('check',dict(env,CI='1'))
    reject('check',env)
    for name in ('store','A','B'):
        with zipfile.ZipFile(d/(name+'.zip'),'w') as archive:
            archive.writestr('invalid',b'not a store')
    (d/'expected-store.sha256').write_text('0'*64)
    assert b'No output approved' in reject('check',env)
    (d/'unsigned.apk').write_bytes(b'not an apk')
    (d/'approval').write_text('0'*40+'\n'+'0'*64+'\n')
    (d/'approval').chmod(0o600)
    reject('sign',env)
    print('PASS CI isolation, missing and invalid recovery sets, unapproved payload, cleanup')
