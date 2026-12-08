-- Disposable schema rehearsal only; not a production migration.
-- The backend validates the authenticated principal before setting transaction scope.
GRANT USAGE ON SCHEMA taiz_app TO taiz_school_platform_runtime;
GRANT SELECT (id,tenant_id,district_id,name_ar,ministry_code,education_stage,status) ON taiz_app.schools TO taiz_school_platform_runtime;
GRANT SELECT (school_id,created_at) ON taiz_app.school_platforms TO taiz_school_platform_runtime;
GRANT SELECT (school_id,stage,enabled) ON taiz_app.school_studios TO taiz_school_platform_runtime;
GRANT SELECT (school_id) ON taiz_app.school_libraries TO taiz_school_platform_runtime;
-- ON CONFLICT DO UPDATE reads EXCLUDED.registered_by; PostgreSQL requires SELECT on it.
GRANT SELECT (school_id,platform_url,verification_status,registered_by), INSERT (school_id,platform_url,registered_by),
 UPDATE (platform_url,registered_by,verification_status,updated_at)
 ON taiz_app.school_external_platforms TO taiz_school_platform_runtime;
GRANT INSERT (actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address)
 ON taiz_app.audit_logs TO taiz_school_platform_runtime;
GRANT USAGE ON SEQUENCE taiz_app.audit_logs_id_seq TO taiz_school_platform_runtime;

ALTER TABLE taiz_app.schools ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_school_scope ON taiz_app.schools FOR SELECT TO taiz_school_platform_runtime
USING (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND
 (current_setting('app.current_role',true) IN ('governorate_admin','central_ops') OR
  (current_setting('app.current_role',true)='district_director' AND district_id=NULLIF(current_setting('app.current_district_id',true),'')::uuid) OR
  (current_setting('app.current_role',true)='school_principal' AND id=NULLIF(current_setting('app.current_school_id',true),'')::uuid)));
ALTER TABLE taiz_app.school_platforms ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_read_scope ON taiz_app.school_platforms FOR SELECT TO taiz_school_platform_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_platforms.school_id));
ALTER TABLE taiz_app.school_studios ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_read_scope ON taiz_app.school_studios FOR SELECT TO taiz_school_platform_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_studios.school_id));
ALTER TABLE taiz_app.school_libraries ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_read_scope ON taiz_app.school_libraries FOR SELECT TO taiz_school_platform_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_libraries.school_id));
ALTER TABLE taiz_app.school_external_platforms ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_read_scope ON taiz_app.school_external_platforms FOR SELECT TO taiz_school_platform_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_external_platforms.school_id));
CREATE POLICY platform_register ON taiz_app.school_external_platforms FOR INSERT TO taiz_school_platform_runtime WITH CHECK (current_setting('app.current_role',true) IN ('governorate_admin','central_ops','district_director') AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_external_platforms.school_id) AND registered_by=NULLIF(current_setting('app.current_user_id',true),'')::uuid AND verification_status='pending_review');
CREATE POLICY platform_update ON taiz_app.school_external_platforms FOR UPDATE TO taiz_school_platform_runtime USING (current_setting('app.current_role',true) IN ('governorate_admin','central_ops','district_director') AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_external_platforms.school_id)) WITH CHECK (current_setting('app.current_role',true) IN ('governorate_admin','central_ops','district_director') AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_external_platforms.school_id) AND registered_by=NULLIF(current_setting('app.current_user_id',true),'')::uuid AND verification_status='pending_review');
ALTER TABLE taiz_app.audit_logs ENABLE ROW LEVEL SECURITY;
CREATE POLICY platform_audit ON taiz_app.audit_logs FOR INSERT TO taiz_school_platform_runtime WITH CHECK (current_setting('app.current_role',true) IN ('governorate_admin','central_ops','district_director') AND actor_user_id=NULLIF(current_setting('app.current_user_id',true),'')::uuid AND tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND action_code='EXTERNAL_PLATFORM_REGISTERED' AND target_table='school_external_platforms' AND target_id=school_id AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=audit_logs.school_id));
