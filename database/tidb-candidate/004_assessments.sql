-- Disposable candidate schema. Apply in filename order.
CREATE TABLE exams (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin, 
    subject_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    academic_year_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    exam_scope VARCHAR(20) NOT NULL CHECK (exam_scope IN ('central', 'school')),
    title_ar VARCHAR(250) NOT NULL,
    duration_minutes INT NOT NULL CHECK (duration_minutes > 0),
    total_marks NUMERIC(6,2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft', 'under_review', 'approved', 'scheduled', 'active', 'graded', 'published')),
    created_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    approved_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    opens_at DATETIME(6),
    closes_at DATETIME(6),
    published_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    
    CONSTRAINT ck_official_exam_window CHECK ((opens_at IS NULL AND closes_at IS NULL) OR (opens_at IS NOT NULL AND closes_at IS NOT NULL AND closes_at > opens_at)),
    CONSTRAINT chk_exam_separation_of_duties CHECK (approved_by IS NULL OR approved_by <> created_by),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE CASCADE,
    FOREIGN KEY (subject_id) REFERENCES subjects(id) ON DELETE RESTRICT,
    FOREIGN KEY (academic_year_id) REFERENCES academic_years(id) ON DELETE RESTRICT,
    FOREIGN KEY (created_by) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),
    FOREIGN KEY (approved_by) REFERENCES users(id)
);

CREATE TABLE questions (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    subject_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    question_type VARCHAR(30) NOT NULL CHECK (question_type IN ('mcq', 'true_false', 'short_answer', 'essay')),
    difficulty_level INT NOT NULL CHECK (difficulty_level BETWEEN 1 AND 5),
    created_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (subject_id) REFERENCES subjects(id) ON DELETE RESTRICT,
    FOREIGN KEY (created_by) REFERENCES users(id)
);

CREATE TABLE question_versions (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    question_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_number INT NOT NULL,
    question_body_encrypted TEXT NOT NULL,
    options_json JSON,
    correct_answer_hash TEXT NOT NULL,
    marks NUMERIC(5,2) NOT NULL,
    is_locked BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (question_id, version_number),
    FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
);

CREATE TABLE exam_sessions (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    exam_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    started_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    last_heartbeat_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    submitted_at DATETIME(6),
    session_state VARCHAR(30) NOT NULL DEFAULT 'in_progress'
        CHECK (session_state IN ('in_progress', 'interrupted_saved', 'submitted', 'expired')),
    remaining_seconds INT,
    interruption_count INT NOT NULL DEFAULT 0,
    deadline_at DATETIME(6) NOT NULL,
    client_ip VARCHAR(45),
    UNIQUE (exam_id, student_id),
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE RESTRICT,
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT
);

CREATE TABLE exam_answers (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    exam_session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    question_version_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    answer_payload JSON NOT NULL,
    saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (exam_session_id, question_version_id),
    FOREIGN KEY (exam_session_id) REFERENCES exam_sessions(id) ON DELETE CASCADE,
    FOREIGN KEY (question_version_id) REFERENCES question_versions(id) ON DELETE RESTRICT
);

CREATE TABLE exam_grades (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    exam_session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin UNIQUE NOT NULL,
    student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    auto_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    manual_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    final_score NUMERIC(6,2) NOT NULL DEFAULT 0,
    is_published BOOLEAN NOT NULL DEFAULT FALSE,
    graded_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (exam_session_id) REFERENCES exam_sessions(id) ON DELETE RESTRICT,
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT
);

CREATE TABLE result_approvals (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    exam_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    approver_user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    approval_stage VARCHAR(30) NOT NULL CHECK (approval_stage IN ('audit_verified', 'final_published')),
    notes TEXT,
    approved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE RESTRICT,
    FOREIGN KEY (approver_user_id) REFERENCES users(id) ON DELETE RESTRICT
);

CREATE INDEX idx_exams_school_status ON exams(school_id, status);
CREATE INDEX idx_exam_sessions_student ON exam_sessions(student_id, exam_id);
CREATE INDEX idx_guardian_links_guardian ON guardian_student_links(guardian_id, verification_status);

CREATE TABLE practice_questions (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 teacher_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 topic VARCHAR(150) NOT NULL,
 prompt TEXT NOT NULL CHECK(char_length(prompt) BETWEEN 1 AND 1000),
 kind VARCHAR(12) NOT NULL CHECK(kind IN ('multiple','boolean')),
 options JSON NOT NULL CHECK(JSON_TYPE(options)='ARRAY' AND JSON_LENGTH(options) BETWEEN 2 AND 4),
 correct_index INTEGER NOT NULL,
 CHECK(correct_index>=0 AND correct_index<JSON_LENGTH(options)),
 explanation VARCHAR(1000) NOT NULL DEFAULT '',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE RESTRICT,
    FOREIGN KEY (teacher_id) REFERENCES teachers(id) ON DELETE RESTRICT
);
CREATE INDEX idx_practice_question_course ON practice_questions(course_id,teacher_id);
CREATE TABLE practice_quizzes (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 teacher_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 title VARCHAR(200) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE RESTRICT,
    FOREIGN KEY (teacher_id) REFERENCES teachers(id) ON DELETE RESTRICT
);
CREATE TABLE practice_quiz_items (
 quiz_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 question_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 30),
 PRIMARY KEY(quiz_id,question_id),
 UNIQUE(quiz_id,position),
    FOREIGN KEY (quiz_id) REFERENCES practice_quizzes(id) ON DELETE CASCADE,
    FOREIGN KEY (question_id) REFERENCES practice_questions(id) ON DELETE RESTRICT
);
CREATE TABLE practice_attempts (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 quiz_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 score INTEGER NOT NULL CHECK(score>=0),
 total INTEGER NOT NULL,
 CHECK(total BETWEEN 1 AND 30 AND score<=total),
 answers JSON NOT NULL CHECK(JSON_TYPE(answers)='OBJECT'),
 submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 UNIQUE(quiz_id,student_id),
    FOREIGN KEY (quiz_id) REFERENCES practice_quizzes(id) ON DELETE RESTRICT,
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT
);
CREATE INDEX idx_practice_quiz_course ON practice_quizzes(course_id);

CREATE TABLE official_exam_items (
 exam_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 question_version_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 100),
 PRIMARY KEY(exam_id,question_version_id),
 UNIQUE(exam_id,position),
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE RESTRICT,
    FOREIGN KEY (question_version_id) REFERENCES question_versions(id) ON DELETE RESTRICT
);
ALTER TABLE exams ADD COLUMN opens_at DATETIME(6);
ALTER TABLE exams ADD COLUMN closes_at DATETIME(6);
ALTER TABLE exams ADD CONSTRAINT ck_official_exam_window CHECK (
 (opens_at IS NULL AND closes_at IS NULL) OR
 (opens_at IS NOT NULL AND closes_at IS NOT NULL AND closes_at>opens_at));
CREATE INDEX idx_official_exam_window ON exams(tenant_id,status,closes_at);
