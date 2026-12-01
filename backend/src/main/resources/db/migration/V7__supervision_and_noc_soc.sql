-- ============================================================================
-- V7__supervision_and_noc_soc.sql
-- المرحلة الرابعة: بوابة التوجيه والرقابة (المحاور العشرة) ومركز العمليات التقني (NOC/SOC)
-- المرجع: الفصل 12 و 14 و 21 من وثيقة التصميم الهندسي SDD V2.0
-- ============================================================================

CREATE TABLE IF NOT EXISTS supervisor_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    supervisor_id UUID NOT NULL REFERENCES supervisors(id) ON DELETE CASCADE,
    school_id UUID NOT NULL REFERENCES schools(id) ON DELETE CASCADE,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (supervisor_id, school_id)
);

ALTER TABLE inspection_visits
    ADD COLUMN IF NOT EXISTS evidence_notes TEXT,
    ADD COLUMN IF NOT EXISTS follow_up_date DATE,
    ADD COLUMN IF NOT EXISTS completion_percentage INT NOT NULL DEFAULT 0 CHECK (completion_percentage BETWEEN 0 AND 100);

ALTER TABLE assets
    ADD COLUMN IF NOT EXISTS cpu_usage_pct NUMERIC(5,2) NOT NULL DEFAULT 28.50,
    ADD COLUMN IF NOT EXISTS ram_usage_pct NUMERIC(5,2) NOT NULL DEFAULT 42.00,
    ADD COLUMN IF NOT EXISTS network_mbps NUMERIC(8,2) NOT NULL DEFAULT 210.00;

CREATE INDEX IF NOT EXISTS idx_supervisor_assignments_sup ON supervisor_assignments(supervisor_id);
CREATE INDEX IF NOT EXISTS idx_inspection_visits_school ON inspection_visits(school_id, scheduled_date);
CREATE INDEX IF NOT EXISTS idx_support_tickets_priority ON support_tickets(priority, status);

-- تفعيل سياسات العزل المؤسسي على مستوى الصفوف (Row-Level Security)
ALTER TABLE inspection_visits ENABLE ROW LEVEL SECURITY;
ALTER TABLE support_tickets ENABLE ROW LEVEL SECURITY;

CREATE POLICY school_isolation_inspection_visits ON inspection_visits
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'supervisor', 'district_director')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
    );

CREATE POLICY school_isolation_support_tickets ON support_tickets
    USING (
        current_setting('app.current_role', true) IN ('governorate_admin', 'central_ops', 'noc_soc_engineer')
        OR school_id = NULLIF(current_setting('app.current_school_id', true), '')::UUID
        OR opened_by = NULLIF(current_setting('app.current_user_id', true), '')::UUID
    );
