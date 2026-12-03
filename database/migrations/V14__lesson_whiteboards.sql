CREATE TABLE lesson_whiteboards (
 session_id UUID PRIMARY KEY REFERENCES live_sessions(id) ON DELETE CASCADE,
 revision INTEGER NOT NULL CHECK(revision>0),
 drawing JSONB NOT NULL CHECK(jsonb_typeof(drawing)='array' AND octet_length(drawing::text)<=131072),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
