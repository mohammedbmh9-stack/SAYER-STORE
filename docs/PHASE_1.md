# المرحلة الأولى — الأساس الهندسي ونظام التصميم

## نطاق المرحلة

تثبيت أساس Android الأصلي القابل للتوسع على فرع local-network-rebuild دون تنفيذ وظائف أعمال المرحلة الثانية أو تغيير قاعدة البيانات أو بيانات المشروع السحابي القديم.

## ما كان موجوداً قبل هذه المراجعة

- مشروع Android أصلي باستخدام Kotlin وJetpack Compose وMaterial 3.
- خادم Ktor مستقل وقاعدة PostgreSQL محلية عبر Docker Compose.
- شاشة اتصال بالخادم المحلي وإعداد المالك والهوية الأولية.
- دعم RTL وثيم أزرق/كحلي/برتقالي أولي.
- Room cache وWorkManager كبداية.
- نجاح CI سابق لتجميع Android وخادم Ktor على رأس الفرع الأساسي.

## ما أضيف في هذا التحديث

- BrandPalette: قيمة موحدة للألوان الثلاثة مع تحليل HEX صارم وتحويل آمن إلى HEX.
- SayerTheme: دعم Light / Dark / System ومخططات Material 3 مشتقة من ألوان المتجر مع اختيار لون النص المتباين.
- SayerTypography وSayerShapes: توحيد الطباعة والأشكال.
- SayerComponents: بطاقات Premium، عناوين أقسام وأزرار أساسية قابلة لإعادة الاستخدام.
- OperationState: عقد موحد لحالات Idle / Loading / Success / Failure في طبقة العرض.
- إضافة Navigation Compose إلى Version Catalog وتجهيز اعتماديتها.
- إضافة اختبارات وحدات لتحليل ألوان HEX والقيم الافتراضية.
- توثيق حدود Clean Architecture واتجاه الاعتماديات في ARCHITECTURE_BASELINE.md.

## ما لم يُدّعَ اكتماله

- لم يتم بعد نقل كل شاشة قديمة إلى ViewModel وRepository؛ سيحدث ذلك مع تنفيذ كل ميزة لتجنب إعادة كتابة منطق الأعمال الحالي دفعة واحدة.
- لم يتم تضمين خط Cairo أو IBM Plex Sans Arabic؛ يستخدم النظام خط Android مع fallback عربي إلى حين إضافة ملف خط مرخّص واختباره.
- لم يتم بعد تطبيق ألوان المتجر المحفوظة تلقائياً على كل جلسة تشغيل؛ تم توفير عقد Theme/Palette اللازم، ويكتمل ربطه ببيانات الهوية في مرحلة إعداد المتجر.
- لا يوجد اختبار على جهاز Android فعلي ضمن هذه المرحلة.
- لا يوجد Gradle Wrapper checked-in حالياً؛ يلزم استكماله والتحقق من Code On The Go قبل اعتماد قابلية البناء محلياً.

## معايير التحقق

- Gradle project configuration.
- Android debug APK compilation.
- Ktor backend compilation remains unchanged.
- Unit tests for HEX parsing and default palette.
- No changes to PostgreSQL migrations or cloud data.
