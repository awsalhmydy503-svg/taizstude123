-- ============================================================================
-- V6__seed_exams_and_guardians.sql
-- بيانات التشغيل التجريبي للاختبارات المؤمّنة وبوابة ولي الأمر (كلمة المرور: TaizEdu@2026)
-- ============================================================================

-- 1. حساب لجنة الاختبارات المركزية وحساب ولي الأمر
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, NULL, NULL,
       'exam.committee', 'لجنة الاختبارات والتقويم المركزي - تعز', '774000301',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t WHERE t.code = 'TAIZ-MOE';

INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, NULL, NULL,
       'guardian.ali', 'محمد علي قاسم الحميدي (ولي أمر)', '774000302',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'governorate', u.tenant_id
FROM users u, roles r WHERE u.username = 'exam.committee' AND r.code = 'exam_committee';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'self', u.id
FROM users u, roles r WHERE u.username = 'guardian.ali' AND r.code = 'guardian';

INSERT INTO guardians (user_id, national_id, verified_identity)
SELECT id, '010100998877', TRUE FROM users WHERE username = 'guardian.ali';

-- 2. إضافة الطالبة سارة محمد علي في مجمع السعيد التربوي للبنات وربطها مع أخيها أحمد بولي الأمر
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, sc.district_id, sc.id, 'student.sara', 'سارة محمد علي', '773000205',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t
JOIN schools sc ON sc.tenant_id = t.id AND sc.ministry_code = 'SCH-TZ01-002'
WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'self', u.id
FROM users u, roles r WHERE u.username = 'student.sara' AND r.code = 'student';

INSERT INTO students (user_id, school_id, student_number, gender, enrollment_status)
SELECT u.id, u.school_id, 'STU-TZ01-9005', 'female', 'active'
FROM users u WHERE u.username = 'student.sara';

INSERT INTO class_sections (school_id, academic_year_id, grade_id, section_name)
SELECT sc.id, ay.id, g.id, 'شعبة (أ)'
FROM schools sc
JOIN tenants t ON sc.tenant_id = t.id AND t.code = 'TAIZ-MOE'
JOIN academic_years ay ON ay.tenant_id = t.id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = t.id AND g.code = 'G07'
WHERE sc.ministry_code = 'SCH-TZ01-002';

INSERT INTO enrollments (student_id, school_id, academic_year_id, grade_id, class_section_id, status, approved_at)
SELECT st.id, st.school_id, ay.id, g.id, cs.id, 'approved', NOW()
FROM students st
JOIN schools sc ON sc.id = st.school_id AND sc.ministry_code = 'SCH-TZ01-002'
JOIN academic_years ay ON ay.tenant_id = sc.tenant_id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = sc.tenant_id AND g.code = 'G07'
JOIN class_sections cs ON cs.school_id = st.school_id AND cs.grade_id = g.id;

-- توثيق ربط ولي الأمر (محمد علي قاسم) بابنيه (أحمد محمد علي + سارة محمد علي)
INSERT INTO guardian_student_links (guardian_id, student_id, school_id, relationship_type, verification_status, verified_at)
SELECT gd.id, st.id, st.school_id, 'father', 'verified', NOW()
FROM guardians gd
JOIN users gu ON gu.id = gd.user_id AND gu.username = 'guardian.ali'
JOIN students st ON st.student_number IN ('STU-TZ01-9001', 'STU-TZ01-9005');

-- 3. إنشاء اختبار مركزي معتمد للصف التاسع (مع تطبيق فصل الواجبات: المنشئ != المعتمد)
INSERT INTO exams (tenant_id, school_id, subject_id, academic_year_id, exam_scope, title_ar, duration_minutes, total_marks, status, created_by, approved_by, published_at)
SELECT t.id, NULL, sub.id, ay.id, 'central',
       'الاختبار التجريبي المركزي الموحد — الرياضيات (الصف التاسع)',
       45, 30.00, 'active',
       creator.id, approver.id, NOW()
FROM tenants t
JOIN subjects sub ON sub.tenant_id = t.id AND sub.code = 'SUB-G09-MATH'
JOIN academic_years ay ON ay.tenant_id = t.id AND ay.code = '2026-2027'
JOIN users creator ON creator.username = 'teacher.sabri'
JOIN users approver ON approver.username = 'exam.committee'
WHERE t.code = 'TAIZ-MOE';

