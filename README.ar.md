<p align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="116" alt="NEXVARY MC">
</p>
<h1 align="center">منظّف البيانات الوصفية من NEXVARY</h1>
<p align="center">
  <strong>أزل البيانات الوصفية المخفية من صور JPEG قبل مشاركتها.</strong><br>
  راجع حقول الموقع والكاميرا والمؤلف على جهازك. احفظ نسخة متحقّقًا منها أو شاركها مباشرة مع الاحتفاظ بالصورة الأصلية.
</p>
<p align="center">مجاني ومفتوح المصدر · يعمل دون اتصال · بلا إعلانات أو تتبّع أو اشتراكات</p>
<p align="center">
  <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/NEXVARY-MC-1.4.0.apk"><img src="brand/download-ar.svg" width="288" alt="تحميل APK · NEXVARY MC 1.4.0"></a>
</p>
<p align="center">
  أندرويد 10 فأحدث · 5.24 MiB · Apache-2.0<br>
  <a href="README.md">English</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.4.0">ملاحظات الإصدار</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/SHA256SUMS">SHA-256</a> · <a href="screenshots/">كل اللقطات</a>
</p>

<p align="center">
  <a href="screenshots/ar-home.png"><img src="screenshots/ar-home.png" width="23%" alt="اختيار صور JPEG"></a>
  <a href="screenshots/ar-review.png"><img src="screenshots/ar-review.png" width="23%" alt="مراجعة البيانات المكتشفة"></a>
  <a href="screenshots/ar-results.png"><img src="screenshots/ar-results.png" width="23%" alt="حفظ النسخة أو مشاركتها"></a>
  <a href="screenshots/ar-about.png"><img src="screenshots/ar-about.png" width="23%" alt="عن التطبيق"></a>
</p>

### التثبيت والتحقق

[نزّل ملف APK الموقّع](https://github.com/nexvary/NEXVARY-MC/releases/download/v1.4.0/NEXVARY-MC-1.4.0.apk) وافتحه على جهاز أندرويد. إذا طلب النظام إذن التثبيت من المتصفح، فعّله لهذا التثبيت ثم أوقفه. للتحقق من الملف، قارن بصمة SHA-256 بالقيمة التالية.

```text
8dd4c4df0cf5f7200bcf7922effda538b02e2210aca00d6981391a2cbe11085c
```

اختر الصور أو أرسلها إلى التطبيق من قائمة المشاركة. احفظ ما تحتاجه قبل مغادرة شاشة النتائج. قد يمسح النظام الملفات المؤقتة. احذف النسخ المؤقتة بعد انتهاء المشاركة.

### حدود التنظيف

- يدعم التطبيق JPEG العادية والتقدمية فقط. الحد 100 صورة، و24 ميبيبايت لكل ملف، و16 مليون بكسل أو أقل حسب الذاكرة. يرفض PNG وWebP وHEIC والرسوم المتحركة والصور المتعددة والملحقات اللاحقة وطرق ترميز JPEG غير المدعومة. يفحص المحتوى حتى عند تغيير الامتداد.
- يطبّق أندرويد اتجاه العرض ويحوّل الألوان إلى sRGB. قد تؤثر إعادة ترميز JPEG بجودة 96 على البكسلات والألوان. يزيل التطبيق مقاطع APP والتعليقات بما فيها EXIF وXMP وIPTC وملف ICC الأصلي. يعيد فتح النسخة بقارئ للمقاطع ومكتبة مستقلة وقارئ للصور قبل السماح بتصديرها.
- تعرض المعاينة أنواع حقول محددة دون قيم شخصية. وجود مقطع APP لا يثبت وجود بيانات شخصية فيه. قد تبقى الوجوه والأسماء والعلامات المائية والبيانات المخفية في البكسلات. قد يضيف النظام أو التطبيق المستلم تواريخ وبيانات جديدة.
- المعالجة محلية ومجانية بلا إعلانات أو تتبع أو اشتراك أو إذن إنترنت أو وصول شامل للصور. تخضع التطبيقات الخارجية ومزوّدو الملفات السحابية لسياساتهم الخاصة. تفتح روابط الشركة بطلب منك فقط.

### البناء والتحقق

ثبّت JDK 17 ومنصة Android SDK 35 وأدوات البناء 35.0.0 واضبط ANDROID_HOME. يستخدم المشروع Gradle 8.7. نفّذ الأوامر التالية واستخدم محاكيًا مخصصًا للاختبار لأن الاختبارات تحفظ صورًا اصطناعية.

```sh
python3 tools/navigation_integrity_gate.py
python3 tools/batch.py
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/release_gate.py app/build/outputs/apk/{debug,release}/output-metadata.json
./gradlew connectedDebugAndroidTest
```

نسخة البناء غير موقّعة افتراضيًا. راجع [نتائج القبول](ACCEPTANCE.md). عند التحقق من النسخة الرسمية قارن البصمة وشهادة التوقيع بسجل موثوق مستقل.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.4.0.apk
```

### قنوات الشركة

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
