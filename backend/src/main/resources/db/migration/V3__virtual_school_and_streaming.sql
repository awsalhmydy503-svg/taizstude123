-- ============================================================================
-- V3__virtual_school_and_streaming.sql
-- المرحلة الثانية: إدارة المدرسة الواقعية رقمياً (الشعب، الجدول الدراسي، القاعات الصفية، الحضور الآلي)
-- ============================================================================

ALTER TABLE virtual_classrooms
    ADD COLUMN IF NOT EXISTS class_section_id UUID REFERENCES class_sections(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_virtual_classrooms_school_section
    ON virtual_classrooms(school_id, class_section_id);

CREATE TABLE IF NOT EXISTS timetable_slots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE CASCADE,
    class_section_id UUID NOT NULL REFERENCES class_sections(id) ON DELETE CASCADE,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    teacher_id UUID NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
    day_of_week VARCHAR(20) NOT NULL CHECK (day_of_week IN ('saturday', 'sunday', 'monday', 'tuesday', 'wednesday', 'thursday')),
    period_number INT NOT NULL CHECK (period_number BETWEEN 1 AND 8),
    start_time VARCHAR(10) NOT NULL,
    end_time VARCHAR(10) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (school_id, class_section_id, day_of_week, period_number)
);

CREATE INDEX IF NOT EXISTS idx_timetable_school ON timetable_slots(school_id, day_of_week);
CREATE INDEX IF NOT EXISTS idx_timetable_teacher ON timetable_slots(teacher_id, day_of_week);

-- تفعيل العزل المؤسسي على مستوى الصفوف (Row-Level Security) لجداول المدرسة والقاعات
ALTER TABLE class_sections ENABLE ROW LEVEL SECURITY;
ALTER TABLE courses ENABLE ROW LEVEL SECURITY;
ALTER TABLE timetable_slots ENABLE ROW LEVEL SECURITY;
ALTER TABLE virtual_classrooms ENABLE ROW LEVEL SECURITY;

CREATE POLICY school_isolation_class_sections ON class_sections
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_courses ON courses
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_timetable ON timetable_slots
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_virtual_classrooms ON virtual_classrooms
    USING (
        room_scope = 'central_shared'
        OR current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );
