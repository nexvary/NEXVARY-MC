# HEIC and HEIF verification · RC2

## Eligibility

A09 covers a **single still picture** in a HEIC-compatible container, with a local primary `hvc1` item, 8-bit 4:2:0 HEVC Main or Main Still Picture, an IDR picture, and explicit SDR `nclx` color properties. The device must decode that specific file without partial-image recovery. The image limit is the smaller of 16 million pixels and the process memory limit in bytes divided by 14. The input limit is 24 MiB. The parser also bounds container metadata to 128 KiB and an EXIF item to 256 KiB.

RC2 accepts file-relative `iloc` versions 0 and 1 with one extent per item, including tables whose entries are out of physical order. Sorted extents must cover exactly one `mdat` with no overlaps, gaps or appended bytes. A single `irot` rotation of 0°, 90°, 180° or 270° can coexist with a matching EXIF display orientation. Unsupported mirror transforms, conflicting orientation tags, grids, multiple images, auxiliary items, HDR, higher bit depths, ICC profiles and unknown structures are rejected. A platform decoder opening one of these files does not make it safe to export.

A10 covers native HEIC **remuxing**. The writer generates a fresh file type, handler, primary item, item table and extent table, removes EXIF and XMP items and their references, and retains the validated image properties and compressed image. It needs no HEVC encoder. The verifier reopens the container, checks the absence of removed fields, compares the canonical header and compressed payload with the intended bytes, and compares decoded display pixels. No promise is made about text visible within the picture or data concealed inside the pixels.

The PNG option is separate. A supported picture with a prefix user-data SEI requires explicit conversion consent. Without consent the cleaner produces no file. With consent, it exports decoded pixels as PNG and verifies chunk types, CRCs and pixel equality. It never substitutes PNG for an unsuccessful HEIC write.

## Synthetic evidence

[HeifTest](../../app/src/test/java/com/nexvary/mc/HeifTest.java) and [HeifDeviceTest](../../app/src/androidTest/java/com/nexvary/mc/HeifDeviceTest.java) use small Base64 [fixtures](../../app/src/androidTest/assets/) created with Pillow and libheif. All identifiers, GPS coordinates, dates and quadrant images are synthetic. The four rotation controls contain Make, Model, Author, Software, DateTimeOriginal, Orientation, GPS and XMP. The host test checks detection before removal and pins the hashes of the four independently inspected native outputs.

| Fixture | Display size | EXIF orientation | Input bytes | HEIC bytes | Explicit PNG bytes on API 29 |
|---|---:|---:|---:|---:|---:|
| heif | 128 × 96 | 1 | 790 | 527 | 321 |
| heif-rot0 | 160 × 96 | 1 | 1,422 | 951 | 346 |
| heif-rot1 | 160 × 96 | 6 | 1,338 | 867 | 346 |
| heif-rot2 | 160 × 96 | 3 | 1,330 | 859 | 346 |
| heif-rot3 | 160 × 96 | 8 | 1,359 | 888 | 346 |
| heif-prefix | 128 × 96 | absent | 565 | rejected | 321 |

Standalone engine checks ran on an Android 10 API 29 x86_64 AOSP emulator via `app_process`. Both the 256 × 96 two-tile grid and the 96 × 96 10-bit BT.2020/PQ control were rejected. Independent libheif decoding confirmed these are readable files. The host tests additionally reject conflicting orientation, truncation, overlap, unknown boxes, invalid associations and appended bytes. These are engine checks on synthetic data. They do not establish physical-device coverage or signed-build acceptance.

### Independent inspection

Outside Android, pillow-heif 1.9.0 with libheif 1.23.7 opened all five native outputs. Displayed RGB bytes, dimensions and the decoded `nclx` profile matched each corresponding input. The outputs contained no EXIF, XMP or other metadata items reported by libheif. This also removed GPS, which the host audit verified independently in the rotation inputs via EXIF IFD 34853. The SHA-256 values below cover **displayed RGB bytes** in that library, not the compressed files.

| Fixture | Matching RGB SHA-256 |
|---|---|
| heif | `2d24d979e4d83eb500bb99588aed514da83927d2f1d79c7c3cdca77f61699d03` |
| heif-rot0 | `4f7edc645c001a8ba5be46926003a1a6da3071a67e670b1d30f9623b8d1765d3` |
| heif-rot1 | `db9839bd8a891d78fc149d78c37c88d1e69eca0d8988b6e6a691a8b1599c0a2c` |
| heif-rot2 | `e30f935e8470cf716364144196fcdc4f36d9ff6246482cf852431f3dc6b8bd8b` |
| heif-rot3 | `c31b29ac25dfff713560657e7dd4c9feb57bbb4c78f38862d9a6e6801d45e5e7` |

## Recheck

Run the host checks and instrumentation on an isolated emulator from the project root.

```sh
./gradlew testDebugUnitTest --tests com.nexvary.mc.HeifTest
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.nexvary.mc.HeifDeviceTest
```

The device test records `files/heif-capabilities.txt` in app-private storage during instrumentation. It checks advertised codecs separately from actual bitmap decoding, validates quadrant colors after rotation, compares rendered output pixels and verifies source bytes. A device without a decoder must reject the input. A skipped positive test supplies no proof of native output. Consult the Android job artifacts on the exact revision being evaluated for additional API coverage.
