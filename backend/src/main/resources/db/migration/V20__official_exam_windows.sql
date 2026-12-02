ALTER TABLE exams ADD COLUMN opens_at TIMESTAMPTZ;
ALTER TABLE exams ADD COLUMN closes_at TIMESTAMPTZ;
ALTER TABLE exams ADD CONSTRAINT ck_official_exam_window CHECK (
 (opens_at IS NULL AND closes_at IS NULL) OR
 (opens_at IS NOT NULL AND closes_at IS NOT NULL AND closes_at>opens_at));
CREATE INDEX idx_official_exam_window ON exams(tenant_id,status,closes_at);
