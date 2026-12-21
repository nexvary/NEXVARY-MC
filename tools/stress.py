"""Reproduce the 50 × 100 JVM JPEG regression with isolated, disposable rounds."""
import os
from pathlib import Path
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
os.chdir(ROOT)
with tempfile.TemporaryDirectory() as classes:
    subprocess.run(["javac", "-d", classes, "tools/BatchTest.java",
                    "app/src/main/java/com/nexvary/mc/Jpeg.java"], check=True)
    start = time.monotonic()
    for round_number in range(1, 51):
        with tempfile.TemporaryDirectory() as inputs:
            subprocess.run(["java", "-Xmx64m", "-Djava.awt.headless=true",
                            "-Duser.language=en", "-Duser.country=US",
                            "-cp", classes, "com.nexvary.mc.BatchTest", inputs], check=True)
            print(f"round={round_number} total={100*round_number}", flush=True)
    print(f"PASS 5000 JVM JPEG operations in {time.monotonic()-start:.3f}s")
