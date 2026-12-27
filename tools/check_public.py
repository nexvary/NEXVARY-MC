"""Unauthenticated readback of a stable release and the two live README buttons."""
import json, sys, urllib.request
from pathlib import Path
from hashlib import sha256
from html.parser import HTMLParser

REPO = "nexvary/NEXVARY-MC"
API = "https://api.github.com/repos/" + REPO
SITE = "https://github.com/" + REPO

def require(ok, reason):
    if not ok:
        raise RuntimeError(reason)

def read(url,limit):
    with urllib.request.urlopen(url,timeout=60) as r:
        require(r.status == 200 and r.url.startswith('https://'), 'Invalid response')
        data=r.read(limit+1)
        require(len(data)<=limit, 'Unexpected response size')
        return data

class Buttons(HTMLParser):
    def __init__(self):
        super().__init__()
        self.href=None
        self.buttons=[]
    def handle_starttag(self,tag,attrs):
        attr=dict(attrs)
        if tag=='a':
            self.href=attr.get('href')
        if tag=='img' and 'download-' in attr.get('src',''):
            self.buttons.append((self.href,attr.get('src')))
    def handle_endtag(self,tag):
        if tag=='a':
            self.href=None

def check(apk,tag):
    require(tag in ('v1.4.0','v1.5.0','v1.5.1','v1.5.2','v1.6.0'),'Unknown version')
    name='NEXVARY-MC-'+tag[1:]+'.apk'
    expected=SITE+'/releases/download/'+tag+'/'+name
    data=json.loads(read(API+'/releases/latest',2**20))
    require(data['tag_name']==tag and not data['draft'] and not data['prerelease'],'Not stable/latest')
    asset,=[a for a in data['assets'] if a['name']==name]
    require(asset['browser_download_url']==expected and asset['size']==apk.stat().st_size,'Asset mismatch')
    content=read(expected,apk.stat().st_size)
    require(content==apk.read_bytes(),'Public bytes differ')
    digest=sha256(content).hexdigest()
    for path,lang in [('README.md','en'),('README.ar.md','ar')]:
        raw='https://raw.githubusercontent.com/'+REPO+'/main/'
        md=read(raw+path,256000).decode()
        parser=Buttons()
        parser.feed(md)
        require(parser.buttons==[(expected,'brand/download-'+lang+'.svg')], 'Incorrect button '+lang)
        require(digest in md,'Published hash missing '+lang)
        require(b'<svg' in read(raw+parser.buttons[0][1],100000),'Missing button asset')
        print('PASS',lang,tag,digest,asset['size'])
    info=json.loads(read(API,2**20))
    print('Published metadata',json.dumps({k:info.get(k) for k in ['description','homepage','topics']}))
    if tag in ('v1.5.0','v1.5.1','v1.5.2','v1.6.0'):
        require(info.get('description') and info.get('homepage')=='https://nexvary.com/' and
                {'android','privacy','metadata'}.issubset(info.get('topics',[])),'Repository metadata incomplete')

if __name__=='__main__':
    check(Path(sys.argv[1]),sys.argv[2])
