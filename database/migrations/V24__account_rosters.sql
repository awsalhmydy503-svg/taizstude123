CREATE TABLE account_roster_entries (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 tenant_id UUID NOT NULL REFERENCES tenants(id),
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id UUID NOT NULL,
 role_code VARCHAR(40) NOT NULL CHECK(role_code IN ('student','lecturer','guardian','school_principal','district_director','supervisor','governorate_admin','central_ops','exam_committee','noc_soc_engineer')),
 username VARCHAR(128) NOT NULL,
 full_name_ar VARCHAR(250) NOT NULL,
 normalized_name VARCHAR(250) NOT NULL,
 imported_by UUID NOT NULL REFERENCES users(id),
 imported_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 reviewed_user_id UUID REFERENCES users(id),
 reviewed_by UUID REFERENCES users(id),
 reviewed_at TIMESTAMPTZ,
 review_note VARCHAR(1000),
 UNIQUE(tenant_id,scope_type,scope_id,role_code,username),
 CHECK((reviewed_at IS NULL AND reviewed_user_id IS NULL AND reviewed_by IS NULL AND review_note IS NULL)
 OR (reviewed_at IS NOT NULL AND reviewed_user_id IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NOT NULL))
);
CREATE INDEX idx_account_roster_scope ON account_roster_entries(tenant_id,scope_type,scope_id,role_code,imported_at);
