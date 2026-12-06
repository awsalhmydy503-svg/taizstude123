-- Disposable candidate schema. Apply in filename order.
CREATE TABLE supervisors (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin UNIQUE NOT NULL,
    employee_code VARCHAR(50) UNIQUE NOT NULL,
    specialty VARCHAR(120) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT
);

CREATE TABLE inspection_visits (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    supervisor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    visit_type VARCHAR(20) NOT NULL CHECK (visit_type IN ('field', 'virtual')),
    scheduled_date DATE NOT NULL,
    axes_scores JSON NOT NULL, 
    recommendations TEXT,
    evidence_notes TEXT,
    follow_up_date DATE,
    completion_percentage INT NOT NULL DEFAULT 0 CHECK (completion_percentage BETWEEN 0 AND 100),
    status VARCHAR(20) NOT NULL DEFAULT 'scheduled' CHECK (status IN ('scheduled', 'completed', 'follow_up')),
    FOREIGN KEY (supervisor_id) REFERENCES supervisors(id) ON DELETE RESTRICT,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE RESTRICT
);

CREATE TABLE support_tickets (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    opened_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    category VARCHAR(50) NOT NULL,
    priority VARCHAR(5) NOT NULL CHECK (priority IN ('P1', 'P2', 'P3', 'P4')),
    subject_ar VARCHAR(250) NOT NULL,
    recorded_v2 BOOLEAN NOT NULL DEFAULT FALSE,
    revision INT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    status VARCHAR(30) NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'assigned', 'escalated', 'resolved', 'closed')),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE SET NULL,
    FOREIGN KEY (opened_by) REFERENCES users(id) ON DELETE RESTRICT
);

CREATE TABLE incidents (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    severity VARCHAR(5) NOT NULL CHECK (severity IN ('P1', 'P2', 'P3', 'P4')),
    service_layer VARCHAR(60) NOT NULL,
    summary_ar TEXT NOT NULL,
    owner_user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    opened_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at DATETIME(6),
    FOREIGN KEY (owner_user_id) REFERENCES users(id)
);

CREATE TABLE assets (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    hostname VARCHAR(120) UNIQUE NOT NULL,
    server_role VARCHAR(60) NOT NULL,
    location_datacenter VARCHAR(100) NOT NULL DEFAULT 'مركز بيانات تعز',
    status VARCHAR(30) NOT NULL DEFAULT 'online',
    cpu_usage_pct DECIMAL(5,2) NOT NULL DEFAULT 28.50,
    ram_usage_pct DECIMAL(5,2) NOT NULL DEFAULT 42.00,
    network_mbps DECIMAL(8,2) NOT NULL DEFAULT 210.00
);

CREATE TABLE backup_jobs (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    target_service VARCHAR(80) NOT NULL,
    backup_type VARCHAR(30) NOT NULL CHECK (backup_type IN ('incremental', 'full_encrypted', 'offsite')),
    completed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    restore_verified BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at DATETIME(6)
);

CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    tenant_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    action_code VARCHAR(100) NOT NULL,
    target_table VARCHAR(80) NOT NULL,
    target_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    old_values JSON,
    new_values JSON,
    ip_address VARCHAR(45),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE TABLE security_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    severity VARCHAR(20) NOT NULL CHECK (severity IN ('low', 'medium', 'high', 'critical')),
    source_ip VARCHAR(45),
    user_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    details JSON,
    detected_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE supervisor_assignments (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
    supervisor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    school_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    assigned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (supervisor_id, school_id),
    FOREIGN KEY (supervisor_id) REFERENCES supervisors(id) ON DELETE CASCADE,
    FOREIGN KEY (school_id) REFERENCES schools(id) ON DELETE CASCADE
);

ALTER TABLE inspection_visits
    ADD COLUMN evidence_notes TEXT,
    ADD COLUMN follow_up_date DATE,
    ADD COLUMN completion_percentage INT NOT NULL DEFAULT 0 CHECK (completion_percentage BETWEEN 0 AND 100);

ALTER TABLE assets
    ADD COLUMN cpu_usage_pct NUMERIC(5,2) NOT NULL DEFAULT 28.50,
    ADD COLUMN ram_usage_pct NUMERIC(5,2) NOT NULL DEFAULT 42.00,
    ADD COLUMN network_mbps NUMERIC(8,2) NOT NULL DEFAULT 210.00;

CREATE INDEX idx_supervisor_assignments_sup ON supervisor_assignments(supervisor_id);
CREATE INDEX idx_inspection_visits_school ON inspection_visits(school_id, scheduled_date);
CREATE INDEX idx_support_tickets_priority ON support_tickets(priority, status);

CREATE TABLE inspection_followups (
 visit_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 state VARCHAR(20) NOT NULL CHECK(state IN ('submitted','returned','verified')),
 action_taken TEXT NOT NULL CHECK(char_length(action_taken) BETWEEN 1 AND 4000),
 evidence_notes TEXT NOT NULL CHECK(char_length(evidence_notes) BETWEEN 1 AND 4000),
 submitted_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 reviewed_by CHAR(36) CHARACTER SET ascii COLLATE ascii_bin, reviewed_at DATETIME(6), review_notes TEXT,
 revision INTEGER NOT NULL DEFAULT 1 CHECK(revision>=1),
 CHECK((state='submitted' AND reviewed_by IS NULL AND reviewed_at IS NULL) OR (state IN ('returned','verified') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)),
    FOREIGN KEY (visit_id) REFERENCES inspection_visits(id) ON DELETE RESTRICT,
    FOREIGN KEY (submitted_by) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
);
CREATE TABLE inspection_followup_history (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 visit_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision INTEGER NOT NULL, state VARCHAR(20) NOT NULL,
 actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 action_taken TEXT NOT NULL, evidence_notes TEXT NOT NULL, review_notes TEXT,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (visit_id) REFERENCES inspection_visits(id) ON DELETE RESTRICT,
    FOREIGN KEY (actor_id) REFERENCES users(id)
);
CREATE INDEX idx_followup_history_visit ON inspection_followup_history(visit_id,created_at);
ALTER TABLE support_tickets ADD COLUMN recorded_v2 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE support_tickets ADD COLUMN revision INTEGER NOT NULL DEFAULT 0 CHECK(revision>=0);
CREATE TABLE support_ticket_history (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY DEFAULT (UUID()),
 ticket_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 from_status VARCHAR(30) NOT NULL,
 to_status VARCHAR(30) NOT NULL,
 notes TEXT NOT NULL CHECK(char_length(notes) BETWEEN 1 AND 2000),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (ticket_id) REFERENCES support_tickets(id) ON DELETE RESTRICT,
    FOREIGN KEY (actor_id) REFERENCES users(id)
);
CREATE INDEX idx_support_history_ticket ON support_ticket_history(ticket_id,created_at);
