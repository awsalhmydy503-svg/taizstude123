CREATE TABLE account_activation_invites (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 request_id UUID NOT NULL UNIQUE REFERENCES account_registration_requests(id),
 token_hash CHAR(64) NOT NULL UNIQUE,
 user_id UUID NOT NULL UNIQUE REFERENCES users(id),
 issued_by UUID NOT NULL REFERENCES users(id),
 issued_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 expires_at TIMESTAMPTZ NOT NULL,
 consumed_at TIMESTAMPTZ,
 CHECK(expires_at>issued_at)
);
