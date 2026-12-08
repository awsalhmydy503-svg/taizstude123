# Supabase private-schema integration (not active in production)

The copied database lives in `taiz_app`, not the API-exposed `public` schema. The production backend remains on Render PostgreSQL. Enable the `supabase` Spring profile only after a rehearsal passes.

- Use the exact direct or shared session-pooler host from the Supabase Connect dialog (session mode, port 5432, if IPv4 is necessary). Keep SSL certificate verification enabled; download the project's CA certificate into a server-side secret file.
- Set TAIZ_SUPABASE_JDBC_URL (no credentials or connection option overrides in the URL), TAIZ_SUPABASE_DB_USER, TAIZ_SUPABASE_DB_PASSWORD, TAIZ_SUPABASE_CA_PATH in the server's protected environment. Never set them in NEXT_PUBLIC variables, commit them, or include them in workflow output.
- The NOLOGIN `taiz_preflight` role is intentionally limited to SELECT on districts, schools and flyway_schema_history. It cannot read users or change rows. It is NOT the runtime role. A separate least-privilege runtime role and secure credential provisioning must be designed and verified before activation.
- The source's application role owns its tables and therefore bypasses non-forced RLS. Do not assume a non-owner replacement will behave identically. Verify all role and tenant isolation cases under the intended runtime identity; do not grant broad bypass permissions to fix failed tests.
- Flyway is off in this explicit profile to prevent startup migrations against the copied snapshot. Verify the copied history against the exact deployed migration checksums and apply future migrations separately with a reviewed owner role.
- Before cutover: validate TLS and JDBC connectivity; run isolated integration and role tests using synthetic accounts; verify MFA and JWT secret continuity without exposing secrets; reconcile changes since the snapshot, quiesce writes, validate hashes/counts and sequences; document rollback and avoid divergent writes.
- Moving the database does not prevent a sleeping free Render JVM. A separate serverless runtime migration and load testing are necessary to address login cold starts.
