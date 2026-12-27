"""Run on a fresh, disposable English AOSP emulator only. No debug signing or package removal."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import base64
import json
import re
import shlex
import subprocess
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET

PACKAGE = "com.nexvary.mc"
CERT = "0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0"
OLD = "8dd4c4df0cf5f7200bcf7922effda538b02e2210aca00d6981391a2cbe11085c"
ASSETS = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets"


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def cmd(*args, data=None, timeout=100):
    return subprocess.run(args, input=data, check=True, stdout=subprocess.PIPE,
                          timeout=timeout).stdout


def shell(*args):
    return cmd("adb", "shell", shlex.join(map(str, args))).decode().strip()


def verify(apk, code, version):
    digest = sha256(apk.read_bytes()).hexdigest()
    if code == 14:
        require(digest == "66c5425d14fd3d12bfd0761b1af4993d1b07ff900f9f009804991bc04a31098c", "Unexpected 1.5.2 bytes")
    if code == 13:
        require(digest == "c0f197616c01bb5d1c9472458793cdea1f3fc6596a2b51ea807e7fb17c4454d1", "Unexpected 1.5.1 bytes")
    if code == 10:
        require(digest=="f0086b1d16127012242979294f40a78abeb016d4a3a3cd3c9312f9c4e7748212","Unexpected RC2 bytes")
    if code == 9:
        require(digest == "b665c3e2305820b6ca0a98a9cde96203c84a2e83f09679153198cf05f378edbf", "Unexpected RC1 bytes")
    if code == 7:
        require(digest == OLD, "Unexpected 1.4.0 bytes")
    details = cmd("apksigner", "verify", "--verbose", "--print-certs", apk).decode()
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)\r?$", details, re.M)
    require(signers == [CERT], "Unexpected signing certificate")
    if code == 8:
        require(digest == "8ccaef43fc8c396437d57182af40a7975be197650e49d6b39bb50c29ebd77984", "Unexpected 1.5.0 bytes")
    if code >= 8:
        # API 29+ selects v3. Also verify the v2 compatibility range explicitly.
        details = cmd("apksigner", "verify", "--min-sdk-version", "24", "--verbose", "--print-certs", apk).decode()
        require(re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: (\w+)\r?$", details, re.M) == [CERT], "Unexpected compatibility signer")
        for scheme in (2,3):
            require(re.search(rf"^Verified using v{scheme} .*: true\r?$",details,re.M), "Signing scheme missing")
    flags = cmd("aapt2", "dump", "badging", apk).decode()
    require(flags.startswith(f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'"),
            "Package or version mismatch")
    require("application-debuggable" not in flags, "Debuggable APK")
    require("android.permission." not in "\n".join(x for x in flags.splitlines()
                                                  if x.startswith("uses-permission")), "Unexpected permission")
    cmd("zipalign", "-c", "4", apk)
    return digest


def install(apk, replace=False):
    result = cmd("adb", "install", *(["-r"] if replace else []), apk, timeout=240)
    require(b"Success" in result, "Installation failed")
    dump = shell("dumpsys", "package", PACKAGE)
    first = re.search(r"firstInstallTime=([^\r\n]+)", dump)
    uid = re.search(r"uid:(\d+)", shell("pm", "list", "packages", "-U", PACKAGE))
    require(first and uid, "Missing installation identity")
    return first[1], uid[1]


def find_text(label, tap=False):
    end = time.monotonic() + 65
    while time.monotonic() < end:
        raw = cmd("adb", "exec-out", "uiautomator", "dump", "/dev/tty")
        if b"</hierarchy>" not in raw:
            time.sleep(1)
            continue
        xml = ET.fromstring(raw[raw.index(b"<hierarchy"):raw.index(b"</hierarchy>")+12])
        for node in xml.iter("node"):
            if node.get("package") != PACKAGE or node.get("text") != label:
                continue
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            if tap:
                shell("input", "tap", (x1+x2)//2, (y1+y2)//2)
            return
        container = next((n for n in xml.iter("node") if n.get("package") == PACKAGE
                          and n.get("scrollable") == "true"), None)
        if container is not None:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", container.get("bounds")))
            shell("input", "swipe", (x1+x2)//2, y2-(y2-y1)//5,
                  (x1+x2)//2, y1+(y2-y1)//5, 400)
        time.sleep(1)
    raise RuntimeError("Required interface text unavailable: " + label)


def start(*args):
    shell("am", "force-stop", PACKAGE)
    result = shell("am", "start", "-W", "-n", PACKAGE+"/.MainActivity", *args)
    require("Status: ok" in result, "App launch failed")


def stage(asset, mime):
    # Create synthetic files through the system content provider with a temporary read grant.
    # API 29 can reject shell content writes while returning exit status 0.
    # Stage only a synthetic public sample and request a system media scan.
    pdf = mime == "application/pdf"
    collection = "content://media/external/" + ("file" if pdf else "images/media")
    suffix = ".heic" if mime == "image/heic" else Path(asset).suffix
    name = "fixture-" + uuid.uuid4().hex + suffix
    path = ("/sdcard/Download/" if pdf else "/sdcard/Pictures/") + name
    fixture = (ASSETS/asset).read_bytes()
    if mime == "image/heic":
        fixture = base64.b64decode(fixture)
    with tempfile.TemporaryDirectory() as temp:
        local = Path(temp) / name
        local.write_bytes(fixture)
        cmd("adb", "push", local, path)
    require(cmd("adb","exec-out","cat",path)==fixture, "Fixture staging failed")
    shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE",
          "-d","file://" + path)
    end = time.monotonic() + 60
    while True:
        row = shell("content", "query", "--uri", collection, "--projection", "_id",
                    "--where", f"_display_name='{name}'")
        ids = re.findall(r"_id=(\d+)", row)
        if ids or time.monotonic() >= end:
            break
        time.sleep(1)
    require(len(ids) == 1, "Cannot locate synthetic fixture")
    uri = collection + "/" + ids[0]
    return path, fixture, uri


def process(asset, mime, language, old=False, deep=False):
    path, fixture, uri = stage(asset, mime)
    start("-a", "android.intent.action.SEND", "-d", uri, "-t", mime,
          "--grant-read-uri-permission", "--eu", "android.intent.extra.STREAM", uri)
    clean_label = "Create clean copies" if language == "en" else "إنشاء نسخ نظيفة"
    # Exercise an explicit standard selection and the unsaved default separately.
    if mime == "application/pdf" and not deep and not old:
        find_text("Standard PDF" if language == "en" else "التنظيف القياسي لملف PDF", tap=True)
    find_text(clean_label if old else clean_label + " · 1", tap=True)
    if mime == "application/pdf":
        find_text("DEEP_VERIFIED" if deep else "STANDARD_VERIFIED")
    if old:
        find_text("Save to Pictures", tap=True)
        find_text("Saved to Pictures")
    else:
        find_text("Save copy" if language == "en" else "حفظ نسخة", tap=True)
        find_text("Copy saved" if language == "en" else "تم حفظ النسخة")
    require(cmd("adb", "exec-out", "cat", path) == fixture, "Input changed")


def saved_jpeg():
    names = shell("find", "/sdcard/Pictures", "-name", "MC-*.jpg").splitlines()
    require(len(names) == 1 and re.fullmatch(r"/sdcard/Pictures/MC-[a-f0-9-]+\.jpg", names[0]),
            "Expected one user-saved synthetic JPEG")
    data = cmd("adb", "exec-out", "cat", names[0])
    require(data.startswith(b"\xff\xd8") and data.endswith(b"\xff\xd9"), "Unreadable JPEG")
    return sha256(data).hexdigest()


def run():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("clean", "upgrade", "from152", "previous", "recent", "chain", "rc1", "rc1-to-rc3"))
    parser.add_argument("candidate", type=Path)
    parser.add_argument("previous", nargs="?", type=Path)
    parser.add_argument("middle", nargs="?", type=Path)
    args = parser.parse_args()
    upgrade = args.mode != "clean"
    require(upgrade == bool(args.previous), "Supply an official baseline for upgrades")
    require((args.mode == "chain") == bool(args.middle), "Supply an intermediate APK for chain only")
    candidate_code = 11 if args.mode == "rc1-to-rc3" else 15
    candidate_version = "1.5.1" if candidate_code == 11 else "1.6.0"
    baseline_code, baseline_version = {
        "from152": (14, "1.5.2"), "previous": (13, "1.5.1"), "recent": (8, "1.5.0"), "rc1": (9, "1.5.1"), "rc1-to-rc3": (9, "1.5.1")
    }.get(args.mode, (7, "1.4.0"))
    serial = cmd("adb", "get-serialno").decode().strip()
    require(serial.startswith("emulator-") and "1" in (shell("getprop","ro.kernel.qemu"),shell("getprop","ro.boot.qemu")),
            "Only disposable AOSP emulators are supported")
    require(not shell("pm", "list", "packages", PACKAGE), "Fresh emulator required")
    api = int(shell("getprop", "ro.build.version.sdk"))
    if args.mode == "rc1-to-rc3":
        require(api == 29, "Reproduce the incomplete RC1 to RC3 route on API 29")
    space = shell("df", "-k", "/data").splitlines()[-1].split()
    require(len(space) >= 4 and int(space[3]) >= 1024*1024, "Need at least 1 GiB free in /data")
    evidence = Path("evidence") / f"{args.mode}-{api}"
    evidence.mkdir(parents=True, exist_ok=False)
    result = {"api": api, "mode": args.mode, "signer": CERT,
              "candidate": verify(args.candidate, candidate_code, candidate_version)}
    if upgrade:
        result["previous"] = verify(args.previous, baseline_code, baseline_version)
        before = install(args.previous)
        start()
        find_text("Choose files" if baseline_code >= 8 else "Select JPEG photos")
        process("1.jpg", "image/jpeg", "en", old=baseline_code < 8)
        result["saved_jpeg"] = saved_jpeg()
        start()
        if baseline_code >= 8:
            find_text("Settings", tap=True)
        find_text("Language", tap=True)
        find_text("العربية", tap=True)
        find_text("اللغة")
        if args.mode=="chain":
            result["middle"]=verify(args.middle,8,"1.5.0")
            require(install(args.middle,replace=True)==before,"Intermediate installation identity changed")
            start()
            find_text("اختيار الملفات")
            require(saved_jpeg()==result["saved_jpeg"],"Intermediate copy changed")
        print("Verified baseline, saved JPEG and Arabic preference",before)
        after = install(args.candidate, replace=True)
        require(before == after, "Installation identity changed")
        require(saved_jpeg() == result["saved_jpeg"], "User output changed during upgrade")
    else:
        install(args.candidate)
    label = "اختيار الملفات" if upgrade else "Choose files"
    start()
    find_text(label)
    if upgrade:
        result.update(identity_before=before,identity_after=after,retained_language="ar",status="DIRECT_PASS")
        (evidence/"direct.json").write_text(json.dumps(result,indent=2))
        print(json.dumps(result))
    (evidence/"home.png").write_bytes(cmd("adb", "exec-out", "screencap", "-p"))
    for asset, mime in [("6.jpg", "image/jpeg"), ("other.png", "image/png"),
                        ("other.webp", "image/webp"), ("heif.b64", "image/heic"), ("metadata.pdf", "application/pdf")]:
        process(asset, mime, "ar" if upgrade else "en")
        (evidence/(asset+".png")).write_bytes(cmd("adb", "exec-out", "screencap", "-p"))
    process("metadata.pdf", "application/pdf", "ar" if upgrade else "en", deep=True)
    (evidence/"deep.png").write_bytes(cmd("adb", "exec-out", "screencap", "-p"))
    if upgrade:
        cmd("adb", "reboot")
        time.sleep(5)
        cmd("adb", "wait-for-device", timeout=240)
        end = time.monotonic() + 240
        while shell("getprop", "sys.boot_completed") != "1":
            require(time.monotonic() < end, "Emulator failed to restart")
            time.sleep(2)
        shell("wm", "dismiss-keyguard")
        start()
        find_text(label)
        (evidence/"after-reboot.png").write_bytes(cmd("adb", "exec-out", "screencap", "-p"))
        # The new JPEG is an additional copy. The previous file must still exist unchanged.
        hashes = {sha256(cmd("adb", "exec-out", "cat", path)).hexdigest()
                  for path in shell("find", "/sdcard/Pictures", "-name", "MC-*.jpg").splitlines()
                  if re.fullmatch(r"/sdcard/Pictures/MC-[a-f0-9-]+\.jpg", path)}
        require(result["saved_jpeg"] in hashes, "Previous output lost after restart")
    dump = shell("dumpsys","package",PACKAGE)
    require(f"versionName={candidate_version}" in dump and f"versionCode={candidate_code} " in dump, "Installed version changed")
    events = cmd("adb","logcat","-d","-b","events","-s","am_anr","am_crash")
    require(PACKAGE.encode() not in events, "App crash or ANR in emulator log")
    require(sha256(args.candidate.read_bytes()).hexdigest()==result["candidate"],"Candidate changed")
    result["status"] = "PASS"
    (evidence/"result.json").write_text(json.dumps(result, indent=2)+"\n")
    print(json.dumps(result))


if __name__ == "__main__":
    run()
