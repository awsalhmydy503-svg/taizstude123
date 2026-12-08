-- Disposable PostgreSQL rehearsal; NOT a production migration.
-- Trusted backend sets verified transaction-local identity. Never expose this SQL login to clients.
GRANT USAGE ON SCHEMA taiz_app TO taiz_attendance_runtime;
GRANT SELECT(id,username,tenant_id,district_id,school_id,account_status,full_name_ar) ON taiz_app.users TO taiz_attendance_runtime;
GRANT SELECT(id,is_active) ON taiz_app.tenants TO taiz_attendance_runtime;
GRANT SELECT(id,tenant_id,is_active) ON taiz_app.districts TO taiz_attendance_runtime;
GRANT SELECT(user_id,role_id,valid_from,valid_until,scope_type,scope_id) ON taiz_app.user_roles TO taiz_attendance_runtime;
GRANT SELECT(id,code) ON taiz_app.roles TO taiz_attendance_runtime;
GRANT SELECT(id,tenant_id,district_id,status) ON taiz_app.schools TO taiz_attendance_runtime;
GRANT SELECT(id,tenant_id,is_current) ON taiz_app.academic_years TO taiz_attendance_runtime;
GRANT SELECT(id,school_id,academic_year_id,class_section_id,is_active) ON taiz_app.courses TO taiz_attendance_runtime;
GRANT SELECT(id,school_id,academic_year_id,section_name) ON taiz_app.class_sections TO taiz_attendance_runtime;
GRANT SELECT(id,school_id,user_id) ON taiz_app.teachers TO taiz_attendance_runtime;
GRANT SELECT(id,school_id,class_section_id,course_id,lecturer_id,room_scope,title_ar) ON taiz_app.virtual_classrooms TO taiz_attendance_runtime;
GRANT SELECT(id,classroom_id,session_status,scheduled_start), UPDATE(scheduled_start) ON taiz_app.live_sessions TO taiz_attendance_runtime;
GRANT SELECT(student_id,school_id,class_section_id,academic_year_id,status) ON taiz_app.enrollments TO taiz_attendance_runtime;
GRANT SELECT(id,school_id,user_id,student_number,enrollment_status) ON taiz_app.students TO taiz_attendance_runtime;
GRANT SELECT(id,student_id,school_id,session_id,status,recorded_at),
 INSERT(student_id,school_id,session_id,status,recorded_at),
 UPDATE(status,recorded_at) ON taiz_app.attendance_records TO taiz_attendance_runtime;
GRANT INSERT(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values) ON taiz_app.audit_logs TO taiz_attendance_runtime;
GRANT USAGE ON SEQUENCE taiz_app.audit_logs_id_seq TO taiz_attendance_runtime;

