# المرحلة الثالثة — إدارة الموظفين والصلاحيات

## ما نُفذ

### Supabase Cloud
- نشر Edge Function باسم `employee-admin`، والتحقق من JWT مفعّل.
- الوظيفة تتحقق من جلسة المستخدم ومن ملفه الوظيفي النشط قبل أي إجراء إداري.
- دعوة موظف عبر البريد الإلكتروني باستخدام Auth Admin API من بيئة خادمية موثوقة.
- إنشاء سجل الموظف وربطه بملف `profiles`.
- تحديث بيانات الموظف وتعيين الدور.
- تفعيل الموظف أو إيقافه مع تحديث `profiles.is_active` و`employees.is_active`.
- منع المدير من منح دور المالك أو المدير أو إدارة حساباتهما.
- حجز دور المالك لإجراء التأسيس الأول؛ لا يمكن تعيينه من خلال دعوات الموظفين أو تغيير الأدوار.
- منع إيقاف حساب المالك النشط الأخير، ومنع المستخدم من إيقاف حسابه الحالي.
- إضافة سجل تدقيق للإجراءات الإدارية.
- إضافة دالة PostgreSQL ذرية لاستبدال صلاحيات الدور، متاحة لـ `service_role` فقط، مع حماية دور المالك.

### Version control and deployment
- تمت مطابقة مصدر الوظيفة في GitHub مع النسخة المنشورة؛ الإصدار 5 نشط و`verify_jwt = true`.
- حفظ مصدر Edge Function في `supabase/functions/employee-admin/index.ts` داخل GitHub.
- حفظ إعداد `verify_jwt = true` في `supabase/config.toml`.
- النسخة المنشورة حالياً من Edge Function هي الإصدار 5.

### Android
- إضافة شاشة عربية لإدارة الموظفين.
- إضافة نماذج دعوة الموظف وتحديد الدور.
- عرض الموظفين وحالاتهم.
- أزرار تغيير الدور وتفعيل/إيقاف الموظف.
- عرض كتالوج الصلاحيات وتحرير صلاحيات الأدوار غير المحمية.
- إضافة Supabase PostgREST وFunctions plugins إلى عميل Kotlin.
- إبقاء مفاتيح الإدارة السرية خارج تطبيق Android؛ التطبيق يستخدم publishable key فقط.

## ضوابط الأدوار
- المالك: يستطيع إدارة الموظفين وصلاحيات الأدوار.
- المدير: يستطيع إدارة الموظفين العاديين، ولا يستطيع تعيين/إدارة المالك أو المدير.
- لا يمكن تحرير صلاحيات دور المالك من شاشة الإدارة.
- أدوار الموظفين المتاحة: salesperson وwarehouse_keeper وaccountant وmanager. تعيين manager محصور بالمالك.
- الدور pending لا يمنح صلاحيات تشغيلية.

## Security hardening follow-up
- Tightened control-table privileges: `anon` has no access to profiles, employees, permissions, role_permissions or audit_logs. Authenticated clients can read only through RLS; profile self-service updates are limited to `full_name` and `phone`. Employees, role assignments, permissions and audit records are read-only to Android clients; mutations use the authenticated Edge Function.
- Verified database grants: anon has no access to profiles; authenticated cannot update `role_code` or `is_active`, but can update `full_name` and `phone`. Other employee administration tables are read-only from the app.
- Corrected the Android permissions editor so permission checkboxes actually update the selected permission list and are editable only by the owner.
- Fixed Kotlin string interpolation in the employee list and retained the SDK's `currentUserOrNull()` session lookup.

## Migrations
- `20261230160849_harden_profile_column_permissions`
- `20261230160939_restrict_employee_admin_table_privileges`
- `20261230160148_phase_3_secure_role_permission_management`
- ينشئ `public.replace_role_permissions(text,text[])` كدالة SECURITY INVOKER.
- التنفيذ محصور في `service_role`، ولا يمكن استدعاؤها مباشرة من anon أو authenticated.

## فحص قاعدة البيانات
- بعد تشديد الصلاحيات، اكتملت فحوص Supabase الأمنية والأداء والصحة دون تحذيرات من نوع warning في آخر فحص.
- تحقق استعلام الصلاحيات من أن `anon` لا يملك صلاحيات على جداول الإدارة الخمسة، وأن `authenticated` لا يستطيع تعديل حالة الحساب أو الدور أو الكتابة في سجلات الموظفين.

## فحص البناء الآلي
- أُضيف GitHub Actions workflow في `.github/workflows/android-ci.yml` لتشغيل `:app:assembleDebug` ورفع APK كـ artifact عند نجاح البناء.
- أُطلقت عدة تشغيلات CI، وآخر تشغيل كان رقم 12 وما زال `queued` عند آخر تحقق؛ لا يوجد نجاح بناء مؤكد ولا APK جاهز للتنزيل.

## ما لم يتم إثباته بعد
- لم يُختبر إرسال دعوة حقيقية؛ يعتمد نجاح البريد على إعداد SMTP وقوالب الدعوات وروابط إعادة التوجيه في Supabase Auth.
- لم يُختبر التنفيذ بحساب مالك ومدير وموظف حقيقيين.
- لم يتم تشغيل Gradle Sync أو بناء APK أو اختباره على جهاز Android. أحدث تشغيلات GitHub Actions بقيت في حالة `queued` ولم يحصل أي Runner على المهمة بعد.
- لم يتم اختبار التزامن أو اختبار الإيقاف مع جلسة مفتوحة على جهاز آخر.
- لا تزال شاشة إدارة الموظفين بحاجة إلى اختبار UX وصلاحيات على حسابات حقيقية قبل الإنتاج.
- لم تُنشأ بعد شاشة إعداد حساب المالك الأول.
- فحص Supabase أظهر ملاحظة معلوماتية موجودة مسبقاً: جدول `expenses` لديه RLS مفعّل دون سياسات. يجب مراجعة هذا قبل بناء شاشة المصروفات؛ لا يعني ذلك أن بقية فحوص المشروع فشلت.

## الحالة
تم نشر الأساس الخلفي وإضافة واجهة Android إلى GitHub. هذه مرحلة تنفيذ أولية وليست اعتماداً إنتاجياً نهائياً قبل اختبارات الحسابات الفعلية والبناء وإعداد البريد.
