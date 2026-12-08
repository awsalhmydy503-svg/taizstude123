-- Run as the database operator, not as the application login.
-- This checks metadata only. No credential values or user records are selected.
-- A failed check prevents activating the existing Spring Boot auth controller.
BEGIN READ ONLY;
WITH target AS (
  SELECT 'taiz_auth_rehearsal_login'::name AS role_name
), checks AS (
  SELECT 'login_enabled' AS check_name, r.rolcanlogin AS passed
    FROM pg_roles r JOIN target t ON r.rolname=t.role_name
  UNION ALL SELECT 'not_superuser_or_rls_bypass',
    NOT (r.rolsuper OR r.rolbypassrls OR r.rolcreaterole OR r.rolcreatedb)
    FROM pg_roles r JOIN target t ON r.rolname=t.role_name
  UNION ALL SELECT 'schema_usage', has_schema_privilege(role_name,'taiz_app','USAGE') FROM target
  UNION ALL SELECT 'no_schema_creation', NOT has_schema_privilege(role_name,'taiz_app','CREATE') FROM target
  UNION ALL SELECT 'password_verification_column', has_column_privilege(role_name,'taiz_app.users','password_hash','SELECT') FROM target
  UNION ALL SELECT 'encrypted_mfa_column', has_column_privilege(role_name,'taiz_app.users','mfa_secret_encrypted','SELECT') FROM target
  UNION ALL SELECT 'mfa_replay_step_read', has_column_privilege(role_name,'taiz_app.users','mfa_last_step','SELECT') FROM target
  UNION ALL SELECT 'mfa_replay_step_update', has_column_privilege(role_name,'taiz_app.users','mfa_last_step','UPDATE') FROM target
  UNION ALL SELECT 'login_audit_insert',
    bool_and(has_column_privilege(role_name,'taiz_app.audit_logs',col,'INSERT'))
    FROM target CROSS JOIN unnest(ARRAY['actor_user_id','tenant_id','school_id','action_code','target_table','target_id','new_values','ip_address']) AS cols(col)
  UNION ALL SELECT 'audit_sequence_usage', has_sequence_privilege(role_name,'taiz_app.audit_logs_id_seq','USAGE') FROM target
)
SELECT check_name, passed, CASE WHEN bool_and(passed) OVER () AND count(*) OVER ()=10
 THEN 'METADATA_READY_ONLY' ELSE 'BLOCK_ACTIVATION' END AS activation_gate
FROM checks ORDER BY check_name;
ROLLBACK;
