<img src="brand/NEXVARY-MC-Forensic-Lens.png" width="112" alt="NEXVARY MC">

# منظّف البيانات الوصفية من NEXVARY

[English](README.md) · أندرويد 10 فأحدث · Apache-2.0 · مرشح 1.4.0 ‏(7)

اختر صور JPEG أو أرسلها إلى التطبيق من قائمة المشاركة. راجع الحقول المكتشفة لكل صورة ثم أنشئ نسخًا جديدة. يمكنك حفظ النسخة التي اجتازت التحقق في مجلد الصور أو مشاركتها بإذن قراءة مؤقت. تبقى الصور الأصلية دون تعديل. احفظ ما تحتاجه قبل مغادرة النتائج ثم احذف النسخ المؤقتة بعد انتهاء المشاركة. قد يمسح النظام الملفات المؤقتة.

[لقطات التطبيق على أندرويد 10](screenshots/)

<img src="screenshots/ar-home.png" width="22%" alt="home"> <img src="screenshots/ar-review.png" width="22%" alt="review"> <img src="screenshots/ar-results.png" width="22%" alt="results"> <img src="screenshots/ar-about.png" width="22%" alt="about">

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

نسخة البناء غير موقّعة افتراضيًا. راجع [نتائج القبول](ACCEPTANCE.md). عند نشر نسخة رسمية قارن البصمة وشهادة التوقيع بسجل موثوق مستقل.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.4.0.apk
```

### قنوات الشركة

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
