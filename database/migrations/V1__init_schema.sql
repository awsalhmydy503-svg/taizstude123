-- ============================================================================
-- منصة التعليم الإلكتروني بمحافظة تعز - الجمهورية اليمنية
-- وزارة التربية والتعليم - مكتب التربية والتعليم بمحافظة تعز
-- مخطط قاعدة البيانات العلائقية الكامل (PostgreSQL 16+ Multi-Tenant & RLS)
-- المرجع: الفصل 17 و 19 من وثيقة التصميم الهندسي SDD V2.0
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 1. الهيكل الإداري وعزل المؤسسات (Tenants, Districts, Schools)
-- ============================================================================

CREATE TABLE tenants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(32) UNIQUE NOT NULL,
    name_ar VARCHAR(200) NOT NULL,
    name_en VARCHAR(200),
    governorate VARCHAR(100) NOT NULL DEFAULT 'تعز',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE administrative_units (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    parent_unit_id UUID REFERENCES administrative_units(id) ON DELETE SET NULL,
    code VARCHAR(40) UNIQUE NOT NULL,
    name_ar VARCHAR(200) NOT NULL,
    unit_level INT NOT NULL CHECK (unit_level BETWEEN 1 AND 6),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE districts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    code VARCHAR(32) UNIQUE NOT NULL,
    name_ar VARCHAR(150) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE schools (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    district_id UUID NOT NULL REFERENCES districts(id) ON DELETE RESTRICT,
    ministry_code VARCHAR(50) UNIQUE NOT NULL,
    name_ar VARCHAR(250) NOT NULL,
    school_type VARCHAR(50) NOT NULL CHECK (school_type IN ('public', 'private', 'model')),
    education_stage VARCHAR(50) NOT NULL CHECK (education_stage IN ('basic', 'secondary', 'combined')),
    status VARCHAR(30) NOT NULL DEFAULT 'active' CHECK (status IN ('pending', 'active', 'suspended')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_schools_district ON schools(district_id);
CREATE INDEX idx_schools_tenant ON schools(tenant_id);

-- ============================================================================
-- 2. الهوية والصلاحيات (Users, Roles, Permissions, RBAC)
-- ============================================================================

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    district_id UUID REFERENCES districts(id) ON DELETE SET NULL,
    school_id UUID REFERENCES schools(id) ON DELETE SET NULL,
    username VARCHAR(100) UNIQUE NOT NULL,
    full_name_ar VARCHAR(250) NOT NULL,
    national_or_emp_id VARCHAR(64),
    phone VARCHAR(30) UNIQUE,
    email VARCHAR(180) UNIQUE,
    password_hash TEXT NOT NULL, -- Argon2id hash
    mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    mfa_secret_encrypted TEXT,
    account_status VARCHAR(30) NOT NULL DEFAULT 'pending_verification'
        CHECK (account_status IN ('pending_verification', 'active', 'locked', 'disabled')),
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(60) UNIQUE NOT NULL,
    name_ar VARCHAR(150) NOT NULL,
    hierarchy_level INT NOT NULL CHECK (hierarchy_level BETWEEN 1 AND 7),
    description TEXT
);

CREATE TABLE permissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(100) UNIQUE NOT NULL,
    module_name VARCHAR(80) NOT NULL,
    description_ar TEXT NOT NULL
);

CREATE TABLE role_permissions (
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE user_roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    scope_type VARCHAR(30) NOT NULL CHECK (scope_type IN ('governorate', 'district', 'school', 'self')),
    scope_id UUID,
    valid_from TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    valid_until TIMESTAMPTZ,
    granted_by UUID REFERENCES users(id),
    UNIQUE (user_id, role_id, scope_type, scope_id)
);

-- ============================================================================
-- 3. الشؤون الأكاديمية والمناهج (Academic Years, Grades, Subjects, Courses)
-- ============================================================================

CREATE TABLE academic_years (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    code VARCHAR(20) UNIQUE NOT NULL, -- e.g. 2026-2027
    name_ar VARCHAR(100) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_current BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE grades (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    code VARCHAR(20) UNIQUE NOT NULL, -- G01 .. G12
    name_ar VARCHAR(100) NOT NULL,
    stage VARCHAR(30) NOT NULL CHECK (stage IN ('basic', 'secondary')),
    sort_order INT NOT NULL
);

CREATE TABLE subjects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    grade_id UUID NOT NULL REFERENCES grades(id) ON DELETE RESTRICT,
    code VARCHAR(40) UNIQUE NOT NULL,
    name_ar VARCHAR(150) NOT NULL,
    is_central_exam_subject BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE class_sections (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE CASCADE,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    grade_id UUID NOT NULL REFERENCES grades(id) ON DELETE RESTRICT,
    section_name VARCHAR(50) NOT NULL,
    UNIQUE (school_id, academic_year_id, grade_id, section_name)
);

CREATE TABLE courses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE CASCADE,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    subject_id UUID NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    class_section_id UUID NOT NULL REFERENCES class_sections(id) ON DELETE CASCADE,
    title_ar VARCHAR(200) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 4. الطلاب وأولياء الأمور والمعلمون (Students, Guardians, Teachers)
-- ============================================================================

CREATE TABLE students (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID UNIQUE NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    student_number VARCHAR(50) UNIQUE NOT NULL,
    birth_date DATE,
    gender VARCHAR(10) CHECK (gender IN ('male', 'female')),
    enrollment_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (enrollment_status IN ('pending', 'active', 'transferred', 'graduated', 'withdrawn')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE enrollments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    grade_id UUID NOT NULL REFERENCES grades(id) ON DELETE RESTRICT,
    class_section_id UUID NOT NULL REFERENCES class_sections(id) ON DELETE RESTRICT,
    status VARCHAR(30) NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
    approved_by UUID REFERENCES users(id),
    approved_at TIMESTAMPTZ,
    UNIQUE (student_id, academic_year_id)
);

CREATE TABLE guardians (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID UNIQUE NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    national_id VARCHAR(64),
    verified_identity BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE guardian_student_links (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    guardian_id UUID NOT NULL REFERENCES guardians(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    relationship_type VARCHAR(40) NOT NULL CHECK (relationship_type IN ('father', 'mother', 'legal_guardian')),
    verification_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (verification_status IN ('pending', 'verified', 'rejected', 'revoked')),
    verified_by UUID REFERENCES users(id),
    verified_at TIMESTAMPTZ,
    UNIQUE (guardian_id, student_id)
);

CREATE TABLE teachers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID UNIQUE NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    employee_number VARCHAR(50) UNIQUE NOT NULL,
    specialization VARCHAR(120) NOT NULL,
    is_central_lecturer BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE teacher_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_id UUID NOT NULL REFERENCES teachers(id) ON DELETE CASCADE,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (teacher_id, course_id)
);

-- ============================================================================
-- 5. القاعات الافتراضية والبث المباشر والحضور (Streaming & Attendance)
-- ============================================================================

CREATE TABLE virtual_classrooms (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID REFERENCES schools(id) ON DELETE CASCADE, -- NULL if central shared room
    course_id UUID REFERENCES courses(id) ON DELETE SET NULL,
    lecturer_id UUID NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
    room_scope VARCHAR(20) NOT NULL CHECK (room_scope IN ('school', 'central_shared')),
    room_code VARCHAR(64) UNIQUE NOT NULL,
    title_ar VARCHAR(200) NOT NULL,
    stream_key_hash TEXT NOT NULL, -- Never expose raw stream key in UI
    max_bitrate_kbps INT NOT NULL DEFAULT 1500,
    allow_low_bandwidth_audio BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE live_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    classroom_id UUID NOT NULL REFERENCES virtual_classrooms(id) ON DELETE CASCADE,
    scheduled_start TIMESTAMPTZ NOT NULL,
    scheduled_end TIMESTAMPTZ NOT NULL,
    actual_start TIMESTAMPTZ,
    actual_end TIMESTAMPTZ,
    session_status VARCHAR(30) NOT NULL DEFAULT 'scheduled'
        CHECK (session_status IN ('scheduled', 'live', 'ended', 'cancelled')),
    peak_concurrent_viewers INT NOT NULL DEFAULT 0,
    cdn_manifest_path TEXT
);

CREATE TABLE session_participants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    left_at TIMESTAMPTZ,
    connection_mode VARCHAR(30) NOT NULL DEFAULT 'adaptive_video'
        CHECK (connection_mode IN ('adaptive_video', 'low_bandwidth_audio')),
    total_duration_seconds INT NOT NULL DEFAULT 0
);

CREATE TABLE attendance_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL CHECK (status IN ('present', 'late', 'absent', 'excused')),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (student_id, session_id)
);

-- ============================================================================
-- 6. الاختبارات المركزية والمدرسية والنتائج (Separation of Duties)
-- ============================================================================

CREATE TABLE exams (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    school_id UUID REFERENCES schools(id) ON DELETE CASCADE, -- NULL for central governorate exams
    subject_id UUID NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    exam_scope VARCHAR(20) NOT NULL CHECK (exam_scope IN ('central', 'school')),
    title_ar VARCHAR(250) NOT NULL,
    duration_minutes INT NOT NULL CHECK (duration_minutes > 0),
    total_marks NUMERIC(6,2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft', 'under_review', 'approved', 'scheduled', 'active', 'graded', 'published')),
    created_by UUID NOT NULL REFERENCES users(id),
    reviewed_by UUID REFERENCES users(id),
    approved_by UUID REFERENCES users(id),
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- فرض مبدأ فصل الواجبات: لا يجوز لمنشئ الاختبار اعتماده بنفسه
    CONSTRAINT chk_exam_separation_of_duties CHECK (approved_by IS NULL OR approved_by <> created_by)
);

CREATE TABLE questions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id UUID NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    question_type VARCHAR(30) NOT NULL CHECK (question_type IN ('mcq', 'true_false', 'short_answer', 'essay')),
    difficulty_level INT NOT NULL CHECK (difficulty_level BETWEEN 1 AND 5),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE question_versions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    question_id UUID NOT NULL REFERENCES questions(id) ON DELETE CASCADE,
    version_number INT NOT NULL,
    question_body_encrypted TEXT NOT NULL,
    options_json JSONB,
    correct_answer_hash TEXT NOT NULL,
    marks NUMERIC(5,2) NOT NULL,
    is_locked BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (question_id, version_number)
);

CREATE TABLE exam_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    exam_id UUID NOT NULL REFERENCES exams(id) ON DELETE RESTRICT,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    submitted_at TIMESTAMPTZ,
    session_state VARCHAR(30) NOT NULL DEFAULT 'in_progress'
        CHECK (session_state IN ('in_progress', 'interrupted_saved', 'submitted', 'expired')),
    client_ip INET,
    UNIQUE (exam_id, student_id)
);

CREATE TABLE exam_answers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    exam_session_id UUID NOT NULL REFERENCES exam_sessions(id) ON DELETE CASCADE,
    question_version_id UUID NOT NULL REFERENCES question_versions(id) ON DELETE RESTRICT,
    answer_payload JSONB NOT NULL,
    saved_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (exam_session_id, question_version_id)
);

