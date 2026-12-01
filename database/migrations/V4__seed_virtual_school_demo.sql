-- ============================================================================
-- V4__seed_virtual_school_demo.sql
-- بيانات التشغيل التجريبي للمدرسة الافتراضية (مدرسة الثورة الأساسية الثانوية - المظفر)
-- كلمة المرور لجميع الحسابات التجريبية: TaizEdu@2026
-- ============================================================================

-- 1. المواد الدراسية للصف التاسع الأساسي
INSERT INTO subjects (tenant_id, grade_id, code, name_ar, is_central_exam_subject)
SELECT t.id, g.id, s.code, s.name_ar, s.is_central
FROM tenants t
JOIN grades g ON g.tenant_id = t.id AND g.code = 'G09'
CROSS JOIN (VALUES
    ('SUB-G09-MATH', 'الرياضيات (الجبر والهندسة)', TRUE),
    ('SUB-G09-ARAB', 'اللغة العربية والنصوص', TRUE),
    ('SUB-G09-SCI',  'العلوم العامة', TRUE),
    ('SUB-G09-ENG',  'اللغة الإنجليزية', TRUE)
) AS s(code, name_ar, is_central)
WHERE t.code = 'TAIZ-MOE';

-- 2. الشعب الدراسية داخل مدرسة الثورة (SCH-TZ01-001) ومدرسة الشعب (SCH-TZ02-001)
INSERT INTO class_sections (school_id, academic_year_id, grade_id, section_name)
SELECT sc.id, ay.id, g.id, sec.section_name
FROM schools sc
JOIN tenants t ON sc.tenant_id = t.id AND t.code = 'TAIZ-MOE'
JOIN academic_years ay ON ay.tenant_id = t.id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = t.id AND g.code = 'G09'
CROSS JOIN (VALUES ('شعبة (أ)'), ('شعبة (ب)')) AS sec(section_name)
WHERE sc.ministry_code = 'SCH-TZ01-001';

INSERT INTO class_sections (school_id, academic_year_id, grade_id, section_name)
SELECT sc.id, ay.id, g.id, 'شعبة (أ)'
FROM schools sc
JOIN tenants t ON sc.tenant_id = t.id AND t.code = 'TAIZ-MOE'
JOIN academic_years ay ON ay.tenant_id = t.id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = t.id AND g.code = 'G09'
WHERE sc.ministry_code = 'SCH-TZ02-001';

-- 3. حسابات المعلمين في مدرسة الثورة
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, sc.district_id, sc.id, u.username, u.full_name, u.phone,
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t
JOIN schools sc ON sc.tenant_id = t.id AND sc.ministry_code = 'SCH-TZ01-001'
CROSS JOIN (VALUES
    ('teacher.sabri',  'أ. عبدالرحمن قائد الصبري', '772000101'),
    ('teacher.taizzi', 'أ. محمد قاسم التعزي',      '772000102')
) AS u(username, full_name, phone)
WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'school', u.school_id
FROM users u, roles r
WHERE u.username IN ('teacher.sabri', 'teacher.taizzi') AND r.code = 'lecturer';

INSERT INTO teachers (user_id, school_id, employee_number, specialization, is_central_lecturer)
SELECT u.id, u.school_id, 'EMP-TZ01-101', 'الرياضيات', TRUE
FROM users u WHERE u.username = 'teacher.sabri';

INSERT INTO teachers (user_id, school_id, employee_number, specialization, is_central_lecturer)
SELECT u.id, u.school_id, 'EMP-TZ01-102', 'اللغة العربية', FALSE
FROM users u WHERE u.username = 'teacher.taizzi';

-- 4. حسابات الطلاب (طالبان في مدرسة الثورة + طالب في مدرسة الشعب لاختبار العزل)
INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, sc.district_id, sc.id, u.username, u.full_name, u.phone,
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t
JOIN schools sc ON sc.tenant_id = t.id AND sc.ministry_code = 'SCH-TZ01-001'
CROSS JOIN (VALUES
    ('student.ahmed',  'أحمد محمد علي',             '773000201'),
    ('student.yousef', 'يوسف عبدالله قائد الحميدي', '773000202')
) AS u(username, full_name, phone)
WHERE t.code = 'TAIZ-MOE';

