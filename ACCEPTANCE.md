# 1.4.0 (7) review

**Distribution blocked.** Do not tag, sign or publish before all device checks pass and the owner confirms a recoverable signing identity. No public release or tag was found at baseline. Check other distribution channels for prior certificates and higher version codes. Never place private material in Git, issue comments or build artifacts.

* Baseline 513cba6. The supplied audit reproduced JPEG orientation loss, unchanged PNG/WebP with private fields, and only 20 files from 100 calls on this host.
* JDK 17, Gradle 8.7, SDK 35. Local clean debug, unsigned release, lint and JVM tests passed. Lint reported 11 warnings about icons, dependencies, backup rules, language delivery and resource qualifiers. The compiled manifest has no Internet or broad media access. Static checks cover 27 keys per language, link targets, brand digest, privacy markers and build receipts.
* The standalone JVM regression decoded 100 distinct JPEG copies with identical input names and timestamps. It checks the JPEG segment writer and output allocation. Android decoding and export are separately tested by DeviceTest.
* [First CI run](https://github.com/nexvary/NEXVARY-MC/actions/runs/50730276480) passed build and both API 35 tests. The API 29 job hit HTTP 429 from Maven Central. The revised workflow passes one APK pair to both emulators.
* Still required before release: verify all external destinations and missing handlers, large text and rotation, low space and revoked access, interruption, independent viewer and temporary grants, physical launcher masks, signed clean install and any applicable upgrade. Recheck the exact release artifact. After publishing use tools/verify_release.sh with an independently authenticated certificate digest, signed local APK and release tag.
