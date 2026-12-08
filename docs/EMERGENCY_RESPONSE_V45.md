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
The approved v25 Supabase cutover probe intentionally requires 64 tables. Preserve that independent rehearsal while the production account remains NOLOGIN. Before deploying V26, coordinate the private Supabase schema migration and the application role's narrowly scoped access in a reviewed release; do not mark Flyway history manually or bypass RLS to force parity. Once both schemas are migrated, revise the full-parity gate to include the extra table and validated permissions, compare record fingerprints and migration checksums again, and fence source writes before moving production traffic.
No live data write or deployment configuration change is part of this pull request.
