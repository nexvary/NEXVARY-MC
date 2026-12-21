# Third-party notices

NEXVARY MC source is licensed under [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for the artwork and trademark terms. Third-party components retain their own licenses.

| Component | Attribution | License |
| --- | --- | --- |
| AndroidX Core and AndroidX dependencies | The Android Open Source Project | Apache-2.0 |
| metadata-extractor | Drew Noakes and contributors | Apache-2.0 |
| XMP Core | Copyright (c) 2020, Adobe. All rights reserved. | [BSD-3-Clause](LICENSE-XMP.txt) |
| Kotlin, kotlinx.coroutines, annotations | JetBrains and contributors | Apache-2.0 |
| Guava ListenableFuture | Google and contributors | Apache-2.0 |

The release APK carries the license texts and attribution in `assets/licenses/`. Preserve the copyright, terms, disclaimers and notices when redistributing. Do not use Adobe's or its contributors' names to endorse a derived product without permission. See [dependency details](DEPENDENCIES.md) for versions and test-only dependencies.

## RC2 distribution check · فحص حزمة التوزيع

The [source assets](app/src/main/assets/licenses/) include `LICENSE.txt`, `LICENSE-XMP.txt` and `NOTICE.txt`. Check the corresponding entries in the built APK with `unzip -Z1` and compare their contents with the assets before distributing the package. Android's platform decoders and PDF renderer run on the device. The application does not bundle the desktop tools used in the PDF tests.

تتضمن موارد التطبيق نصوص تراخيص Apache 2.0 وBSD-3-Clause وإشعارات أصحاب الحقوق. احتفظ بهذه النصوص عند إعادة التوزيع وراجع [التبعيات](DEPENDENCIES.md) قبل أي تغيير. لا يمنح ترخيص الشيفرة حقوق استخدام علامة NEXVARY التجارية.
