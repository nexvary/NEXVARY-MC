"""Generate public regression inputs. No user media is read."""
from pathlib import Path
import io, random, sys, struct, zlib
import fitz, pikepdf

out = Path(sys.argv[1])
out.mkdir(exist_ok=True, parents=True)
doc = fitz.open()
page = doc.new_page()
page.insert_text((54,80), "Synthetic searchable document / 1.6", fontsize=18)
page.draw_rect((54,100,440,120),fill=(0,.3,.4))
doc.set_metadata(dict(author='SYNTHETIC-author',title='SYNTHETIC-title'))
buf = io.BytesIO()
with pikepdf.open(io.BytesIO(doc.tobytes())) as pdf:
    pdf.save(buf, force_version='1.7', object_stream_mode=pikepdf.ObjectStreamMode.generate,
             deterministic_id=True)
raw=buf.getvalue()
i=raw.rindex(b'startxref')
assert b'/ObjStm' in raw and b'/XRef' in raw and len(raw)<17467
(out/'modern.pdf').write_bytes(raw[:i]+b' '*(17467-len(raw))+raw[i:])

def chunk(name, data):
    return struct.pack('>I',len(data))+name+data+struct.pack('>I',zlib.crc32(name+data))

def png(w,h,target=0):
    rng=random.Random(160)
    stream=zlib.compressobj(1)
    raw=bytearray()
    for y in range(h):
        row=rng.randbytes(3500) if target else b''
        raw+=stream.compress(b'\0'+row+bytes([y%251])*(3*w-len(row)))
    raw+=stream.flush()
    header=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))
    body=b''.join(chunk(b'IDAT',raw[i:i+65536]) for i in range(0,len(raw),65536))+chunk(b'IEND',b'')
    tag=b'Author\0Synthetic'
    if target: tag=tag.ljust(target-len(header)-len(body)-12,b' ')
    data=header+chunk(b'tEXt',tag)+body
    assert not target or len(data)==target
    (out/f'{w}x{h}.png').write_bytes(data)

for w,h in [(4096,4096),(6000,4000),(8000,6000),(8000,8000),(12000,9000),(16320,12240),(20000,10000)]:
    png(w,h,14876139 if w==4096 else 0)
