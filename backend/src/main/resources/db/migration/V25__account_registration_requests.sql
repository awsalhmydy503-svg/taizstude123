CREATE TABLE account_registration_requests (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 tenant_id UUID NOT NULL REFERENCES tenants(id),
 scope_type VARCHAR(20) NOT NULL CHECK(scope_type IN ('school','district','governorate')),
 scope_id UUID NOT NULL,
 role_code VARCHAR(40) NOT NULL CHECK(role_code IN ('student','lecturer','guardian','school_principal','district_director','supervisor','governorate_admin','central_ops','exam_committee','noc_soc_engineer')),
 username VARCHAR(128) NOT NULL,
 full_name_ar VARCHAR(250) NOT NULL,
 normalized_name VARCHAR(250) NOT NULL,
 tracking_hash CHAR(64) NOT NULL UNIQUE,
 request_status VARCHAR(30) NOT NULL DEFAULT 'pending' CHECK(request_status IN ('pending','approved','returned_for_correction','rejected')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 reviewed_at TIMESTAMPTZ,
 reviewed_by UUID REFERENCES users(id),
 reviewed_roster_id UUID REFERENCES account_roster_entries(id),
 review_note VARCHAR(1000),
 CHECK((request_status='pending' AND reviewed_at IS NULL AND reviewed_by IS NULL AND review_note IS NULL AND reviewed_roster_id IS NULL)
    OR (request_status<>'pending' AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NOT NULL)),
 CHECK((request_status='approved')=(reviewed_roster_id IS NOT NULL))
);
CREATE INDEX idx_account_registration_scope ON account_registration_requests(tenant_id,scope_type,scope_id,role_code,request_status,created_at);
CREATE UNIQUE INDEX idx_account_registration_approved_roster ON account_registration_requests(reviewed_roster_id) WHERE reviewed_roster_id IS NOT NULL;
CREATE INDEX idx_roster_name ON account_roster_entries(tenant_id,scope_type,scope_id,role_code,normalized_name);
