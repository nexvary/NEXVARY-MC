<p align="center">
  <img src="brand/NEXVARY-MC-Forensic-Lens.png" width="116" alt="NEXVARY MC">
</p>
<h1 align="center">NEXVARY MC</h1>
<p align="center">
  <strong>نظّف البيانات الوصفية على جهاز أندرويد قبل مشاركة ملفاتك.</strong><br>
  راجع البيانات الوصفية في الصور والمستندات المدعومة واحفظ نسخة نظيفة مع إبقاء الأصل.
</p>
<p align="center">مجاني ومفتوح المصدر · يعمل دون اتصال · بلا إعلانات أو تتبّع أو اشتراكات</p>
<p align="center">
  <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.0/NEXVARY-MC-1.5.0.apk"><img src="brand/download-ar.svg" width="288" alt="تحميل APK · NEXVARY MC 1.5.0"></a>
</p>
<p align="center">
  أندرويد 10 فأحدث · 5.34 MiB · Apache-2.0<br>
  <a href="README.md">English</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.5.0">ملاحظات الإصدار</a> · <a href="https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.0/SHA256SUMS">SHA-256</a> · <a href="docs/v1.5.0/screenshots/">لقطات 1.5.0</a>
</p>

### التثبيت والتحقق

[نزّل ملف APK الموقّع](https://github.com/nexvary/NEXVARY-MC/releases/download/v1.5.0/NEXVARY-MC-1.5.0.apk) وافتحه على جهاز أندرويد. إذا طلب النظام إذن التثبيت من المتصفح، فعّله لهذا التثبيت ثم أوقفه. للتحقق من الملف، قارن بصمة SHA-256 بالقيمة التالية.

```text
8ccaef43fc8c396437d57182af40a7975be197650e49d6b39bb50c29ebd77984
```

### الصيغ المدعومة

يمكن تحديث النسخة الرسمية 1.4.0 مباشرة دون حذف التطبيق.

| الصيغة | نطاق العمل في 1.5.0 | أهم القيود |
| --- | --- | --- |
| JPEG / JPG | الصور العادية والتقدمية. إزالة مقاطع APP والتعليقات، بما يشمل EXIF وGPS وXMP وIPTC. | يُحفظ محتوى الصورة المضغوط متى كان ذلك آمنًا. قد يتطلب تصحيح الاتجاه أو الألوان إعادة الترميز. |
| PNG | الصور الثابتة مع الشفافية. إزالة الكتل النصية وبيانات EXIF والوقت مع إبقاء بيانات الصورة المضغوطة. | لا يدعم صور APNG المتحركة وبعض ملفات الألوان وتحويلات العرض. |
| WebP | الصور الثابتة الشفافة وغير الشفافة بنوعَي الضغط، مع الفقد ودونه. إعادة بناء الملف دون EXIF وXMP. | تُرفض الصور المتحركة وملفات الألوان غير المدعومة. |
| HEIC / HEIF | دعم تجريبي لبعض الصور الثابتة المرمّزة بتقنية HEVC على الأجهزة القادرة على فتحها. | يعتمد الاحتفاظ بصيغة HEIC على بنية الملف. يتطلب التحويل إلى PNG اختيارك وقد يكبّر الملف. لا تفترض دعم HDR أو بيانات العمق أو الصور المتعددة. |
| PDF | مستندات بسيطة ذات مراجعة واحدة وجدول إحالات تقليدي. إعادة كتابة الملف دون خصائص المستند والمعرّفات المدعومة وبيانات XMP. | حتى 8 ميبيبايت و32 صفحة. تُرفض المستندات الموقعة أو المشفّرة أو التفاعلية والمرفقات والتعليقات وبنى حديثة عديدة. |

### جولة في التطبيق

لقطات فعلية من [اختبار أندرويد 15 على المحاكي](https://github.com/nexvary/NEXVARY-MC/actions/runs/50781136275) بملفات اصطناعية. التُقطت من نسخة Debug السابقة لـ RC2 عند التعديل `a6ffc0d`. قد يختلف مظهر النسخة النهائية.

<p align="center">
  <a href="docs/v1.5.0/screenshots/ar-home.png"><img src="docs/v1.5.0/screenshots/ar-home.png" width="31%" alt="اختيار الملفات"></a>
  <a href="docs/v1.5.0/screenshots/ar-mixed.png"><img src="docs/v1.5.0/screenshots/ar-mixed.png" width="31%" alt="دفعة من صيغ مختلفة"></a>
  <a href="docs/v1.5.0/screenshots/ar-review.png"><img src="docs/v1.5.0/screenshots/ar-review.png" width="31%" alt="الفئات المكتشفة"></a>
</p>

<p align="center">
  <a href="docs/v1.5.0/screenshots/ar-progress.png"><img src="docs/v1.5.0/screenshots/ar-progress.png" width="31%" alt="تقدّم المعالجة"></a>
  <a href="docs/v1.5.0/screenshots/ar-comparison.png"><img src="docs/v1.5.0/screenshots/ar-comparison.png" width="31%" alt="قبل التنظيف وبعده"></a>
  <a href="docs/v1.5.0/screenshots/ar-results.png"><img src="docs/v1.5.0/screenshots/ar-results.png" width="31%" alt="نتيجة التحقق"></a>
</p>

### تنظيف دفعة ملفات

1. اضغط **اختيار الملفات**، أو حدّد الملفات في تطبيق آخر ثم اختر **مشاركة ← NEXVARY MC**. إذا لم يظهر التطبيق عند مشاركة دفعة مختلطة، استخدم منتقي الملفات من داخل التطبيق.
2. راجع الفئات المكتشفة، واستبعد الملفات غير المطلوبة وتفقّد تنبيهات التكرار. قد تحتوي فئة مثل EXIF على حقول كثيرة، لذا يشير العدد إلى الفئات المكتشفة ولا يحصي كل معلومة شخصية.
3. اضغط **إنشاء نسخ نظيفة** وتابع نتيجة كل ملف. عند تعذّر معالجة ملف، تحقق من إذن الوصول والحجم والمساحة المتبقية قبل إعادة المحاولة. يبقى الأصل كما هو.
4. افتح **قبل التنظيف وبعده**. إذا ظهرت حالة **أُزيل** بجانب GPS فهذا يعني أن التطبيق اكتشف الفئة أولًا وتحقق من إزالتها في النسخة. تشير حالة **تم الاحتفاظ به** إلى بيانات لازمة للعرض أو المحتوى. لا تؤكد حالة **لم يتم التحقق** إزالة الحقل.
5. احفظ النسخ المتحقق منها أو شاركها. احفظ ما تحتاجه قبل مغادرة شاشة النتائج لأن أندرويد قد يحذف الملفات المؤقتة. انتظر انتهاء التطبيق المستلم من القراءة قبل حذف النسخ المؤقتة.

### ما الذي يشمله التحقق؟

يفحص التطبيق محتوى الملف حتى عند تغيير امتداده. يعيد فتح النسخة الجديدة ويتحقق من البيانات الوصفية المدعومة وبنية الصورة أو الصفحات. تشمل فحوص PNG وWebP فك ترميز الصورة. وفي ملفات PDF المدعومة يقارن عدد الصفحات وأبعادها وتدفقات البيانات المحتفظ بها وصورًا مصغّرة لكل صفحة. يبقى المحتوى بصيغة PDF للحفاظ على قابلية البحث في النصوص الأصلية.

**راجع المحتوى المرئي بنفسك.** قد تبقى الوجوه والنصوص والتوقيعات المطبوعة والعلامات المائية والبيانات المخفية في البكسلات. قد يتضمن المستند معلومات حساسة ضمن النص أو الموارد المضمّنة خارج نطاق فحص البيانات الوصفية. لا يطمس التطبيق محتوى الصفحات. وقد يضيف النظام أو التطبيق المستلم تواريخ وخصائص جديدة.

يمكن اختيار 100 ملف كحد أقصى. حد الإدخال 24 ميبيبايت لكل ملف، مع حدود أقل لبعض الصيغ. الحد الأقصى للصورة 16 مليون بكسل أو أقل بحسب الذاكرة. يمنع التطبيق تصدير الملفات التالفة أو غير المدعومة أو غير المتحقق منها. راجع [سياسة الخصوصية](PRIVACY.md) و[إرشادات الأمان](SECURITY.md).

### البناء والتحقق

ثبّت JDK 17 ومنصة Android SDK 35 وأدوات البناء 35.0.0 واضبط ANDROID_HOME. يستخدم المشروع Gradle 8.7. نفّذ الأوامر التالية واستخدم محاكيًا مخصصًا للاختبار لأن الاختبارات تحفظ صورًا اصطناعية.

```sh
python3 tools/navigation_integrity_gate.py
python3 tools/integrity.py
python3 tools/batch.py
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/release_gate.py app/build/outputs/apk/{debug,release}/output-metadata.json
PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH" bash tools/check_package.sh app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew connectedDebugAndroidTest
```

نسخة البناء غير موقّعة افتراضيًا. راجع [نتائج القبول](ACCEPTANCE.md). عند التحقق من النسخة الرسمية قارن البصمة وشهادة التوقيع بسجل موثوق مستقل.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs NEXVARY-MC-1.5.0.apk
```

بصمة SHA-256 لشهادة توقيع الإصدار 1.5.0 تختلف عن بصمة ملف APK. تأكد من مطابقة الشهادة عند التحديث، ثم ثبّت الإصدار الرسمي الأحدث فوق النسخة الحالية. إذا رفض أندرويد التحديث فتوقّف وراجع المصدر. لا تحذف التطبيق لتجاوز تعارض التوقيع.

`0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`

[ترخيص Apache 2.0](LICENSE) · [إشعارات الأطراف الثالثة](THIRD_PARTY_NOTICES.md) · [التبعيات](DEPENDENCIES.md) · [سجل التغييرات](CHANGELOG.md)

### اللغات العشر

English · العربية · Türkçe · Español · Deutsch · Italiano · Français · اردو · فارسی · Русский

### قنوات الشركة

[Nexvary.com](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [YouTube](https://www.youtube.com/@NexvaryInc) · [X](https://x.com/Nexvary) · [info@nexvary.com](mailto:info@nexvary.com)
