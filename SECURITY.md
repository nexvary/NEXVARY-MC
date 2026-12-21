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
