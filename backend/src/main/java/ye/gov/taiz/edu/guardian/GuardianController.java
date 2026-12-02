package ye.gov.taiz.edu.guardian;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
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
@RequestMapping("/guardians")
public class GuardianController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public GuardianController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}
    private UUID guardian(TaizUserPrincipal p,boolean lock){
        if(p==null||!"guardian".equals(p.roleCode())||p.tenantId()==null)throw new TenantAccessException("حساب ولي أمر غير مخول");
        var r=db.queryForList("""
          SELECT gd.id FROM guardians gd JOIN users u ON u.id=gd.user_id
          WHERE u.id=? AND u.tenant_id=? AND u.account_status='active' AND gd.verified_identity
          """+(lock?" FOR UPDATE OF gd":""),p.userId(),p.tenantId());
        if(r.isEmpty())throw new TenantAccessException("يلزم توثيق هوية ولي الأمر لدى الجهة المختصة");
        return (UUID)r.getFirst().get("id");
    }
    private static final String CURRENT="""
      FROM students st JOIN users u ON u.id=st.user_id AND u.school_id=st.school_id AND u.account_status='active'
      JOIN schools sc ON sc.id=st.school_id AND sc.tenant_id=u.tenant_id AND sc.status='active'
      JOIN enrollments e ON e.student_id=st.id AND e.school_id=sc.id AND e.status='approved'
      JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=sc.tenant_id AND ay.is_current
      JOIN grades g ON g.id=e.grade_id AND g.tenant_id=sc.tenant_id
      JOIN class_sections cs ON cs.id=e.class_section_id AND cs.school_id=sc.id AND cs.academic_year_id=ay.id AND cs.grade_id=g.id
      """;
    @GetMapping("/my-children")
    @PreAuthorize("hasRole('GUARDIAN')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> getMyVerifiedChildren(@AuthenticationPrincipal TaizUserPrincipal p){
        UUID gid=guardian(p,false);
        var children=db.queryForList("""
          SELECT st.id AS student_id,st.student_number,u.full_name_ar,sc.name_ar AS school_name_ar,
          g.name_ar AS grade_name_ar,cs.section_name,l.relationship_type,l.verification_status,
          sc.id AS school_id,ay.id AS year_id,cs.id AS section_id
          """+CURRENT+"""
          JOIN guardian_student_links l ON l.student_id=st.id AND l.school_id=sc.id AND l.verification_status='verified'
          WHERE l.guardian_id=? AND sc.tenant_id=? AND st.enrollment_status='active'
          ORDER BY st.student_number LIMIT 30
          """,gid,p.tenantId());
        for(var child:children){
            UUID sid=(UUID)child.remove("student_id");child.put("student_id",sid);
            UUID school=(UUID)child.remove("school_id"),year=(UUID)child.remove("year_id"),section=(UUID)child.remove("section_id");
            child.put("attended_lessons_count",db.queryForObject("""
              SELECT COUNT(*) FROM attendance_records ar JOIN live_sessions ls ON ls.id=ar.session_id
              JOIN virtual_classrooms vc ON vc.id=ls.classroom_id JOIN courses c ON c.id=vc.course_id
              WHERE ar.student_id=? AND ar.school_id=? AND c.school_id=ar.school_id AND c.academic_year_id=?
                AND c.class_section_id=? AND vc.school_id=ar.school_id AND ar.status='present'
              """,Long.class,sid,school,year,section));
            child.put("published_grades",db.queryForList("""
              SELECT e.title_ar AS exam_title_ar,eg.final_score,e.total_marks
              FROM exam_grades eg JOIN exam_sessions es ON es.id=eg.exam_session_id AND es.student_id=eg.student_id AND es.school_id=eg.school_id
              JOIN exams e ON e.id=es.exam_id
              WHERE eg.student_id=? AND eg.school_id=? AND e.tenant_id=? AND e.academic_year_id=? AND eg.is_published AND e.status='published'
              AND (e.exam_scope='central' OR e.school_id=eg.school_id)
              ORDER BY eg.graded_at DESC LIMIT 100
              """,sid,school,p.tenantId(),year));
            child.put("homework",db.queryForList("""
              SELECT h.title,c.title_ar AS subject,h.max_score,h.due_at,hs.score,hs.feedback,
               CASE WHEN hs.score IS NOT NULL THEN 'graded' WHEN hs.id IS NOT NULL THEN 'submitted'
                    WHEN h.due_at<=NOW() THEN 'overdue' ELSE 'open' END AS status
              FROM school_homework h JOIN courses c ON c.id=h.course_id
              LEFT JOIN homework_submissions hs ON hs.homework_id=h.id AND hs.student_id=?
              WHERE c.school_id=? AND c.academic_year_id=? AND c.class_section_id=? AND c.is_active
              ORDER BY h.created_at DESC LIMIT 100
              """,sid,school,year,section));
            child.put("practice",db.queryForList("""
              SELECT q.title,c.title_ar AS subject,a.score,a.total
              FROM practice_attempts a JOIN practice_quizzes q ON q.id=a.quiz_id JOIN courses c ON c.id=q.course_id
              WHERE a.student_id=? AND c.school_id=? AND c.academic_year_id=? AND c.class_section_id=? AND c.is_active
              ORDER BY a.submitted_at DESC LIMIT 100
              """,sid,school,year,section));
        }
        return children;
    }
    public record LinkChildPayload(@NotBlank @Size(max=50) String studentNumber,@NotBlank String relationshipType){}
    @PostMapping("/links")
    @PreAuthorize("hasRole('GUARDIAN')")
    @Transactional
    public Map<String,Object> requestChildLink(@Valid @RequestBody LinkChildPayload payload,@AuthenticationPrincipal TaizUserPrincipal p){
        UUID gid=guardian(p,true);
        if(payload.studentNumber()==null||payload.studentNumber().isBlank()||payload.studentNumber().length()>50||
          payload.relationshipType()==null||!Set.of("father","mother","legal_guardian").contains(payload.relationshipType()))throw new IllegalArgumentException("تحقق من بيانات الطلب");
        // Do not reveal whether a student number exists or is already linked.
        if(db.queryForObject("SELECT COUNT(*) FROM guardian_student_links WHERE guardian_id=? AND verification_status='pending'",Integer.class,gid)<10){
            var r=db.queryForList("SELECT st.id,sc.id AS school_id "+CURRENT+
              " WHERE st.student_number=? AND sc.tenant_id=? AND st.enrollment_status='active'",payload.studentNumber().trim(),p.tenantId());
            if(!r.isEmpty()){
                UUID id=UUID.randomUUID(),school=(UUID)r.getFirst().get("school_id");
                int n=db.update("""
                  INSERT INTO guardian_student_links(id,guardian_id,student_id,school_id,relationship_type,verification_status)
                  VALUES (?,?,?,?,?,'pending') ON CONFLICT(guardian_id,student_id) DO NOTHING
                  """,id,gid,r.getFirst().get("id"),school,payload.relationshipType());
                if(n==1)audit.log(p.userId(),p.tenantId(),school,"GUARDIAN_LINK_REQUESTED","guardian_student_links",id,"{}",null);
            }
        }
        return Map.of("message_ar","تم استلام طلبك. راجع المدرسة لاستكمال التحقق؛ لن تظهر بيانات الطالب إلا بعد اعتماد الربط.");
    }
    private void principal(TaizUserPrincipal p){
        if(p==null||!"school_principal".equals(p.roleCode())||p.schoolId()==null||p.tenantId()==null||
          !Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM users u JOIN schools s ON s.id=u.school_id AND s.tenant_id=u.tenant_id
          JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
          WHERE u.id=? AND u.tenant_id=? AND s.id=? AND s.status='active' AND u.account_status='active'
          AND r.code='school_principal' AND ur.scope_type='school' AND ur.scope_id=s.id
          AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
          """,Boolean.class,p.userId(),p.tenantId(),p.schoolId())))throw new TenantAccessException("إدارة الربط خارج نطاق المدرسة");
    }
    private static final String REVIEW_SCOPE=CURRENT+"""
      JOIN guardian_student_links l ON l.student_id=st.id AND l.school_id=sc.id
      JOIN guardians gd ON gd.id=l.guardian_id AND gd.verified_identity
      JOIN users gu ON gu.id=gd.user_id AND gu.tenant_id=sc.tenant_id AND gu.account_status='active'
      WHERE sc.id=? AND sc.tenant_id=? AND st.enrollment_status='active'
      """;
    @GetMapping("/school-links")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> schoolLinks(@AuthenticationPrincipal TaizUserPrincipal p){
        principal(p);
        return db.queryForList("""
          SELECT l.id,l.relationship_type,l.verification_status,u.full_name_ar AS student_name,
            st.student_number,gu.full_name_ar AS guardian_name,g.name_ar AS grade_name
          """+REVIEW_SCOPE+" AND l.verification_status IN ('pending','verified') ORDER BY (l.verification_status='pending') DESC,l.id LIMIT 200",p.schoolId(),p.tenantId());
    }
    public record Review(@NotBlank String decision,boolean evidenceChecked,@NotBlank @Size(max=500) String reason){}
    @PostMapping("/school-links/{id}/review")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public Map<String,Object> review(@PathVariable UUID id,@Valid @RequestBody Review req,@AuthenticationPrincipal TaizUserPrincipal p){
        principal(p);
        if(req.decision()==null||!Set.of("verified","rejected","revoked").contains(req.decision())||req.reason()==null||req.reason().isBlank()||req.reason().length()>500||
          ("verified".equals(req.decision())&&!req.evidenceChecked()))throw new IllegalArgumentException("يلزم التحقق من مستندات الصلة وتسجيل سبب القرار");
        var r=db.queryForList("SELECT l.id,l.verification_status "+REVIEW_SCOPE+" AND l.id=? FOR UPDATE OF l",p.schoolId(),p.tenantId(),id);
        if(r.isEmpty())throw new TenantAccessException("الطلب خارج نطاق المدرسة");
        String expected="revoked".equals(req.decision())?"verified":"pending";
        if(!expected.equals(r.getFirst().get("verification_status")))throw new IllegalArgumentException("حالة الطلب لا تسمح بالإجراء");
        db.update("UPDATE guardian_student_links SET verification_status=?,verified_by=?,verified_at=NOW() WHERE id=?",req.decision(),p.userId(),id);
        db.update("INSERT INTO guardian_link_reviews(link_id,decision,reason,reviewed_by) VALUES (?,?,?,?)",id,req.decision(),req.reason().trim(),p.userId());
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"GUARDIAN_LINK_"+req.decision().toUpperCase(Locale.ROOT),"guardian_student_links",id,"{}",null);
        return Map.of("message_ar","تم حفظ قرار التحقق");
    }
}