CREATE TABLE exam_grades (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    exam_session_id UUID UNIQUE NOT NULL REFERENCES exam_sessions(id) ON DELETE RESTRICT,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    auto_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    manual_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    final_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    is_published BOOLEAN NOT NULL DEFAULT FALSE,
    graded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE result_approvals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    exam_id UUID NOT NULL REFERENCES exams(id) ON DELETE RESTRICT,
    approver_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    approval_stage VARCHAR(30) NOT NULL CHECK (approval_stage IN ('audit_verified', 'final_published')),
    notes TEXT,
    approved_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 7. التوجيه والرقابة والدعم والتشغيل التقني والأمن (Supervision, NOC/SOC, Audit)
-- ============================================================================

CREATE TABLE supervisors (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID UNIQUE NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    employee_code VARCHAR(50) UNIQUE NOT NULL,
    specialty VARCHAR(120) NOT NULL
);

CREATE TABLE inspection_visits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    supervisor_id UUID NOT NULL REFERENCES supervisors(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    visit_type VARCHAR(20) NOT NULL CHECK (visit_type IN ('field', 'virtual')),
    scheduled_date DATE NOT NULL,
    axes_scores JSONB NOT NULL, -- 10 independent axes per Chapter 12.3
    recommendations TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'scheduled' CHECK (status IN ('scheduled', 'completed', 'follow_up'))
);

CREATE TABLE support_tickets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID REFERENCES schools(id) ON DELETE SET NULL,
    opened_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    category VARCHAR(50) NOT NULL,
    priority VARCHAR(5) NOT NULL CHECK (priority IN ('P1', 'P2', 'P3', 'P4')),
    subject_ar VARCHAR(250) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'assigned', 'escalated', 'resolved', 'closed')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE incidents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    severity VARCHAR(5) NOT NULL CHECK (severity IN ('P1', 'P2', 'P3', 'P4')),
    service_layer VARCHAR(60) NOT NULL,
    summary_ar TEXT NOT NULL,
    owner_user_id UUID REFERENCES users(id),
    opened_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMPTZ
);

