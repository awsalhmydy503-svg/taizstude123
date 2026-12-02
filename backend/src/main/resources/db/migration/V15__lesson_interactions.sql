CREATE TABLE lesson_interactions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
 student_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
 kind VARCHAR(12) NOT NULL CHECK(kind IN ('hand','question')),
 question TEXT NOT NULL CHECK(char_length(question)<=500),
 status VARCHAR(12) NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','answered','dismissed','cancelled')),
 reply TEXT CHECK(char_length(reply)<=500),
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 resolved_at TIMESTAMPTZ,
 CHECK((kind='hand' AND question='') OR (kind='question' AND char_length(trim(question))>0))
);
CREATE UNIQUE INDEX uq_lesson_pending_hand ON lesson_interactions(session_id,student_user_id) WHERE kind='hand' AND status='pending';
CREATE INDEX idx_lesson_interaction_queue ON lesson_interactions(session_id,status,created_at);
CREATE INDEX idx_lesson_interaction_student ON lesson_interactions(session_id,student_user_id,created_at DESC);
