-- ============================================================================
-- V2__seed_taiz_governance.sql
-- البيانات التأسيسية والتشغيلية للمرحلة الأولى (محافظة تعز - مديرية المظفر التجريبية)
-- ============================================================================

INSERT INTO grades (tenant_id, code, name_ar, stage, sort_order)
SELECT t.id, g.code, g.name_ar, g.stage, g.sort_order
FROM tenants t
CROSS JOIN (VALUES
    ('G01', 'الصف الأول الأساسي', 'basic', 1),
    ('G02', 'الصف الثاني الأساسي', 'basic', 2),
    ('G03', 'الصف الثالث الأساسي', 'basic', 3),
    ('G04', 'الصف الرابع الأساسي', 'basic', 4),
    ('G05', 'الصف الخامس الأساسي', 'basic', 5),
    ('G06', 'الصف السادس الأساسي', 'basic', 6),
    ('G07', 'الصف السابع الأساسي', 'basic', 7),
    ('G08', 'الصف الثامن الأساسي', 'basic', 8),
    ('G09', 'الصف التاسع الأساسي', 'basic', 9),
    ('G10', 'الصف الأول الثانوي', 'secondary', 10),
    ('G11', 'الصف الثاني الثانوي', 'secondary', 11),
    ('G12', 'الصف الثالث الثانوي', 'secondary', 12)
) AS g(code, name_ar, stage, sort_order)
WHERE t.code = 'TAIZ-MOE';

INSERT INTO academic_years (tenant_id, code, name_ar, start_date, end_date, is_current)
SELECT id, '2026-2027', 'العام الدراسي 2026 - 2027م', '2026-09-01', '2027-06-15', TRUE
FROM tenants WHERE code = 'TAIZ-MOE';

INSERT INTO schools (tenant_id, district_id, ministry_code, name_ar, school_type, education_stage, status)
SELECT t.id, d.id, s.ministry_code, s.name_ar, s.school_type, s.education_stage, 'active'
FROM tenants t
JOIN districts d ON d.tenant_id = t.id
JOIN (VALUES
    ('TZ-01', 'SCH-TZ01-001', 'مدرسة الثورة الأساسية الثانوية', 'public', 'combined'),
    ('TZ-01', 'SCH-TZ01-002', 'مجمع السعيد التربوي للبنات', 'public', 'combined'),
    ('TZ-01', 'SCH-TZ01-003', 'مدرسة الشهيد الحكيمي الأساسية', 'public', 'basic'),
    ('TZ-02', 'SCH-TZ02-001', 'مدرسة الشعب الثانوية النموذجية', 'model', 'secondary'),
    ('TZ-03', 'SCH-TZ03-001', 'مدرسة 26 سبتمبر الأساسية الثانوية', 'public', 'combined')
) AS s(dist_code, ministry_code, name_ar, school_type, education_stage)
ON d.code = s.dist_code
WHERE t.code = 'TAIZ-MOE';

-- كلمة المرور الافتراضية للتطوير: TaizEdu@2026
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT
    t.id, NULL, NULL,
    'admin.taiz',
    'الإدارة العامة لمكتب التربية والتعليم - تعز',
    '770000001',
    '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO',
    TRUE,
    'active'
FROM tenants t WHERE t.code = 'TAIZ-MOE';

INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT
    t.id, d.id, NULL,
    'dir.mudhaffar',
    'مدير مكتب التربية - مديرية المظفر',
    '770000002',
    '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO',
    FALSE,
    'active'
FROM tenants t
JOIN districts d ON d.tenant_id = t.id AND d.code = 'TZ-01'
WHERE t.code = 'TAIZ-MOE';

INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT
    t.id, d.id, sc.id,
    'principal.thawra',
    'مدير مدرسة الثورة الأساسية الثانوية',
    '770000003',
    '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO',
    FALSE,
    'active'
FROM tenants t
JOIN districts d ON d.tenant_id = t.id AND d.code = 'TZ-01'
JOIN schools sc ON sc.ministry_code = 'SCH-TZ01-001'
WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'governorate', u.tenant_id
FROM users u, roles r WHERE u.username = 'admin.taiz' AND r.code = 'governorate_admin';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'district', u.district_id
FROM users u, roles r WHERE u.username = 'dir.mudhaffar' AND r.code = 'district_director';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'school', u.school_id
FROM users u, roles r WHERE u.username = 'principal.thawra' AND r.code = 'school_principal';

INSERT INTO enrollment_requests (tenant_id, district_id, school_id, full_name_ar, phone, requested_grade_code, guardian_name_ar, guardian_phone, relationship_type)
SELECT t.id, d.id, sc.id, req.full_name_ar, req.phone, req.grade_code, req.g_name, req.g_phone, 'father'
FROM tenants t
JOIN districts d ON d.tenant_id = t.id AND d.code = 'TZ-01'
JOIN schools sc ON sc.ministry_code = 'SCH-TZ01-001'
CROSS JOIN (VALUES
    ('يوسف عبدالله قائد الحميدي', '771234567', 'G09', 'عبدالله قائد الحميدي', '771234560'),
    ('مريم طارق محمد السامعي', '735987654', 'G10', 'طارق محمد السامعي', '735987650'),
    ('عمر خالد علي الشرعبي', '777112233', 'G08', 'خالد علي الشرعبي', '777112230')
) AS req(full_name_ar, phone, grade_code, g_name, g_phone)
WHERE t.code = 'TAIZ-MOE';
