"""After assembleDebug, run with JDK 17, SDK 35, Pillow, pillow-heif, PyMuPDF==1.25.5 and piexif.
Use a new scratch path. No private files, Android codec or signing key required.
"""
import base64
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys

from PIL import Image
import piexif
import pillow_heif
import pymupdf

pillow_heif.register_heif_opener()
repo = Path(__file__).resolve().parents[1]
root = Path(sys.argv[1]).resolve()
root.mkdir()
inputs = root / "inputs"
inputs.mkdir()
assets = repo / "app/src/androidTest/assets"
source = base64.b64decode((assets / "heif.b64").read_bytes())


def jpeg(image, n):
    exif = piexif.dump({"0th": {315: f"MC-PRIVATE-{n}".encode()}, "GPS": {
        1: b"N", 2: ((1, 1), (2, 1), (3, 1)), 3: b"E", 4: ((4, 1), (5, 1), (6, 1))}})
    stream = io.BytesIO()
    image.save(stream, format="JPEG", exif=exif, progressive=bool(n % 2))
    return stream.getvalue()


def generate():
    for n in range(1500):
        image = Image.new("RGB", (40, 32), (n % 256, n // 7 % 256, 145))
        image.paste((0, 180, 95), (0, 0, 20, 16))
        data = jpeg(image, n)
        (inputs / f"{n}.jpg").write_bytes(data)
        if n < 750:
            image.putalpha(40 + n % 216)
            image.save(inputs / f"{n}.png")
            image.save(inputs / f"{n}.webp", lossless=bool(n % 2), xmp=f"<data>{n}</data>".encode())
        if n < 300:
            # Distinct metadata on the same native HEVC image.
            heic = source.replace(b"HEIF-XMP-42", f"MC-CASE-{n:03d}".encode())
            (inputs / f"{n}.heic").write_bytes(heic)
            (inputs / f"reject-{n}.jpg").write_bytes(data[:-5])
        if n < 100:
            (inputs / f"reject-{n}.heic").write_bytes(heic[:-1])
        if n < 1399:
            with pymupdf.open() as doc:
                page = doc.new_page(width=128, height=112)
                page.insert_image((4, 4, 84, 68), stream=data)
                page.insert_text((4, 90), f"MC {n}")
                if n % 5 == 0:
                    doc.new_page(width=128, height=112).insert_image((8, 8, 88, 72), stream=data)
                doc.set_metadata({"author": "MC-PRIVATE"})
                doc.save(inputs / f"{n}.pdf", use_objstms=0)
    Image.new("CMYK", (16, 16)).save(inputs / "reject-cmyk.jpg")


def run():
    compiled = repo / "app/build/intermediates"
    classes = root / "classes"
    classes.mkdir()
    modules = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    metadata, = modules.glob("com.drewnoakes/metadata-extractor/2.19.0/*/metadata-extractor-2.19.0.jar")
    cp = os.pathsep.join(map(str, [classes, metadata, compiled / "javac/debug/compileDebugJavaWithJavac/classes",
        compiled / "compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources/R.jar",
        Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"]))
    subprocess.run(["javac", "-cp", cp, "-d", classes, repo / "tools/StructuralLab.java"], check=True)
    subprocess.run(["java", "-Xmx512m", "-cp", cp, "com.nexvary.mc.StructuralLab", root], check=True)


def hashes():
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in inputs.iterdir()}


def verify():
    accepted = {p.name for p in inputs.iterdir() if not p.name.startswith("reject")}
    assert {p.name for p in (root / "outputs").iterdir()} == accepted
    assert {p.name for p in (root / "deep").iterdir()} == {n for n in accepted if n.endswith(".pdf")}
    for name in sorted(accepted):
        if name.endswith(".pdf"):
            continue
        with Image.open(inputs / name) as before, Image.open(root / "outputs" / name) as after:
            assert before.size == after.size and not after.getexif() and not after.info.get("xmp"), name
            assert before.convert("RGBA").tobytes() == after.convert("RGBA").tobytes(), name
    subprocess.run([sys.executable, repo / "tools/deep_verify.py", root], check=True)
    with (root / "privacy.csv").open() as f:
        rows = list(csv.DictReader(f))
    assert len(rows) == 1399
    stats = {k: sum(int(row[k]) for row in rows) for k in rows[0]
             if k.endswith(("_exif", "_gps_fields")) or k in ("pages", "unique", "image_references")}
    assert stats["input_exif"] == stats["standard_exif"] == 1399
    assert stats["input_gps_fields"] == stats["standard_gps_fields"] == 5596
    assert stats["deep_exif"] == stats["deep_gps_fields"] == 0
    print(json.dumps(dict(stats, accepted=len(accepted), rejected=5100-len(accepted)), indent=2))


if __name__ == "__main__":
    generate()
    original = hashes()
    assert len(original) == len(set(original.values())) == 5100
    run()
    assert hashes() == original
    verify()
