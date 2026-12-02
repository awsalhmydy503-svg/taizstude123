CREATE TABLE inspection_followups (
 visit_id UUID PRIMARY KEY REFERENCES inspection_visits(id) ON DELETE RESTRICT,
 state VARCHAR(20) NOT NULL CHECK(state IN ('submitted','returned','verified')),
 action_taken TEXT NOT NULL CHECK(length(action_taken) BETWEEN 1 AND 4000),
 evidence_notes TEXT NOT NULL CHECK(length(evidence_notes) BETWEEN 1 AND 4000),
 submitted_by UUID NOT NULL REFERENCES users(id),
 submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 reviewed_by UUID REFERENCES users(id), reviewed_at TIMESTAMPTZ, review_notes TEXT,
 revision INTEGER NOT NULL DEFAULT 1 CHECK(revision>=1),
 CHECK((state='submitted' AND reviewed_by IS NULL AND reviewed_at IS NULL) OR (state IN ('returned','verified') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL))
);
CREATE TABLE inspection_followup_history (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 visit_id UUID NOT NULL REFERENCES inspection_visits(id) ON DELETE RESTRICT,
 revision INTEGER NOT NULL, state VARCHAR(20) NOT NULL,
 actor_id UUID NOT NULL REFERENCES users(id),
 action_taken TEXT NOT NULL, evidence_notes TEXT NOT NULL, review_notes TEXT,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_followup_history_visit ON inspection_followup_history(visit_id,created_at);
