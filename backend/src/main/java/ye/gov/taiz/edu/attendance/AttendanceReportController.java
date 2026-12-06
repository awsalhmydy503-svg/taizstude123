package ye.gov.taiz.edu.attendance;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

@RestController
@RequestMapping("/attendance")
public class AttendanceReportController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    @org.springframework.beans.factory.annotation.Value("${taiz.database.tidb:false}")
    private boolean tidb;

    private Object reportParameter(Object value){
        if (!tidb) return value;
        if(value instanceof UUID id) return id.toString();
        if(value instanceof OffsetDateTime time) return time.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        return value;
    }
    private static final ZoneId ZONE=ZoneId.of("Asia/Aden");
    private static final Set<String> STATUSES=Set.of("present","late","absent","excused");
    public AttendanceReportController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}
    // Only current, approved school enrollments. A missing row is not evidence of absence.
    private static final String ROSTER="""
        FROM live_sessions ls
        JOIN virtual_classrooms vc ON vc.id=ls.classroom_id AND vc.room_scope='school'
        JOIN schools sc ON sc.id=vc.school_id AND sc.status='active'
        JOIN tenants te ON te.id=sc.tenant_id AND te.is_active
        JOIN class_sections cs ON cs.id=vc.class_section_id AND cs.school_id=sc.id
        JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=sc.tenant_id AND ay.is_current
        JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=sc.tenant_id
        JOIN courses c ON c.id=vc.course_id AND c.school_id=sc.id AND c.class_section_id=cs.id AND c.academic_year_id=ay.id
        JOIN teachers t ON t.id=vc.lecturer_id AND t.school_id=sc.id
        JOIN users tu ON tu.id=t.user_id AND tu.tenant_id=sc.tenant_id
        JOIN enrollments e ON e.class_section_id=cs.id AND e.school_id=sc.id AND e.academic_year_id=ay.id AND e.grade_id=g.id AND e.status='approved'
          AND (e.approved_at IS NULL OR e.approved_at<=COALESCE(ls.actual_start,ls.scheduled_start))
        JOIN students st ON st.id=e.student_id AND st.school_id=sc.id AND st.enrollment_status='active'
        JOIN users su ON su.id=st.user_id AND su.tenant_id=sc.tenant_id AND su.school_id=sc.id
        LEFT JOIN attendance_records ar ON ar.student_id=st.id AND ar.session_id=ls.id AND ar.school_id=sc.id
        """;
    private static final String STAFF=" AND sc.id=? AND (?='school_principal' OR (?='lecturer' AND t.user_id=?)) ";
    private static final String VIEWER_SCOPE="""
        AND EXISTS (SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id
          JOIN roles r ON r.id=ur.role_id
          WHERE u.id=? AND u.tenant_id=sc.tenant_id AND u.account_status='active' AND r.code=?
            AND (r.code='guardian' OR u.school_id=sc.id) AND
        """+ye.gov.taiz.edu.security.ActiveRoleService.VALID_SCOPE+") ";
    static LocalDate[] dates(LocalDate anchor,String period){
        if(anchor==null||period==null)throw new IllegalArgumentException("حدد تاريخ التقرير والفترة");
        return switch(period){
            case "day" -> new LocalDate[]{anchor,anchor.plusDays(1)};
            case "week" -> {var start=anchor.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));yield new LocalDate[]{start,start.plusDays(7)};}
            case "month" -> {var start=anchor.withDayOfMonth(1);yield new LocalDate[]{start,start.plusMonths(1)};}
            default -> throw new IllegalArgumentException("فترة التقرير غير صالحة");
        };
    }
    @GetMapping("/report")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER','SCHOOL_PRINCIPAL','GUARDIAN')")
    @Transactional(readOnly=true)
    public Map<String,Object> report(@AuthenticationPrincipal TaizUserPrincipal p,
       @RequestParam LocalDate date,@RequestParam(defaultValue="week") String period,
       @RequestParam(required=false) UUID studentId,@RequestParam(defaultValue="") String search,
       @RequestParam(defaultValue="0") int page){
        if(p==null||p.tenantId()==null||p.userId()==null||p.roleCode()==null||page<0||page>100000||search==null||search.length()>100)
            throw new IllegalArgumentException("بيانات التقرير غير صالحة");
        var range=dates(date,period);
        var args=new ArrayList<Object>();
        args.add(p.tenantId());args.add(range[0].atStartOfDay(ZONE).toOffsetDateTime());args.add(range[1].atStartOfDay(ZONE).toOffsetDateTime());
        String where=" WHERE sc.tenant_id=? AND ls.scheduled_start>=? AND ls.scheduled_start<? AND ls.session_status IN ('live','ended') ";
        switch(p.roleCode()){
            case "school_principal","lecturer" -> {if(p.schoolId()==null)throw new TenantAccessException("لا توجد مدرسة");where+=STAFF;Collections.addAll(args,p.schoolId(),p.roleCode(),p.roleCode(),p.userId());}
            case "student" -> {if(p.schoolId()==null)throw new TenantAccessException("لا توجد مدرسة");where+=" AND sc.id=? AND st.user_id=? ";Collections.addAll(args,p.schoolId(),p.userId());}
            case "guardian" -> {
                if(studentId==null)throw new IllegalArgumentException("اختر الابن الموثق");
                where+="""
                  AND st.id=? AND EXISTS(SELECT 1 FROM guardian_student_links l
                    JOIN guardians gd ON gd.id=l.guardian_id AND gd.verified_identity
                    JOIN users gu ON gu.id=gd.user_id AND gu.tenant_id=sc.tenant_id AND gu.account_status='active'
                    WHERE l.student_id=st.id AND l.school_id=sc.id AND l.verification_status='verified' AND gu.id=?)
                  """;
                Collections.addAll(args,studentId,p.userId());
            }
            default -> throw new TenantAccessException("غير مصرح");
        }
        where+=VIEWER_SCOPE;
        Collections.addAll(args,p.userId(),p.roleCode());
        if(!search.isBlank()){
            String function=tidb ? "INSTR" : "strpos";
            where+=" AND ("+function+"(su.full_name_ar,?)>0 OR "+function+"(st.student_number,?)>0) ";
            Collections.addAll(args,search.trim(),search.trim());
        }
        String query="""
          WITH roster AS (
           SELECT ls.id AS session_id,st.id AS student_id,st.student_number,su.full_name_ar AS student_name,
             g.name_ar AS grade_name,cs.section_name,vc.title_ar AS lesson_title,tu.full_name_ar AS teacher_name,
             ls.scheduled_start,ls.session_status,COALESCE(ar.status,'unreviewed') AS status,ar.recorded_at
          """+ROSTER+where+"""
          )
          SELECT *,COUNT(*) OVER() AS total,
             COUNT(CASE WHEN status='present' THEN 1 END) OVER() AS present_count,
             COUNT(CASE WHEN status='late' THEN 1 END) OVER() AS late_count,
             COUNT(CASE WHEN status='absent' THEN 1 END) OVER() AS absent_count,
             COUNT(CASE WHEN status='excused' THEN 1 END) OVER() AS excused_count,
             COUNT(CASE WHEN status='unreviewed' THEN 1 END) OVER() AS unreviewed_count
          FROM roster ORDER BY scheduled_start DESC,session_id,student_number,student_id LIMIT 100 OFFSET ?
          """;
        args.add(page*100L);
        var rows=db.queryForList(query,args.stream().map(this::reportParameter).toArray());
        var counts=new LinkedHashMap<String,Object>();
        for(String k:List.of("total","present_count","late_count","absent_count","excused_count","unreviewed_count"))
            counts.put(k,rows.isEmpty()?0:rows.getFirst().get(k));
        for(var row:rows)for(String k:counts.keySet())row.remove(k);
        return Map.of("rows",rows,"counts",counts,"from",range[0],"to",range[1].minusDays(1),"page",page);
    }
    public record Mark(UUID studentId,String status){}
    @PostMapping("/sessions/{sessionId}/mark")
    @PreAuthorize("hasAnyRole('LECTURER','SCHOOL_PRINCIPAL')")
    @Transactional
    public Map<String,Object> mark(@AuthenticationPrincipal TaizUserPrincipal p,@PathVariable UUID sessionId,@RequestBody Mark req){
        if(p==null||p.schoolId()==null||p.tenantId()==null||req==null||req.studentId()==null||req.status()==null||!STATUSES.contains(req.status())||
           !Set.of("lecturer","school_principal").contains(p.roleCode()))
            throw new IllegalArgumentException("بيانات الرصد غير صالحة");
        var rows=db.queryForList("SELECT ls.session_status,ar.status AS previous_status "+ROSTER+
          " WHERE sc.tenant_id=? AND ls.id=? AND st.id=? AND ls.session_status IN ('live','ended') "+STAFF+" FOR UPDATE OF ls",
          p.tenantId(),sessionId,req.studentId(),p.schoolId(),p.roleCode(),p.roleCode(),p.userId());
        if(rows.isEmpty())throw new TenantAccessException("الطالب أو الحصة خارج نطاق صلاحيتك");
        if(Set.of("absent","excused").contains(req.status())&&!"ended".equals(rows.getFirst().get("session_status")))
            throw new IllegalArgumentException("اعتمد الغياب أو العذر بعد انتهاء الحصة");
        db.update("""
          INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at)
          VALUES (?,?,?,?,NOW()) ON CONFLICT(student_id,session_id) DO UPDATE SET status=EXCLUDED.status,recorded_at=NOW()
          WHERE attendance_records.school_id=EXCLUDED.school_id
          """,req.studentId(),p.schoolId(),sessionId,req.status());
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"ATTENDANCE_REVIEWED","live_sessions",sessionId,
          "{\"student_id\":\""+req.studentId()+"\",\"status\":\""+req.status()+"\"}",null);
        return Map.of("message_ar","تم حفظ حالة الحضور في سجل الحصة");
    }
}
