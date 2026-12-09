-- Emergency case history, separate from school approval status and official attendance.
CREATE TABLE emergency_response_cases (
 id uuid PRIMARY KEY,
 tenant_id uuid NOT NULL REFERENCES tenants(id),
 school_id uuid NOT NULL REFERENCES schools(id),
 title varchar(180) NOT NULL CHECK(char_length(trim(title)) BETWEEN 3 AND 180),
 cause varchar(30) NOT NULL CHECK(cause IN ('security','connectivity','closure','disaster','other')),
 severity varchar(20) NOT NULL CHECK(severity IN ('medium','high','critical')),
 learning_mode varchar(25) NOT NULL CHECK(learning_mode IN ('synchronous','asynchronous','alternative','community','paused')),
 response_plan text NOT NULL CHECK(char_length(trim(response_plan)) BETWEEN 10 AND 4000),
 state varchar(20) NOT NULL DEFAULT 'draft' CHECK(state IN ('draft','active','resolved','cancelled')),
 version integer NOT NULL DEFAULT 1 CHECK(version>=1),
 created_by uuid NOT NULL REFERENCES users(id),
 updated_by uuid NOT NULL REFERENCES users(id),
 created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 activated_at timestamptz,
 closed_at timestamptz,
 closure_note text CHECK(char_length(trim(closure_note)) BETWEEN 3 AND 2000),
 CHECK((state='draft' AND activated_at IS NULL AND closed_at IS NULL AND closure_note IS NULL)
    OR (state='active' AND activated_at IS NOT NULL AND closed_at IS NULL AND closure_note IS NULL)
    OR (state='resolved' AND activated_at IS NOT NULL AND closed_at IS NOT NULL AND closed_at>=activated_at AND closure_note IS NOT NULL)
    OR (state='cancelled' AND activated_at IS NULL AND closed_at IS NOT NULL AND closure_note IS NOT NULL))
);
CREATE UNIQUE INDEX uq_emergency_open_school ON emergency_response_cases(school_id) WHERE state IN ('draft','active');
CREATE INDEX idx_emergency_tenant_time ON emergency_response_cases(tenant_id,created_at DESC);
ALTER TABLE emergency_response_cases ENABLE ROW LEVEL SECURITY;
-- No grants to the public or API-facing roles. The existing server-owned
-- connection uses explicit tenant/district predicates in the controller.
-- Restricted Supabase role grants are a separate reviewed migration.
