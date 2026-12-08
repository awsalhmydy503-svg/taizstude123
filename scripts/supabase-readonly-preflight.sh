#!/bin/sh
# Read-only connection gate. Run from a trusted backend network with psql installed.
set -eu
: "${PGHOST:?Set the exact direct or session-pooler host from Supabase Connect}"
: "${PGUSER:?Set the dedicated preflight login name}"
: "${PGSSLROOTCERT:?Set the path to the downloaded Supabase CA certificate}"
case "$PGUSER" in
  taiz_preflight_login|taiz_preflight_login.qrqmvchtfxetqxafwrin) ;;
  *) echo "FAIL: unexpected database login" >&2; exit 2 ;;
esac
case "$PGHOST" in
  db.qrqmvchtfxetqxafwrin.supabase.co|*.pooler.supabase.com) ;;
  *) echo "FAIL: unexpected database host" >&2; exit 2 ;;
esac
[ -r "$PGSSLROOTCERT" ] || { echo "FAIL: CA certificate unavailable" >&2; exit 2; }
unset PGSERVICE PGSERVICEFILE PGOPTIONS PGHOSTADDR
export PGHOST PGUSER PGSSLROOTCERT
export PGDATABASE=postgres PGPORT=5432 PGSSLMODE=verify-full PGCONNECT_TIMEOUT=10
result=$(psql -X -w -qAt -v ON_ERROR_STOP=1 <<'SQL'
BEGIN READ ONLY;
SET LOCAL statement_timeout = '10s';
WITH perms AS (
  SELECT count(*) FILTER (WHERE has_any_column_privilege(current_user,c.oid,'SELECT')) AS readable,
         count(*) FILTER (WHERE has_table_privilege(current_user,c.oid,'INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER') OR has_any_column_privilege(current_user,c.oid,'INSERT,UPDATE')) AS writable
  FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
  WHERE n.nspname='taiz_app' AND c.relkind IN ('r','p')
), school_check AS (
  SELECT count(*) AS n FROM taiz_app.schools
), district_check AS (
  SELECT count(*) AS n FROM taiz_app.districts
), migration_check AS (
  SELECT count(*) AS n FROM taiz_app.flyway_schema_history WHERE success
)
SELECT CASE WHEN
  current_user='taiz_preflight_login'
  AND session_user='taiz_preflight_login'
  AND current_setting('transaction_read_only')='on'
  AND current_setting('default_transaction_read_only')='on'
  AND has_schema_privilege(current_user,'taiz_app','USAGE')
  AND NOT has_schema_privilege(current_user,'taiz_app','CREATE')
  AND NOT has_any_column_privilege(current_user,'taiz_app.users','SELECT')
  AND NOT has_any_column_privilege(current_user,'taiz_app.students','SELECT')
  AND perms.readable=3 AND perms.writable=0
  AND school_check.n>0 AND district_check.n>0 AND migration_check.n>=25
THEN 'PASS' ELSE 'FAIL' END
FROM perms, school_check, district_check, migration_check;
ROLLBACK;
SQL
)
[ "$result" = PASS ] || { echo "FAIL: connection or authorization gate" >&2; exit 1; }
echo "PASS: verified TLS connection and read-only preflight checks"
