-- Isolated rehearsal only. Do not apply to production before full role integration.
GRANT USAGE ON SCHEMA taiz_app TO taiz_library_runtime;
GRANT SELECT(id,tenant_id,school_id,account_status) ON taiz_app.users TO taiz_library_runtime;
GRANT SELECT(id,tenant_id,status) ON taiz_app.schools TO taiz_library_runtime;
GRANT SELECT(school_id), UPDATE(created_at) ON taiz_app.school_libraries TO taiz_library_runtime;
GRANT SELECT(school_id,stage,enabled) ON taiz_app.school_studios TO taiz_library_runtime;
GRANT SELECT(id,school_id,title_ar,subject_ar,grade_code,semester,pdf_data,created_at),
 INSERT(id,school_id,title_ar,subject_ar,grade_code,semester,pdf_data,created_by),
 DELETE ON taiz_app.school_library_books TO taiz_library_runtime;
GRANT INSERT(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address) ON taiz_app.audit_logs TO taiz_library_runtime;
GRANT USAGE ON SEQUENCE taiz_app.audit_logs_id_seq TO taiz_library_runtime;

ALTER TABLE taiz_app.users ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_user_self ON taiz_app.users FOR SELECT TO taiz_library_runtime
USING (id=NULLIF(current_setting('app.current_user_id',true),'')::uuid
 AND tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid
 AND school_id=NULLIF(current_setting('app.current_school_id',true),'')::uuid AND account_status='active');
ALTER TABLE taiz_app.schools ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_school_self ON taiz_app.schools FOR SELECT TO taiz_library_runtime
USING (id=NULLIF(current_setting('app.current_school_id',true),'')::uuid
 AND tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND status='active'
 AND current_setting('app.current_role',true) IN ('school_principal','lecturer','student')
 AND EXISTS(SELECT 1 FROM taiz_app.users u WHERE u.school_id=schools.id));
ALTER TABLE taiz_app.school_libraries ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_read_scope ON taiz_app.school_libraries FOR SELECT TO taiz_library_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_libraries.school_id));
ALTER TABLE taiz_app.school_studios ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_read_scope ON taiz_app.school_studios FOR SELECT TO taiz_library_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_studios.school_id));
ALTER TABLE taiz_app.school_library_books ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_read_scope ON taiz_app.school_library_books FOR SELECT TO taiz_library_runtime
USING (EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_library_books.school_id));

-- PostgreSQL requires UPDATE privilege for SELECT FOR UPDATE. Allow the lock
-- needed for quota serialization but reject actual changes to the library row.
CREATE POLICY library_quota_lock ON taiz_app.school_libraries FOR UPDATE TO taiz_library_runtime
USING (current_setting('app.current_role',true)='school_principal' AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_libraries.school_id))
WITH CHECK (false);
CREATE POLICY library_book_insert ON taiz_app.school_library_books FOR INSERT TO taiz_library_runtime
WITH CHECK (current_setting('app.current_role',true)='school_principal'
 AND created_by=NULLIF(current_setting('app.current_user_id',true),'')::uuid
 AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_library_books.school_id));
CREATE POLICY library_book_delete ON taiz_app.school_library_books FOR DELETE TO taiz_library_runtime
USING (current_setting('app.current_role',true)='school_principal'
 AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=school_library_books.school_id));
ALTER TABLE taiz_app.audit_logs ENABLE ROW LEVEL SECURITY;
CREATE POLICY library_audit ON taiz_app.audit_logs FOR INSERT TO taiz_library_runtime
WITH CHECK (current_setting('app.current_role',true)='school_principal'
 AND actor_user_id=NULLIF(current_setting('app.current_user_id',true),'')::uuid
 AND tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid
 AND action_code IN ('LIBRARY_BOOK_CREATED','LIBRARY_BOOK_DELETED') AND target_table='school_library_books'
 AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=audit_logs.school_id));
