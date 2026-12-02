package ye.gov.taiz.edu.notifications;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/learning-alerts")
public class LearningAlertsController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    public LearningAlertsController(JdbcTemplate db,ActiveRoleService roles){this.db=db;this.roles=roles;}
    @GetMapping
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER','GUARDIAN','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> alerts(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p==null||p.roleCode()==null||!Set.of("student","lecturer","guardian","school_principal").contains(p.roleCode())||!roles.isActive(p))
            throw new TenantAccessException("الحساب غير مخول بالتنبيهات");
        return db.queryForList("""
            WITH ctx AS (
              SELECT CAST(? AS uuid) AS uid,CAST(? AS uuid) AS tenant,CAST(? AS uuid) AS school,CAST(? AS text) AS role
            ), learners AS (
              SELECT st.id AS student_id,s.id AS school_id,e.class_section_id,e.grade_id,ay.id AS year_id
              FROM ctx x JOIN schools s ON s.tenant_id=x.tenant AND s.status='active'
              JOIN districts d ON d.id=s.district_id AND d.tenant_id=x.tenant AND d.is_active
              JOIN students st ON st.school_id=s.id AND st.enrollment_status='active'
              JOIN users u ON u.id=st.user_id AND u.school_id=s.id AND u.tenant_id=x.tenant AND u.account_status='active'
              JOIN enrollments e ON e.student_id=st.id AND e.school_id=s.id AND e.status='approved'
              JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=x.tenant AND ay.is_current
              JOIN class_sections cs ON cs.id=e.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=ay.id AND cs.grade_id=e.grade_id
              WHERE (x.role='student' AND u.id=x.uid AND s.id=x.school) OR
                (x.role='guardian' AND EXISTS(
                  SELECT 1 FROM guardians g JOIN guardian_student_links l ON l.guardian_id=g.id
                  WHERE g.user_id=x.uid AND g.verified_identity AND l.student_id=st.id AND l.school_id=s.id AND l.verification_status='verified'))
            ), assigned AS (
              SELECT DISTINCT c.id,c.school_id,c.class_section_id,c.academic_year_id,t.id AS teacher_id
              FROM ctx x JOIN schools s ON s.id=x.school AND s.tenant_id=x.tenant AND s.status='active'
              JOIN courses c ON c.school_id=s.id AND c.is_active
              JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.tenant_id=x.tenant AND ay.is_current
              JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
              WHERE x.role='lecturer' AND t.user_id=x.uid
            ), events AS (
              SELECT 'lesson' AS kind,ls.id::text AS event_id,'حصة: '||vc.title_ar AS title,
                ls.scheduled_start AS event_at,'/dashboard/student' AS target
              FROM learners l JOIN virtual_classrooms vc ON vc.school_id=l.school_id AND vc.class_section_id=l.class_section_id AND vc.room_scope='school'
              JOIN courses c ON c.id=vc.course_id AND c.school_id=l.school_id AND c.class_section_id=l.class_section_id AND c.academic_year_id=l.year_id AND c.is_active
              JOIN live_sessions ls ON ls.classroom_id=vc.id
              WHERE ls.session_status IN ('scheduled','live') AND ls.scheduled_end>NOW() AND ls.scheduled_start<NOW()+INTERVAL '7 days'
              UNION
              SELECT 'lesson',ls.id::text,'حصة: '||vc.title_ar,ls.scheduled_start,'/dashboard/studio'
              FROM assigned a JOIN virtual_classrooms vc ON vc.course_id=a.id AND vc.lecturer_id=a.teacher_id AND vc.school_id=a.school_id AND vc.class_section_id=a.class_section_id AND vc.room_scope='school'
              JOIN live_sessions ls ON ls.classroom_id=vc.id
              WHERE ls.session_status IN ('scheduled','live') AND ls.scheduled_end>NOW() AND ls.scheduled_start<NOW()+INTERVAL '7 days'
              UNION
              SELECT 'homework',h.id::text,'موعد واجب: '||h.title,h.due_at,'/dashboard/student#homework'
              FROM learners l JOIN courses c ON c.school_id=l.school_id AND c.class_section_id=l.class_section_id AND c.academic_year_id=l.year_id AND c.is_active
              JOIN school_homework h ON h.course_id=c.id
              WHERE h.due_at>NOW() AND h.due_at<NOW()+INTERVAL '7 days'
                AND NOT EXISTS(SELECT 1 FROM homework_submissions hs WHERE hs.homework_id=h.id AND hs.student_id=l.student_id)
              UNION
              SELECT 'grade',hs.id::text,'تم تصحيح واجب: '||h.title,hs.graded_at,'/dashboard/student#homework'
              FROM learners l JOIN homework_submissions hs ON hs.student_id=l.student_id AND hs.score IS NOT NULL
              JOIN school_homework h ON h.id=hs.homework_id JOIN courses c ON c.id=h.course_id AND c.school_id=l.school_id AND c.class_section_id=l.class_section_id AND c.academic_year_id=l.year_id AND c.is_active
              WHERE hs.graded_at>=NOW()-INTERVAL '7 days'
              UNION
              SELECT 'exam',e.id::text,'اختبار: '||e.title_ar,e.opens_at,'/dashboard/exams'
              FROM learners l CROSS JOIN ctx x JOIN exams e ON e.tenant_id=x.tenant AND e.status='active' AND e.approved_by IS NOT NULL
              JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id AND sub.grade_id=l.grade_id
              WHERE e.academic_year_id=l.year_id AND (e.exam_scope='central' OR e.school_id=l.school_id)
                AND e.opens_at<NOW()+INTERVAL '7 days' AND e.closes_at>NOW()
                AND EXISTS(SELECT 1 FROM official_exam_items i WHERE i.exam_id=e.id)
                AND NOT EXISTS(SELECT 1 FROM exam_sessions es WHERE es.exam_id=e.id AND es.student_id=l.student_id AND es.session_state='submitted')
              UNION
              SELECT 'result',eg.exam_session_id::text,'نتيجة منشورة: '||e.title_ar,e.published_at,'/dashboard/exams'
              FROM learners l JOIN exam_grades eg ON eg.student_id=l.student_id AND eg.school_id=l.school_id AND eg.is_published
              JOIN exam_sessions es ON es.id=eg.exam_session_id AND es.student_id=l.student_id AND es.school_id=l.school_id
              JOIN exams e ON e.id=es.exam_id AND e.academic_year_id=l.year_id AND e.status='published'
              JOIN ctx x ON x.tenant=e.tenant_id
              WHERE (e.exam_scope='central' OR e.school_id=l.school_id) AND e.published_at>=NOW()-INTERVAL '7 days'
              UNION
              SELECT 'review',h.id::text,'واجبات تحتاج التصحيح: '||h.title,MAX(hs.submitted_at),'/dashboard/studio#homework'
              FROM assigned a JOIN school_homework h ON h.course_id=a.id AND h.teacher_id=a.teacher_id
              JOIN homework_submissions hs ON hs.homework_id=h.id AND hs.score IS NULL
              JOIN students st ON st.id=hs.student_id AND st.school_id=a.school_id AND st.enrollment_status='active'
              JOIN enrollments en ON en.student_id=st.id AND en.school_id=a.school_id AND en.class_section_id=a.class_section_id AND en.academic_year_id=a.academic_year_id AND en.status='approved'
              GROUP BY h.id,h.title
              UNION
              SELECT 'review',s.id::text,'طلبات تسجيل بانتظار المراجعة',MAX(r.created_at),'/dashboard/school'
              FROM ctx x JOIN schools s ON s.id=x.school AND s.tenant_id=x.tenant
              JOIN enrollment_requests r ON r.school_id=s.id AND r.tenant_id=x.tenant AND r.request_status='pending'
              WHERE x.role='school_principal' GROUP BY s.id
            )
            SELECT kind,event_id,title,to_char(event_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"') AS event_at,
              CASE WHEN (SELECT role FROM ctx)='guardian' THEN '/dashboard/guardian' ELSE target END AS target
            FROM events ORDER BY event_at DESC,kind,event_id LIMIT 80
            """,p.userId(),p.tenantId(),p.schoolId(),p.roleCode());
    }
}
