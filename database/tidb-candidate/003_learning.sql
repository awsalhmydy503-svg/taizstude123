-- Candidate learning schema, isolated testing only. Apply after 001 and 002.
-- School provisioning and RLS must be ported before activation.

CREATE TABLE virtual_classrooms (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    lecturer_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    room_scope VARCHAR(20) NOT NULL CHECK (room_scope IN ('school', 'central_shared')),
    room_code VARCHAR(64) UNIQUE NOT NULL,
    title_ar VARCHAR(200) NOT NULL,
    stream_key_hash TEXT NOT NULL,
    max_bitrate_kbps INT NOT NULL DEFAULT 1500,
    allow_low_bandwidth_audio BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 class_section_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE SET NULL,
    FOREIGN KEY (lecturer_id) REFERENCES teachers(id) ON DELETE RESTRICT,
    FOREIGN KEY (class_section_id) REFERENCES class_sections(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE timetable_slots (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    class_section_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    teacher_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    day_of_week VARCHAR(20) NOT NULL CHECK (day_of_week IN ('saturday', 'sunday', 'monday', 'tuesday', 'wednesday', 'thursday')),
    period_number INT NOT NULL CHECK (period_number BETWEEN 1 AND 8),
    start_time VARCHAR(10) NOT NULL,
    end_time VARCHAR(10) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (school_id, class_section_id, day_of_week, period_number),
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE CASCADE,
    FOREIGN KEY (class_section_id) REFERENCES class_sections(id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE,
    FOREIGN KEY (teacher_id) REFERENCES teachers(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE live_sessions (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    classroom_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    scheduled_start DATETIME(6) NOT NULL,
    scheduled_end DATETIME(6) NOT NULL,
    actual_start DATETIME(6),
    actual_end DATETIME(6),
    session_status VARCHAR(30) NOT NULL DEFAULT 'scheduled'
        CHECK (session_status IN ('scheduled', 'live', 'ended', 'cancelled')),
    peak_concurrent_viewers INT NOT NULL DEFAULT 0,
    cdn_manifest_path TEXT,
 timetable_slot_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 lesson_date DATE,
 CONSTRAINT ck_session_timetable_date CHECK ((timetable_slot_id IS NULL) = (lesson_date IS NULL)),
 UNIQUE(timetable_slot_id,lesson_date),
    FOREIGN KEY (classroom_id) REFERENCES virtual_classrooms(id) ON DELETE CASCADE,
    FOREIGN KEY (timetable_slot_id) REFERENCES timetable_slots(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE session_participants (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    joined_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    left_at DATETIME(6),
    connection_mode VARCHAR(30) NOT NULL DEFAULT 'adaptive_video'
        CHECK (connection_mode IN ('adaptive_video', 'low_bandwidth_audio')),
    total_duration_seconds INT NOT NULL DEFAULT 0,
    FOREIGN KEY (session_id) REFERENCES live_sessions(id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE attendance_records (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('present', 'late', 'absent', 'excused')),
    recorded_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (student_id, session_id),
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT,
    FOREIGN KEY (session_id) REFERENCES live_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_platforms (

    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_studios (

    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    stage VARCHAR(20) NOT NULL CHECK (stage IN ('primary','middle','secondary')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (school_id, stage),
    FOREIGN KEY (school_id) REFERENCES school_platforms(school_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_libraries (

    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (school_id) REFERENCES school_platforms(school_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_external_platforms (

    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    platform_url VARCHAR(500) NOT NULL,
    verification_status VARCHAR(30) NOT NULL DEFAULT 'pending_review'
        CHECK (verification_status IN ('pending_review','verified','rejected')),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    registered_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    FOREIGN KEY (school_id) REFERENCES school_platforms(school_id) ON DELETE CASCADE,
    FOREIGN KEY (registered_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_library_books (

    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title_ar VARCHAR(250) NOT NULL CHECK (length(trim(title_ar)) > 0),
    subject_ar VARCHAR(150) NOT NULL CHECK (length(trim(subject_ar)) > 0),
    grade_code VARCHAR(3) NOT NULL CHECK (REGEXP_LIKE(grade_code,'^G(0[1-9]|1[0-2])$','c')),
    semester SMALLINT NOT NULL CHECK (semester IN (1,2)),
    pdf_data MEDIUMBLOB NOT NULL CHECK (octet_length(pdf_data) BETWEEN 5 AND 5242880),
    created_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (school_id) REFERENCES school_libraries(school_id) ON DELETE CASCADE,
    FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE lesson_video_archive (

 session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 youtube_video_id VARCHAR(11) NOT NULL CHECK(REGEXP_LIKE(youtube_video_id,'^[A-Za-z0-9_-]{11}$','c')),
 submitted_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 review_status VARCHAR(20) NOT NULL DEFAULT 'pending' CHECK(review_status IN ('pending','published','withdrawn')),
 reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 reviewed_at DATETIME(6),
    FOREIGN KEY (session_id) REFERENCES live_sessions(id) ON DELETE RESTRICT,
    FOREIGN KEY (submitted_by) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE lesson_whiteboards (

 session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 revision INTEGER NOT NULL CHECK(revision>0),
 drawing JSON NOT NULL CHECK(JSON_TYPE(drawing)='ARRAY' AND octet_length(CAST(drawing AS CHAR CHARACTER SET utf8mb4))<=131072),
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (session_id) REFERENCES live_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE lesson_interactions (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 session_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 student_user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 kind VARCHAR(12) NOT NULL CHECK(kind IN ('hand','question')),
 question TEXT NOT NULL CHECK(char_length(question)<=500),
 status VARCHAR(12) NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','answered','dismissed','cancelled')),
 reply TEXT CHECK(char_length(reply)<=500),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 resolved_at DATETIME(6),
 CHECK((kind='hand' AND question='') OR (kind='question' AND char_length(trim(question))>0)),
 pending_hand_user CHAR(36) CHARACTER SET ascii COLLATE ascii_bin GENERATED ALWAYS AS (CASE WHEN kind='hand' AND status='pending' THEN student_user_id ELSE NULL END) STORED,
 UNIQUE(session_id,pending_hand_user),
    FOREIGN KEY (session_id) REFERENCES live_sessions(id) ON DELETE CASCADE,
    FOREIGN KEY (student_user_id) REFERENCES users(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE school_homework (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 course_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 teacher_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 title VARCHAR(200) NOT NULL,
 instructions TEXT NOT NULL CHECK(char_length(instructions) BETWEEN 1 AND 4000),
 max_score INTEGER NOT NULL CHECK(max_score BETWEEN 1 AND 100),
 due_at DATETIME(6) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE RESTRICT,
    FOREIGN KEY (teacher_id) REFERENCES teachers(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE homework_submissions (

 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 homework_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 student_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 answer TEXT NOT NULL CHECK(char_length(answer)<=8000),
 submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 score INTEGER CHECK(score BETWEEN 0 AND 100),
 feedback TEXT CHECK(char_length(feedback)<=2000),
 graded_at DATETIME(6),
 graded_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
 UNIQUE(homework_id,student_id),
 CHECK((score IS NULL)=(graded_at IS NULL)),
 grade_revision INTEGER NOT NULL DEFAULT 0 CHECK(grade_revision>=0),
    FOREIGN KEY (homework_id) REFERENCES school_homework(id) ON DELETE CASCADE,
    FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT,
    FOREIGN KEY (graded_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE homework_images (

 submission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 image_no INTEGER NOT NULL CHECK(image_no BETWEEN 1 AND 3),
 image_data MEDIUMBLOB NOT NULL CHECK(octet_length(image_data) BETWEEN 1 AND 1572864),
 PRIMARY KEY(submission_id,image_no),
    FOREIGN KEY (submission_id) REFERENCES homework_submissions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE homework_grade_history (

 submission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision INTEGER NOT NULL CHECK(revision>=2),
 previous_score INTEGER NOT NULL CHECK(previous_score BETWEEN 0 AND 100),
 new_score INTEGER NOT NULL CHECK(new_score BETWEEN 0 AND 100),
 previous_feedback TEXT,
 new_feedback TEXT,
 reason TEXT NOT NULL CHECK(char_length(trim(reason)) BETWEEN 1 AND 1000),
 changed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(submission_id,revision),
    FOREIGN KEY (submission_id) REFERENCES homework_submissions(id) ON DELETE RESTRICT,
    FOREIGN KEY (changed_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX idx_virtual_classrooms_school_section
    ON virtual_classrooms(school_id, class_section_id);
CREATE INDEX idx_timetable_school ON timetable_slots(school_id, day_of_week);
CREATE INDEX idx_timetable_teacher ON timetable_slots(teacher_id, day_of_week);
CREATE INDEX idx_school_library_catalog ON school_library_books(school_id,grade_code,semester,title_ar);
CREATE INDEX idx_lesson_video_status ON lesson_video_archive(review_status);
CREATE INDEX idx_lesson_interaction_queue ON lesson_interactions(session_id,status,created_at);
CREATE INDEX idx_lesson_interaction_student ON lesson_interactions(session_id,student_user_id,created_at DESC);
CREATE INDEX idx_homework_course ON school_homework(course_id,due_at);
CREATE INDEX idx_homework_teacher ON school_homework(teacher_id,created_at DESC);
CREATE INDEX idx_homework_student ON homework_submissions(student_id,homework_id);
CREATE INDEX idx_live_sessions_schedule_status ON live_sessions(scheduled_start,scheduled_end,session_status);