-- Private invoker predicates prevent recursive expansion of nested row policies by the planner.
-- No elevated execution privileges; all lookups remain subject to the caller's RLS.
CREATE FUNCTION taiz_app.att_policy_role_read_1(p_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_user_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((EXISTS(SELECT 1 FROM taiz_app.user_roles ur WHERE ur.role_id=p_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_role_read_1(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_role_read_1(uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_course_1(p_school_id uuid, p_is_active boolean, p_academic_year_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_school_id=NULLIF(current_setting(''app.current_school_id'',true),'''')::uuid AND p_is_active
 AND current_setting(''app.current_role'',true) IN (''lecturer'',''school_principal'')
 AND EXISTS(SELECT 1 FROM taiz_app.academic_years ay WHERE ay.id=p_academic_year_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_course_1(uuid, boolean, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_course_1(uuid, boolean, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_section_1(p_school_id uuid, p_academic_year_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_school_id=NULLIF(current_setting(''app.current_school_id'',true),'''')::uuid
 AND current_setting(''app.current_role'',true) IN (''lecturer'',''school_principal'')
 AND EXISTS(SELECT 1 FROM taiz_app.academic_years ay WHERE ay.id=p_academic_year_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_section_1(uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_section_1(uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_room_1(p_room_scope text, p_lecturer_id uuid, p_school_id uuid, p_course_id uuid, p_class_section_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_room_scope=''school'' AND EXISTS(SELECT 1 FROM taiz_app.teachers t WHERE t.id=p_lecturer_id AND t.school_id=p_school_id)
 AND EXISTS(SELECT 1 FROM taiz_app.schools s WHERE s.id=p_school_id)
 AND EXISTS(SELECT 1 FROM taiz_app.courses c JOIN taiz_app.class_sections cs ON cs.id=c.class_section_id AND cs.school_id=c.school_id AND cs.academic_year_id=c.academic_year_id
 WHERE c.id=p_course_id AND c.school_id=p_school_id AND cs.id=p_class_section_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_room_1(text, uuid, uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_room_1(text, uuid, uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_session_read_1(p_session_status text, p_classroom_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_session_status IN (''live'',''ended'') AND EXISTS(SELECT 1 FROM taiz_app.virtual_classrooms vc WHERE vc.id=p_classroom_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_session_read_1(text, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_session_read_1(text, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_session_lock_1(p_session_status text, p_classroom_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_session_status IN (''live'',''ended'') AND EXISTS(SELECT 1 FROM taiz_app.virtual_classrooms vc WHERE vc.id=p_classroom_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_session_lock_1(text, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_session_lock_1(text, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_enrollment_1(p_status text, p_school_id uuid, p_class_section_id uuid, p_academic_year_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_status=''approved'' AND p_school_id=NULLIF(current_setting(''app.current_school_id'',true),'''')::uuid
 AND EXISTS(SELECT 1 FROM taiz_app.live_sessions ls JOIN taiz_app.virtual_classrooms vc ON vc.id=ls.classroom_id
 JOIN taiz_app.courses c ON c.id=vc.course_id
 WHERE vc.school_id=p_school_id AND vc.class_section_id=p_class_section_id AND c.academic_year_id=p_academic_year_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_enrollment_1(text, uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_enrollment_1(text, uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_student_1(p_enrollment_status text, p_id uuid, p_school_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_enrollment_status=''active'' AND EXISTS(SELECT 1 FROM taiz_app.enrollments e WHERE e.student_id=p_id AND e.school_id=p_school_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_student_1(text, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_student_1(text, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_user_1(p_tenant_id uuid, p_account_status text, p_id uuid, p_school_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_user_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_tenant_id=NULLIF(current_setting(''app.current_tenant_id'',true),'''')::uuid AND p_account_status=''active'' AND
 (p_id=NULLIF(current_setting(''app.current_user_id'',true),'''')::uuid OR
 (p_school_id=NULLIF(current_setting(''app.current_school_id'',true),'''')::uuid
 AND EXISTS(SELECT 1 FROM taiz_app.students st WHERE st.user_id=p_id AND st.school_id=p_school_id)))),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_user_1(uuid, text, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_user_1(uuid, text, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_record_read_1(p_session_id uuid, p_school_id uuid, p_student_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((EXISTS(SELECT 1 FROM taiz_app.live_sessions ls JOIN taiz_app.virtual_classrooms vc ON vc.id=ls.classroom_id
 JOIN taiz_app.courses c ON c.id=vc.course_id
 JOIN taiz_app.enrollments e ON e.school_id=vc.school_id AND e.class_section_id=vc.class_section_id AND e.academic_year_id=c.academic_year_id
 JOIN taiz_app.students st ON st.id=e.student_id AND st.school_id=e.school_id
 JOIN taiz_app.users u ON u.id=st.user_id AND u.school_id=e.school_id
 WHERE ls.id=p_session_id AND e.school_id=p_school_id AND st.id=p_student_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_record_read_1(uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_record_read_1(uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_record_insert_1(p_status text, p_session_id uuid, p_school_id uuid, p_student_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_status IN (''present'',''late'',''absent'',''excused'') AND EXISTS(
 SELECT 1 FROM taiz_app.live_sessions ls JOIN taiz_app.virtual_classrooms vc ON vc.id=ls.classroom_id
 JOIN taiz_app.courses c ON c.id=vc.course_id
 JOIN taiz_app.enrollments e ON e.school_id=vc.school_id AND e.class_section_id=vc.class_section_id AND e.academic_year_id=c.academic_year_id
 JOIN taiz_app.students st ON st.id=e.student_id AND st.school_id=e.school_id
 JOIN taiz_app.users u ON u.id=st.user_id AND u.school_id=e.school_id
 WHERE ls.id=p_session_id AND e.school_id=p_school_id AND st.id=p_student_id
 AND (ls.session_status=''ended'' OR p_status IN (''present'',''late'')))),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_record_insert_1(text, uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_record_insert_1(text, uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_record_update_1(p_status text, p_session_id uuid, p_school_id uuid, p_student_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((EXISTS(SELECT 1 FROM taiz_app.live_sessions ls JOIN taiz_app.virtual_classrooms vc ON vc.id=ls.classroom_id
 JOIN taiz_app.courses c ON c.id=vc.course_id
 JOIN taiz_app.enrollments e ON e.school_id=vc.school_id AND e.class_section_id=vc.class_section_id AND e.academic_year_id=c.academic_year_id
 JOIN taiz_app.students st ON st.id=e.student_id AND st.school_id=e.school_id
 JOIN taiz_app.users u ON u.id=st.user_id AND u.school_id=e.school_id
 WHERE ls.id=p_session_id AND e.school_id=p_school_id AND st.id=p_student_id)),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_record_update_1(text, uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_record_update_1(text, uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_record_update_2(p_status text, p_session_id uuid, p_school_id uuid, p_student_id uuid) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_status IN (''present'',''late'',''absent'',''excused'') AND EXISTS(
 SELECT 1 FROM taiz_app.live_sessions ls JOIN taiz_app.virtual_classrooms vc ON vc.id=ls.classroom_id
 JOIN taiz_app.courses c ON c.id=vc.course_id
 JOIN taiz_app.enrollments e ON e.school_id=vc.school_id AND e.class_section_id=vc.class_section_id AND e.academic_year_id=c.academic_year_id
 JOIN taiz_app.students st ON st.id=e.student_id AND st.school_id=e.school_id
 JOIN taiz_app.users u ON u.id=st.user_id AND u.school_id=e.school_id
 WHERE ls.id=p_session_id AND e.school_id=p_school_id AND st.id=p_student_id
 AND (ls.session_status=''ended'' OR p_status IN (''present'',''late'')))),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_record_update_2(text, uuid, uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_record_update_2(text, uuid, uuid, uuid) TO taiz_attendance_runtime;

CREATE FUNCTION taiz_app.att_policy_audit_1(p_action_code text, p_target_table text, p_actor_user_id uuid, p_tenant_id uuid, p_school_id uuid, p_target_id uuid, p_new_values jsonb) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path=pg_catalog,taiz_app AS '
BEGIN
 IF NULLIF(current_setting(''app.current_school_id'',true),'''') IS NULL OR NULLIF(current_setting(''app.current_tenant_id'',true),'''') IS NULL THEN RETURN false; END IF;
 RETURN COALESCE((p_action_code=''ATTENDANCE_MARKED'' AND p_target_table=''attendance_records''
 AND p_actor_user_id=NULLIF(current_setting(''app.current_user_id'',true),'''')::uuid
 AND p_tenant_id=NULLIF(current_setting(''app.current_tenant_id'',true),'''')::uuid
 AND p_school_id=NULLIF(current_setting(''app.current_school_id'',true),'''')::uuid
 AND EXISTS(SELECT 1 FROM taiz_app.attendance_records ar WHERE ar.id=p_target_id AND ar.school_id=p_school_id AND ar.status=p_new_values->>''status'')),false);
END;
';
REVOKE ALL ON FUNCTION taiz_app.att_policy_audit_1(text, text, uuid, uuid, uuid, uuid, jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION taiz_app.att_policy_audit_1(text, text, uuid, uuid, uuid, uuid, jsonb) TO taiz_attendance_runtime;

-- Each command has one permissive admission policy and one mandatory restrictive predicate.
-- Do not duplicate nested predicates in both policy types: planner expansion grows exponentially.
-- Scope variables are cleared when the transaction ends. The role-validation
-- phase has a user and tenant but no role or school yet; directory metadata
-- is tenant-limited during this phase, and credential columns are never granted.
ALTER TABLE taiz_app.tenants ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_tenant ON taiz_app.tenants FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_tenant_restrict ON taiz_app.tenants AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND is_active);
ALTER TABLE taiz_app.districts ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_district ON taiz_app.districts FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_district_restrict ON taiz_app.districts AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND is_active);
ALTER TABLE taiz_app.user_roles ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_actor_roles ON taiz_app.user_roles FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_actor_roles_restrict ON taiz_app.user_roles AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (user_id=NULLIF(current_setting('app.current_user_id',true),'')::uuid);
ALTER TABLE taiz_app.roles ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_role_read ON taiz_app.roles FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_role_read_restrict ON taiz_app.roles AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_role_read_1(roles.id));
ALTER TABLE taiz_app.schools ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_school ON taiz_app.schools FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_school_restrict ON taiz_app.schools AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND status='active' AND
 (current_setting('app.current_role',true)='' OR
 (current_setting('app.current_role',true) IN ('lecturer','school_principal') AND id=NULLIF(current_setting('app.current_school_id',true),'')::uuid)));
ALTER TABLE taiz_app.academic_years ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_year ON taiz_app.academic_years FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_year_restrict ON taiz_app.academic_years AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid AND is_current
 AND current_setting('app.current_role',true) IN ('lecturer','school_principal'));
ALTER TABLE taiz_app.teachers ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_teacher ON taiz_app.teachers FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_teacher_restrict ON taiz_app.teachers AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (school_id=NULLIF(current_setting('app.current_school_id',true),'')::uuid
 AND (current_setting('app.current_role',true)='school_principal' OR
 (current_setting('app.current_role',true)='lecturer' AND user_id=NULLIF(current_setting('app.current_user_id',true),'')::uuid)));
ALTER TABLE taiz_app.courses ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_course ON taiz_app.courses FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_course_restrict ON taiz_app.courses AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_course_1(courses.school_id,courses.is_active,courses.academic_year_id));
ALTER TABLE taiz_app.class_sections ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_section ON taiz_app.class_sections FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_section_restrict ON taiz_app.class_sections AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_section_1(class_sections.school_id,class_sections.academic_year_id));
ALTER TABLE taiz_app.virtual_classrooms ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_room ON taiz_app.virtual_classrooms FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_room_restrict ON taiz_app.virtual_classrooms AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_room_1(virtual_classrooms.room_scope::text,virtual_classrooms.lecturer_id,virtual_classrooms.school_id,virtual_classrooms.course_id,virtual_classrooms.class_section_id));
ALTER TABLE taiz_app.live_sessions ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_session_read ON taiz_app.live_sessions FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_session_read_restrict ON taiz_app.live_sessions AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_session_read_1(live_sessions.session_status::text,live_sessions.classroom_id));
-- SELECT FOR UPDATE requires UPDATE permission. No actual session change is allowed.
CREATE POLICY attendance_session_lock ON taiz_app.live_sessions FOR UPDATE TO taiz_attendance_runtime
USING (true) WITH CHECK (true);
CREATE POLICY attendance_session_lock_restrict ON taiz_app.live_sessions AS RESTRICTIVE FOR UPDATE TO taiz_attendance_runtime
USING (taiz_app.att_policy_session_lock_1(live_sessions.session_status::text,live_sessions.classroom_id))
WITH CHECK (false);

ALTER TABLE taiz_app.enrollments ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_enrollment ON taiz_app.enrollments FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_enrollment_restrict ON taiz_app.enrollments AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_enrollment_1(enrollments.status::text,enrollments.school_id,enrollments.class_section_id,enrollments.academic_year_id));
ALTER TABLE taiz_app.students ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_student ON taiz_app.students FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_student_restrict ON taiz_app.students AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_student_1(students.enrollment_status::text,students.id,students.school_id));
ALTER TABLE taiz_app.users ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_user ON taiz_app.users FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_user_restrict ON taiz_app.users AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_user_1(users.tenant_id,users.account_status::text,users.id,users.school_id));

-- The complete roster relationship is checked again for every attendance row,
-- including direct SQL inserts/updates, not only in Java controller queries.
ALTER TABLE taiz_app.attendance_records ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_record_read ON taiz_app.attendance_records FOR SELECT TO taiz_attendance_runtime
USING (true);
CREATE POLICY attendance_record_read_restrict ON taiz_app.attendance_records AS RESTRICTIVE FOR SELECT TO taiz_attendance_runtime
USING (taiz_app.att_policy_record_read_1(attendance_records.session_id,attendance_records.school_id,attendance_records.student_id));
CREATE POLICY attendance_record_insert ON taiz_app.attendance_records FOR INSERT TO taiz_attendance_runtime
WITH CHECK (true);
CREATE POLICY attendance_record_insert_restrict ON taiz_app.attendance_records AS RESTRICTIVE FOR INSERT TO taiz_attendance_runtime
WITH CHECK (taiz_app.att_policy_record_insert_1(attendance_records.status::text,attendance_records.session_id,attendance_records.school_id,attendance_records.student_id));
CREATE POLICY attendance_record_update ON taiz_app.attendance_records FOR UPDATE TO taiz_attendance_runtime
USING (true) WITH CHECK (true);
CREATE POLICY attendance_record_update_restrict ON taiz_app.attendance_records AS RESTRICTIVE FOR UPDATE TO taiz_attendance_runtime
USING (taiz_app.att_policy_record_update_1(attendance_records.status::text,attendance_records.session_id,attendance_records.school_id,attendance_records.student_id))
WITH CHECK (taiz_app.att_policy_record_update_2(attendance_records.status::text,attendance_records.session_id,attendance_records.school_id,attendance_records.student_id));
ALTER TABLE taiz_app.audit_logs ENABLE ROW LEVEL SECURITY;
CREATE POLICY attendance_audit ON taiz_app.audit_logs FOR INSERT TO taiz_attendance_runtime
WITH CHECK (true);
CREATE POLICY attendance_audit_restrict ON taiz_app.audit_logs AS RESTRICTIVE FOR INSERT TO taiz_attendance_runtime
WITH CHECK (taiz_app.att_policy_audit_1(audit_logs.action_code::text,audit_logs.target_table::text,audit_logs.actor_user_id,audit_logs.tenant_id,audit_logs.school_id,audit_logs.target_id,audit_logs.new_values));
