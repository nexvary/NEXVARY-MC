"""Synthetic high-depth PNG. Compare all samples independently via FFmpeg."""
import json, struct, subprocess, sys, zlib
from hashlib import sha256
from pathlib import Path

assets=Path('app/src/androidTest/assets')
def chunk(tag,data):
    return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))

def sample(transfer):
    samples=b''.join(struct.pack('>4H',x*1024+y,65535-x*1024,500*y,65535-y*1100)
                     for y in range(32) for x in range(64))
    rows=b''.join(b'\0'+samples[i:i+512] for i in range(0,len(samples),512))
    start=(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',64,32,16,6,0,0,0))
           +chunk(b'cICP',bytes([9,transfer,0,1])))
    end=chunk(b'IDAT',zlib.compress(rows))+chunk(b'IEND',b'')
    return start+chunk(b'tEXt',b'Author\0PRIVATE')+end,start+end,samples

results={}
for kind,transfer in [('pq',16),('hlg',18)]:
    name=f'hdr-{kind}.png'
    src,expected,samples=sample(transfer)
    if sys.argv[1]=='generate':
        (assets/name).write_bytes(src)
        continue
    dst=Path(sys.argv[1])/name
    assert src==(assets/name).read_bytes() and dst.read_bytes()==expected
    for path in [assets/name,dst]:
        rgba=subprocess.check_output(['ffmpeg','-v','error','-i',str(path),'-pix_fmt','rgba64be','-f','rawvideo','-'])
        assert samples==rgba
    results[name]=dict(cicp=[9,transfer,0,1],rgba16_matches=True,exact_retained_chunks=True,
                       output=sha256(expected).hexdigest(),samples=sha256(samples).hexdigest())
if results: print(json.dumps(results,indent=2))
