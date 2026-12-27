**Development branch · 1.6.0 (15)** — Testing animated GIF, WebP and APNG, compressed PDF objects, independent PDF checks and batch retries. The download and limits below refer to the published 1.5.2 build. [Candidate details](docs/MC160.md)

<div align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="132" alt="NEXVARY MC">

  <h1>NEXVARY MC</h1>
  <p><strong>Share the file. Leave unnecessary metadata behind.</strong></p>
  <p>Review and remove supported metadata from images and documents on Android — offline, with the original preserved.</p>
  <p>Free and open source · Works offline · No ads, tracking or subscriptions</p>
  <p>
    <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.2/NEXVARY-MC-1.5.2.apk"><img src="brand/download-en.svg" width="288" alt="Download signed APK · NEXVARY MC 1.5.2"></a>
  </p>
  <p>Android 10+ · Targets Android 16 · 5.31 MiB · Apache-2.0</p>
  <p>
    <a href="https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.5.2">Release notes</a> &nbsp;·&nbsp;
    <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.2/SHA256SUMS">SHA-256</a> &nbsp;·&nbsp;
    <a href="https://nexvary.com/">Company website</a> &nbsp;·&nbsp;
    <a href="README.ar.md">العربية</a>
  </p>
  <p>
    <img alt="Version 1.5.2" src="https://img.shields.io/badge/Release-v1.5.2-0B7180?style=flat-square">
    <img alt="Android 10 and above" src="https://img.shields.io/badge/Android-10%2B-123247?style=flat-square&amp;logo=android&amp;logoColor=white">
    <img alt="Apache 2.0 license" src="https://img.shields.io/badge/License-Apache%202.0-B18B42?style=flat-square">
  </p>
</div>

<div align="center">
  <a href="docs/v1.5.0/screenshots/en-home.png"><img src="docs/v1.5.0/screenshots/en-home.png" width="29%" alt="Choose files"></a>
  <a href="docs/v1.5.0/screenshots/en-review.png"><img src="docs/v1.5.0/screenshots/en-review.png" width="29%" alt="Review detected metadata"></a>
  <a href="docs/v1.5.0/screenshots/en-comparison.png"><img src="docs/v1.5.0/screenshots/en-comparison.png" width="29%" alt="Verified before and after comparison"></a>
</div>
<div align="center">
  <p><strong>Choose files &nbsp;·&nbsp; Review metadata &nbsp;·&nbsp; Compare verified copies</strong></p>
  <p><sub>Real <a href="https://github.com/nexvary/NEXVARY-MC/actions/runs/50781136275">Android 15 emulator captures</a> using synthetic files, pre-RC2 debug build at a6ffc0d. The final interface may differ.</sub></p>
</div>

---

## More control over what you share

Images and documents can contain metadata you never see when opening a file — location, camera information, timestamps and document properties. **NEXVARY MC** gives you a way to review supported metadata, create a new local copy, and inspect the checked result before sharing.

| Capability | What it means for you |
| :--- | :--- |
| **Offline by design** | Supported processing runs locally on your Android device. |
| **Batch cleaning** | Choose up to 100 files, review the selection and create clean copies. |
| **Before and after** | See detected, removed, retained and unverified metadata categories. |
| **Keep the original** | Work with new copies without modifying the input. |
| **Verified output** | Export eligible copies after supported checks; unsupported or unverified files are not eligible for export. |

## Explore the app

<div align="center">
  <a href="docs/v1.5.0/screenshots/en-mixed.png"><img src="docs/v1.5.0/screenshots/en-mixed.png" width="29%" alt="Mixed file selection"></a>
  <a href="docs/v1.5.0/screenshots/en-progress.png"><img src="docs/v1.5.0/screenshots/en-progress.png" width="29%" alt="Batch cleaning progress"></a>
  <a href="docs/v1.5.0/screenshots/en-results.png"><img src="docs/v1.5.0/screenshots/en-results.png" width="29%" alt="Results and verified copies"></a>
</div>
<div align="center"><p><strong>Mixed formats &nbsp;·&nbsp; Batch processing &nbsp;·&nbsp; Results</strong></p></div>

## How it works

1. Select **Choose files**, or select items in another app and use **Share → NEXVARY MC**. For a mixed batch, use the system picker if the sending app hides incompatible targets.
2. Review the detected categories. Exclude unwanted entries and check duplicate warnings. A container such as EXIF can hold several fields. A count of detected categories can cover more than one personal detail.
3. Select **Create clean copies**. Check the result for each file. If a file fails, check access, size and free space before retrying. A rejected file keeps its original contents.
4. Open **Before and after**. For example, a GPS category marked **Removed** was found before cleaning and cleared in the checked output. **Retained** identifies data needed for display or content. **Not verified** does not establish removal.
5. Save or share verified copies. Save any copies you need before leaving results. Android may evict cached files. Wait until the receiving app has finished reading before deleting temporary copies.

## Supported formats

You can update directly from the official 1.5.1 release without uninstalling the app.

