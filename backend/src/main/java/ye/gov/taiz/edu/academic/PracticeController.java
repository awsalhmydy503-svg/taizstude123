package ye.gov.taiz.edu.academic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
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
import java.util.*;

@RestController
@RequestMapping("/practice")
public class PracticeController {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AuditLogService audit;
    public PracticeController(JdbcTemplate db,ObjectMapper json,AuditLogService audit){this.db=db;this.json=json;this.audit=audit;}
    private static final String COURSE="""
        FROM courses c JOIN schools s ON s.id=c.school_id AND s.status='active'
        JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=c.academic_year_id
        JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
        WHERE s.id=? AND s.tenant_id=? AND c.is_active
        AND EXISTS(SELECT 1 FROM users u WHERE u.id=? AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active')
        """;
    private static final String QUIZ=COURSE.replace("FROM courses c","FROM practice_quizzes q JOIN courses c ON c.id=q.course_id");
    private static final String STUDENT="""
        AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
          WHERE st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active' AND e.status='approved'
          AND e.school_id=s.id AND e.academic_year_id=ay.id AND e.class_section_id=cs.id)
        """;
    private void scope(TaizUserPrincipal p,String role){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!role.equals(p.roleCode()))throw new TenantAccessException("العملية خارج نطاق الصلاحية");
    }
    private UUID teacher(UUID course,TaizUserPrincipal p){
        scope(p,"lecturer");
        var rows=db.queryForList("SELECT t.id "+COURSE.replace("WHERE s.id=?",
          "JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id WHERE s.id=?")
          +" AND t.user_id=? AND c.id=?",p.schoolId(),p.tenantId(),p.userId(),p.userId(),course);
        if(rows.isEmpty())throw new TenantAccessException("المقرر غير مسند إلى حسابك");
        return (UUID)rows.getFirst().get("id");
    }
    private String encode(Object value){
        try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalArgumentException("بيانات غير صالحة");}
    }
    private List<String> options(String value){
        try{return json.readValue(value,new TypeReference<List<String>>(){});}catch(Exception e){throw new IllegalStateException("Invalid stored options",e);}
    }
    private Map<String,Integer> answers(String value){
        try{return json.readValue(value,new TypeReference<Map<String,Integer>>(){});}catch(Exception e){throw new IllegalStateException("Invalid stored answers",e);}
    }
    private List<Map<String,Object>> decodeOptions(List<Map<String,Object>> rows){
        for(var row:rows)row.put("options",options((String)row.get("options")));
        return rows;
    }
    public record Question(@NotNull UUID courseId,@NotBlank @Size(max=150) String topic,
        @NotBlank @Size(max=1000) String prompt,@NotBlank String kind,
        @NotNull @Size(min=2,max=4) List<String> options,@Min(0) @Max(3) int correctIndex,@Size(max=1000) String explanation){}
    @PostMapping("/questions")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> createQuestion(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Question req){
        UUID tid=teacher(req.courseId(),p);
        if(req.topic()==null||req.topic().isBlank()||req.topic().length()>150||req.prompt()==null||req.prompt().isBlank()||req.prompt().length()>1000
            ||req.options()==null||req.kind()==null||!List.of("multiple","boolean").contains(req.kind())||req.options().size()!=(req.kind().equals("boolean")?2:4)
            ||req.correctIndex()<0||req.correctIndex()>=req.options().size()||req.options().stream().anyMatch(v->v==null||v.isBlank()||v.length()>300)
            ||req.options().stream().map(String::trim).distinct().count()!=req.options().size()||(req.explanation()!=null&&req.explanation().length()>1000))
            throw new IllegalArgumentException("تحقق من السؤال والخيارات والإجابة الصحيحة");
        var opts=req.options().stream().map(String::trim).toList();
        if(req.kind().equals("boolean")&&!opts.equals(List.of("صواب","خطأ")))throw new IllegalArgumentException("خيارات الصواب والخطأ ثابتة");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO practice_questions(id,course_id,teacher_id,topic,prompt,kind,options,correct_index,explanation) VALUES (?,?,?,?,?,?,CAST(? AS jsonb),?,?)",
            id,req.courseId(),tid,req.topic().trim(),req.prompt().trim(),req.kind(),encode(opts),req.correctIndex(),Objects.toString(req.explanation(),"").trim());
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"PRACTICE_QUESTION_CREATED","practice_questions",id,"{}",null);
        return Map.of("id",id,"message_ar","تم حفظ السؤال");
    }
    @GetMapping("/questions")
    @PreAuthorize("hasRole('LECTURER')")
    public List<Map<String,Object>> bank(@RequestParam UUID courseId,@AuthenticationPrincipal TaizUserPrincipal p){
        UUID tid=teacher(courseId,p);
        return decodeOptions(db.queryForList("SELECT id,topic,prompt,kind,options::text AS options,correct_index,explanation FROM practice_questions WHERE course_id=? AND teacher_id=? ORDER BY created_at DESC,id LIMIT 500",courseId,tid));
    }
    public record Publish(@NotNull UUID courseId,@NotBlank @Size(max=200) String title,@NotNull @Size(min=1,max=30) List<UUID> questionIds){}
    @PostMapping("/quizzes")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> publish(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Publish req){
        UUID tid=teacher(req.courseId(),p);
        if(req.title()==null||req.title().isBlank()||req.title().length()>200||req.questionIds()==null||req.questionIds().isEmpty()||req.questionIds().size()>30
            ||req.questionIds().stream().anyMatch(Objects::isNull)||new HashSet<>(req.questionIds()).size()!=req.questionIds().size())throw new IllegalArgumentException("اختر أسئلة غير مكررة وعنواناً صالحاً");
        for(UUID q:req.questionIds())if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM practice_questions WHERE id=? AND course_id=? AND teacher_id=?)",Boolean.class,q,req.courseId(),tid)))
            throw new TenantAccessException("أحد الأسئلة خارج بنك المقرر");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO practice_quizzes(id,course_id,teacher_id,title) VALUES (?,?,?,?)",id,req.courseId(),tid,req.title().trim());
        for(int i=0;i<req.questionIds().size();i++)db.update("INSERT INTO practice_quiz_items(quiz_id,question_id,position) VALUES (?,?,?)",id,req.questionIds().get(i),i+1);
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"PRACTICE_QUIZ_PUBLISHED","practice_quizzes",id,"{}",null);
        return Map.of("id",id,"message_ar","تم نشر التدريب للشعبة");
    }
    private UUID student(UUID quiz,TaizUserPrincipal p){
        scope(p,"student");
        var rows=db.queryForList("SELECT st.id "+QUIZ.replace("WHERE s.id=?","JOIN students st ON st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active' WHERE s.id=?")
            +STUDENT+" AND q.id=?",p.userId(),p.schoolId(),p.tenantId(),p.userId(),p.userId(),quiz);
        if(rows.isEmpty())throw new TenantAccessException("التدريب خارج نطاق قيدك الدراسي");
        return (UUID)rows.getFirst().get("id");
    }
    @GetMapping("/quizzes")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p){
        String select="SELECT q.id,q.title,c.title_ar AS course_title,cs.section_name,(SELECT COUNT(*) FROM practice_quiz_items i WHERE i.quiz_id=q.id) AS total";
        if(p!=null&&"lecturer".equals(p.roleCode())){
            scope(p,"lecturer");
            return db.queryForList(select+" "+QUIZ+"""
                AND EXISTS(SELECT 1 FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
                  WHERE ta.course_id=c.id AND t.user_id=? AND t.id=q.teacher_id)
                ORDER BY q.created_at DESC LIMIT 100
                """,p.schoolId(),p.tenantId(),p.userId(),p.userId());
        }
        scope(p,"student");
        return db.queryForList(select+",a.score,a.submitted_at "+QUIZ.replace("WHERE s.id=?",
            "JOIN students self ON self.user_id=? AND self.school_id=s.id LEFT JOIN practice_attempts a ON a.quiz_id=q.id AND a.student_id=self.id WHERE s.id=?")
            +STUDENT+" ORDER BY q.created_at DESC LIMIT 100",p.userId(),p.schoolId(),p.tenantId(),p.userId(),p.userId());
    }
    @GetMapping("/quizzes/{id}")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> questions(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        student(id,p);
        return decodeOptions(db.queryForList("""
          SELECT b.id,b.prompt,b.kind,b.options::text AS options,i.position FROM practice_quiz_items i
          JOIN practice_questions b ON b.id=i.question_id JOIN practice_quizzes q ON q.id=i.quiz_id AND q.course_id=b.course_id AND q.teacher_id=b.teacher_id
          WHERE i.quiz_id=? ORDER BY i.position
          """,id));
    }
    public record Submission(@NotNull @Size(min=1,max=30) Map<String,Integer> answers){}
    @PostMapping("/quizzes/{id}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> submit(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Submission req){
        UUID sid=student(id,p);
        var rows=db.queryForList("""
          SELECT b.id,b.correct_index,jsonb_array_length(b.options) AS option_count
          FROM practice_quiz_items i JOIN practice_questions b ON b.id=i.question_id
          JOIN practice_quizzes q ON q.id=i.quiz_id AND q.course_id=b.course_id AND q.teacher_id=b.teacher_id
          WHERE i.quiz_id=? ORDER BY i.position
          """,id);
        if(rows.isEmpty()||req.answers()==null||req.answers().size()!=rows.size())throw new IllegalArgumentException("أجب عن جميع أسئلة التدريب");
        int score=0;
        for(var r:rows){
            Integer selected=req.answers().get(r.get("id").toString());
            if(selected==null||selected<0||selected>=(Integer)r.get("option_count"))throw new IllegalArgumentException("إجابة غير صالحة");
            if(selected.equals(r.get("correct_index")))score++;
        }
        int inserted=db.update("""
          INSERT INTO practice_attempts(quiz_id,student_id,score,total,answers) VALUES (?,?,?,?,CAST(? AS jsonb))
          ON CONFLICT(quiz_id,student_id) DO NOTHING
          """,id,sid,score,rows.size(),encode(req.answers()));
        if(inserted!=1)throw new IllegalArgumentException("سبق تسليم هذا التدريب");
        return Map.of("score",score,"total",rows.size(),"message_ar","تم التصحيح الآلي");
    }
    @GetMapping("/quizzes/{id}/result")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional(readOnly=true)
    public Map<String,Object> result(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        UUID sid=student(id,p);
        var attempts=db.queryForList("SELECT score,total,answers::text AS answers FROM practice_attempts WHERE quiz_id=? AND student_id=?",id,sid);
        if(attempts.isEmpty())throw new TenantAccessException("سلّم التدريب أولاً");
        var attempt=attempts.getFirst();
        var selected=answers((String)attempt.get("answers"));
        var review=decodeOptions(db.queryForList("""
          SELECT b.id,b.prompt,b.options::text AS options,b.correct_index,b.explanation
          FROM practice_quiz_items i JOIN practice_questions b ON b.id=i.question_id
          JOIN practice_quizzes q ON q.id=i.quiz_id AND q.course_id=b.course_id AND q.teacher_id=b.teacher_id
          WHERE i.quiz_id=? ORDER BY i.position
          """,id));
        for(var r:review)r.put("selected_index",selected.get(r.get("id").toString()));
        return Map.of("score",attempt.get("score"),"total",attempt.get("total"),"review",review);
    }
}
