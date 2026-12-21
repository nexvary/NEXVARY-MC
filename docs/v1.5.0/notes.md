# NEXVARY MC v1.5.0 — Multi-Format Metadata Cleaner

**RC2 · Development draft · Version code 8.** The [signed 1.4.0 release](https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.4.0) remains the download for users. This branch needs [acceptance evidence](../../ACCEPTANCE.md) before publication.

The [development gallery](screenshots/) shows English and Arabic examples from the [pre-RC2 debug emulator run](https://github.com/nexvary/NEXVARY-MC/actions/runs/50781136275) with synthetic files. The [user guide](../../README.md) describes format limits and verification steps.

### Review a mixed batch

Choose files directly or share them from another Android app. Review detected metadata categories before cleaning. Compare the results, then save or share only the copies that passed verification. Processing stays on your device without ads, tracking or subscriptions.

### Formats and limits

- JPEG processing can keep the compressed image stream when safe. Orientation and color correction may still change pixels.
- Static PNG and WebP processing preserves compressed image data and checks transparency. Animated images and some color profiles are unsupported.
- HEIC and HEIF processing is experimental and depends on device decoding and the file structure. A compatible single HEVC image may keep its container format. Conversion to PNG requires explicit selection and may use more storage.
- Simple PDFs with a single revision and classic cross-reference table can be rewritten without supported document properties, identifiers and XMP. Verification compares retained streams and page renderings. The limit is 8 MiB and 32 pages. Signed, encrypted, interactive and annotated PDFs are outside this scope.
- Skipping recompression avoids an encoding step where safe. No speedup is claimed without comparative device measurements.

Check visible content and embedded resources separately. Removing metadata cannot hide faces or redact page text.

### Installation and upgrades

Requires Android 10 or newer. Only install an official signed APK after checking its file digest and signer. Install over 1.4.0 without uninstalling. Stop on a certificate mismatch. The expected certificate SHA-256 is `0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`. The final APK digest and upgrade results are pending a signed production build.

[Arabic notes](NEXVARY-MC-1.5.0-release-notes-AR.md) · [Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
