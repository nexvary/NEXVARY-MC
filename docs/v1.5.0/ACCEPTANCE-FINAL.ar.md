# NEXVARY MC 1.5.0 · قبول الإصدار الرسمي

**45 من 45 ضمن نطاق الاختبارات الموثق.** نُشر البناء 8 في 21 ديسمبر 2026. [الإصدار](https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.5.0) · [فحوص الدمج](https://github.com/nexvary/NEXVARY-MC/actions/runs/50871869343) · [فحوص تحديث الروابط](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873133103) · [اختبارات الحزمة العامة](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873635670)

- الحزمة `com.nexvary.mc`، الحجم 5,602,503 بايت. [الالتزام الموسوم](https://github.com/nexvary/NEXVARY-MC/commit/f4c1428b2722712a0c173ef2188f54fedec75797).
- بصمة SHA-256 للملف `8ccaef43fc8c396437d57182af40a7975be197650e49d6b39bb50c29ebd77984`.
- بصمة SHA-256 لشهادة التوقيع `0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`.
- نجح التثبيت النظيف والتحديث من 1.4.0 على محاكيات API 29 و35 و36. لا تشمل هذه النتيجة جميع الأجهزة الفعلية أو كل تنويعات HEIC وPDF.
- فحص A32 موثق في [تقرير التأهيل](SIGNED-RC2.ar.md). جرى التحقق من التركيز وسجلات النطق، دون تقييم بشري للصوت. تطلب آخر زر عند تكبير الخط تمريرًا إضافيًا.
- تحققت أداة check_public.py مرتين دون مصادقة من الإصدار الأحدث، والبايتات العامة، وزرّي التنزيل وصورتيهما، والبصمة وبيانات المستودع. استُخدم رمز قراءة لطلب بيانات الإصدار داخل Actions بعد تجاوز حد الطلبات المجهولة. ظل تنزيل APK وملفات README دون مصادقة.
- توقفت المحاولة الأولى عند اختلاف نهاية السطر في ملف البصمة بين Windows وLinux. اجتاز الفحص بعد قبول CRLF وLF مع مطابقة السطر كاملًا. رُفض ملف اختباري معدّل. [المحاولة الأولى](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873096339) · [محاولة حد الطلبات](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873383655).

## المصفوفة النهائية

تُحفظ نتائج RC2 التاريخية كما كانت. تستند البنود الـ38 السابقة إلى المصفوفة الأصلية، وتُحدّث هنا البنود السبعة المتبقية بالأدلة اللاحقة.

| البند | النتيجة | الدليل |
|---|---|---|
| A01 JPEG Baseline. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A02 Progressive JPEG. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A03 JPEG Orientation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A04 PNG. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A05 PNG Transparency. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A06 WebP Lossless. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A07 WebP Lossy. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A08 WebP Alpha. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A09 HEIC Input. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A10 HEIC Output Capability. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A11 HEIC Explicit Conversion. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A12 PDF Metadata Removal. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A13 PDF Visual Integrity. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A14 PDF Searchable Text Preservation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A15 Protected and Signed PDF Handling. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A16 Before and After Comparison. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A17 Single File Processing. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A18 Mixed Batch Processing. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A19 100 JPEG Files. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A20 Batch Cancellation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A21 Failed File Recovery. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A22 Single Share Intent. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A23 Multiple Share Intent. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A24 Mixed Share Intent. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A25 Independent Output Verification. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A26 Original File Preservation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A27 Temporary File Cleanup. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A28 Offline Operation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A29 No Unnecessary Permissions. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A30 Arabic RTL. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A31 English LTR. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A32 Dark and Light Appearance. | PASS | [فحص TalkBack والمظهر](SIGNED-RC2.ar.md) |
| A33 Android 10. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A34 Android 15. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A35 Latest Available Android. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A36 Memory and Performance. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A37 Icon Preservation. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A38 Signing Certificate Continuity. | PASS | [اختبار الإصدار العام](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873635670) |
| A39 Upgrade from 1.4.0. | PASS | [اختبار الإصدار العام](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873635670) |
| A40 Clean Installation. | PASS | [اختبار الإصدار العام](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873635670) |
| A41 GitHub Actions. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
| A42 Public Download Verification. | PASS | [اختبار الإصدار العام](https://github.com/nexvary/NEXVARY-MC/actions/runs/50873635670) |
| A43 README and Documentation. | PASS | [تحديث الروابط](https://github.com/nexvary/NEXVARY-MC/commit/15071f9e7b15f702a1d264337ed1616f0af3ddc9) |
| A44 Repository About and Topics. | PASS | [الوصف والوسوم](https://github.com/nexvary/NEXVARY-MC) |
| A45 License Compliance. | PASS | [أدلة RC2](ACCEPTANCE-RC2.ar.md) |
