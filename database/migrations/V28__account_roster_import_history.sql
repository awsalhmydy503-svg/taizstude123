CREATE TABLE account_roster_import_batches (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 tenant_id UUID NOT NULL REFERENCES tenants(id),
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id UUID NOT NULL,
 role_code VARCHAR(40) NOT NULL,
 imported_by UUID NOT NULL REFERENCES users(id),
 imported_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 row_count INTEGER NOT NULL CHECK(row_count BETWEEN 1 AND 500),
 inserted_count INTEGER NOT NULL CHECK(inserted_count BETWEEN 0 AND row_count),
 duplicate_count INTEGER NOT NULL CHECK(duplicate_count=row_count-inserted_count)
);
ALTER TABLE account_roster_entries ADD COLUMN import_batch_id UUID REFERENCES account_roster_import_batches(id);
CREATE INDEX idx_roster_import_batches_scope ON account_roster_import_batches(tenant_id,scope_type,scope_id,role_code,imported_at);
