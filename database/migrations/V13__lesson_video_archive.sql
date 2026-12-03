CREATE TABLE lesson_video_archive (
 session_id UUID PRIMARY KEY REFERENCES live_sessions(id) ON DELETE RESTRICT,
 youtube_video_id VARCHAR(11) NOT NULL CHECK(youtube_video_id ~ '^[A-Za-z0-9_-]{11}$'),
 submitted_by UUID NOT NULL REFERENCES users(id),
 submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 review_status VARCHAR(20) NOT NULL DEFAULT 'pending' CHECK(review_status IN ('pending','published','withdrawn')),
 reviewed_by UUID REFERENCES users(id),
 reviewed_at TIMESTAMPTZ
);
CREATE INDEX idx_lesson_video_status ON lesson_video_archive(review_status);