CREATE TABLE assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    hostname VARCHAR(120) UNIQUE NOT NULL,
    server_role VARCHAR(60) NOT NULL,
    location_datacenter VARCHAR(100) NOT NULL DEFAULT 'مركز بيانات تعز',
    status VARCHAR(30) NOT NULL DEFAULT 'online'
);

CREATE TABLE backup_jobs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    target_service VARCHAR(80) NOT NULL,
    backup_type VARCHAR(30) NOT NULL CHECK (backup_type IN ('incremental', 'full_encrypted', 'offsite')),
    completed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    restore_verified BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at TIMESTAMPTZ
);

CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_user_id UUID REFERENCES users(id),
    tenant_id UUID,
    school_id UUID,
    action_code VARCHAR(100) NOT NULL,
    target_table VARCHAR(80) NOT NULL,
    target_id UUID,
    old_values JSONB,
    new_values JSONB,
    ip_address INET,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE security_events (
    id BIGSERIAL PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    severity VARCHAR(20) NOT NULL CHECK (severity IN ('low', 'medium', 'high', 'critical')),
    source_ip INET,
    user_id UUID REFERENCES users(id),
    details JSONB,
    detected_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 8. سياسات العزل المؤسسي على مستوى الصفوف (Row-Level Security - RLS)
-- ============================================================================

ALTER TABLE students ENABLE ROW LEVEL SECURITY;
ALTER TABLE enrollments ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE exam_grades ENABLE ROW LEVEL SECURITY;

-- سياسة عزل الطلاب: لا يرى السجل إلا الإدارة المركزية أو المديرية التابع لها أو مدرسته فقط
CREATE POLICY school_isolation_students ON students
    USING (
        current_setting('app.current_role', true) = 'governorate_admin'
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_enrollments ON enrollments
    USING (
        current_setting('app.current_role', true) = 'governorate_admin'
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_attendance ON attendance_records
    USING (
        current_setting('app.current_role', true) = 'governorate_admin'
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

-- ============================================================================
-- 9. البيانات التأسيسية: محافظة تعز ومديرياتها الـ 23 والأدوار السبعة
-- ============================================================================

INSERT INTO tenants (code, name_ar, name_en, governorate)
VALUES ('TAIZ-MOE', 'مكتب التربية والتعليم بمحافظة تعز', 'Taiz Governorate Education Office', 'تعز');

INSERT INTO roles (code, name_ar, hierarchy_level, description) VALUES
('governorate_admin', 'الإدارة العليا - مكتب التربية بالمحافظة', 1, 'إشراف مركزي شامل على مستوى محافظة تعز'),
('central_ops', 'الإدارة المركزية للمنصة', 2, 'إدارة المناهج والوحدات المركزية والحوكمة'),
('district_director', 'مدير مكتب التربية بالمديرية', 3, 'إشراف ومتابعة المدارس التابعة للمديرية فقط'),
('school_principal', 'مدير المدرسة والإدارة المدرسية', 4, 'إدارة بيانات المدرسة والطلاب والمعلمين والجداول'),
('lecturer', 'المعلم والمحاضر', 5, 'تقديم الدروس وإدارة الحضور والواجبات'),
('student', 'الطالب', 6, 'حضور المحاضرات وأداء الواجبات والاختبارات'),
('guardian', 'ولي الأمر', 6, 'متابعة الأبناء الموثقين والتواصل مع المدرسة'),
('supervisor', 'الموجه والرقابة', 3, 'الزيارات الميدانية والإلكترونية وتقييم المدارس'),
('exam_committee', 'لجان الاختبارات المركزية', 2, 'إعداد ومراجعة وتصحيح الاختبارات وفق فصل الواجبات'),
('noc_soc_engineer', 'مهندس التشغيل والأمن السيبراني NOC/SOC', 2, 'مراقبة الخوادم والبث والحوادث التقنية');

INSERT INTO districts (tenant_id, code, name_ar)
SELECT t.id, d.code, d.name_ar
FROM tenants t
CROSS JOIN (VALUES
    ('TZ-01', 'المظفر'), ('TZ-02', 'القاهرة'), ('TZ-03', 'صالة'),
    ('TZ-04', 'التعزية'), ('TZ-05', 'الشمايتين (التربة)'), ('TZ-06', 'المعافر'),
    ('TZ-07', 'المواسط'), ('TZ-08', 'شرعب السلام'), ('TZ-09', 'شرعب الرونة'),
    ('TZ-10', 'جبل حبشي'), ('TZ-11', 'مشرعة وحدنان'), ('TZ-12', 'صبر الموادم'),
    ('TZ-13', 'المسراخ'), ('TZ-14', 'خدير'), ('TZ-15', 'الصلو'),
    ('TZ-16', 'سامع'), ('TZ-17', 'حيفان'), ('TZ-18', 'ماوية'),
    ('TZ-19', 'مقبنة'), ('TZ-20', 'المخا'), ('TZ-21', 'ذباب'),
    ('TZ-22', 'موزع'), ('TZ-23', 'الوازعية')
) AS d(code, name_ar)
WHERE t.code = 'TAIZ-MOE';


-- ============================================================================
-- 10. طلبات التسجيل الذاتي للطلاب (Self-Registration Requests - Chapter 8.5)
-- ============================================================================

CREATE TABLE enrollment_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    district_id UUID NOT NULL REFERENCES districts(id) ON DELETE RESTRICT,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE RESTRICT,
    full_name_ar VARCHAR(250) NOT NULL,
    national_or_birth_id VARCHAR(64),
    phone VARCHAR(30) NOT NULL,
    requested_grade_code VARCHAR(20) NOT NULL,
    guardian_name_ar VARCHAR(250),
    guardian_phone VARCHAR(30),
    relationship_type VARCHAR(40) DEFAULT 'father' CHECK (relationship_type IN ('father', 'mother', 'legal_guardian')),
    request_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (request_status IN ('pending', 'approved', 'rejected', 'returned_for_correction')),
    review_notes TEXT,
    reviewed_by UUID REFERENCES users(id),
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_enrollment_requests_school ON enrollment_requests(school_id, request_status);

ALTER TABLE enrollment_requests ENABLE ROW LEVEL SECURITY;

CREATE POLICY school_isolation_enrollment_requests ON enrollment_requests
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops')
        OR (current_setting('app.current_role', true) = 'district_director'
            AND district_id = NULLIF(current_setting('app.current_district_id', true), '')::UUID)
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );
