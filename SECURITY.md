# Security and responsible disclosure

Report security or privacy problems privately to [info@nexvary.com](mailto:info@nexvary.com). Include the application version, Android version, format, expected and observed result, and steps using synthetic files. Remove private metadata, device identifiers and personal paths from reports. Never send original private documents, signing material, account credentials or recovery words.

If a supposedly removed field remains, stop sharing the affected copies. Keep the original. Reproduce with a unique synthetic value and inspect both files with a second reader. A visible name, face or page annotation requires separate redaction.

## Release identity

The Android application ID is `com.nexvary.mc`. Check the signed APK with Android SDK Build Tools and compare its SHA-256 to the published digest. Independently verify the signer against the established certificate from 1.4.0.

```text
0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0
```

Do not install a build that fails signature verification. Never uninstall a working installation to bypass a signature conflict. Check the [acceptance record](ACCEPTANCE.md) before treating a development build as a release. Keep private keys and credentials outside the checkout, build scripts, artifacts, logs and issue reports.

## الإبلاغ عن مشكلات الأمان

أرسل وصف المشكلة إلى [info@nexvary.com](mailto:info@nexvary.com) مع إصدار التطبيق وأندرويد والصيغة وخطوات إعادة المشكلة باستخدام بيانات اصطناعية. تجنّب إرسال وثائق شخصية أو أسرار أو مفاتيح توقيع. إذا بقي حقل كان يفترض حذفه، أوقف مشاركة النسخ المتأثرة واحتفظ بالأصل. تحقق من شهادة التوقيع أعلاه قبل التحديث، ولا تحذف التطبيق لتجاوز تعارض التوقيع.

## Checking an update · التحقق من التحديث

The public baseline is Android package `com.nexvary.mc`, version 1.4.0 (7). Its signed APK has SHA-256 `8dd4c4df0cf5f7200bcf7922effda538b02e2210aca00d6981391a2cbe11085c`. Each update has a new file digest. Require the same certificate above and a higher version code. The current 1.5.0 candidate targets code 8. A debug installation cannot establish production upgrade compatibility.

For a published build, run [verify_release.sh](tools/verify_release.sh) with a separately trusted signed copy, its tag and the public certificate digest in `TRUSTED_CERT_SHA256`. This requires GitHub CLI, Android Build Tools and a SHA-256 utility. The script checks the downloaded bytes against the trusted file. Keep the official 1.4.0 build installed until a signed update passes its [upgrade test](tools/upgrade.py).

رقم الإصدار العام 1.4.0 هو 7، ورقم النسخة المرشحة 1.5.0 هو 8. تتغير بصمة الملف مع كل تحديث، بينما يجب أن تطابق شهادة التوقيع البصمة العامة أعلاه. تأكد من هوية الحزمة `com.nexvary.mc` ومن نجاح الترقية المباشرة دون حذف بيانات التطبيق. احتفظ بنسختك الرسمية حتى يتوفر تحديث موقّع اجتاز اختبار الترقية.

See the [offline signing design](docs/signing/SIGNING-ARCHITECTURE.md), [recovery procedure](docs/signing/KEY-RECOVERY.md), [annual checklist](docs/signing/KEY-CONTINUITY-CHECKLIST.md) and [release workflow](docs/signing/RELEASE-RUNBOOK.md).
