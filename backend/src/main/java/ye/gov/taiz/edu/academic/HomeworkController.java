package ye.gov.taiz.edu.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.time.OffsetDateTime;
import java.util.*;

@RestController
@RequestMapping("/homework")
public class HomeworkController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public HomeworkController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}
    private static final String COURSE="""
        FROM courses c JOIN schools s ON s.id=c.school_id AND s.status='active'
        JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=c.academic_year_id
        JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
        WHERE s.id=? AND s.tenant_id=? AND c.is_active
        AND EXISTS(SELECT 1 FROM users u WHERE u.id=? AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active')
        """;
    private static final String TEACHER="""
        AND EXISTS(SELECT 1 FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
          WHERE ta.course_id=c.id AND t.user_id=? AND t.id=h.teacher_id)
        """;
    private void scope(TaizUserPrincipal p,String role){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!role.equals(p.roleCode()))
            throw new TenantAccessException("العملية خارج نطاق الصلاحية");
    }
    @GetMapping("/courses")
    @PreAuthorize("hasRole('LECTURER')")
    public List<Map<String,Object>> courses(@AuthenticationPrincipal TaizUserPrincipal p){
        scope(p,"lecturer");
        return db.queryForList("SELECT c.id,c.title_ar,cs.section_name "+COURSE+"""
            AND EXISTS(SELECT 1 FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
            WHERE ta.course_id=c.id AND t.user_id=?) ORDER BY c.title_ar,cs.section_name
            """,p.schoolId(),p.tenantId(),p.userId(),p.userId());
    }
    public record Create(@NotNull UUID courseId,@NotBlank @Size(max=200) String title,
        @NotBlank @Size(max=4000) String instructions,@Min(1) @Max(100) int maxScore,@NotNull OffsetDateTime dueAt){}
    @PostMapping
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Create req){
        scope(p,"lecturer");
        if(req.title()==null||req.title().isBlank()||req.title().length()>200||req.instructions()==null||req.instructions().isBlank()||req.instructions().length()>4000
            ||req.maxScore()<1||req.maxScore()>100||req.dueAt()==null||!req.dueAt().isAfter(OffsetDateTime.now())||req.dueAt().isAfter(OffsetDateTime.now().plusDays(180)))
            throw new IllegalArgumentException("تحقق من عنوان الواجب والتعليمات والدرجة والموعد");
        var rows=db.queryForList("SELECT c.id,t.id AS teacher_id "+COURSE.replace("WHERE s.id=?","JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id WHERE s.id=?")
            +" AND t.user_id=? AND c.id=?",p.schoolId(),p.tenantId(),p.userId(),p.userId(),req.courseId());
        if(rows.isEmpty())throw new TenantAccessException("المقرر غير مسند إلى حسابك");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO school_homework(id,course_id,teacher_id,title,instructions,max_score,due_at) VALUES (?,?,?,?,?,?,?)",
            id,req.courseId(),rows.getFirst().get("teacher_id"),req.title().trim(),req.instructions().trim(),req.maxScore(),req.dueAt());
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"HOMEWORK_CREATED","school_homework",id,"{}",null);
        return Map.of("id",id,"message_ar","تم نشر الواجب للشعبة");
    }
    private static final String HOMEWORK=COURSE.replace("FROM courses c","FROM school_homework h JOIN courses c ON c.id=h.course_id");
    private static final String STUDENT="""
        AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
          WHERE st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active' AND e.status='approved'
          AND e.school_id=s.id AND e.academic_year_id=ay.id AND e.class_section_id=cs.id)
        """;
    @GetMapping
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p!=null&&"lecturer".equals(p.roleCode())){
            scope(p,"lecturer");
            return db.queryForList("SELECT h.id,h.title,h.instructions,h.max_score,h.due_at,c.title_ar AS course_title,cs.section_name "+HOMEWORK+TEACHER+" ORDER BY h.created_at DESC LIMIT 100",p.schoolId(),p.tenantId(),p.userId(),p.userId());
        }
        scope(p,"student");
        String query=HOMEWORK.replace("WHERE s.id=?","LEFT JOIN students self ON self.user_id=? AND self.school_id=s.id LEFT JOIN homework_submissions hs ON hs.homework_id=h.id AND hs.student_id=self.id WHERE s.id=?");
        return db.queryForList("SELECT h.id,h.title,h.instructions,h.max_score,h.due_at,c.title_ar AS course_title,cs.section_name,hs.id AS submission_id,hs.answer,hs.score,hs.feedback,hs.submitted_at,hs.graded_at "
            +query+STUDENT+" ORDER BY h.created_at DESC LIMIT 100",p.userId(),p.schoolId(),p.tenantId(),p.userId(),p.userId());
    }
    public record Answer(@NotBlank @Size(max=8000) String answer){}
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> submit(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Answer req){
        scope(p,"student");
        if(req.answer()==null||req.answer().isBlank()||req.answer().length()>8000)throw new IllegalArgumentException("أدخل إجابة صالحة");
        var rows=db.queryForList("SELECT h.id "+HOMEWORK+STUDENT+" AND h.id=? AND h.due_at>NOW() FOR UPDATE OF h",p.schoolId(),p.tenantId(),p.userId(),p.userId(),id);
        if(rows.isEmpty())throw new TenantAccessException("الواجب غير متاح أو انتهى الموعد");
        int n=db.update("""
          INSERT INTO homework_submissions(homework_id,student_id,answer)
          SELECT ?,id,? FROM students WHERE user_id=? AND school_id=? AND enrollment_status='active'
          ON CONFLICT(homework_id,student_id) DO NOTHING
          """,id,req.answer().trim(),p.userId(),p.schoolId());
        if(n!=1)throw new IllegalArgumentException("تم تسليم الواجب مسبقاً");
        return Map.of("message_ar","تم تسليم الواجب");
    }
    private void requireTeacher(UUID id,TaizUserPrincipal p){
        scope(p,"lecturer");
        if(db.queryForList("SELECT h.id "+HOMEWORK+TEACHER+" AND h.id=?",p.schoolId(),p.tenantId(),p.userId(),p.userId(),id).isEmpty())
            throw new TenantAccessException("الواجب غير تابع لك");
    }
    @GetMapping("/{id}/submissions")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> submissions(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        requireTeacher(id,p);
        return db.queryForList("""
            SELECT hs.id,hs.answer,hs.score,hs.feedback,hs.submitted_at,u.full_name_ar AS student_name
            FROM homework_submissions hs JOIN students st ON st.id=hs.student_id AND st.school_id=?
            JOIN users u ON u.id=st.user_id AND u.tenant_id=? AND u.school_id=st.school_id
            WHERE hs.homework_id=? ORDER BY hs.submitted_at,hs.id LIMIT 500
            """,p.schoolId(),p.tenantId(),id);
    }
    public record Grade(@NotNull @Min(0) @Max(100) Integer score,@Size(max=2000) String feedback){}
    @PostMapping("/{id}/submissions/{submissionId}/grade")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> grade(@PathVariable UUID id,@PathVariable UUID submissionId,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Grade req){
        requireTeacher(id,p);
        String feedback=req.feedback()==null?"":req.feedback().trim();
        if(req.score()==null||req.score()<0||req.score()>100||feedback.length()>2000)throw new IllegalArgumentException("الدرجة أو الملاحظات غير صالحة");
        int n=db.update("""
          UPDATE homework_submissions hs SET score=?,feedback=?,graded_at=NOW(),graded_by=?
          FROM school_homework h,students st
          WHERE h.id=hs.homework_id AND st.id=hs.student_id AND st.school_id=?
          AND h.id=? AND hs.id=? AND ?<=h.max_score AND hs.score IS NULL
          """,req.score(),feedback,p.userId(),p.schoolId(),id,submissionId,req.score());
        if(n!=1)throw new IllegalArgumentException("التسليم غير متاح أو مصحح مسبقاً أو الدرجة تتجاوز الحد");
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"HOMEWORK_GRADED","homework_submissions",submissionId,"{}",null);
        return Map.of("message_ar","تم حفظ الدرجة وإتاحتها للطالب");
    }
}
