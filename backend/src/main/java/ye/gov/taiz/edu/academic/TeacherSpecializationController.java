package ye.gov.taiz.edu.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/teacher-specializations")
public class TeacherSpecializationController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    public TeacherSpecializationController(JdbcTemplate db,ActiveRoleService roles){this.db=db;this.roles=roles;}
    private void active(TaizUserPrincipal p,String role){
        if(p==null||!role.equals(p.roleCode())||p.schoolId()==null||!roles.isActive(p))
            throw new TenantAccessException("الحساب أو المدرسة خارج نطاق الصلاحية");
    }
    private record Scope(UUID teacher,UUID year){}
    private Scope scope(TaizUserPrincipal p,boolean lock){
        active(p,"lecturer");
        var rows=db.queryForList("""
            SELECT t.id AS teacher_id,ay.id AS year_id
            FROM teachers t JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id
            JOIN schools s ON s.id=t.school_id AND s.tenant_id=u.tenant_id AND s.status='active'
            JOIN academic_years ay ON ay.tenant_id=s.tenant_id AND ay.is_current
            WHERE t.user_id=? AND t.school_id=? AND s.tenant_id=? AND u.account_status='active'
            """+(lock?" FOR UPDATE OF t":""),p.userId(),p.schoolId(),p.tenantId());
        if(rows.size()!=1)throw new TenantAccessException("لم يُعتمد ملف المعلم أو العام الدراسي");
        var row=rows.getFirst();return new Scope((UUID)row.get("teacher_id"),(UUID)row.get("year_id"));
    }
    private List<Map<String,Object>> grades(TaizUserPrincipal p){
        return db.queryForList("""
            SELECT g.id,g.name_ar,g.sort_order,
                CASE WHEN g.sort_order<=6 THEN 'primary' WHEN g.sort_order<=9 THEN 'middle' ELSE 'secondary' END AS stage,
                g.sort_order<=3 AS allows_all
            FROM grades g JOIN schools s ON s.tenant_id=g.tenant_id
            WHERE s.id=? AND s.tenant_id=? AND g.sort_order BETWEEN 1 AND 12
            AND (s.education_stage='combined' OR s.education_stage=g.stage)
            ORDER BY g.sort_order,g.id
            """,p.schoolId(),p.tenantId());
    }
    @GetMapping("/me")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional(readOnly=true)
    public Map<String,Object> mine(@AuthenticationPrincipal TaizUserPrincipal p){
        Scope sc=scope(p,false);
        var grades=grades(p);
        var subjects=db.queryForList("""
            SELECT sub.id,sub.grade_id,sub.name_ar FROM subjects sub
            JOIN grades g ON g.id=sub.grade_id AND g.tenant_id=sub.tenant_id
            JOIN schools s ON s.tenant_id=g.tenant_id
            WHERE s.id=? AND s.tenant_id=? AND (s.education_stage='combined' OR s.education_stage=g.stage)
            AND g.sort_order BETWEEN 1 AND 12 ORDER BY g.sort_order,sub.name_ar
            """,p.schoolId(),p.tenantId());
        var choices=db.queryForList("""
            SELECT grade_id,subject_id,all_subjects FROM teacher_specialization_choices
            WHERE teacher_id=? AND academic_year_id=? ORDER BY grade_id,subject_id
            """,sc.teacher(),sc.year());
        return Map.of("grades",grades,"subjects",subjects,"choices",choices,"needs_setup",choices.isEmpty(),
            "message_ar","اختيار التخصص طلب تعريفي؛ إدارة المدرسة تعتمد الإسناد الفعلي للمقررات والشعب.");
    }
    public record Choice(@NotNull UUID gradeId,boolean allSubjects,@NotNull @Size(max=60) List<@NotNull UUID> subjectIds){}
    public record Declaration(@NotNull @Size(min=1,max=12) List<@NotNull @Valid Choice> choices){}
    @PostMapping("/me")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> save(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Declaration input){
        Scope sc=scope(p,true);
        var allowed=new HashMap<UUID,Integer>();
        for(var g:grades(p))allowed.put((UUID)g.get("id"),((Number)g.get("sort_order")).intValue());
        var seen=new HashSet<UUID>();
        for(var ch:input.choices()){
            if(!seen.add(ch.gradeId())||!allowed.containsKey(ch.gradeId()))throw new IllegalArgumentException("صف غير متاح أو مكرر");
            if(ch.allSubjects()){
                if(allowed.get(ch.gradeId())>3||!ch.subjectIds().isEmpty())throw new IllegalArgumentException("خيار الجميع للصفوف الأول إلى الثالث فقط");
            }else{
                if(ch.subjectIds().isEmpty()||new HashSet<>(ch.subjectIds()).size()!=ch.subjectIds().size())throw new IllegalArgumentException("اختر مقررات غير مكررة");
                for(UUID id:ch.subjectIds()){
                    if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM subjects WHERE id=? AND grade_id=? AND tenant_id=?)",Boolean.class,id,ch.gradeId(),p.tenantId())))
                        throw new IllegalArgumentException("المقرر لا ينتمي للصف المختار");
                }
            }
        }
        db.update("DELETE FROM teacher_specialization_choices WHERE teacher_id=? AND academic_year_id=?",sc.teacher(),sc.year());
        for(var ch:input.choices()){
            if(ch.allSubjects())db.update("INSERT INTO teacher_specialization_choices(teacher_id,academic_year_id,grade_id,all_subjects) VALUES (?,?,?,TRUE)",sc.teacher(),sc.year(),ch.gradeId());
            else for(UUID id:ch.subjectIds())db.update("INSERT INTO teacher_specialization_choices(teacher_id,academic_year_id,grade_id,subject_id,all_subjects) VALUES (?,?,?,?,FALSE)",sc.teacher(),sc.year(),ch.gradeId(),id);
        }
        return Map.of("saved",true,"message_ar","تم تسجيل اختيارك؛ الإسناد الفعلي للمواد والشعب من إدارة المدرسة.");
    }
    @GetMapping("/school")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> school(@AuthenticationPrincipal TaizUserPrincipal p){
        active(p,"school_principal");
        return db.queryForList("""
            SELECT c.id,t.id AS teacher_id,u.full_name_ar,g.name_ar AS grade_name,
                CASE WHEN c.all_subjects THEN 'الجميع' ELSE sub.name_ar END AS subject_name,c.declared_at
            FROM teacher_specialization_choices c JOIN teachers t ON t.id=c.teacher_id
            JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id
            JOIN grades g ON g.id=c.grade_id AND g.tenant_id=u.tenant_id
            JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.tenant_id=u.tenant_id AND ay.is_current
            LEFT JOIN subjects sub ON sub.id=c.subject_id AND sub.grade_id=g.id AND sub.tenant_id=u.tenant_id
            WHERE t.school_id=? AND u.tenant_id=? AND u.account_status='active'
            ORDER BY u.full_name_ar,g.sort_order,subject_name
            """,p.schoolId(),p.tenantId());
    }
}