| Input | Scope in 1.5.2 | Important limits |
| --- | --- | --- |
| JPEG / JPG | Baseline and progressive. Strip APP and comment segments including EXIF, GPS, XMP and IPTC. | A scan-preserving path avoids recompression when safe. Orientation or color correction can require re-encoding. |
| PNG | Static images, including transparency. Strip text, EXIF and time chunks while keeping compressed image data. | No APNG. Some color profiles and display transforms are unsupported. |
| WebP | Static lossy or lossless images, including alpha. Rebuild the container without EXIF and XMP. | No animation. Files requiring unsupported color profiles are rejected. |
| HEIC / HEIF | Experimental. Only selected HEVC still images on devices that can decode them. | Keeping HEIC depends on file structure. Conversion to PNG requires your choice and can increase size. Do not assume support for HDR, depth or multi-image photos. |
| PDF | Restricted to simple, single-revision documents with classic cross-reference tables. Rewrite the file without supported document properties, IDs and XMP. | Up to 8 MiB and 32 pages. Signed, encrypted, annotated and interactive documents, attachments and many modern PDF structures are unsupported. |

Deep cleaning is the default for supported PDFs, including metadata in supported embedded JPEGs. A saved Standard choice is preserved. Select System, Light or Dark in Settings.

## What verification covers

The app identifies formats from file contents even if someone renames a file. It opens the new copy and checks supported metadata and image or page structure. PNG and WebP checks include decoding. For supported PDFs, the app compares page counts, dimensions, retained streams and reduced-resolution page renderings. The output keeps page content as PDF, so a searchable page can remain searchable.

**Review what people can see.** Faces, text, signatures printed on a page, watermarks and information embedded in pixels can remain. A PDF can contain sensitive text and embedded resources outside the checked metadata. This tool does not redact documents. Android or the receiving app may add dates or other properties.

Choose up to 100 files. Each input is limited to 24 MiB, with tighter format-specific limits. Images are limited to 16 megapixels or fewer depending on memory. Malformed, unsupported or unverified files are ineligible for export. Read the [privacy policy](PRIVACY.md) and [security guidance](SECURITY.md).

## واجهة عربية

<div dir="rtl" align="right">
  <p>يساعدك <strong>NEXVARY MC</strong> على مراجعة البيانات الوصفية في الصور والمستندات المدعومة وإزالة ما يدعمه التطبيق منها، مع إنشاء نسخة محلية متحقق منها والحفاظ على الأصل. يعمل دون اتصال بالإنترنت، ويتيح معاينة النتيجة قبل المشاركة.</p>
  <p><a href="README.ar.md">اقرأ الدليل العربي الكامل</a></p>
</div>
<div align="center">
  <a href="docs/v1.5.0/screenshots/ar-home.png"><img src="docs/v1.5.0/screenshots/ar-home.png" width="35%" alt="الواجهة العربية"></a>
  <a href="docs/v1.5.0/screenshots/ar-comparison.png"><img src="docs/v1.5.0/screenshots/ar-comparison.png" width="35%" alt="مقارنة النسخة قبل وبعد التنظيف بالعربية"></a>
</div>

## Ten languages

English · العربية · Türkçe · Español · Deutsch · Italiano · Français · اردو · فارسی · Русский

---

## Install and verify

[Download the signed APK](https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.2/NEXVARY-MC-1.5.2.apk) on your Android device and open it. If prompted, allow installation from your browser for this installation, then turn that permission off. To check the file, compare its SHA-256 with the value below.

```text
66c5425d14fd3d12bfd0761b1af4993d1b07ff900f9f009804991bc04a31098c
```

## Developer resources

### Build and verify from source

Use JDK 17, Android SDK platform 36, build tools 35.0.0 and the pinned Gradle 8.14.9 wrapper. Set ANDROID_HOME and run from the checkout.

```sh
python3 tools/navigation_integrity_gate.py
python3 tools/integrity.py
python3 tools/batch.py
git switch --detach v1.5.2
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/release_gate.py app/build/outputs/apk/{debug,release}/output-metadata.json
PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH" bash tools/check_package.sh app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew connectedDebugAndroidTest
```

Run device tests on disposable emulators only. They save synthetic examples to Pictures. See the [acceptance results](ACCEPTANCE.md). Release builds are unsigned by default. For a published APK compare both the SHA-256 digest and the signer certificate with trusted independent records.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.5.2.apk
```

The SHA-256 of the 1.5.2 signing certificate is distinct from the APK digest. For updates, compare the certificate below and install the newer official APK over your existing app. Stop and check the source if Android refuses the update. Do not uninstall to bypass a signer mismatch.

`0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`

[Apache 2.0 license](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Dependencies](DEPENDENCIES.md) · [Changelog](CHANGELOG.md)

---

<div align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="68" alt="NEXVARY MC">
  <h3>Connect with NEXVARY Inc.</h3>
  <p>
    <a href="https://nexvary.com/"><strong>nexvary.com</strong></a> &nbsp;·&nbsp;
    <a href="https://nexvary.net/">nexvary.net</a> &nbsp;·&nbsp;
    <a href="mailto:info@nexvary.com">Email</a>
  </p>
  <p>
    <a href="https://www.youtube.com/@NexvaryInc">YouTube</a> &nbsp;·&nbsp;
    <a href="https://www.facebook.com/share/14p9krEn5ij/">Facebook</a> &nbsp;·&nbsp;
    <a href="https://x.com/Nexvary">X</a> &nbsp;·&nbsp;
    <a href="https://github.com/nexvary">GitHub</a>
  </p>
  <p><sub>NEXVARY MC · A product by NEXVARY Inc.</sub></p>
</div>
