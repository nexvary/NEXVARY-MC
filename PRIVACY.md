# Privacy · الخصوصية

NEXVARY MC processes files on your Android device. It has no Internet permission, advertising, telemetry, trackers, subscription service or account. The app stores your language preference locally. Android backup is disabled for the app.

- **Input.** The system picker or sharing app grants access to the selected files. The app reads temporary snapshots in private cache. It does not edit the originals. A third-party cloud provider may download the selected file under its own policy.
- **Review.** The app reports supported field categories without showing the underlying metadata values. File names and the content you open may still identify someone. Take care when capturing or sharing your screen.
- **Output.** Verified copies are cached. Save any you need before leaving results. Saved files are separate from the private cache. Other apps may see them according to Android permissions. Choosing a share target grants it temporary read access to the copy. A recipient can keep or upload its own copy.
- **Deletion.** After recipients finish reading, use **Delete temporary copies**. Android may also reclaim cache space. Deleting cached files does not delete originals, exported copies or copies held by other apps. Cache deletion is not guaranteed secure erasure.
- **Limits.** Cleaning supported metadata does not hide faces, watermarks, text, information encoded in pixels, or everything inside embedded document resources. Review sensitive content before distributing it. Opening a company link or email client uses another app and its privacy policy.

## كيف يتعامل التطبيق مع ملفاتك؟

يعالج التطبيق الملفات على جهاز أندرويد دون إذن إنترنت أو إعلانات أو تتبّع أو حسابات أو اشتراكات. يحفظ تفضيل اللغة محليًا ويعطّل النسخ الاحتياطي لبيانات التطبيق.

- **الاختيار.** يمنح منتقي الملفات أو التطبيق المرسِل إذن قراءة الملفات المحددة. يستخدم التطبيق نسخًا مؤقتة خاصة به ويترك الأصل كما هو. قد يحتاج مزوّد الملفات السحابي إلى تنزيل الملف وفق سياسته.
- **المراجعة.** تظهر فئات البيانات المدعومة دون قيمها. قد تكشف أسماء الملفات والمحتوى هوية أصحابها، فانتبه عند التقاط شاشة أو مشاركتها.
- **الحفظ والمشاركة.** احفظ النسخ المطلوبة قبل مغادرة النتائج. قد تتمكن تطبيقات أخرى من قراءة الملفات المحفوظة وفق أذونات أندرويد. يحصل التطبيق الذي تختاره للمشاركة على إذن قراءة مؤقت للنسخة، ويمكنه حفظها أو رفعها خارج الجهاز.
- **الحذف.** استخدم **حذف النسخ المؤقتة** بعد انتهاء المستلم من القراءة. قد يمسح النظام الذاكرة المؤقتة أيضًا. لا يؤثر هذا في الأصول أو الملفات المحفوظة أو ما حصل عليه المستلم، ولا يضمن محو البيانات نهائيًا من وسيط التخزين.
- **القيود.** تبقى الوجوه والعلامات المائية والنصوص والبيانات المخفية في البكسلات وبعض الموارد المضمّنة. راجع المحتوى الحساس قبل نشره. تُفتح روابط الشركة والبريد في تطبيقات خارجية تسري عليها سياساتها الخاصة.

## Working copies in 1.5.0 · النسخ المؤقتة في 1.5.0

The development build checks that the selected file still matches the reviewed bytes before cleaning. It writes temporary inputs and intermediate results outside the [sharing directory](app/src/main/res/xml/paths.xml). After a successful check, it moves the copy into that directory under a generated name. If a process stops unexpectedly, the next process checks for leftover intermediate files. Private cache is temporary, so use **Save copy** for files you need to keep.

تتحقق نسخة التطوير من تطابق الملف المحدد مع النسخة التي راجعتها قبل التنظيف. تحفظ المدخلات والنتائج الوسيطة خارج مجلد المشاركة، ثم تنقل إليه النسخة بعد اجتياز الفحص باسم مولّد. يفحص التطبيق بقايا الملفات الوسيطة عند بدء عملية جديدة بعد توقف مفاجئ. استخدم **حفظ نسخة** للاحتفاظ بالملفات المطلوبة خارج التخزين المؤقت.

On the first sweep of a new process, managed copies become eligible for expiry at seven days from the last file timestamp. Saving or sharing refreshes that timestamp. Active in-process save leases and open external provider readers are skipped by cleanup. Android itself may evict cache data, especially after process death. A URI grant is not a permanent storage guarantee. Wait for recipients to finish before confirming a manual clear.

## PDF cleaning in the 1.5.1 candidate

Standard removes supported document properties. Embedded images can retain location and camera data. Deep mode also checks supported embedded JPEGs and strips targeted metadata. If a resource cannot be verified, no deep copy is exported. Choosing Standard is a separate decision. Neither mode redacts visible content or scans for information hidden in pixels. The app can remember a PDF mode locally if you explicitly choose to do so.

يزيل الوضع القياسي خصائص المستند المدعومة. قد تحتفظ الصور المضمّنة بالموقع وبيانات الكاميرا. يفحص الوضع العميق أيضًا صور JPEG المضمّنة المدعومة ويزيل البيانات الوصفية المستهدفة. إذا تعذّر التحقق من مورد فلن تُصدّر نسخة عميقة. يتطلب استخدام الوضع القياسي اختيارًا منفصلًا. لا يحجب أي من الوضعين المحتوى المرئي ولا يفحص المعلومات المخفية داخل البكسلات. يمكن حفظ اختيار الوضع محليًا بطلب صريح منك.

## Interrupted tasks in 1.6.0

When Android saves the task for later, the activity can include temporary content URIs for pending items. A provider URI may contain a name. No permanent permission is requested. The app writes only completed slot numbers under a random identifier in private cache. Old markers are eligible for cleanup after one day. A missing marker may offer a completed item for review again. Restoring a task never starts cleaning, reuses conversion consent or writes an output. Review the selected files again. Access may have expired.

عندما يحفظ أندرويد حالة المهمة يمكن أن تتضمن مراجع مؤقتة للملفات المعلقة. قد يحتوي مرجع المزوّد على اسم. لا يطلب التطبيق إذنًا دائمًا. يسجّل في الذاكرة المؤقتة الخاصة أرقام المهام المنجزة فقط تحت معرّف عشوائي، ويمكن حذف السجل بعد يوم. إذا فُقد السجل فقد يُعرض ملف مكتمل للمراجعة مجددًا. لا يبدأ التنظيف أو التحويل أو الحفظ تلقائيًا عند الاستعادة. راجع التحديد مجددًا، فقد تنتهي صلاحية الإذن.
