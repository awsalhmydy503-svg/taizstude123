-- Isolated auth-only candidate. NOT a production migration.
-- The trusted backend sets transaction-local lookup/identity values. A role
-- that can issue arbitrary SQL can change them; never expose this role to clients.
-- Do not run on the shared production schema before endpoint integration.
GRANT USAGE ON SCHEMA taiz_app TO taiz_auth_runtime;
GRANT SELECT (id,username,full_name_ar,password_hash,mfa_enabled,account_status,tenant_id,district_id,school_id,mfa_secret_encrypted,mfa_last_step), UPDATE (mfa_last_step) ON taiz_app.users TO taiz_auth_runtime;
GRANT SELECT (user_id,role_id,valid_from,valid_until,scope_type,scope_id) ON taiz_app.user_roles TO taiz_auth_runtime;
GRANT SELECT (id,code,hierarchy_level) ON taiz_app.roles TO taiz_auth_runtime;
GRANT SELECT (id,is_active) ON taiz_app.tenants TO taiz_auth_runtime;
GRANT SELECT (id,tenant_id,is_active) ON taiz_app.districts TO taiz_auth_runtime;
GRANT SELECT (id,tenant_id,district_id,status) ON taiz_app.schools TO taiz_auth_runtime;
GRANT INSERT (actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address) ON taiz_app.audit_logs TO taiz_auth_runtime;
GRANT USAGE ON SEQUENCE taiz_app.audit_logs_id_seq TO taiz_auth_runtime;

ALTER TABLE taiz_app.users ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.user_roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.tenants ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.districts ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.schools ENABLE ROW LEVEL SECURITY;
ALTER TABLE taiz_app.audit_logs ENABLE ROW LEVEL SECURITY;

CREATE POLICY auth_candidate_users_read ON taiz_app.users FOR SELECT TO taiz_auth_runtime
USING (username = NULLIF(current_setting('app.login_lookup_username',true),'')
    OR (id = NULLIF(current_setting('app.current_user_id',true),'')::uuid
        AND tenant_id = NULLIF(current_setting('app.current_tenant_id',true),'')::uuid));

-- Only the MFA replay counter is granted for update. The trusted Java service
-- verifies password and TOTP before consuming a counter.
CREATE POLICY auth_candidate_mfa_update ON taiz_app.users FOR UPDATE TO taiz_auth_runtime
USING (username = NULLIF(current_setting('app.login_lookup_username',true),'')
    AND account_status='active' AND mfa_enabled)
WITH CHECK (username = NULLIF(current_setting('app.login_lookup_username',true),'')
    AND account_status='active' AND mfa_enabled);

CREATE POLICY auth_candidate_user_roles ON taiz_app.user_roles FOR SELECT TO taiz_auth_runtime
USING (EXISTS (SELECT 1 FROM taiz_app.users u WHERE u.id=user_roles.user_id));

CREATE POLICY auth_candidate_roles ON taiz_app.roles FOR SELECT TO taiz_auth_runtime
USING (EXISTS (SELECT 1 FROM taiz_app.user_roles ur WHERE ur.role_id=roles.id));

CREATE POLICY auth_candidate_tenants ON taiz_app.tenants FOR SELECT TO taiz_auth_runtime
USING (EXISTS (SELECT 1 FROM taiz_app.users u WHERE u.tenant_id=tenants.id));

CREATE POLICY auth_candidate_districts ON taiz_app.districts FOR SELECT TO taiz_auth_runtime
USING (EXISTS (SELECT 1 FROM taiz_app.users u WHERE u.district_id=districts.id AND u.tenant_id=districts.tenant_id));

CREATE POLICY auth_candidate_schools ON taiz_app.schools FOR SELECT TO taiz_auth_runtime
USING (EXISTS (SELECT 1 FROM taiz_app.users u WHERE u.school_id=schools.id AND u.tenant_id=schools.tenant_id AND u.district_id=schools.district_id));

CREATE POLICY auth_candidate_login_audit ON taiz_app.audit_logs FOR INSERT TO taiz_auth_runtime
WITH CHECK (action_code='USER_LOGIN_SUCCESS' AND target_table='users' AND target_id=actor_user_id
    AND actor_user_id=NULLIF(current_setting('app.current_user_id',true),'')::uuid
    AND tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid
    AND school_id IS NOT DISTINCT FROM NULLIF(current_setting('app.current_school_id',true),'')::uuid
    AND EXISTS (SELECT 1 FROM taiz_app.users u WHERE u.id=audit_logs.actor_user_id AND u.tenant_id=audit_logs.tenant_id AND u.school_id IS NOT DISTINCT FROM audit_logs.school_id AND u.account_status='active'));


-- Preserve the existing read-only connectivity gate after directory RLS is enabled.
-- No new grants: the preflight group already has SELECT on these directory tables.
CREATE POLICY auth_candidate_probe_districts ON taiz_app.districts FOR SELECT TO taiz_preflight USING (true);
CREATE POLICY auth_candidate_probe_schools ON taiz_app.schools FOR SELECT TO taiz_preflight USING (true);
