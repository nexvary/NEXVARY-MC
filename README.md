<p align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="116" alt="NEXVARY MC">
</p>
<h1 align="center">NEXVARY Metadata Cleaner</h1>
<p align="center">
  <strong>Remove hidden metadata from JPEG photos before sharing them.</strong><br>
  Review location, camera and author tags on your device. Save a verified copy or share it directly while keeping the original intact.
</p>
<p align="center">Free and open source · Works offline · No ads, tracking or subscriptions</p>
<p align="center">
  <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/NEXVARY-MC-1.4.0.apk"><img src="brand/download-en.svg" width="288" alt="Download APK · NEXVARY MC 1.4.0"></a>
</p>
<p align="center">
  Android 10+ · 5.24 MiB · Apache-2.0<br>
  <a href="README.ar.md">العربية</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.4.0">Release notes</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/SHA256SUMS">SHA-256</a> · <a href="screenshots/">All screenshots</a>
</p>

<p align="center">
  <a href="screenshots/en-home.png"><img src="screenshots/en-home.png" width="23%" alt="Choose JPEG photos"></a>
  <a href="screenshots/en-review.png"><img src="screenshots/en-review.png" width="23%" alt="Review detected metadata"></a>
  <a href="screenshots/en-results.png"><img src="screenshots/en-results.png" width="23%" alt="Save or share a verified copy"></a>
  <a href="screenshots/en-about.png"><img src="screenshots/en-about.png" width="23%" alt="About NEXVARY MC"></a>
</p>

### Install and verify

[Download the signed APK](https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/NEXVARY-MC-1.4.0.apk) on your Android device and open it. If prompted, allow installation from your browser for this installation, then turn that permission off. To check the file, compare its SHA-256 with the value below.

```text
8dd4c4df0cf5f7200bcf7922effda538b02e2210aca00d6981391a2cbe11085c
```

Pick photos or send them to NEXVARY MC from another app. Save any copies you need before leaving the results screen. Android may evict cached files. Delete temporary copies after sharing.

### What changes

* Baseline and progressive JPEG only. Up to 100 files, 24 MiB each, at most 16 megapixels and fewer on low-memory devices. PNG, WebP, HEIC, animation, multiple pictures, unsupported JPEG modes and trailing attachments are rejected. A renamed file is checked by content.
* Android applies display orientation and renders to sRGB. JPEG re-encoding at quality 96 may alter pixels and wide-gamut colors. The app removes APP and comment segments including EXIF, XMP, IPTC and original ICC profiles. It reopens the output with a segment parser, metadata-extractor and a bitmap decoder. A failed check blocks export.
* Preview identifies selected tags and containers without displaying private values. An APP marker alone does not establish that it contains personal data. Faces, names, watermarks and information encoded in pixels may remain. Saved files can acquire filesystem dates and other information from Android or receiving apps.
* Processing runs locally without network or library-wide photo access, ads, analytics, accounts or subscriptions. External apps, including cloud document providers, have their own policies. Company links open only on request.

### Build and verify

Use JDK 17, Android SDK platform 35, build tools 35.0.0 and the pinned Gradle 8.7 wrapper. Set ANDROID_HOME and run from the checkout.

```sh
python3 tools/navigation_integrity_gate.py
python3 tools/batch.py
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/release_gate.py app/build/outputs/apk/{debug,release}/output-metadata.json
./gradlew connectedDebugAndroidTest
```

Run device tests on disposable emulators only. They save synthetic examples to Pictures. See the [acceptance results](ACCEPTANCE.md). Release builds are unsigned by default. For a published APK compare both the SHA-256 digest and the signer certificate with trusted independent records.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.4.0.apk
```

English · العربية · Türkçe · Español · Deutsch · Italiano · Français · اردو · فارسی · Русский

### NEXVARY Inc.

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
