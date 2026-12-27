"""Synthetic planar pattern, one image, big/little endian and multiple strips."""
import hashlib, json, struct, sys
from pathlib import Path
from PIL import Image, TiffImagePlugin

ROOT = Path("app/src/androidTest/assets/tiff")


def big_endian():
    # Three non-contiguous strips and a private tag outside the IFD.
    fmt = ">"
    def field(tag, typ, n, v):
        return struct.pack(fmt + "HHI", tag, typ, n) + struct.pack(
            fmt + ("Hxx" if typ == 3 and n == 1 else "I"), v)
    header = b"MM\x00*"+struct.pack(">IH", 8, 10)
    tags = b"".join(field(*entry) for entry in [
        (256, 3, 1, 8), (257, 3, 1, 9), (258, 3, 1, 8), (259, 3, 1, 1),
        (262, 3, 1, 1), (273, 4, 3, 134), (274, 3, 1, 3),
        (278, 4, 1, 3), (279, 4, 3, 146), (315, 2, 1, 0)])
    private = b"SyntheticPrivate\x00"
    tags = tags[:-12] + field(315, 2, len(private), 158)
    return (header+tags+bytes(4)+struct.pack(">6I", 176, 224, 200, 24, 24, 24)
            +private+b"\x00"+bytes(range(72))+b"SyntheticPrivate")


def generate():
    ROOT.mkdir(exist_ok=True)
    (ROOT/"strips.tiff").write_bytes(big_endian())
    for mode in ("RGB", "L"):
        im = Image.new(mode, (23, 15))
        im.frombytes(bytes(i % 251 for i in range(23*15*len(mode))))
        tags = TiffImagePlugin.ImageFileDirectory_v2()
        tags[315] = "SyntheticPrivate"
        tags[274] = 6
        tags[700] = b"SyntheticPrivate"
        im.save(ROOT/(mode+".tiff"), tiffinfo=tags, dpi=(300, 150), compression="raw")


def compare(out):
    report = {}
    for src in sorted(ROOT.glob("*.tiff")):
        dst = out/src.name
        with Image.open(src) as a, Image.open(dst) as b:
            assert a.n_frames == b.n_frames == 1
            assert a.size == b.size and a.mode == b.mode
            assert a.tag_v2[274] == b.tag_v2[274]
            orientation = a.tag_v2[274]
            for tag in (282, 283, 296):
                assert a.tag_v2.get(tag) == b.tag_v2.get(tag)
            assert a.tobytes() == b.tobytes()
            assert 315 in a.tag_v2 and 315 not in b.tag_v2 and 700 not in b.tag_v2
            assert b"SyntheticPrivate" not in dst.read_bytes()
            report[src.name] = dict(mode=a.mode, size=a.size, orientation=orientation,
                pixels_equal=True, metadata_removed=True, resolution_equal=True,
                pixel_sha256=hashlib.sha256(b.tobytes()).hexdigest())
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    generate() if sys.argv[1] == "generate" else compare(Path(sys.argv[1]))
