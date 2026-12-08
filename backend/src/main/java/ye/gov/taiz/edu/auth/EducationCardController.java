package ye.gov.taiz.edu.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/users/me/education-card")
public class EducationCardController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    public EducationCardController(JdbcTemplate db,ActiveRoleService roles){this.db=db;this.roles=roles;}
    @GetMapping
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    @Transactional(readOnly=true)
    public ResponseEntity<Map<String,Object>> card(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p==null||p.roleCode()==null||p.schoolId()==null||!Set.of("student","lecturer").contains(p.roleCode())||!roles.isActive(p))
            throw new TenantAccessException("البطاقة التعليمية خاصة بصاحب الحساب النشط");
        List<Map<String,Object>> rows;
        if("student".equals(p.roleCode()))rows=db.queryForList("""
            SELECT u.full_name_ar,st.student_number AS education_number,sc.name_ar AS school_name,
              g.name_ar AS grade_name,cs.section_name,ay.name_ar AS academic_year
            FROM students st JOIN users u ON u.id=st.user_id AND u.school_id=st.school_id AND u.account_status='active'
            JOIN schools sc ON sc.id=st.school_id AND sc.tenant_id=u.tenant_id AND sc.status='active'
            JOIN enrollments e ON e.student_id=st.id AND e.school_id=sc.id AND e.status='approved'
            JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=sc.tenant_id AND ay.is_current
            JOIN grades g ON g.id=e.grade_id AND g.tenant_id=sc.tenant_id
            JOIN class_sections cs ON cs.id=e.class_section_id AND cs.school_id=sc.id AND cs.academic_year_id=ay.id AND cs.grade_id=g.id
            WHERE u.id=? AND u.tenant_id=? AND sc.id=? AND st.enrollment_status='active'
            """,p.userId(),p.tenantId(),p.schoolId());
        else rows=db.queryForList("""
            SELECT u.full_name_ar,t.employee_number AS education_number,sc.name_ar AS school_name,t.specialization
            FROM teachers t JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.account_status='active'
            JOIN schools sc ON sc.id=t.school_id AND sc.tenant_id=u.tenant_id AND sc.status='active'
            WHERE u.id=? AND u.tenant_id=? AND sc.id=?
            """,p.userId(),p.tenantId(),p.schoolId());
        if(rows.size()!=1||rows.getFirst().get("education_number")==null||rows.getFirst().get("education_number").toString().isBlank())
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("available",false,"message_ar","لا توجد بطاقة تعليمية مطابقة لسجل نشط واحد؛ راجع إدارة المدرسة"));
        var card=new LinkedHashMap<>(rows.getFirst());card.put("available",true);card.put("role",p.roleCode());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(card);
    }
}
