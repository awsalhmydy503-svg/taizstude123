CREATE TABLE emergency_response_cases (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 title VARCHAR(180) NOT NULL CHECK(char_length(trim(title)) BETWEEN 3 AND 180),
 cause VARCHAR(30) NOT NULL CHECK(cause IN ('security','connectivity','closure','disaster','other')),
 severity VARCHAR(20) NOT NULL CHECK(severity IN ('medium','high','critical')),
 learning_mode VARCHAR(25) NOT NULL CHECK(learning_mode IN ('synchronous','asynchronous','alternative','community','paused')),
 response_plan TEXT NOT NULL CHECK(char_length(trim(response_plan)) BETWEEN 10 AND 4000),
 state VARCHAR(20) NOT NULL DEFAULT 'draft' CHECK(state IN ('draft','active','resolved','cancelled')),
 version INTEGER NOT NULL DEFAULT 1 CHECK(version>=1),
 created_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 updated_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 activated_at DATETIME(6), closed_at DATETIME(6),
 closure_note TEXT CHECK(char_length(trim(closure_note)) BETWEEN 3 AND 2000),
 open_school CHAR(36) CHARACTER SET ascii COLLATE ascii_bin GENERATED ALWAYS AS (CASE WHEN state IN ('draft','active') THEN school_id ELSE NULL END) STORED,
 UNIQUE KEY uq_emergency_open_school(open_school),
 CHECK((state='draft' AND activated_at IS NULL AND closed_at IS NULL AND closure_note IS NULL)
    OR (state='active' AND activated_at IS NOT NULL AND closed_at IS NULL AND closure_note IS NULL)
    OR (state='resolved' AND activated_at IS NOT NULL AND closed_at IS NOT NULL AND closed_at>=activated_at AND closure_note IS NOT NULL)
    OR (state='cancelled' AND activated_at IS NULL AND closed_at IS NOT NULL AND closure_note IS NOT NULL)),
 FOREIGN KEY (tenant_id) REFERENCES tenants(id),
 FOREIGN KEY (school_id) REFERENCES schools(id),
 FOREIGN KEY (created_by) REFERENCES users(id),
 FOREIGN KEY (updated_by) REFERENCES users(id)
);
CREATE INDEX idx_emergency_tenant_time ON emergency_response_cases(tenant_id,created_at);
