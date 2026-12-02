ALTER TABLE support_tickets ADD COLUMN recorded_v2 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE support_tickets ADD COLUMN revision INTEGER NOT NULL DEFAULT 0 CHECK(revision>=0);
CREATE TABLE support_ticket_history (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 ticket_id UUID NOT NULL REFERENCES support_tickets(id) ON DELETE RESTRICT,
 actor_id UUID NOT NULL REFERENCES users(id),
 from_status VARCHAR(30) NOT NULL,
 to_status VARCHAR(30) NOT NULL,
 notes TEXT NOT NULL CHECK(length(notes) BETWEEN 1 AND 2000),
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_support_history_ticket ON support_ticket_history(ticket_id,created_at);
