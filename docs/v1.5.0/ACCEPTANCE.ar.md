# مصفوفة قبول 1.5.0 التجريبية

[مصفوفة RC2 المحدثة](ACCEPTANCE-RC2.ar.md) · يظل السجل أدناه مرجعًا تاريخيًا.

مرجع الشيفرة لجميع الصفوف [9fcc2808a83e1a219e24e017de55b7144132e096](https://github.com/nexvary/NEXVARY-MC/commit/9fcc2808a83e1a219e24e017de55b7144132e096). تطبّق النتائج على ملفات التطبيق المختبرة فقط. تشير روابط CI إلى سجل المهمة وأدلة المحاكيات. تستخدم الاختبارات بيانات اصطناعية. شروط النشر في [بوابات الإصدار](../../tools/RELEASE-GATES.md). يظل الإصدار محجوبًا حتى اكتمال التوقيع والترقية والقبول.

| البند | الحالة | البيئة والمدخل | المطلوب | النتيجة والقيود | الدليل |
|---|---|---|---|---|---|
| A01 JPEG Baseline. | PASS | Android · أساسي 96×64|إزالة APP وCOM وإعادة الفتح|نجح فحص البنية والبكسلات | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A02 Progressive JPEG. | PASS | JVM · تدريجي ببيانات وصفية|إبقاء المسح السليم|تطابقت بايتات المسح في اختبار JVM | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A03 JPEG Orientation. | PASS | Android · الاتجاهات 1–8|الحفاظ على اتجاه العرض|تطابقت الأبعاد وألوان الزوايا | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A04 PNG. | PASS | Android · PNG مع نص ووقت وEXIF|حذف الكتل والتحقق من CRC|اختفت العلامات ورُفضت الحركة والتلف | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A05 PNG Transparency. | PASS | Android · PNG شفافة|تطابق ألفا|تطابقت قيم RGBA | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A06 WebP Lossless. | PASS | Android · VP8L|الحفاظ على المحتوى|تطابق فك الترميز | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A07 WebP Lossy. | PASS | Android · VP8|عدم إعادة الضغط|تطابقت البكسلات | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A08 WebP Alpha. | PASS | Android · WebP مع ألفا|حفظ الشفافية|تطابقت الشفافية | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A09 HEIC Input. | PARTIAL | Android · HEVC ثابت 128×96|كشف دعم الجهاز والحقول|عينة محدودة، لا تشمل ملفات الشبكات أو HDR | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A10 HEIC Output Capability. | PARTIAL | Android · HEIC مع EXIF وXMP|إعادة تغليف آمنة|تطابق RGB خارج التطبيق، لم تُختبر كل الأجهزة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A11 HEIC Explicit Conversion. | PARTIAL | Android · HEIF إلى PNG|اشتراط الاختيار|فحص مسار التحويل، لم يُختبر اختيار المستخدم عبر الواجهة آليًا | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A12 PDF Metadata Removal. | PASS | Android · PDF بخصائص وXMP ومعرّف|إزالة القيم دون بقايا|فُحصت الحقول قبل وبعد وإعادة كتابة الملف | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A13 PDF Visual Integrity. | PASS | PyMuPDF · 4 مستندات و36 صفحة|حفظ العرض والترتيب|تطابقت الأبعاد والبكسلات في المختبر | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/docs/v1.5.0/pdf-audit.json) |
| A14 PDF Searchable Text Preservation. | PASS | pdftotext · نصوص PDF|حفظ قابلية البحث|تطابق استخراج النص في 36 صفحة | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/docs/v1.5.0/pdf-audit.json) |
| A15 Protected and Signed PDF Handling. | PARTIAL | JVM · تشفير وحقول توقيع|رفض آمن|رُفض التشفير، اختبار التوقيع بعلامة اصطناعية دون مستند موقّع حقيقي | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A16 Before and After Comparison. | PARTIAL | Android · مقارنة بالعربية والإنجليزية|إظهار الحالة وحجب القيم|اختبار فتح ولقطات، دون تدقيق كل ترجمة وحقل | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A17 Single File Processing. | PASS | Android · ملف واحد|نسخة متحقق منها|نجح الفتح والحفظ | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A18 Mixed Batch Processing. | PARTIAL | Android · ستة إدخالات تشمل PDF وتالفًا|عزل الفشل ومنع تصدير التالف|اختُبرت أربعة أنواع، دون HEIF في الدفعة المختلطة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A19 100 JPEG Files. | PASS | Android · 100 JPEG|100 نسخة مميزة|نجحت قائمة الانتظار واختبار الصور المتباينة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A20 Batch Cancellation. | PASS | Android · إلغاء عنصر ودفعة|عدم نشر الملغى|اختُبر الإلغاء أثناء الانتظار | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A21 Failed File Recovery. | PASS | Android · تالف ثم بديل|إعادة المحاولة|نجح الاسترداد والحفظ | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A22 Single Share Intent. | PASS | Android · ACTION_SEND|قراءة المحتوى المحدد|استُخدمت بيانات اختبار وحفظ نسخة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A23 Multiple Share Intent. | PASS | Android · ACTION_SEND_MULTIPLE|الحفاظ على الاختيارات|أُنتجت 100 نسخة مميزة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A24 Mixed Share Intent. | PARTIAL | Android · ClipData مختلط|استقبال ومشاركة النسخ فقط|اختُبر الاستقبال الصريح واعتراض الإرسال، دون تطبيقات خارجية متنوعة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A25 Independent Output Verification. | PASS | Android · بيانات حساسة اصطناعية|عدم إعلان النجاح دون فحص|محللات وفك ترميز ومقارنة، ضمن الأنواع المختبرة | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A26 Original File Preservation. | PASS | Android · بصمة المصدر|عدم تغييره|تطابقت البصمات قبل وبعد | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A27 Temporary File Cleanup. | PARTIAL | Android · قتل العملية ومجلد التخزين المؤقت|إزالة المؤقت وحماية غيره|نجحت الاستعادة والحذف، لم تمر سبعة أيام لاختبار التقادم الفعلي | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A28 Offline Operation. | PASS | Android · وضع الطيران|عمل دون اتصال|عملت الاختبارات في وضع الطيران | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A29 No Unnecessary Permissions. | PASS | aapt2 · Manifest المدمج|غياب الشبكة والتخزين الشامل|إذن AndroidX داخلي فقط | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A30 Arabic RTL. | PASS | Android · العربية|RTL|اتجاه صحيح ولقطات اختبار | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A31 English LTR. | PASS | Android · الإنجليزية|LTR|اتجاه صحيح ولقطات اختبار | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A32 Dark and Light Appearance. | PARTIAL | Android · الليل والنهار|التكيّف مع النظام|لقطتان، دون اختبار بصري شامل | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A33 Android 10. | PASS | Android · API 29|اجتياز الاختبارات|راجع نتائج المحاكي | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A34 Android 15. | PASS | Android · API 35|اجتياز الاختبارات|راجع نتائج المحاكي | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A35 Latest Available Android. | PASS | Android · API 36|أحدث صورة x86_64 متاحة في الفهرس|راجع نتائج المحاكي | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A36 Memory and Performance. | PARTIAL | Android · دفعتان من 100|قياس الزمن والذاكرة|عينات PSS وليست قمة مطلقة، لم يكتمل اختبار إجهاد ممتد | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A37 Icon Preservation. | PASS | SHA-256 · 9 موارد|ثبات SHA-256|تطابقت جميع البصمات | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/tools/icons.sha256) |
| A38 Signing Certificate Continuity. | BLOCKED | apksigner · APK السابق والجديد|تطابق الشهادة|تم تأكيد السابقة فقط، لا يتوفر المفتاح الخاص | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/ACCEPTANCE.md) |
| A39 Upgrade from 1.4.0. | BLOCKED | Android · التحديث على 29 و35|التثبيت فوق السابق دون حذف|يلزم APK موقّع بالشهادة السابقة | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/tools/upgrade.py) |
| A40 Clean Installation. | BLOCKED | Android · التثبيت الجديد|اختبار ملف الإنتاج|تثبيت اختبار فقط، لا تتوفر النسخة الموقعة | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/tools/upgrade.py) |
| A41 GitHub Actions. | PASS | GitHub · الفرع المقترح|نجاح البناء والمحاكيات|راجع التشغيل المرتبط | [↗](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) |
| A42 Public Download Verification. | BLOCKED | GitHub · تنزيل عام|مطابقة بايتات 1.5.0|غير منشور، تأكدنا من 1.4.0 فقط | [↗](https://github.com/nexvary/NEXVARY-MC/releases) |
| A43 README and Documentation. | PARTIAL | GitHub · صفحتا README|التوثيق والأزرار واللقطات|أُعدت الوثائق، أزرار التنزيل الحية للإصدار المستقر لحين التوقيع | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/README.ar.md) |
| A44 Repository About and Topics. | BLOCKED | GitHub · وصف الموقع والموضوعات|تحديث GitHub|الموصل لا يحرّر الحقول والحساب الطرفي للقراءة فقط وتعذر تشغيل المتصفح | [↗](https://github.com/nexvary/NEXVARY-MC) |
| A45 License Compliance. | PASS | Gradle · التبعيات|مراجعة التراخيص والتضمين|لا مكتبات تشغيل جديدة، أُدرجت الرخص والإشعارات | [↗](https://github.com/nexvary/NEXVARY-MC/blob/9fcc2808a83e1a219e24e017de55b7144132e096/DEPENDENCIES.md) |

## نتائج التشغيل الأول على فرع التطوير

نجح بناء الاختبار على ثمانية محاكيات معزولة، واجتاز 144 تنفيذًا لاختبارات الأجهزة وتسعة اختبارات وحدة دون فشل أو تخطٍّ. لم تظهر حالات انهيار أو عدم استجابة في سجل هذه الاختبارات. تخطّى GitHub مهمة إنشاء مسودة 1.4.0 القديمة كما هو متوقع. لا تمثّل هذه الأرقام اختبار ترقية أو تشغيلًا لإصدار إنتاجي.

يشمل القياس الأول كتابة 100 صورة JPEG بأبعاد 32 × 32 بكسل ومعاينتها ومعالجتها وإعادة فحص مصادرها. بلغ مجموع أحجام النتائج 27567 بايت على API 29 و35. يقيس العمود قبل الأخير مراجعة وتنظيف 100 اختيار للصورة نفسها بأبعاد 96 × 64 وحفظ 100 نسخة مؤقتة مميزة. الذاكرة عيّنات من العملية كل عشر صور. تختلف موارد المحاكيات، ولا تقارن هذه الأوقات بسرعات الهواتف الفعلية.

| Android | API | تشغيل بارد ms | 100 صورة ms | CPU ms | أعلى PSS مرصود KiB | قائمة 100 ms | الاختبارات |
|---|---:|---:|---:|---:|---:|---:|---:|
| 10 | 29 | 961 | 1855 | 1034 | 50343 | 2710 | 18/18 |
| 11 | 30 | 621 | 963 | 628 | 65642 | 1953 | 18/18 |
| 12 | 31 | 808 | 893 | 568 | 65111 | 1353 | 18/18 |
| 12L | 32 | 1382 | 1827 | 1038 | 65211 | 2798 | 18/18 |
| 13 | 33 | 860 | 717 | 462 | 49275 | 1368 | 18/18 |
| 14 | 34 | 1077 | 1839 | 1380 | 48333 | 2895 | 18/18 |
| 15 | 35 | 1647 | 1343 | 801 | 48980 | 1978 | 18/18 |
| 16 | 36 | 1933 | 956 | 833 | 51492 | 1386 | 18/18 |

## المقارنة والقيود

- **1.4.0** يدعم JPEG فقط. نجح الاختبار المرجعي المحلي على API 29 في 8 حالات. تطابقت بايتات النسخة المنشورة وشهادتها مع [السجل السابق](../../ACCEPTANCE.md).
- **1.5.0** أضاف مسار JPEG يحافظ على بيانات الصورة المضغوطة عند الإمكان، وPNG وWebP الثابتتين، وعينات HEIC محدودة، وإعادة كتابة PDF بسيط أحادي المراجعة، ومقارنة النتائج والدفعات المختلطة. راجع [حدود كل صيغة](../../README.ar.md). ليست إزالة البيانات الوصفية وسيلة لإخفاء النصوص أو الوجوه.
- في خمس جولات محلية لكل نسخة على JVM بحد ذاكرة 64 MiB، بلغ وسيط اختبار مئة صورة في tools/batch.py نحو 232 و237 مللي ثانية على الترتيب. يختبر هذا المسار معالجة مقاطع JPEG ولا يقيس تغيّر أداء تطبيق أندرويد بمجمله. لا توجد عينة أداء سابقة مطابقة لكل جهاز.
- بصمة حزمة GitHub Actions غير الموقعة لهذا التشغيل فقط هي `7dd754abbc6450469d90cd6a7d9eb0af85d26801dadaa3a54734716c1112361c`. ليست بصمة إصدار إنتاجي. لا يوجد رابط عام جديد أو اختبار ترقية موقع. التكلفة الإضافية صفر.
- يقتصر هذا الجدول على الالتزام في أعلى الصفحة. بعد رصد ترتيب العدّاد بالعربية، عُدّل اتجاه الأرقام وأضيف اختيار HEIC ضمن الدفعات وتصحيح اسم الزر في فحص الترقية. تظهر نتائج التغييرات اللاحقة في [فحوص طلب الدمج](https://github.com/nexvary/NEXVARY-MC/pull/1/checks).
