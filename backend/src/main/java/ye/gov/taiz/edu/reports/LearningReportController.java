package ye.gov.taiz.edu.reports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/learning-reports")
public class LearningReportController {
    private final JdbcTemplate db;
    public LearningReportController(JdbcTemplate db){this.db=db;}
    record AttendanceWindow(String period, OffsetDateTime start, OffsetDateTime end) {}
    static AttendanceWindow attendanceWindow(String period, LocalDate today) {
        ZoneId zone=ZoneId.of("Asia/Aden");
        LocalDate first;
        LocalDate end;
        switch(period) {
            case "all": return new AttendanceWindow(period,null,null);
            case "day": first=today; end=today.plusDays(1); break;
            case "week": first=today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY)); end=first.plusWeeks(1); break;
            case "month": first=today.withDayOfMonth(1); end=first.plusMonths(1); break;
            default: throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"فترة الحضور غير صالحة");
        }
        return new AttendanceWindow(period,first.atStartOfDay(zone).toOffsetDateTime(),end.atStartOfDay(zone).toOffsetDateTime());
    }
    @GetMapping("/schools")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SUPERVISOR','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Map<String,Object> schools(@AuthenticationPrincipal TaizUserPrincipal p, @RequestParam(defaultValue="all") String attendancePeriod){
        if(p==null||p.tenantId()==null||p.roleCode()==null||!Set.of("governorate_admin","central_ops","district_director","supervisor","school_principal").contains(p.roleCode()))
            throw new TenantAccessException("غير مصرح بالتقارير");
        String role=p.roleCode();
        if((Set.of("district_director","supervisor").contains(role)&&p.districtId()==null)||("school_principal".equals(role)&&p.schoolId()==null))
            throw new TenantAccessException("الحساب غير مرتبط بالنطاق المطلوب");
        if(!Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
              JOIN tenants t ON t.id=u.tenant_id AND t.is_active
              WHERE u.id=? AND u.tenant_id=? AND u.account_status='active' AND r.code=?
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW())
                AND ((r.code IN ('governorate_admin','central_ops') AND ur.scope_type='governorate' AND ur.scope_id=u.tenant_id)
                  OR (r.code IN ('district_director','supervisor') AND u.district_id=CAST(? AS uuid) AND ur.scope_type='district' AND ur.scope_id=u.district_id)
                  OR (r.code='school_principal' AND u.school_id=CAST(? AS uuid) AND ur.scope_type='school' AND ur.scope_id=u.school_id)))
            """,Boolean.class,p.userId(),p.tenantId(),role,p.districtId(),p.schoolId())))
            throw new TenantAccessException("صلاحية التقارير غير نشطة");
        var years=db.queryForList("SELECT id,code,name_ar FROM academic_years WHERE tenant_id=? AND is_current",p.tenantId());
        if(years.size()!=1)throw new IllegalArgumentException("يجب تحديد عام دراسي حالي واحد");
        var year=years.getFirst();
        var window=attendanceWindow(attendancePeriod, LocalDate.now(ZoneId.of("Asia/Aden")));
        var data=db.queryForList("""
            WITH scoped AS (
              SELECT s.id,s.name_ar,s.district_id,d.name_ar AS district_name
              FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id AND d.is_active
              WHERE s.tenant_id=? AND s.status='active' AND
                (? IN ('governorate_admin','central_ops')
                 OR (?='district_director' AND s.district_id=CAST(? AS uuid))
                 OR (?='school_principal' AND s.id=CAST(? AS uuid))
                 OR (?='supervisor' AND s.district_id=CAST(? AS uuid) AND EXISTS(
                   SELECT 1 FROM supervisor_assignments sa JOIN supervisors sup ON sup.id=sa.supervisor_id
                   WHERE sa.school_id=s.id AND sup.user_id=?)))
            ), yr AS (SELECT CAST(? AS uuid) AS id),
            enrolled AS (
              SELECT e.student_id,e.school_id,e.class_section_id,e.grade_id
              FROM enrollments e JOIN yr ON e.academic_year_id=yr.id JOIN scoped s ON s.id=e.school_id
              JOIN students st ON st.id=e.student_id AND st.school_id=s.id AND st.enrollment_status='active'
              JOIN users u ON u.id=st.user_id AND u.school_id=s.id AND u.tenant_id=? AND u.account_status='active'
              JOIN class_sections cs ON cs.id=e.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=yr.id AND cs.grade_id=e.grade_id
              WHERE e.status='approved'
            ), active_courses AS (
              SELECT c.id,c.school_id,c.class_section_id FROM courses c JOIN scoped s ON s.id=c.school_id
              JOIN yr ON c.academic_year_id=yr.id JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=yr.id
              WHERE c.is_active
            ), enrollment_counts AS (
              SELECT school_id,COUNT(*) AS enrolled_students FROM enrolled GROUP BY school_id
            ), lessons AS (
              SELECT c.school_id,COUNT(*) AS ended_lessons
              FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
              JOIN active_courses c ON c.id=vc.course_id AND c.school_id=vc.school_id AND c.class_section_id=vc.class_section_id
              WHERE ls.session_status='ended' AND vc.room_scope='school' GROUP BY c.school_id
            ), attendance AS (
              SELECT c.school_id,COUNT(*) FILTER(WHERE ar.status='present') AS present_records,
                COUNT(*) FILTER(WHERE ar.status='late') AS late_records,
                COUNT(*) FILTER(WHERE ar.status='absent') AS absent_records,
                COUNT(*) FILTER(WHERE ar.status='excused') AS excused_records,
                COUNT(*) AS attendance_records
              FROM attendance_records ar JOIN enrolled en ON en.student_id=ar.student_id AND en.school_id=ar.school_id
              JOIN live_sessions ls ON ls.id=ar.session_id AND ls.session_status='ended'
              JOIN virtual_classrooms vc ON vc.id=ls.classroom_id AND vc.school_id=en.school_id AND vc.class_section_id=en.class_section_id AND vc.room_scope='school'
              JOIN active_courses c ON c.id=vc.course_id AND c.school_id=en.school_id AND c.class_section_id=en.class_section_id
              WHERE (CAST(? AS timestamptz) IS NULL OR COALESCE(ls.actual_start,ls.scheduled_start)>=CAST(? AS timestamptz))
                AND (CAST(? AS timestamptz) IS NULL OR COALESCE(ls.actual_start,ls.scheduled_start)<CAST(? AS timestamptz))
              GROUP BY c.school_id
            ), homework AS (
              SELECT c.school_id,COUNT(*) AS homework_count FROM school_homework h JOIN active_courses c ON c.id=h.course_id GROUP BY c.school_id
            ), submissions AS (
              SELECT c.school_id,COUNT(*) AS homework_submitted,COUNT(*) FILTER(WHERE hs.score IS NOT NULL) AS homework_graded
              FROM homework_submissions hs JOIN school_homework h ON h.id=hs.homework_id JOIN active_courses c ON c.id=h.course_id
              JOIN enrolled en ON en.student_id=hs.student_id AND en.school_id=c.school_id AND en.class_section_id=c.class_section_id
              GROUP BY c.school_id
            ), practice AS (
              SELECT c.school_id,COUNT(*) AS practice_attempts
              FROM practice_attempts a JOIN practice_quizzes q ON q.id=a.quiz_id JOIN active_courses c ON c.id=q.course_id
              JOIN enrolled en ON en.student_id=a.student_id AND en.school_id=c.school_id AND en.class_section_id=c.class_section_id
              GROUP BY c.school_id
            ), official AS (
              SELECT en.school_id,COUNT(*) AS published_results,COUNT(DISTINCT eg.student_id) AS distinct_result_students,
                SUM(eg.final_score) AS marks_earned,SUM(e.total_marks) AS marks_possible
              FROM exam_grades eg JOIN exam_sessions es ON es.id=eg.exam_session_id AND es.student_id=eg.student_id AND es.school_id=eg.school_id
              JOIN enrolled en ON en.student_id=eg.student_id AND en.school_id=eg.school_id
              JOIN exams e ON e.id=es.exam_id AND e.tenant_id=? AND e.status='published'
              JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id AND sub.grade_id=en.grade_id
              JOIN yr ON yr.id=e.academic_year_id
              WHERE eg.is_published AND (e.exam_scope='central' OR e.school_id=en.school_id)
                AND e.total_marks>0 AND eg.final_score BETWEEN 0 AND e.total_marks
              GROUP BY en.school_id
            )
            SELECT s.id,s.name_ar,s.district_id,s.district_name,
              COALESCE(en.enrolled_students,0) AS enrolled_students,COALESCE(l.ended_lessons,0) AS ended_lessons,
              COALESCE(a.present_records,0) AS present_records,COALESCE(a.attendance_records,0) AS attendance_records,
              COALESCE(a.late_records,0) AS late_records,COALESCE(a.absent_records,0) AS absent_records,COALESCE(a.excused_records,0) AS excused_records,
              COALESCE(h.homework_count,0) AS homework_count,COALESCE(hs.homework_submitted,0) AS homework_submitted,
              COALESCE(hs.homework_graded,0) AS homework_graded,COALESCE(p.practice_attempts,0) AS practice_attempts,
              COALESCE(o.published_results,0) AS published_results,
              CASE WHEN o.distinct_result_students>=5 THEN o.marks_earned END AS marks_earned,
              CASE WHEN o.distinct_result_students>=5 THEN o.marks_possible END AS marks_possible
            FROM scoped s LEFT JOIN enrollment_counts en ON en.school_id=s.id LEFT JOIN lessons l ON l.school_id=s.id
            LEFT JOIN attendance a ON a.school_id=s.id LEFT JOIN homework h ON h.school_id=s.id LEFT JOIN submissions hs ON hs.school_id=s.id
            LEFT JOIN practice p ON p.school_id=s.id LEFT JOIN official o ON o.school_id=s.id
            ORDER BY s.district_name,s.name_ar,s.id
            """,p.tenantId(),role,role,p.districtId(),role,p.schoolId(),role,p.districtId(),p.userId(),year.get("id"),p.tenantId(),window.start(),window.start(),window.end(),window.end(),p.tenantId());
        return Map.of("academic_year",year,"schools",data,"scope",role,"generated_at",java.time.Instant.now().toString(),"attendance_period",window.period());
    }
}
