<p align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="116" alt="NEXVARY MC">
</p>
<h1 align="center">NEXVARY MC</h1>
<p align="center">
  <strong>Clean metadata offline on Android before you share.</strong><br>
  The public 1.4.0 release cleans supported JPEG metadata. Review location, camera and author categories and save a verified copy while keeping the original.
</p>
<p align="center">Free and open source · Works offline · No ads, tracking or subscriptions</p>
<p align="center">
  <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/NEXVARY-MC-1.4.0.apk"><img src="brand/download-en.svg" width="288" alt="Download APK · NEXVARY MC 1.4.0"></a>
</p>
<p align="center">
  Android 10+ · 5.24 MiB · Apache-2.0<br>
  <a href="README.ar.md">العربية</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.4.0">Release notes</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/SHA256SUMS">SHA-256</a> · <a href="screenshots/">1.4.0 screenshots</a>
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

### Which version do I need?

**The download and screenshots above are for 1.4.0.** That signed release cleans baseline and progressive JPEG only. It renders to sRGB and re-encodes at quality 96, which may change pixels and colors. The screenshots use synthetic data on an Android emulator.

**1.5.0 RC2 · In development** — [Candidate notes](docs/v1.5.0/notes.md) · [Pull request](https://github.com/nexvary/NEXVARY-MC/pull/1)

The table describes the development branch. The signed 1.5.0 download and upgrade checks are pending. Check the [acceptance record](ACCEPTANCE.md) for tested devices and outstanding checks before relying on a format.

| Input | Scope in 1.5.0 | Important limits |
| --- | --- | --- |
| JPEG / JPG | Baseline and progressive. Strip APP and comment segments including EXIF, GPS, XMP and IPTC. | A scan-preserving path avoids recompression when safe. Orientation or color correction can require re-encoding. |
| PNG | Static images, including transparency. Strip text, EXIF and time chunks while keeping compressed image data. | No APNG. Some color profiles and display transforms are unsupported. |
| WebP | Static lossy or lossless images, including alpha. Rebuild the container without EXIF and XMP. | No animation. Files requiring unsupported color profiles are rejected. |
| HEIC / HEIF | Experimental. Only selected HEVC still images on devices that can decode them. | Keeping HEIC depends on file structure. Conversion to PNG requires your choice and can increase size. Do not assume support for HDR, depth or multi-image photos. |
| PDF | Restricted to simple, single-revision documents with classic cross-reference tables. Rewrite the file without supported document properties, IDs and XMP. | Up to 8 MiB and 32 pages. Signed, encrypted, annotated and interactive documents, attachments and many modern PDF structures are unsupported. |

### Development preview

Real [Android 15 emulator captures](https://github.com/nexvary/NEXVARY-MC/actions/runs/50781136275) using synthetic files. These show the pre-RC2 debug build at `a6ffc0d`. The final interface may differ.

<p align="center">
  <a href="docs/v1.5.0/screenshots/en-home.png"><img src="docs/v1.5.0/screenshots/en-home.png" width="31%" alt="Choose files"></a>
  <a href="docs/v1.5.0/screenshots/en-mixed.png"><img src="docs/v1.5.0/screenshots/en-mixed.png" width="31%" alt="Mixed selection"></a>
  <a href="docs/v1.5.0/screenshots/en-review.png"><img src="docs/v1.5.0/screenshots/en-review.png" width="31%" alt="Detected categories"></a>
</p>

<p align="center">
  <a href="docs/v1.5.0/screenshots/en-progress.png"><img src="docs/v1.5.0/screenshots/en-progress.png" width="31%" alt="Batch progress"></a>
  <a href="docs/v1.5.0/screenshots/en-comparison.png"><img src="docs/v1.5.0/screenshots/en-comparison.png" width="31%" alt="Before and after"></a>
  <a href="docs/v1.5.0/screenshots/en-results.png"><img src="docs/v1.5.0/screenshots/en-results.png" width="31%" alt="Verification result"></a>
</p>

### Clean a batch in the development build

1. Select **Choose files**, or select items in another app and use **Share → NEXVARY MC**. For a mixed batch, use the system picker if the sending app hides incompatible targets.
2. Review the detected categories. Exclude unwanted entries and check duplicate warnings. A container such as EXIF can hold several fields. A count of detected categories can cover more than one personal detail.
3. Select **Create clean copies**. Check the result for each file. If a file fails, check access, size and free space before retrying. A rejected file keeps its original contents.
4. Open **Before and after**. For example, a GPS category marked **Removed** was found before cleaning and cleared in the checked output. **Retained** identifies data needed for display or content. **Not verified** does not establish removal.
5. Save or share verified copies. Save any copies you need before leaving results. Android may evict cached files. Wait until the receiving app has finished reading before deleting temporary copies.

### What verification covers

The app identifies formats from file contents even if someone renames a file. It opens the new copy and checks supported metadata and image or page structure. PNG and WebP checks include decoding. For supported PDFs, the app compares page counts, dimensions, retained streams and reduced-resolution page renderings. The output keeps page content as PDF, so a searchable page can remain searchable.

**Review what people can see.** Faces, text, signatures printed on a page, watermarks and information embedded in pixels can remain. A PDF can contain sensitive text and embedded resources outside the checked metadata. This tool does not redact documents. Android or the receiving app may add dates or other properties.

Choose up to 100 files. Each input is limited to 24 MiB, with tighter format-specific limits. Images are limited to 16 megapixels or fewer depending on memory. Malformed, unsupported or unverified files are ineligible for export. Read the [privacy policy](PRIVACY.md) and [security guidance](SECURITY.md).

### Build and verify

Use JDK 17, Android SDK platform 35, build tools 35.0.0 and the pinned Gradle 8.7 wrapper. Set ANDROID_HOME and run from the checkout.

```sh
python3 tools/navigation_integrity_gate.py
python3 tools/integrity.py
python3 tools/batch.py
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/release_gate.py app/build/outputs/apk/{debug,release}/output-metadata.json
PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH" bash tools/check_package.sh app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew connectedDebugAndroidTest
```

Run device tests on disposable emulators only. They save synthetic examples to Pictures. See the [acceptance results](ACCEPTANCE.md). Release builds are unsigned by default. For a published APK compare both the SHA-256 digest and the signer certificate with trusted independent records.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.4.0.apk
```

The SHA-256 of the 1.4.0 signing certificate is distinct from the APK digest. For updates, compare the certificate below and install the newer official APK over your existing app. Stop and check the source if Android refuses the update. Do not uninstall to bypass a signer mismatch.

`0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`

[Apache 2.0 license](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Dependencies](DEPENDENCIES.md) · [Changelog](CHANGELOG.md)

### Ten languages

English · العربية · Türkçe · Español · Deutsch · Italiano · Français · اردو · فارسی · Русский

### NEXVARY Inc.

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