INSERT INTO users (tenant_id, district_id, school_id, username, full_name_ar, phone, password_hash, mfa_enabled, account_status)
SELECT t.id, sc.district_id, sc.id, 'student.shaab', 'طارق سعيد الأغبري', '773000203',
       '$2a$10$TaizEduPlatformSalt26uBzQgimr88TnWATwGDTHy2hDvxYEfSGO', FALSE, 'active'
FROM tenants t
JOIN schools sc ON sc.tenant_id = t.id AND sc.ministry_code = 'SCH-TZ02-001'
WHERE t.code = 'TAIZ-MOE';

INSERT INTO user_roles (user_id, role_id, scope_type, scope_id)
SELECT u.id, r.id, 'self', u.id
FROM users u, roles r
WHERE u.username IN ('student.ahmed', 'student.yousef', 'student.shaab') AND r.code = 'student';

INSERT INTO students (user_id, school_id, student_number, gender, enrollment_status)
SELECT u.id, u.school_id,
       CASE u.username
           WHEN 'student.ahmed' THEN 'STU-TZ01-9001'
           WHEN 'student.yousef' THEN 'STU-TZ01-9002'
           ELSE 'STU-TZ02-9001'
       END,
       'male', 'active'
FROM users u WHERE u.username IN ('student.ahmed', 'student.yousef', 'student.shaab');

-- قيد الطلاب في شعبهم الدراسية المعتمدة
INSERT INTO enrollments (student_id, school_id, academic_year_id, grade_id, class_section_id, status, approved_at)
SELECT st.id, st.school_id, ay.id, g.id, cs.id, 'approved', NOW()
FROM students st
JOIN schools sc ON sc.id = st.school_id
JOIN academic_years ay ON ay.tenant_id = sc.tenant_id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = sc.tenant_id AND g.code = 'G09'
JOIN class_sections cs ON cs.school_id = st.school_id AND cs.grade_id = g.id AND cs.section_name = 'شعبة (أ)';

-- 5. مقررات مدرسة الثورة للصف التاسع - شعبة (أ)
INSERT INTO courses (school_id, academic_year_id, subject_id, class_section_id, title_ar, is_active)
SELECT sc.id, ay.id, sub.id, cs.id,
       sub.name_ar || ' — الصف التاسع (أ)', TRUE
FROM schools sc
JOIN academic_years ay ON ay.tenant_id = sc.tenant_id AND ay.code = '2026-2027'
JOIN grades g ON g.tenant_id = sc.tenant_id AND g.code = 'G09'
JOIN class_sections cs ON cs.school_id = sc.id AND cs.grade_id = g.id AND cs.section_name = 'شعبة (أ)'
JOIN subjects sub ON sub.tenant_id = sc.tenant_id AND sub.code IN ('SUB-G09-MATH', 'SUB-G09-ARAB')
WHERE sc.ministry_code = 'SCH-TZ01-001';

-- إسناد المعلمين للمقررات
INSERT INTO teacher_assignments (teacher_id, course_id)
SELECT t.id, c.id
FROM teachers t
JOIN users u ON u.id = t.user_id AND u.username = 'teacher.sabri'
JOIN courses c ON c.school_id = t.school_id AND c.title_ar LIKE 'الرياضيات%';

INSERT INTO teacher_assignments (teacher_id, course_id)
SELECT t.id, c.id
FROM teachers t
JOIN users u ON u.id = t.user_id AND u.username = 'teacher.taizzi'
JOIN courses c ON c.school_id = t.school_id AND c.title_ar LIKE 'اللغة العربية%';

-- 6. الجدول الدراسي اليومي لمدرسة الثورة (الصف التاسع - شعبة أ)
INSERT INTO timetable_slots (school_id, class_section_id, course_id, teacher_id, day_of_week, period_number, start_time, end_time)
SELECT c.school_id, c.class_section_id, c.id, ta.teacher_id, 'tuesday', 1, '08:00', '08:45'
FROM courses c
JOIN teacher_assignments ta ON ta.course_id = c.id
WHERE c.title_ar LIKE 'الرياضيات%';

