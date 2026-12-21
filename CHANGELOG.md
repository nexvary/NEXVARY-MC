# Changes

## 1.5.0 RC2 (8) · In development

The [development notes](docs/v1.5.0/notes.md) describe the proposed release scope. Availability depends on [acceptance checks](ACCEPTANCE.md).

- Extend JPEG review to selected PNG, WebP, HEIC/HEIF and PDF files with format-specific checks.
- Reduce recompression where the source image stream can be retained. Keep PNG conversion explicit for eligible HEIF inputs.
- Compare before and after categories, distinguish technical data and restrict export to checked copies.
- Review mixed batches, skip unwanted entries, and save or share verified copies.
- Include dependency notices and license texts in the application package.

The [development gallery](docs/v1.5.0/screenshots/) contains Arabic and English examples recorded before RC2. See the [lint review](DEPENDENCIES.md#rc2-lint-review) for the original warnings and the [upgrade policy](SECURITY.md) for signing checks.

### ما الجديد في النسخة المرشحة؟

يوسّع فرع التطوير نطاق تنظيف JPEG ليشمل صور PNG وWebP الثابتة وبعض صور HEIC وHEIF ومستندات PDF البسيطة. يضيف مقارنة قبل التنظيف وبعده ومعالجة دفعات مختلطة. يتطلب التحويل إلى PNG اختيارًا صريحًا. تشرح [ملاحظات النسخة العربية](docs/v1.5.0/NEXVARY-MC-1.5.0-release-notes-AR.md) حدود كل صيغة. يظل الإصدار العام 1.4.0 مخصصًا لصور JPEG.

## [1.4.0](https://github.com/nexvary/NEXVARY-MC/releases/tag/v1.4.0) · First public release

- Clean baseline and progressive JPEG photos, including EXIF orientation, with a 100-item queue.
- Check the output with a segment reader, metadata-extractor and image decoder before saving or sharing.
- Provide ten languages, offline processing, a system picker and Android sharing on Android 10 and newer.
