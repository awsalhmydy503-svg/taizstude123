# Supabase cutover rehearsal — scope and acceptance

The private-schema integration test uses an ephemeral PostgreSQL 17 container.
A NOLOGIN, non-owner database role is granted only the columns needed for the
synthetic lecturer login, MFA replay guard and login audit. Fixture-specific
RLS policies must not be applied to the production schema. The test exercises
the effective role through a transaction-local role switch, not an external
Supabase login or TLS connection.

The new GET /api/v1/auth/readiness endpoint checks database connectivity and
Redis PING. HTTP 200 is a dependency readiness signal, not proof of successful
authentication. HTTP 503 means that the login dependencies are not ready.

Production cutover remains blocked until the actual application runtime role,
tenant policies for all endpoints (including anonymous registration), external
TLS with certificate verification, Redis connectivity, real source/target
parity under a write freeze, secret provisioning, and rollback are verified.
Never use an owner or BYPASSRLS account as the production application role.
