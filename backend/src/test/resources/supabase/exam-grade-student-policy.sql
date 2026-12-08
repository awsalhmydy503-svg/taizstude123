-- Rehearsal candidate only. Do not execute against production.
-- Requires a dedicated, non-owner, NOBYPASSRLS exam runtime role.
-- Prerequisite: scoped JDBC/JPA transactions set validated app.current_* values.
-- Existing supporting table privileges and RLS must be reviewed separately.
ALTER TABLE taiz_app.exam_grades ENABLE ROW LEVEL SECURITY;

CREATE POLICY exam_grade_student_read_rehearsal ON taiz_app.exam_grades
FOR SELECT TO taiz_exam_runtime_rehearsal
USING (
    current_setting('app.current_role', true) = 'student'
    AND is_published
    AND school_id = NULLIF(current_setting('app.current_school_id', true), '')::uuid
    AND EXISTS (
        SELECT 1 FROM taiz_app.students st
        JOIN taiz_app.schools s ON s.id = st.school_id
        JOIN taiz_app.exam_sessions es ON es.student_id = st.id AND es.school_id = s.id
        JOIN taiz_app.exams e ON e.id = es.exam_id AND e.tenant_id = s.tenant_id
        WHERE st.id = exam_grades.student_id AND es.id = exam_grades.exam_session_id
          AND st.school_id = exam_grades.school_id
          AND st.user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
          AND s.tenant_id = NULLIF(current_setting('app.current_tenant_id', true), '')::uuid
          AND e.status = 'published'
          AND (e.exam_scope = 'central' OR e.school_id = s.id)
    )
);

CREATE POLICY exam_grade_student_insert_rehearsal ON taiz_app.exam_grades
FOR INSERT TO taiz_exam_runtime_rehearsal
WITH CHECK (
    current_setting('app.current_role', true) = 'student'
    AND NOT is_published AND manual_score = 0
    AND auto_score >= 0 AND final_score = auto_score
    AND school_id = NULLIF(current_setting('app.current_school_id', true), '')::uuid
    AND EXISTS (
        SELECT 1 FROM taiz_app.students st
        JOIN taiz_app.schools s ON s.id = st.school_id
        JOIN taiz_app.exam_sessions es ON es.student_id = st.id AND es.school_id = s.id
        JOIN taiz_app.exams e ON e.id = es.exam_id AND e.tenant_id = s.tenant_id
        WHERE st.id = exam_grades.student_id AND es.id = exam_grades.exam_session_id
          AND st.school_id = exam_grades.school_id
          AND st.user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
          AND s.tenant_id = NULLIF(current_setting('app.current_tenant_id', true), '')::uuid
          AND es.session_state = 'submitted' AND es.submitted_at IS NOT NULL
          AND e.status = 'active' AND exam_grades.auto_score <= e.total_marks
          AND (e.exam_scope = 'central' OR e.school_id = s.id)
    )
);
-- No UPDATE, DELETE, publication, or administrative permissions are granted.
-- The backend must calculate marks; RLS does not independently verify answers.
