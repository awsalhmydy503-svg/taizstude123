CREATE TABLE school_homework (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 course_id UUID NOT NULL REFERENCES courses(id) ON DELETE RESTRICT,
 teacher_id UUID NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
 title VARCHAR(200) NOT NULL,
 instructions TEXT NOT NULL CHECK(char_length(instructions) BETWEEN 1 AND 4000),
 max_score INTEGER NOT NULL CHECK(max_score BETWEEN 1 AND 100),
 due_at TIMESTAMPTZ NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE homework_submissions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 homework_id UUID NOT NULL REFERENCES school_homework(id) ON DELETE CASCADE,
 student_id UUID NOT NULL REFERENCES students(id) ON DELETE RESTRICT,
 answer TEXT NOT NULL CHECK(char_length(answer) BETWEEN 1 AND 8000),
 submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 score INTEGER CHECK(score BETWEEN 0 AND 100),
 feedback TEXT CHECK(char_length(feedback)<=2000),
 graded_at TIMESTAMPTZ,
 graded_by UUID REFERENCES users(id),
 UNIQUE(homework_id,student_id),
 CHECK((score IS NULL)=(graded_at IS NULL))
);
CREATE INDEX idx_homework_course ON school_homework(course_id,due_at);
CREATE INDEX idx_homework_teacher ON school_homework(teacher_id,created_at DESC);
CREATE INDEX idx_homework_student ON homework_submissions(student_id,homework_id);
