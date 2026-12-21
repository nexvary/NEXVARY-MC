# Dependencies and distribution

The 1.5.0 development branch uses the existing Android 10+ runtime dependencies. Android supplies the image decoders and PDF renderer. It determines device codec support. The application does not ship a separate HEVC encoder or native PDF library. Native 16 KiB page alignment applies if shared libraries are added in future.

| Runtime artifact | Version | Archive bytes | Role | License |
| --- | --- | ---: | --- | --- |
| [androidx.core:core](https://developer.android.com/jetpack/androidx/releases/core) | 1.13.1 | 1,270,406 | FileProvider and Android compatibility | Apache-2.0 |
| [com.drewnoakes:metadata-extractor](https://github.com/drewnoakes/metadata-extractor) | 2.19.0 | 764,623 | Metadata inspection | Apache-2.0 |
| [com.adobe.xmp:xmpcore](https://repo.maven.apache.org/maven2/com/adobe/xmp/xmpcore/6.1.11/) | 6.1.11 | 142,953 | Transitive XMP parser | BSD-3-Clause |

Archive bytes measure the AAR or JAR in the Gradle cache. DEX conversion and APK compression change installed size. The Apache and BSD notices can be distributed together with this Apache-2.0 project. Keep the [notices](THIRD_PARTY_NOTICES.md) and license texts with binaries.

### Other resolved runtime components

The 1.4.0 release dependency graph supplies the baseline. The following artifacts declare Apache-2.0 in their POM or parent. Recheck the resolved graph when upgrading.

- AndroidX annotation and annotation-jvm 1.6.0, annotation-experimental 1.4.0, arch.core common and runtime 2.2.0, collection 1.0.0, concurrent-futures 1.1.0, interpolator 1.0.0.
- AndroidX lifecycle common and runtime 2.6.2, profileinstaller 1.3.0, startup-runtime 1.1.1, tracing 1.0.0 and versionedparcelable 1.1.1.
- Kotlin standard library and common 1.8.22, kotlinx.coroutines Android and core 1.6.4, JetBrains annotations 13.0 and Guava ListenableFuture 1.0 (guava-parent 26.0-android).

### Build and test

JDK 17, Gradle 8.7, Android Gradle Plugin 8.6.1 and Android SDK 35 build the app. JUnit 4.13.2 (EPL-1.0) and AndroidX Test runner 1.6.2 (Apache-2.0) are test-only. Do not distribute the test APK as a product.

Run from the project root with the SDK installed. The last command lists bundled notices and any native libraries for inspection.

```sh
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
./gradlew :app:assembleRelease
unzip -Z1 app/build/outputs/apk/release/app-release-unsigned.apk | grep -E '^(assets/licenses/|lib/)'
```

Before changing a dependency, check the upstream release history, security advisories, exact artifact and POM, license compatibility and notice requirements. Compare the resulting APK size and minimum SDK, inspect merged permissions, and run the Android 10 and 15 suites. Any bundled native library also needs 16 KiB ELF and APK alignment checks and a compatible device test.

### RC2 lint review

The pre-RC2 debug report recorded eight warnings and zero errors. Reproduce with `./gradlew lintDebug` and inspect `app/build/reports/lint-results-debug.txt`. The following counts describe the earlier report. Use the [current checks](https://github.com/nexvary/NEXVARY-MC/pull/1/checks) for subsequent builds.

| Check | Earlier count | Cause and verification |
| --- | ---: | --- |
| DataExtractionRules | 1 | Android 10 and 11 ignore the Android 12+ [extraction rules](app/src/main/res/xml/data_extraction_rules.xml). RC2 adds `android:fullBackupContent="false"` alongside `android:allowBackup="false"` in the [manifest](app/src/main/AndroidManifest.xml) to make the legacy setting explicit. Inspect the merged release manifest on every change. |
| ObsoleteSdkInt | 1 | The adaptive icon directory carries a v26 qualifier below the API 29 minimum. All supported devices satisfy it. Retaining the [approved resource path](app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml) avoids changing the icon inventory. |
| IconLauncherShape | 5 | The mdpi, hdpi, xhdpi, xxhdpi and xxxhdpi PNGs are opaque squares, respectively 48, 72, 96, 144 and 192 pixels per side. Each has alpha 255 throughout. The adaptive resource applies a 15% inset, and the launcher supplies its mask. Keep the approved originals intact. |
| MonochromeLauncherIcon | 1 | The v26 resource has no monochrome layer. Android 13 introduced themed icons, and the [v33 variant](app/src/main/res/mipmap-anydpi-v33/ic_launcher.xml) already supplies `@drawable/mono` for API 33 and newer. |

Run `sha256sum -c tools/icons.sha256` to verify all approved icon files. A debug lint report alone does not certify release privacy or the runtime appearance on every launcher.

### مراجعة التبعيات والتحذيرات

لم يضف فرع 1.5.0 مكتبة تشغيل جديدة. يوفر أندرويد فك ترميز الصور وعرض ملفات PDF. تتباين قدرات الأجهزة، خصوصًا عند فتح HEIC. راجع إصدارات التبعيات وتراخيصها في الجدول أعلاه قبل أي تغيير.

سجّل التقرير السابق ثمانية تحذيرات. يتعلق أحدها بسياسة النسخ الاحتياطي على أندرويد 10 و11، فأضيف منع صريح للنسخ الكامل على هذين الإصدارين. تتعلق السبعة الأخرى بمجلد الأيقونة المخصص للإصدار 26 وخمس صور معتمة وإعلان الطبقة أحادية اللون في مورد الإصدار 33. يبيّن الجدول سبب كل تحذير ودليل اختيار المورد. راجع نتيجة الفحص الأخير قبل اعتماد النسخة.
