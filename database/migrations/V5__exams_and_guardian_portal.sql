-- ============================================================================
-- V5__exams_and_guardian_portal.sql
-- المرحلة الثالثة: الاختبارات المركزية والمدرسية المؤمّنة، حفظ الجلسات، وبوابة ولي الأمر
-- المرجع: الفصل 11 و 13 و 19 من وثيقة التصميم الهندسي SDD V2.0
-- ============================================================================

ALTER TABLE exam_sessions
    ADD COLUMN IF NOT EXISTS remaining_seconds INT,
    ADD COLUMN IF NOT EXISTS interruption_count INT NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_exams_school_status ON exams(school_id, status);
CREATE INDEX IF NOT EXISTS idx_exam_sessions_student ON exam_sessions(student_id, exam_id);
CREATE INDEX IF NOT EXISTS idx_guardian_links_guardian ON guardian_student_links(guardian_id, verification_status);

-- تفعيل سياسات العزل المؤسسي على مستوى الصفوف (Row-Level Security) للاختبارات وأولياء الأمور
ALTER TABLE exams ENABLE ROW LEVEL SECURITY;
ALTER TABLE exam_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE guardian_student_links ENABLE ROW LEVEL SECURITY;

-- سياسة عزل الاختبارات: الاختبارات المركزية متاحة للجميع، والمدرسية محصورة بمدرستها
CREATE POLICY school_isolation_exams ON exams
    USING (
        exam_scope = 'central'
        OR current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'exam_committee', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

-- سياسة عزل جلسات الاختبار: كل مدرسة ترى جلسات طلابها فقط
CREATE POLICY school_isolation_exam_sessions ON exam_sessions
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'exam_committee')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

-- سياسة عزل ارتباطات أولياء الأمور
CREATE POLICY school_isolation_guardian_links ON guardian_student_links
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'guardian')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );
