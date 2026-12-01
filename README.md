# منصة التعليم الإلكتروني بمحافظة تعز — الإصدار النهائي الكامل (V1.0 Production & GitHub Ready)
**الجهة المالكة:** مكتب التربية والتعليم بمحافظة تعز – الجمهورية اليمنية  
**المرجع الهندسي:** وثيقة التصميم الهندسي والتشغيلي التأسيسية `SDD V2.0`

---

## مكونات المنظومة الكاملة
1. **قاعدة البيانات والعزل (`database/migrations/V1..V8`)**: مخطط `PostgreSQL 16` الكامل (16 نطاقاً)، سياسات `Row-Level Security`، المديريات الـ 23، وكلمات مرور اختبارية مشفرة وموثقة بـ `BCrypt` (`TaizEdu@2026`).
2. **الخلفية البرمجية (`backend/` — Java 21 / Spring Boot 3.3)**: المصادقة الموحدة `JWT + MFA`، العزل المؤسسي `TenantRlsAspect`، المدرسة الافتراضية والشُعب والجدول والحضور، الاختبارات المؤمّنة واستعادة الجلسات `Heartbeat`، ولي الأمر، التوجيه بالمحاور العشرة، مركز العمليات `NOC/SOC`، سجل التدقيق الأمني، ونقاط `Actuator / Prometheus`.
3. **الواجهة الأمامية (`frontend/` — Next.js 14 / TypeScript / RTL)**: جميع البوابات العشر بالهوية الوزارية المعتمدة والشعار الرسمي الأصلي، مع لوحة إضافة المدارس وسجل التدقيق وعرض الحساب النشط.
4. **تطبيق الهاتف (`mobile-flutter/`)**: نواة Android & iOS بوضع الإنترنت الضعيف (`48 kbps`) مفعّلاً افتراضياً.
5. **البنية التشغيلية والمراقبة (`Docker + SSL + MediaMTX + Prometheus + Grafana`)**:
   - التشغيل الأساسي: `docker compose up -d --build`
   - التشغيل مع `HTTPS / SSL`: `docker compose -f docker-compose.yml -f docker-compose.ssl.yml up -d --build`
   - إضافة المراقبة (`Prometheus :9090` + `Grafana :3001`): `docker compose -f docker-compose.yml -f docker-compose.monitoring.yml up -d`
6. **الأتمتة والاختبارات والـ CI/CD**:
   - سير عمل تلقائي على GitHub: `.github/workflows/ci-cd.yml`
   - مشغّل مباشر لـ Windows بدون Docker: `scripts/start-windows-native.ps1`
   - النسخ الاحتياطي والتحقق من الاستعادة: `scripts/backup-postgres.sh` و `scripts/verify-restore.sh`
   - اختبارات الحمل (`k6` و Python): `loadtest/`
   - سيناريو العرض التنفيذي ومعاينة فورية بدون خادم: `docs/EXECUTIVE_LAUNCH_CHECKLIST.md` و `docs/interactive-preview/taiz-elearning-platform.html`
