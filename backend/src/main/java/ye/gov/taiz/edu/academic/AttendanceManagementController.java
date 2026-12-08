package ye.gov.taiz.edu.academic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/attendance/manage")
@PreAuthorize("hasAnyRole('LECTURER','SCHOOL_PRINCIPAL')")
public class AttendanceManagementController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.attendance-transaction-scope:false}")
    private boolean attendanceTransactionScope;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.scoped-runtime-roles:false}")
    private boolean scopedRuntimeRoles;

    private void installScope(TaizUserPrincipal p) {
        if (!attendanceTransactionScope && !scopedRuntimeRoles) return;
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if(p.userId()==null || p.tenantId()==null || auth==null || !auth.isAuthenticated() || !p.equals(auth.getPrincipal()))
            throw new TenantAccessException("نطاق المصادقة غير صالح");
        var source=java.util.Objects.requireNonNull(db.getDataSource());
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Attendance requires a transaction");
        db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            var target=org.springframework.jdbc.datasource.DataSourceUtils.getTargetConnection(connection);
            if(connection.getAutoCommit() || !org.springframework.jdbc.datasource.DataSourceUtils.isConnectionTransactional(target,source))
                throw new IllegalStateException("Attendance requires the bound database connection");
            db.queryForObject("""
                SELECT set_config('app.login_lookup_username','',true),
                       set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),
                       set_config('app.current_role',?,true),set_config('app.current_district_id',?,true),set_config('app.current_school_id',?,true)
                """,(rs,n)->Boolean.TRUE,p.userId().toString(),p.tenantId().toString(),p.roleCode(),
                p.districtId()==null?"":p.districtId().toString(),p.schoolId().toString());
            return true;
        });
        if(scopedRuntimeRoles) ye.gov.taiz.edu.security.ScopedRuntimeRole.ATTENDANCE.activate(db);
    }

    public AttendanceManagementController(JdbcTemplate db,ActiveRoleService roles){this.db=db;this.roles=roles;}
    private void authorize(TaizUserPrincipal p){
        if(p==null||p.roleCode()==null||!Set.of("lecturer","school_principal").contains(p.roleCode())
            ||p.schoolId()==null||!roles.isActive(p))throw new TenantAccessException("لا توجد صلاحية نشطة لإدارة الحضور");
        installScope(p);
    }
    private static final String SCOPE="""
        FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
        JOIN courses c ON c.id=vc.course_id AND c.school_id=vc.school_id AND c.class_section_id=vc.class_section_id
        JOIN class_sections cs ON cs.id=vc.class_section_id AND cs.school_id=vc.school_id AND cs.academic_year_id=c.academic_year_id
        JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
        JOIN schools s ON s.id=vc.school_id AND s.status='active' AND s.tenant_id=ay.tenant_id
        JOIN teachers t ON t.id=vc.lecturer_id AND t.school_id=s.id
        WHERE vc.room_scope='school' AND ls.session_status IN ('live','ended') AND c.is_active
        AND s.id=? AND s.tenant_id=? AND (?='school_principal' OR t.user_id=?)
        """;
    @GetMapping("/sessions")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> sessions(@AuthenticationPrincipal TaizUserPrincipal p){
        authorize(p);
        return db.queryForList("SELECT ls.id,vc.title_ar,cs.section_name,ls.session_status,ls.scheduled_start "+SCOPE+
            " ORDER BY ls.scheduled_start DESC,ls.id LIMIT 100",p.schoolId(),p.tenantId(),p.roleCode(),p.userId());
    }
    private Map<String,Object> session(UUID id,TaizUserPrincipal p,boolean lock){
        authorize(p);
        var rows=db.queryForList("SELECT vc.class_section_id,c.academic_year_id,ls.session_status "+SCOPE+
            " AND ls.id=?"+(lock?" FOR UPDATE OF ls":""),p.schoolId(),p.tenantId(),p.roleCode(),p.userId(),id);
        if(rows.size()!=1)throw new TenantAccessException("الحصة خارج نطاق الصلاحية");
        return rows.getFirst();
    }
    private static final String ROSTER="""
        FROM enrollments e JOIN students st ON st.id=e.student_id AND st.school_id=e.school_id
        JOIN users u ON u.id=st.user_id AND u.school_id=e.school_id
        WHERE e.school_id=? AND u.tenant_id=? AND e.class_section_id=? AND e.academic_year_id=?
        AND e.status='approved' AND st.enrollment_status='active' AND u.account_status='active'
        """;
    @GetMapping("/sessions/{id}")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> roster(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        var s=session(id,p,false);
        return db.queryForList("""
            SELECT DISTINCT st.id AS student_id,st.student_number,u.full_name_ar AS student_name_ar,
              (SELECT ar.status FROM attendance_records ar WHERE ar.student_id=st.id AND ar.session_id=? AND ar.school_id=e.school_id) AS status
            """+ROSTER+" ORDER BY student_name_ar,student_id",id,p.schoolId(),p.tenantId(),s.get("class_section_id"),s.get("academic_year_id"));
    }
    public record Mark(UUID studentId,String status,String expectedStatus){}
    @PutMapping("/sessions/{id}")
    @Transactional
    public Map<String,Object> mark(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@RequestBody Mark request){
        var s=session(id,p,true);
        if(request==null||request.studentId()==null||request.status()==null||!Set.of("present","late","absent","excused").contains(request.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"حالة الحضور غير صالحة");
        if("live".equals(s.get("session_status"))&&Set.of("absent","excused").contains(request.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"يُرصد الغياب والعذر بعد انتهاء الحصة");
        if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 "+ROSTER+" AND st.id=?)",Boolean.class,
            p.schoolId(),p.tenantId(),s.get("class_section_id"),s.get("academic_year_id"),request.studentId())))
            throw new TenantAccessException("الطالب خارج كشف الشعبة");
        var previous=db.queryForList("SELECT id,status FROM attendance_records WHERE student_id=? AND session_id=? AND school_id=?",
            request.studentId(),id,p.schoolId());
        String old=previous.isEmpty()?null:(String)previous.getFirst().get("status");
        if(!Objects.equals(old,request.expectedStatus()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"تغير سجل الحضور؛ حدّث الكشف أولاً");
        if(Objects.equals(old,request.status()))return Map.of("status",old);
        UUID record=db.queryForObject("""
            INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at)
            VALUES (?,?,?,?,NOW())
            ON CONFLICT(student_id,session_id) DO UPDATE SET status=EXCLUDED.status,recorded_at=NOW()
            WHERE attendance_records.school_id=EXCLUDED.school_id
            RETURNING id
            """,UUID.class,request.studentId(),p.schoolId(),id,request.status());
        db.update("""
            INSERT INTO audit_logs(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values)
            VALUES (?,?,?,'ATTENDANCE_MARKED','attendance_records',?,jsonb_build_object('previous',CAST(? AS text),'status',CAST(? AS text)))
            """,p.userId(),p.tenantId(),p.schoolId(),record,old,request.status());
        return Map.of("status",request.status());
    }
}
