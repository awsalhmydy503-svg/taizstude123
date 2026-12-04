package ye.gov.taiz.edu.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/schools/me/management")
@PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
public class SchoolManagementController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public SchoolManagementController(JdbcTemplate db, AuditLogService audit){this.db=db;this.audit=audit;}

    UUID scope(TaizUserPrincipal p,boolean lock){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!"school_principal".equals(p.roleCode()))
            throw new TenantAccessException("هذه الخدمة خاصة بإدارة المدرسة");
        if(db.queryForList("""
            SELECT s.id FROM schools s JOIN users u ON u.school_id=s.id AND u.tenant_id=s.tenant_id
            WHERE s.id=? AND s.tenant_id=? AND s.status='active' AND u.id=? AND u.account_status='active'
            """+(lock?" FOR UPDATE OF s":""),p.schoolId(),p.tenantId(),p.userId()).isEmpty())
            throw new TenantAccessException("المدرسة غير نشطة أو خارج نطاق الصلاحية");
        return p.schoolId();
    }
    @GetMapping
    @Transactional(readOnly=true)
    public Map<String,Object> overview(@AuthenticationPrincipal TaizUserPrincipal p){
        UUID sid=scope(p,false);
        var school=db.queryForMap("""
            SELECT s.id,s.name_ar,s.ministry_code,s.education_stage,d.name_ar AS district_name
            FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id WHERE s.id=?
            """,sid);
        var years=db.queryForList("SELECT id,code,name_ar FROM academic_years WHERE tenant_id=? AND is_current ORDER BY code",p.tenantId());
        var grades=db.queryForList("""
            SELECT g.id,g.code,g.name_ar FROM grades g JOIN schools s ON s.tenant_id=g.tenant_id
            WHERE s.id=? AND (s.education_stage='combined' OR s.education_stage=g.stage) ORDER BY g.sort_order
            """,sid);
        var sections=db.queryForList("""
            SELECT cs.id,cs.section_name,g.name_ar AS grade_name,g.code AS grade_code,g.id AS grade_id
            FROM class_sections cs JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=ay.tenant_id
            WHERE cs.school_id=? AND ay.tenant_id=? ORDER BY g.sort_order,cs.section_name
            """,sid,p.tenantId());
        var subjects=db.queryForList("""
            SELECT sub.id,sub.name_ar,sub.grade_id FROM subjects sub JOIN grades g ON g.id=sub.grade_id AND g.tenant_id=sub.tenant_id
            WHERE sub.tenant_id=? ORDER BY g.sort_order,sub.name_ar
            """,p.tenantId());
        var teachers=db.queryForList("""
            SELECT t.id,t.employee_number,t.specialization,u.full_name_ar,u.account_status,
              (u.account_status='active' AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=t.school_id
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))) AS eligible_for_assignment
            FROM teachers t JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id
            WHERE t.school_id=? AND u.tenant_id=? ORDER BY u.full_name_ar,t.id
            """,sid,p.tenantId());
        var students=db.queryForList("""
            SELECT st.id,st.student_number,u.full_name_ar,st.enrollment_status,g.name_ar AS grade_name,cs.section_name
            FROM students st JOIN users u ON u.id=st.user_id AND u.school_id=st.school_id
            LEFT JOIN enrollments e ON e.student_id=st.id AND e.school_id=st.school_id
              AND e.academic_year_id IN (SELECT id FROM academic_years WHERE tenant_id=u.tenant_id AND is_current)
            LEFT JOIN grades g ON g.id=e.grade_id AND g.tenant_id=u.tenant_id
            LEFT JOIN class_sections cs ON cs.id=e.class_section_id AND cs.school_id=st.school_id
            WHERE st.school_id=? AND u.tenant_id=? ORDER BY u.full_name_ar,st.id
            """,sid,p.tenantId());
        var courses=db.queryForList("""
            SELECT c.id,c.title_ar,c.class_section_id,c.subject_id,cs.section_name,g.name_ar AS grade_name,
              (SELECT COUNT(*) FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
                JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.tenant_id=ay.tenant_id AND u.account_status='active'
                WHERE ta.course_id=c.id AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                  WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=t.school_id
                    AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))) AS eligible_teacher_count,
              COALESCE((SELECT string_agg(u.full_name_ar,'، ' ORDER BY u.full_name_ar)
                FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
                JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.tenant_id=ay.tenant_id
                WHERE ta.course_id=c.id),'غير مسند') AS teacher_names
            FROM courses c JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
            JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=c.school_id AND cs.academic_year_id=ay.id
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=ay.tenant_id
            WHERE c.school_id=? AND ay.tenant_id=? AND c.is_active ORDER BY g.sort_order,cs.section_name,c.title_ar
            """,sid,p.tenantId());
        return Map.of("school",school,"years",years,"grades",grades,"sections",sections,
            "subjects",subjects,"teachers",teachers,"students",students,"courses",courses);
    }

    public record CourseRequest(@NotNull UUID sectionId,@NotNull UUID subjectId){}
    @PostMapping("/courses")
    @Transactional
    public Map<String,Object> createCourse(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody CourseRequest req){
        UUID sid=scope(p,true),id=UUID.randomUUID();
        int n=db.update("""
            INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar)
            SELECT ?,cs.school_id,cs.academic_year_id,sub.id,cs.id,sub.name_ar
            FROM class_sections cs JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current
            JOIN subjects sub ON sub.id=? AND sub.grade_id=cs.grade_id AND sub.tenant_id=ay.tenant_id
            JOIN schools s ON s.id=cs.school_id AND s.tenant_id=ay.tenant_id
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
            WHERE cs.id=? AND cs.school_id=? AND ay.tenant_id=?
              AND (s.education_stage='combined' OR s.education_stage=g.stage)
              AND NOT EXISTS(SELECT 1 FROM courses c WHERE c.class_section_id=cs.id AND c.subject_id=sub.id)
            """,id,req.subjectId(),req.sectionId(),sid,p.tenantId());
        if(n!=1)throw new IllegalArgumentException("المادة غير متاحة للشعبة الحالية أو سبق إنشاؤها");
        audit.log(p.userId(),p.tenantId(),sid,"SCHOOL_COURSE_CREATED","courses",id,"{}",null);
        return Map.of("id",id,"message_ar","تم إنشاء المقرر الدراسي");
    }
    public record AssignmentRequest(@NotNull UUID courseId,@NotNull UUID teacherId){}
    @PostMapping("/assignments")
    @Transactional
    public Map<String,Object> assign(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody AssignmentRequest req){
        UUID sid=scope(p,true),id=UUID.randomUUID();
        int n=db.update("""
            INSERT INTO teacher_assignments(id,teacher_id,course_id)
            SELECT ?,t.id,c.id FROM courses c
            JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
            JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=c.school_id AND cs.academic_year_id=ay.id
            JOIN teachers t ON t.id=? AND t.school_id=c.school_id
            JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.tenant_id=ay.tenant_id AND u.account_status='active'
            WHERE c.id=? AND c.school_id=? AND ay.tenant_id=? AND c.is_active
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=t.school_id
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
            ON CONFLICT (teacher_id,course_id) DO NOTHING
            """,id,req.teacherId(),req.courseId(),sid,p.tenantId());
        if(n!=1)throw new IllegalArgumentException("المعلم أو المقرر غير متاح في المدرسة أو سبق الإسناد");
        audit.log(p.userId(),p.tenantId(),sid,"TEACHER_ASSIGNED","teacher_assignments",id,"{}",null);
        return Map.of("message_ar","تم إسناد المقرر للمعلم");
    }
}
