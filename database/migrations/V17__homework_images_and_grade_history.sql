ALTER TABLE homework_submissions DROP CONSTRAINT homework_submissions_answer_check;
ALTER TABLE homework_submissions ADD CONSTRAINT ck_homework_answer_length CHECK(char_length(answer)<=8000);
ALTER TABLE homework_submissions ADD COLUMN grade_revision INTEGER NOT NULL DEFAULT 0 CHECK(grade_revision>=0);
UPDATE homework_submissions SET grade_revision=1 WHERE score IS NOT NULL;
CREATE TABLE homework_images (
 submission_id UUID NOT NULL REFERENCES homework_submissions(id) ON DELETE CASCADE,
 image_no INTEGER NOT NULL CHECK(image_no BETWEEN 1 AND 3),
 image_data BYTEA NOT NULL CHECK(octet_length(image_data) BETWEEN 1 AND 1572864),
 PRIMARY KEY(submission_id,image_no)
);
CREATE TABLE homework_grade_history (
 submission_id UUID NOT NULL REFERENCES homework_submissions(id) ON DELETE RESTRICT,
 revision INTEGER NOT NULL CHECK(revision>=2),
 previous_score INTEGER NOT NULL CHECK(previous_score BETWEEN 0 AND 100),
 new_score INTEGER NOT NULL CHECK(new_score BETWEEN 0 AND 100),
 previous_feedback TEXT,
 new_feedback TEXT,
 reason TEXT NOT NULL CHECK(char_length(trim(reason)) BETWEEN 1 AND 1000),
 changed_by UUID NOT NULL REFERENCES users(id),
 changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 PRIMARY KEY(submission_id,revision)
);