-- إضافة 3 أسئلة معتمدة للاختبار المركزي
WITH new_q1 AS (
    INSERT INTO questions (subject_id, question_type, difficulty_level, created_by)
    SELECT sub.id, 'mcq', 2, u.id
    FROM subjects sub, users u WHERE sub.code = 'SUB-G09-MATH' AND u.username = 'teacher.sabri'
    RETURNING id
)
INSERT INTO question_versions (question_id, version_number, question_body_encrypted, options_json, correct_answer_hash, marks, is_locked)
SELECT id, 1,
       'إذا كان س + 5 = 12 ، فما هي قيمة المتغير (س) في مجموعة الأعداد الصحيحة؟',
       '[{"key":"a","text":"5"},{"key":"b","text":"7"},{"key":"c","text":"17"},{"key":"d","text":"12"}]'::jsonb,
       'b', 10.00, TRUE
FROM new_q1;

WITH new_q2 AS (
    INSERT INTO questions (subject_id, question_type, difficulty_level, created_by)
    SELECT sub.id, 'mcq', 2, u.id
    FROM subjects sub, users u WHERE sub.code = 'SUB-G09-MATH' AND u.username = 'teacher.sabri'
    RETURNING id
)
INSERT INTO question_versions (question_id, version_number, question_body_encrypted, options_json, correct_answer_hash, marks, is_locked)
SELECT id, 1,
       'ما هو مجموع قياسات الزوايا الداخلية للمثلث في الهندسة الإقليدية؟',
       '[{"key":"a","text":"90 درجة"},{"key":"b","text":"360 درجة"},{"key":"c","text":"180 درجة"},{"key":"d","text":"270 درجة"}]'::jsonb,
       'c', 10.00, TRUE
FROM new_q2;

WITH new_q3 AS (
    INSERT INTO questions (subject_id, question_type, difficulty_level, created_by)
    SELECT sub.id, 'true_false', 1, u.id
    FROM subjects sub, users u WHERE sub.code = 'SUB-G09-MATH' AND u.username = 'teacher.sabri'
    RETURNING id
)
INSERT INTO question_versions (question_id, version_number, question_body_encrypted, options_json, correct_answer_hash, marks, is_locked)
SELECT id, 1,
       'العدد الأولي هو عدد طبيعي أكبر من 1 ولا يقبل القسمة إلا على نفسه وعلى الواحد الصحيح.',
       '[{"key":"true","text":"صواب"},{"key":"false","text":"خطأ"}]'::jsonb,
       'true', 10.00, TRUE
FROM new_q3;

-- 4. اختبار شهري مدرسي منشور النتائج (لعرض الدرجات المعتمدة للطالب وولي الأمر)
WITH past_exam AS (
    INSERT INTO exams (tenant_id, school_id, subject_id, academic_year_id, exam_scope, title_ar, duration_minutes, total_marks, status, created_by, approved_by, published_at)
    SELECT t.id, sc.id, sub.id, ay.id, 'school',
           'الاختبار الشهري الأول — اللغة العربية (مدرسة الثورة)',
           30, 50.00, 'published',
           creator.id, approver.id, NOW() - INTERVAL '3 days'
    FROM tenants t
    JOIN schools sc ON sc.tenant_id = t.id AND sc.ministry_code = 'SCH-TZ01-001'
    JOIN subjects sub ON sub.tenant_id = t.id AND sub.code = 'SUB-G09-ARAB'
    JOIN academic_years ay ON ay.tenant_id = t.id AND ay.code = '2026-2027'
    JOIN users creator ON creator.username = 'teacher.taizzi'
    JOIN users approver ON approver.username = 'principal.thawra'
    WHERE t.code = 'TAIZ-MOE'
    RETURNING id, school_id
),
past_sess AS (
    INSERT INTO exam_sessions (exam_id, student_id, school_id, started_at, submitted_at, session_state)
    SELECT pe.id, st.id, pe.school_id, NOW() - INTERVAL '4 days', NOW() - INTERVAL '4 days' + INTERVAL '25 minutes', 'submitted'
    FROM past_exam pe
    JOIN students st ON st.student_number = 'STU-TZ01-9001'
    RETURNING id, student_id, school_id
)
INSERT INTO exam_grades (exam_session_id, student_id, school_id, auto_score, manual_score, final_score, is_published)
SELECT id, student_id, school_id, 46.00, 0.00, 46.00, TRUE
FROM past_sess;
