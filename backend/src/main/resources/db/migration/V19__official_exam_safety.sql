-- No automatic association of legacy questions with official examinations.
CREATE TABLE official_exam_items (
 exam_id UUID NOT NULL REFERENCES exams(id) ON DELETE RESTRICT,
 question_version_id UUID NOT NULL REFERENCES question_versions(id) ON DELETE RESTRICT,
 position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 100),
 PRIMARY KEY(exam_id,question_version_id),
 UNIQUE(exam_id,position)
);
ALTER TABLE exam_sessions ADD COLUMN deadline_at TIMESTAMPTZ;
UPDATE exam_sessions es SET deadline_at=es.started_at+make_interval(mins=>e.duration_minutes)
FROM exams e WHERE e.id=es.exam_id;
ALTER TABLE exam_sessions ALTER COLUMN deadline_at SET NOT NULL;