INSERT INTO timetable_slots (school_id, class_section_id, course_id, teacher_id, day_of_week, period_number, start_time, end_time)
SELECT c.school_id, c.class_section_id, c.id, ta.teacher_id, 'tuesday', 2, '09:00', '09:45'
FROM courses c
JOIN teacher_assignments ta ON ta.course_id = c.id
WHERE c.title_ar LIKE 'اللغة العربية%';

-- 7. القاعات الصفية الافتراضية الخاصة بمدرسة الثورة + قاعة مركزية مشتركة لمكتب التربية
INSERT INTO virtual_classrooms (school_id, class_section_id, course_id, lecturer_id, room_scope, room_code, title_ar, stream_key_hash, max_bitrate_kbps, allow_low_bandwidth_audio)
SELECT c.school_id, c.class_section_id, c.id, ta.teacher_id,
       'school', 'ROOM-TZ01-G09A-MATH',
       'الحصة الأولى: الرياضيات (المعادلات التربيعية) — الصف التاسع (أ)',
       'sha256:hidden_stream_key_tz01_math', 1200, TRUE
FROM courses c
JOIN teacher_assignments ta ON ta.course_id = c.id
WHERE c.title_ar LIKE 'الرياضيات%';

INSERT INTO virtual_classrooms (school_id, class_section_id, course_id, lecturer_id, room_scope, room_code, title_ar, stream_key_hash, max_bitrate_kbps, allow_low_bandwidth_audio)
SELECT c.school_id, c.class_section_id, c.id, ta.teacher_id,
       'school', 'ROOM-TZ01-G09A-ARAB',
       'الحصة الثانية: اللغة العربية (البلاغة والنحو) — الصف التاسع (أ)',
       'sha256:hidden_stream_key_tz01_arab', 1200, TRUE
FROM courses c
JOIN teacher_assignments ta ON ta.course_id = c.id
WHERE c.title_ar LIKE 'اللغة العربية%';

INSERT INTO virtual_classrooms (school_id, class_section_id, course_id, lecturer_id, room_scope, room_code, title_ar, stream_key_hash, max_bitrate_kbps, allow_low_bandwidth_audio)
SELECT NULL, NULL, NULL, t.id,
       'central_shared', 'ROOM-CENTRAL-TAIZ-G09',
       'القاعة المركزية لمكتب التربية بتعز: مراجعة عامة للشهادة الأساسية',
       'sha256:hidden_stream_key_central_g09', 1500, TRUE
FROM teachers t
JOIN users u ON u.id = t.user_id AND u.username = 'teacher.sabri';

-- 8. جلسات البث المباشر للحصص (الحصة الأولى مباشرة الآن، والحصة الثانية مجدولة)
INSERT INTO live_sessions (classroom_id, scheduled_start, scheduled_end, actual_start, session_status, peak_concurrent_viewers, cdn_manifest_path)
SELECT vc.id, NOW() - INTERVAL '10 minutes', NOW() + INTERVAL '35 minutes', NOW() - INTERVAL '8 minutes',
       'live', 38, '/live/ROOM-TZ01-G09A-MATH/master.m3u8'
FROM virtual_classrooms vc WHERE vc.room_code = 'ROOM-TZ01-G09A-MATH';

INSERT INTO live_sessions (classroom_id, scheduled_start, scheduled_end, session_status, cdn_manifest_path)
SELECT vc.id, NOW() + INTERVAL '50 minutes', NOW() + INTERVAL '95 minutes',
       'scheduled', '/live/ROOM-TZ01-G09A-ARAB/master.m3u8'
FROM virtual_classrooms vc WHERE vc.room_code = 'ROOM-TZ01-G09A-ARAB';

INSERT INTO live_sessions (classroom_id, scheduled_start, scheduled_end, actual_start, session_status, peak_concurrent_viewers, cdn_manifest_path)
SELECT vc.id, NOW() - INTERVAL '5 minutes', NOW() + INTERVAL '55 minutes', NOW() - INTERVAL '5 minutes',
       'live', 1420, '/live/ROOM-CENTRAL-TAIZ-G09/master.m3u8'
FROM virtual_classrooms vc WHERE vc.room_code = 'ROOM-CENTRAL-TAIZ-G09';
