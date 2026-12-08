# Backend-to-Supabase read-only TLS verification

This one-shot probe runs on the existing Render JVM only when
TAIZ_SUPABASE_PROBE_ENABLED=true. It never switches the primary Spring
DataSource. The NOLOGIN role taiz_backend_probe_login was provisioned
with membership in taiz_preflight; it must remain read-only and must
never receive access to students or users.

Before enabling:
1. Set a unique strong password and enable LOGIN for the dedicated
   probe role using the database administration interface. Do not commit
   the password or send it in chat.
2. In Render, add TAIZ_SUPABASE_PROBE_PASSWORD as a protected environment
   variable, and add the Supabase CA downloaded from the project's SSL
   configuration as secret file prod-ca-2021.crt.
3. Set TAIZ_SUPABASE_PROBE_CA_PATH=/etc/secrets/prod-ca-2021.crt and
   TAIZ_SUPABASE_PROBE_ENABLED=true; deploy normally.
4. Confirm TAIZ_SUPABASE_PROBE=PASS in backend application logs.
   Missing configuration or failed permission/connection checks do not
   change the primary database. Disable the probe when finished.

This is a verified-identity JDBC read-only preflight, not a full cutover.
Production activation still requires a separately reviewed runtime role
and complete authorization policies, credential and MFA continuity,
final source/target synchronization under a write freeze, and rollback.
