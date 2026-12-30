# SAYER STORE

تطبيق Android أصلي لإدارة متجر واحد باللغة العربية، يعتمد Kotlin وJetpack Compose وSupabase Cloud.

## الوحدات الحالية
- تسجيل دخول المالك/المدير والموظفين والعملاء بالبريد الإلكتروني وكلمة المرور، مع التحقق من حالة الملف الوظيفي والدور.
- لوحة رئيسية عربية RTL، مع نظام ألوان Material 3 موحد بدرجات الزمردي والذهبي والأسطح المحايدة.
- إضافة وتعديل المنتجات مع ربط التصنيف وحد تنبيه المخزون، وإضافة وتعديل بيانات التواصل للعملاء، وإضافة وتعديل التصنيفات وتفعيلها أو إيقافها دون حذف السجلات المرتبطة.
- عرض أرصدة المخزون وتسوية الكميات عبر عملية خادمية ذرية.
- نقطة بيع بسلة متعددة الأصناف وربط العميل عند البيع الآجل.
- سجل المبيعات وإنشاء الفاتورة عبر Edge Function ومعاملة PostgreSQL.
- إدارة الموردين واستلام مشتريات متعددة الأصناف وعرض سجل الشراء.
- إدارة الموظفين والأدوار والصلاحيات للمالك والمدير.
- تسجيل المصروفات وترحيل قيد يومية متوازن.
- ترحيل إيرادات المبيعات وتكلفة البضاعة المباعة والمخزون والموردين إلى دفتر الأستاذ.
- تقرير تشغيلي شهري وإعدادات متجر قابلة للتعديل للمالك والمدير، مع تثبيت العملة الأساسية YER والتحقق من الحفظ السحابي.
- Room cache وOutbox وWorkManager كأساس للمزامنة عند توفر الشبكة.

## التقنيات
- Kotlin + Jetpack Compose + Material 3.
- Supabase Auth + PostgreSQL + RLS + Edge Functions.
- Room + WorkManager.
- العربية RTL، العملة الأساسية YER.
- minSdk 26، compileSdk 36، Java 17.

## تنزيل APK
1. افتح تبويب Actions في هذا المستودع.
2. افتح أحدث تشغيل باسم Android CI بعد التأكد من أن النتيجة Success.
3. من Artifacts نزّل `sayer-store-debug-apk`.
4. فك ضغط ZIP وثبّت `app-debug.apk` على Android.
5. اسمح بالتثبيت من مصدر التنزيل عند طلب Android ذلك.

يمكن تثبيت APK مباشرة عبر مثبت حزم Android؛ لا يحتاج فتح مشروع Gradle داخل Code on the Go.

## تسجيل الدخول
استخدم بريد الموظف وكلمة المرور الموجودين في Supabase Auth. يجب أن يكون الموظف نشطاً وله دور معتمد. لا يوجد تسجيل ذاتي مفتوح.

## أمان العمليات
- لا توجد مفاتيح service_role داخل Android.
- بوابة المالك في المتجر المهيأ مخصصة لتسجيل دخول الحساب الموجود؛ لا تعرض إنشاء مالك جديد بعد تهيئة المتجر.
- تسجيل العميل ينشئ ملفاً بحالة pending، وبعد تأكيد البريد وتسجيل الدخول يُكمل الربط عبر `register_customer_account` التي تتحقق من `auth.uid()` وتمنع ترقية حساب موظف إلى عميل.
- استعلامات قائمة العملاء ولوحة المؤشرات تطلب الأعمدة اللازمة فقط، ولا تسحب الأرصدة الافتتاحية لمجرد عرض بيانات الاتصال.
- كتالوج الموظفين لا يرسل سعر التكلفة إلى حساب البائع؛ تُخفى الحقول المالية من الاستجابة نفسها وليس من الواجهة فقط.
- تظهر روابط العملاء وسجل المبيعات بحسب أدوار RLS؛ الحساب لا يرى زر إنشاء فاتورة ما لم يكن دوره مخولاً.
- عمليات البيع والشراء والمخزون والمصروفات تمر عبر Edge Function تتحقق من جلسة المستخدم ودوره.
- RPCs تنفذ العمليات الحساسة داخل معاملات PostgreSQL، مع مفاتيح idempotency لمنع تكرار الطلب.
- لا يستطيع authenticated تنفيذ RPCs المالية مباشرة؛ التنفيذ محصور في service_role.
- سجل التدقيق يسجل العمليات الحساسة.

## ما لا يزال غير مكتمل
- لم تكتمل بعد تغطية Offline-first لجميع الشاشات؛ Room/Outbox/WorkManager أساس أولي، وليس وضعاً كاملاً للعمل دون اتصال.
- لا تزال واجهات المرتجعات والشحن والتسويات المتقدمة للموردين والعملاء بحاجة إلى الإكمال.
- بعض المخرجات المحاسبية تحتاج مراجعة واعتماداً، خصوصاً ضريبة المبيعات والمرتجعات والتقارير النظامية.
- الضرائب غير مفعلة في واجهة البيع والشراء؛ RPCs ترفض قيمة ضريبية غير صفرية حتى إعداد حسابات الضرائب.
- لا تزال إعدادات العملة الثابتة YER غير قابلة للتغيير من الواجهة، كما لا تزال بعض إعدادات النظام المتقدمة بحاجة إلى شاشة مستقلة.
- لم يتم إجراء اختبار قبول على هاتف فعلي أو اختبار أجهزة متعددة متزامنة.
- النسخة المنتجة من CI هي Debug APK وليست إصداراً إنتاجياً موقعاً بمفتاح نشر.
- لا تعتبر نتيجة تجميع APK شهادة اكتمال وظيفي أو محاسبي أو قانوني.

## قاعدة العمل
لا تسجل العملية على أنها مكتملة قبل نجاح الخادم. أثناء بقاء نموذج العملية مفتوحاً، يعاد استخدام مفتاح idempotency عند إعادة إرسال نفس البيانات بعد رد غير مؤكد؛ تغيير محتوى العملية يولد مفتاحاً جديداً. لا تُعِد إرسال عملية مالية عمياء بعد إغلاق التطبيق أو فقدان حالة النموذج.

## SAYER STORE access modes

The Android app uses the configured Supabase Cloud project automatically; end users do not enter a server URL. The entry screen separates owner/manager, staff, and customer authentication, and provides read-only guest catalog browsing. Since this store already has an active owner, the owner portal is sign-in only; first-owner bootstrap is not offered through the normal sign-up UI. Customer registration uses Supabase Auth and, after email confirmation when required, completes the customer-linked profile through the restricted `register_customer_account` function. Staff accounts remain invitation-controlled by store management.

The customer and guest catalog reads the restricted `public_catalog` view, which exposes only customer-facing product fields and uses invoker permissions plus row-level security. Never place a Supabase service-role key in the Android application.
