-- ============================================================================
-- V8__seed_supervision_and_noc.sql
-- بيانات التشغيل التجريبي للتوجيه والرقابة ومركز العمليات التقني (كلمة المرور: TaizEdu@2026)
-- ============================================================================

-- 1. حساب الموجه التربوي وحساب مهندس التشغيل والأمن السيبراني NOC/SOC
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, d.id, NULL,
       'supervisor.taiz', 'أ. صالح عبدالله المقطري (موجه تربوي)', '775000401',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t
JOIN districts d ON d.tenant_id = t.id AND d.code = 'TZ-01'
WHERE t.code = 'TAIZ-MOE';

INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, NULL, NULL,
       'noc.engineer', 'م. طارق عبدالواسع الجبري (مهندس NOC/SOC)', '775000402',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'district', u.district_id
FROM users u, roles r WHERE u.username = 'supervisor.taiz' AND r.code = 'supervisor';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'governorate', u.tenant_id
FROM users u, roles r WHERE u.username = 'noc.engineer' AND r.code = 'noc_soc_engineer';

INSERT INTO supervisors (user_id, employee_code, specialty)
SELECT id, 'SUP-TZ-044', 'التوجيه التربوي وجودة التعليم الرقمي'
FROM users WHERE username = 'supervisor.taiz';

-- تكليف الموجه بمدرستين في مديرية المظفر (مدرسة الثورة ومجمع السعيد)
INSERT INTO supervisor_assignments (supervisor_id, school_id)
SELECT sup.id, sc.id
FROM supervisors sup
JOIN users u ON u.id = sup.user_id AND u.username = 'supervisor.taiz'
JOIN schools sc ON sc.ministry_code IN ('SCH-TZ01-001', 'SCH-TZ01-002');

-- 2. زيارة توجيهية موثقة بالمحاور العشرة المستقلة (الفصل 12.3)
INSERT INTO inspection_visits (supervisor_id, school_id, visit_type, scheduled_date, axes_scores, recommendations, evidence_notes, follow_up_date, completion_percentage, status)
SELECT sup.id, sc.id, 'virtual', CURRENT_DATE - INTERVAL '2 days',
       '{"study_regularity":94,"teaching_quality":91,"teacher_performance":90,"student_level":88,"tech_infrastructure":85,"stream_quality":92,"school_admin":95,"curriculum_execution":91,"exams_integrity":93,"learning_environment":89}'::jsonb,
       'تعزيز استخدام السبورة الرقمية التفاعلية في حصص العلوم وتفعيل وضع الصوت المنخفض لطلاب القرى المجاورة.',
       'تمت حضور حصتي الرياضيات واللغة العربية إلكترونياً ومراجعة سجلات الحضور الآلي.',
       CURRENT_DATE + INTERVAL '14 days',
       80,
       'completed'
FROM supervisors sup
JOIN users u ON u.id = sup.user_id AND u.username = 'supervisor.taiz'
JOIN schools sc ON sc.ministry_code = 'SCH-TZ01-001';

-- 3. أصول مركز بيانات تعز (عينة من فئات الخوادم الـ 40)
INSERT INTO assets (hostname, server_role, location_datacenter, status, cpu_usage_pct, ram_usage_pct, network_mbps) VALUES
('taiz-app-node-01.edu-taiz.gov.ye', 'خوادم التطبيقات وواجهات API (8 خوادم)', 'مركز بيانات تعز - القاعة A', 'online', 31.40, 48.20, 420.00),
('taiz-pg-primary-01.edu-taiz.gov.ye', 'قواعد البيانات الرئيسية PostgreSQL + Redis (6 خوادم)', 'مركز بيانات تعز - القاعة A', 'online', 27.80, 61.50, 310.00),
('taiz-stream-transcode-01.edu-taiz.gov.ye', 'استقبال البث والترميز التكيفي GPU (12 خادماً)', 'مركز بيانات تعز - القاعة B', 'online', 44.20, 53.00, 1480.00),
('taiz-cdn-origin-01.edu-taiz.gov.ye', 'خوادم المصدر والتوزيع Local CDN (8 خوادم)', 'مركز بيانات تعز - القاعة B', 'online', 29.10, 46.70, 2350.00),
('taiz-soc-backup-01.edu-taiz.gov.ye', 'الأمن السيبراني والمراقبة والنسخ الاحتياطي (6 خوادم)', 'مركز بيانات تعز - القاعة C', 'online', 19.50, 38.90, 185.00)
ON CONFLICT (hostname) DO NOTHING;

-- 4. بلاغات دعم فني وحوادث تشغيلية (P1-P4)
INSERT INTO support_tickets (school_id, opened_by, category, priority, subject_ar, status)
SELECT sc.id, u.id, 'streaming_quality', 'P3',
       'طلب ضبط معدل البت الافتراضي للقاعة الثانية في مدرسة الثورة إلى 480p', 'open'
FROM schools sc, users u
WHERE sc.ministry_code = 'SCH-TZ01-001' AND u.username = 'principal.thawra';

INSERT INTO incidents (severity, service_layer, summary_ar, owner_user_id)
SELECT 'P3', 'CDN Edge Node - Sabir',
       'ارتفاع طفيف في زمن الاستجابة (Latency 68ms) على وصلة الألياف الاحتياطية وتمت موازنة الحمل تلقائياً',
       id
FROM users WHERE username = 'noc.engineer';

-- 5. سجل النسخ الاحتياطي المشفر واختبارات الاستعادة (الفصل 21)
INSERT INTO backup_jobs (target_service, backup_type, completed_at, restore_verified, verified_at) VALUES
('PostgreSQL Primary Cluster (taiz_elearning)', 'full_encrypted', NOW() - INTERVAL '4 hours', TRUE, NOW() - INTERVAL '3 hours'),
('Encrypted Question Bank Vault', 'offsite', NOW() - INTERVAL '6 hours', TRUE, NOW() - INTERVAL '5 hours'),
('Attendance & Audit Logs Archive', 'incremental', NOW() - INTERVAL '1 hour', TRUE, NOW() - INTERVAL '45 minutes');
