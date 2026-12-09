# تحديث 45 — إدارة حالات الطوارئ التعليمية

## النطاق
وحدة العمليات الطارئة داخل مركز القيادة، دون تغيير هوية المنصة أو الرابط الرسمي.
مدير المديرية ينشئ المسودة ويقرأ الحالات التابعة لمديريته؛ إدارة المحافظة وإدارة التعليم الإلكتروني تعتمدان وتغلقان أو تلغيان المسودات ضمن المحافظة. لا يتيح هذا الإصدار للطالب أو ولي الأمر أو المعلم أو مدير المدرسة أو الموجه أو لجنة الاختبارات أو الدعم الفني الوصول لسجل الطوارئ.
تحتفظ الحالة بالمدرسة والسبب والخطورة ونمط التعلم وخطة الاستجابة والوقت وحالة الاعتماد والإغلاق. يمنع الفهرس الفريد وجود حالتين مفتوحتين للمدرسة؛ يمنع رقم الإصدار اعتماد قرار على نسخة قديمة؛ جميع عمليات الكتابة تسجل في سجل التدقيق. مدة الحالة المسجلة ليست مقياس استعادة آليًا للخدمة.

## الحدود
اعتماد الحالة لا يغيّر جدول المدرسة أو الحضور أو نتائج الاختبارات ولا يرسل إشعارات تلقائيًا؛ هذه تكاملات لاحقة. لا تحذف السجلات المغلقة. تعرض الشاشة أحدث 200 حالة مع أولوية للحالات المفتوحة؛ العدادات تشمل النطاق كاملًا.
لا تُسجل تفاصيل الطفل أو معلومات أمنية حساسة في خطة الاستجابة. البيانات إدارية وتخضع لصلاحيات الخادم.
TiDB schema is a transfer candidate only; the current controller uses PostgreSQL-specific SQL.

## بوابة النشر
تحديث V26 يضيف جدولًا جديدًا. لا يُنشر على الإنتاج قبل نجاح CI، وفحص أدوار المستخدمين، والنسخ الاحتياطي والاستعادة، واختبار نقل البيانات.
The cutover probe accepts only V25 (64 tables) or V26 (65 tables including emergency_response_cases). Both catalogs are covered by the PostgreSQL 17 integration fixture. Preserve the independent V25 rehearsal while the production account remains NOLOGIN. Before deploying V26, coordinate the private Supabase schema migration and the application role's narrowly scoped access in a reviewed release; do not mark Flyway history manually or bypass RLS to force parity. After Flyway V26 succeeds in the private target schema, apply database/supabase/stage-emergency-v26-runtime.sql as a separately controlled release. It grants SELECT/INSERT/UPDATE to the existing private server core role, without DELETE, TRUNCATE or API-facing grants. Tenant/district isolation remains enforced by the controller, not by per-user RLS in this compatibility role. Run the full parity gate including the new table, permissions, record fingerprints and migration checksums; fence source writes before moving production traffic.
No live data write or deployment configuration change is part of this pull request.
