CREATE TABLE guardian_link_reviews (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 link_id UUID NOT NULL REFERENCES guardian_student_links(id) ON DELETE RESTRICT,
 decision VARCHAR(30) NOT NULL CHECK(decision IN ('verified','rejected','revoked')),
 reason VARCHAR(500) NOT NULL CHECK(char_length(trim(reason))>0),
 reviewed_by UUID NOT NULL REFERENCES users(id),
 reviewed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_guardian_link_reviews ON guardian_link_reviews(link_id,reviewed_at);
