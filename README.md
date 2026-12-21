<img src="brand/NEXVARY-MC-Forensic-Lens.png" width="112" alt="NEXVARY MC">

# NEXVARY Metadata Cleaner

[العربية](README.ar.md) · Android 10+ · Apache-2.0 · 1.4.0 candidate (7)

Create a fresh JPEG before sharing a photo. Pick files or share them to NEXVARY MC, review detected fields, then create copies. Each verified result can be saved in Pictures or shared with temporary read access. Original files are never edited. Delete temporary copies after sharing. Leaving the results page loses access to unsaved results. Android may evict cached files.

[Android 10 screenshots](screenshots/)

<img src="screenshots/en-home.png" width="22%" alt="home"> <img src="screenshots/en-review.png" width="22%" alt="review"> <img src="screenshots/en-results.png" width="22%" alt="results"> <img src="screenshots/en-about.png" width="22%" alt="about">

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

Run device tests on disposable emulators only. They save synthetic examples to Pictures. See [acceptance](ACCEPTANCE.md) for outstanding checks. Release builds are unsigned by default. For a published APK compare both the SHA-256 digest and the signer certificate with trusted independent records.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.4.0.apk
```

English · العربية · Türkçe · Español · Deutsch · Italiano · Français · اردو · فارسی · Русский

### NEXVARY Inc.

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
