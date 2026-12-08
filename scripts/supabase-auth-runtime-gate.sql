-- Metadata-only rehearsal gate; no application records or credentials are read.
-- Run as a database operator. Passing this gate is NOT authorization to cut over.
WITH target AS (
  SELECT oid,rolname,rolcanlogin,rolsuper,rolbypassrls,rolcreaterole,rolcreatedb,rolconfig
  FROM pg_roles WHERE rolname='taiz_auth_rehearsal_login'
), required_read(rel,col) AS (
  VALUES ('users','id'),('users','username'),('users','full_name_ar'),
  ('users','password_hash'),('users','mfa_enabled'),('users','account_status'),
  ('users','tenant_id'),('users','district_id'),('users','school_id'),
  ('users','mfa_secret_encrypted'),('users','mfa_last_step'),
  ('user_roles','user_id'),('user_roles','role_id'),('user_roles','valid_from'),
  ('user_roles','valid_until'),('user_roles','scope_type'),('user_roles','scope_id'),
  ('roles','id'),('roles','code'),('roles','hierarchy_level'),
  ('tenants','id'),('tenants','is_active'),
  ('districts','id'),('districts','tenant_id'),('districts','is_active'),
  ('schools','id'),('schools','tenant_id'),('schools','district_id'),('schools','status')
), required_audit(col) AS (
  VALUES ('actor_user_id'),('tenant_id'),('school_id'),('action_code'),
  ('target_table'),('target_id'),('new_values'),('ip_address')
), checks AS (
  SELECT 'role_exists' AS check_name, EXISTS(SELECT 1 FROM target) AS passed
  UNION ALL SELECT 'login_enabled', COALESCE((SELECT rolcanlogin FROM target),false)
  UNION ALL SELECT 'no_elevated_role', COALESCE((SELECT NOT(rolsuper OR rolbypassrls OR rolcreaterole OR rolcreatedb) FROM target),false)
  UNION ALL SELECT 'write_transactions_enabled', COALESCE((SELECT NOT ('default_transaction_read_only=on'=ANY(COALESCE(rolconfig,ARRAY[]::text[]))) FROM target),false)
  UNION ALL SELECT 'schema_usage', COALESCE((SELECT has_schema_privilege(oid,'taiz_app','USAGE') FROM target),false)
  UNION ALL SELECT 'no_schema_create', COALESCE((SELECT NOT has_schema_privilege(oid,'taiz_app','CREATE') FROM target),false)
  UNION ALL SELECT 'read:'||r.rel||'.'||r.col,
    COALESCE((SELECT has_column_privilege(t.oid,c.oid,a.attnum,'SELECT') FROM target t
      JOIN pg_namespace n ON n.nspname='taiz_app'
      JOIN pg_class c ON c.relnamespace=n.oid AND c.relname=r.rel
      JOIN pg_attribute a ON a.attrelid=c.oid AND a.attname=r.col AND NOT a.attisdropped),false)
    FROM required_read r
  UNION ALL SELECT 'write:users.mfa_last_step', COALESCE((SELECT has_column_privilege(oid,'taiz_app.users','mfa_last_step','UPDATE') FROM target),false)
  UNION ALL SELECT 'audit_insert:'||r.col, COALESCE((SELECT has_column_privilege(oid,'taiz_app.audit_logs',r.col,'INSERT') FROM target),false) FROM required_audit r
  UNION ALL SELECT 'audit_sequence_usage', COALESCE((SELECT has_sequence_privilege(oid,'taiz_app.audit_logs_id_seq','USAGE') FROM target),false)
  UNION ALL SELECT 'rls:'||c.relname, c.relrowsecurity AND EXISTS(SELECT 1 FROM pg_policy p WHERE p.polrelid=c.oid)
    FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='taiz_app' AND c.relname IN ('users','user_roles','roles','tenants','schools','districts','audit_logs')
)
SELECT count(*) AS total_checks,count(*) FILTER (WHERE passed) AS passed_checks,
  count(*) FILTER (WHERE NOT passed OR passed IS NULL) AS failed_checks,
  array_agg(check_name ORDER BY check_name) FILTER (WHERE NOT passed OR passed IS NULL) AS blockers,
  CASE WHEN count(*)=52 AND bool_and(COALESCE(passed,false)) THEN 'METADATA_READY_ONLY' ELSE 'BLOCK_ACTIVATION' END AS gate
FROM checks;
