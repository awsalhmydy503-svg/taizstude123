package ye.gov.taiz.edu.academic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/schools/me/timetable")
public class PersonalTimetableController {
    private final JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Value("${taiz.database.tidb:false}")
    private boolean tidb;
    private Object uuidParameter(UUID value){return tidb ? value.toString() : value;}
    public PersonalTimetableController(JdbcTemplate db){this.db=db;}

    @GetMapping("/personal")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> personal(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p==null||p.schoolId()==null||p.tenantId()==null||p.userId()==null||
            !List.of("student","lecturer","school_principal").contains(p.roleCode()))
            throw new TenantAccessException("لا توجد مدرسة مرتبطة بالحساب");
        return db.queryForList("""
            SELECT ts.id,ts.day_of_week,ts.period_number,ts.start_time,ts.end_time,
                   c.title_ar AS course_title_ar,g.name_ar AS grade_name_ar,cs.section_name,
                   tu.full_name_ar AS teacher_name_ar
            FROM timetable_slots ts
            JOIN schools s ON s.id=ts.school_id AND s.status='active'
            JOIN tenants ten ON ten.id=s.tenant_id AND ten.is_active
            JOIN users viewer ON viewer.id=? AND viewer.tenant_id=s.tenant_id
              AND viewer.school_id=s.id AND viewer.account_status='active'
            JOIN class_sections cs ON cs.id=ts.class_section_id AND cs.school_id=s.id
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
            JOIN courses c ON c.id=ts.course_id AND c.school_id=s.id AND c.class_section_id=cs.id
              AND c.academic_year_id=ay.id AND c.is_active
            JOIN teachers t ON t.id=ts.teacher_id AND t.school_id=s.id
            JOIN users tu ON tu.id=t.user_id AND tu.school_id=s.id AND tu.tenant_id=s.tenant_id
            WHERE s.id=? AND s.tenant_id=?
              AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                WHERE ur.user_id=viewer.id AND r.code=? AND ur.valid_from<=CURRENT_TIMESTAMP(6)
                  AND (ur.valid_until IS NULL OR ur.valid_until>CURRENT_TIMESTAMP(6))
                  AND ((r.code='student' AND ur.scope_type='self' AND ur.scope_id=viewer.id)
                    OR (r.code IN ('lecturer','school_principal') AND ur.scope_type='school' AND ur.scope_id=s.id)))
              AND (?='school_principal' OR (?='lecturer' AND t.user_id=viewer.id
                AND EXISTS(SELECT 1 FROM teacher_assignments ta WHERE ta.teacher_id=t.id AND ta.course_id=c.id))
                OR (?='student' AND EXISTS(
                    SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                    WHERE st.user_id=viewer.id AND st.school_id=s.id AND st.enrollment_status='active'
                      AND e.school_id=s.id AND e.academic_year_id=ay.id AND e.grade_id=cs.grade_id
                      AND e.class_section_id=cs.id AND e.status='approved')))
            ORDER BY CASE ts.day_of_week WHEN 'saturday' THEN 1 WHEN 'sunday' THEN 2
                WHEN 'monday' THEN 3 WHEN 'tuesday' THEN 4 WHEN 'wednesday' THEN 5
                WHEN 'thursday' THEN 6 ELSE 7 END,ts.period_number,ts.start_time
            """,uuidParameter(p.userId()),uuidParameter(p.schoolId()),uuidParameter(p.tenantId()),p.roleCode(),p.roleCode(),p.roleCode(),p.roleCode());
    }
}
