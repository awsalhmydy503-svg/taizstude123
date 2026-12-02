CREATE TABLE practice_questions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 course_id UUID NOT NULL REFERENCES courses(id) ON DELETE RESTRICT,
 teacher_id UUID NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
 topic VARCHAR(150) NOT NULL,
 prompt TEXT NOT NULL CHECK(char_length(prompt) BETWEEN 1 AND 1000),
 kind VARCHAR(12) NOT NULL CHECK(kind IN ('multiple','boolean')),
 options JSONB NOT NULL CHECK(jsonb_typeof(options)='array' AND jsonb_array_length(options) BETWEEN 2 AND 4),
 correct_index INTEGER NOT NULL CHECK(correct_index>=0 AND correct_index<jsonb_array_length(options)),
 explanation TEXT NOT NULL DEFAULT '' CHECK(char_length(explanation)<=1000),
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_practice_question_course ON practice_questions(course_id,teacher_id);
CREATE TABLE practice_quizzes (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 course_id UUID NOT NULL REFERENCES courses(id) ON DELETE RESTRICT,
 teacher_id UUID NOT NULL REFERENCES teachers(id) ON DELETE RESTRICT,
 title VARCHAR(200) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE practice_quiz_items (
 quiz_id UUID NOT NULL REFERENCES practice_quizzes(id) ON DELETE CASCADE,
 question_id UUID NOT NULL REFERENCES practice_questions(id) ON DELETE RESTRICT,
 position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 30),
 PRIMARY KEY(quiz_id,question_id),
 UNIQUE(quiz_id,position)
);
CREATE TABLE practice_attempts (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 quiz_id UUID NOT NULL REFERENCES practice_quizzes(id) ON DELETE RESTRICT,
 student_id UUID NOT NULL REFERENCES students(id) ON DELETE RESTRICT,
 score INTEGER NOT NULL CHECK(score>=0),
 total INTEGER NOT NULL CHECK(total BETWEEN 1 AND 30 AND score<=total),
 answers JSONB NOT NULL CHECK(jsonb_typeof(answers)='object'),
 submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 UNIQUE(quiz_id,student_id)
);
CREATE INDEX idx_practice_quiz_course ON practice_quizzes(course_id);
