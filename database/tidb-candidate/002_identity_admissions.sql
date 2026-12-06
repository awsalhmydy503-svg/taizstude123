-- Candidate identity and admissions schema. Apply only after 001 in disposable tests.
-- No seed accounts, credentials or records. PostgreSQL RLS is not yet replaced.

CREATE TABLE users (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    district_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    username VARCHAR(100) UNIQUE NOT NULL,
    full_name_ar VARCHAR(250) NOT NULL,
    national_or_emp_id VARCHAR(64),
    phone VARCHAR(30) UNIQUE,
    email VARCHAR(180) UNIQUE,
    password_hash TEXT NOT NULL, 
    mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    mfa_secret_encrypted TEXT,
    account_status VARCHAR(30) NOT NULL DEFAULT 'pending_verification'
        CHECK (account_status IN ('pending_verification', 'active', 'locked', 'disabled')),
    last_login_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    mfa_last_step BIGINT,
    FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE RESTRICT,
    FOREIGN KEY (district_id) REFERENCES districts(id) ON DELETE SET NULL,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE user_roles (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    scope_type VARCHAR(30) NOT NULL CHECK (scope_type IN ('governorate', 'district', 'school', 'self')),
    scope_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    valid_from DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    valid_until DATETIME(6),
    granted_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    UNIQUE (user_id, role_id, scope_type, scope_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE RESTRICT,
    FOREIGN KEY (granted_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE students (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin UNIQUE NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    student_number VARCHAR(50) UNIQUE NOT NULL,
    birth_date DATE,
    gender VARCHAR(10) CHECK (gender IN ('male', 'female')),
    enrollment_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (enrollment_status IN ('pending', 'active', 'transferred', 'graduated', 'withdrawn')),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE enrollments (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    academic_year_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    grade_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    class_section_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
    approved_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    approved_at DATETIME(6),
    UNIQUE (student_id, academic_year_id),
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT,
    FOREIGN KEY (academic_year_id) REFERENCES academic_years(id) ON DELETE RESTRICT,
    FOREIGN KEY (grade_id) REFERENCES grades(id) ON DELETE RESTRICT,
    FOREIGN KEY (class_section_id) REFERENCES class_sections(id) ON DELETE RESTRICT,
    FOREIGN KEY (approved_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE guardians (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin UNIQUE NOT NULL,
    national_id VARCHAR(64),
    verified_identity BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE guardian_student_links (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    guardian_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    relationship_type VARCHAR(40) NOT NULL CHECK (relationship_type IN ('father', 'mother', 'legal_guardian')),
    verification_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (verification_status IN ('pending', 'verified', 'rejected', 'revoked')),
    verified_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    verified_at DATETIME(6),
    UNIQUE (guardian_id, student_id),
    FOREIGN KEY (guardian_id) REFERENCES guardians(id) ON DELETE CASCADE,
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT,
    FOREIGN KEY (verified_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE teachers (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin UNIQUE NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    employee_number VARCHAR(50) UNIQUE NOT NULL,
    specialization VARCHAR(120) NOT NULL,
    is_central_lecturer BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE teacher_assignments (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    teacher_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    assigned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (teacher_id, course_id),
    FOREIGN KEY (teacher_id) REFERENCES teachers(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE enrollment_requests (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    district_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    full_name_ar VARCHAR(250) NOT NULL,
    national_or_birth_id VARCHAR(64),
    phone VARCHAR(30) NOT NULL,
    requested_grade_code VARCHAR(20),
    guardian_name_ar VARCHAR(250),
    guardian_phone VARCHAR(30),
    relationship_type VARCHAR(40) DEFAULT 'father' CHECK (relationship_type IN ('father', 'mother', 'legal_guardian')),
    request_status VARCHAR(30) NOT NULL DEFAULT 'pending'
        CHECK (request_status IN ('pending', 'approved', 'rejected', 'returned_for_correction')),
    review_notes TEXT,
    reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    reviewed_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    gender VARCHAR(10) CHECK (gender IN ('male','female')),
    registration_password_hash TEXT,
    requested_role VARCHAR(60) NOT NULL DEFAULT 'student' CHECK (requested_role IN ('student','guardian','lecturer','school_principal','supervisor','governorate_admin')),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE RESTRICT,
    FOREIGN KEY (district_id) REFERENCES districts(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT,
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE guardian_link_reviews (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 link_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 decision VARCHAR(30) NOT NULL CHECK(decision IN ('verified','rejected','revoked')),
 reason VARCHAR(500) NOT NULL CHECK(char_length(trim(reason))>0),
 reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 reviewed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (link_id) REFERENCES guardian_student_links(id) ON DELETE RESTRICT,
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE account_roster_entries (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 role_code VARCHAR(40) NOT NULL CHECK(role_code IN ('student','lecturer','guardian','school_principal','district_director','supervisor','governorate_admin','central_ops','exam_committee','noc_soc_engineer')),
 username VARCHAR(128) NOT NULL,
 full_name_ar VARCHAR(250) NOT NULL,
 normalized_name VARCHAR(250) NOT NULL,
 imported_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 imported_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 reviewed_user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 reviewed_at DATETIME(6),
 review_note VARCHAR(1000),
 UNIQUE(tenant_id,scope_type,scope_id,role_code,username),
 CHECK((reviewed_at IS NULL AND reviewed_user_id IS NULL AND reviewed_by IS NULL AND review_note IS NULL)
 OR (reviewed_at IS NOT NULL AND reviewed_user_id IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NOT NULL)),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    FOREIGN KEY (imported_by) REFERENCES users(id),
    FOREIGN KEY (reviewed_user_id) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE account_registration_requests (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 role_code VARCHAR(40) NOT NULL CHECK(role_code IN ('student','lecturer','guardian','school_principal','district_director','supervisor','governorate_admin','central_ops','exam_committee','noc_soc_engineer')),
 username VARCHAR(128) NOT NULL,
 full_name_ar VARCHAR(250) NOT NULL,
 normalized_name VARCHAR(250) NOT NULL,
 tracking_hash CHAR(64) NOT NULL UNIQUE,
 request_status VARCHAR(30) NOT NULL DEFAULT 'pending' CHECK(request_status IN ('pending','approved','returned_for_correction','rejected')),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 reviewed_at DATETIME(6),
 reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 reviewed_roster_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 review_note VARCHAR(1000),
 CHECK((request_status='pending' AND reviewed_at IS NULL AND reviewed_by IS NULL AND review_note IS NULL AND reviewed_roster_id IS NULL)
    OR (request_status<>'pending' AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NOT NULL)),
 CHECK((request_status='approved')=(reviewed_roster_id IS NOT NULL)),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),
    FOREIGN KEY (reviewed_roster_id) REFERENCES account_roster_entries(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE account_roster_import_batches (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 role_code VARCHAR(40) NOT NULL,
 imported_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 imported_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 row_count INTEGER NOT NULL CHECK(row_count BETWEEN 1 AND 500),
 inserted_count INTEGER NOT NULL,
 duplicate_count INTEGER NOT NULL,
 CHECK(inserted_count BETWEEN 0 AND row_count),
 CHECK(duplicate_count=row_count-inserted_count),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    FOREIGN KEY (imported_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE account_activation_invites (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 token_hash CHAR(64) NOT NULL UNIQUE,
 user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 issued_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 issued_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 expires_at DATETIME(6) NOT NULL,
 consumed_at DATETIME(6),
 CHECK(expires_at>issued_at),
    FOREIGN KEY (request_id) REFERENCES account_registration_requests(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (issued_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE account_roster_entries ADD COLUMN import_batch_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin;
ALTER TABLE account_roster_entries ADD FOREIGN KEY (import_batch_id) REFERENCES account_roster_import_batches(id);
CREATE INDEX idx_enrollment_requests_school ON enrollment_requests(school_id, request_status);
CREATE INDEX idx_guardian_link_reviews ON guardian_link_reviews(link_id,reviewed_at);
CREATE INDEX idx_account_roster_scope ON account_roster_entries(tenant_id,scope_type,scope_id,role_code,imported_at);
CREATE INDEX idx_account_registration_scope ON account_registration_requests(tenant_id,scope_type,scope_id,role_code,request_status,created_at);
CREATE UNIQUE INDEX idx_account_registration_approved_roster ON account_registration_requests(reviewed_roster_id);
CREATE INDEX idx_roster_name ON account_roster_entries(tenant_id,scope_type,scope_id,role_code,normalized_name);
CREATE INDEX idx_roster_import_batches_scope ON account_roster_import_batches(tenant_id,scope_type,scope_id,role_code,imported_at);
-- TiDB unique indexes allow multiple NULLs; the approved-roster index retains the original uniqueness semantics.
