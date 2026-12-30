# SAYER STORE

نظام تجارة وإدارة ومخازن ومحاسبة لمتجر واحد، بتطبيق Android Native باستخدام Kotlin وJetpack Compose.

## المرحلة الحالية
المرحلة الأولى: تأسيس الهيكل الأساسي فقط. لا توجد حتى الآن وحدات مبيعات أو مخزون تشغيلية، ولا اتصال فعلي بـ Supabase، ولا migrations أو جداول قاعدة بيانات.

## التقنية
- Kotlin + Jetpack Compose + Material 3
- Clean Architecture + MVVM
- Room للتخزين المحلي (تهيئة أولية)
- WorkManager للمزامنة المستقبلية (لم تُنفذ بعد)
- Supabase Cloud للمرحلة اللاحقة
- العملة الأساسية: YER
- اللغة الأساسية: العربية مع RTL

## فتح المشروع
افتح المجلد في Android Studio باستخدام JDK 17 وAndroid SDK حديث. يمكن لـ Android Studio إنشاء ملفات Gradle Wrapper عند استيراد المشروع إذا لم تكن متوفرة.

## حدود هذه المرحلة
- لا يتم تعديل مشروع Supabase.
- لا يتم استيراد أو نسخ بيانات التطبيق القديم.
- المشروع القديم Expo/React Native مرجع منفصل فقط.
- لم يتم اعتماد APK قبل تنفيذ بناء واختبارات Android فعلية.

## Backend status
Supabase Cloud foundation is documented in [docs/PHASE_2.md](docs/PHASE_2.md). Database migrations are tracked under [supabase/migrations](supabase/migrations). The schema is foundational; authentication onboarding, Storage bucket setup, transactional RPCs, and Android integration remain pending.
