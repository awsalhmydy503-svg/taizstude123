package ye.gov.taiz.edu.exams;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.math.BigDecimal;
import java.util.*;

@RestController
public class ExamController {
    @PersistenceContext private EntityManager em;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.exam-transaction-scope:false}")
    private boolean examTransactionScope;

    // Opt-in rehearsal only. The authenticated principal must match the
    // SecurityContext and the scope must live in the same JPA transaction.
    private void installExamScope(TaizUserPrincipal p) {
        if (!examTransactionScope) return;
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (p == null || p.userId() == null || p.tenantId() == null || p.roleCode() == null
            || auth == null || !auth.isAuthenticated() || !p.equals(auth.getPrincipal())) {
            throw new TenantAccessException("نطاق المصادقة غير صالح");
        }
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
            || !em.isJoinedToTransaction()) {
            throw new IllegalStateException("Exam scope requires an active JPA transaction");
        }
        em.createNativeQuery("""
            SELECT set_config('app.current_user_id', ?1, true),
                   set_config('app.current_tenant_id', ?2, true),
                   set_config('app.current_role', ?3, true),
                   set_config('app.current_district_id', ?4, true),
                   set_config('app.current_school_id', ?5, true)
            """)
            .setParameter(1,p.userId().toString())
            .setParameter(2,p.tenantId().toString())
            .setParameter(3,p.roleCode())
            .setParameter(4,p.districtId()==null?"":p.districtId().toString())
            .setParameter(5,p.schoolId()==null?"":p.schoolId().toString())
            .getSingleResult();
    }

    private final AuditLogService auditLogService;
    private final ObjectMapper json=new ObjectMapper();
    public ExamController(AuditLogService auditLogService){this.auditLogService=auditLogService;}
    public record AnswerItem(@NotNull UUID questionVersionId,@NotBlank @Size(max=50) String selectedOption){}
    public record HeartbeatPayload(@NotNull @Size(max=100) List<@Valid AnswerItem> answers,Integer remainingSeconds){}
    public record SubmitPayload(@NotNull @Size(max=100) List<@Valid AnswerItem> answers){}
    @SuppressWarnings("unchecked")
    private List<Object[]> rows(String sql,Object... args){
        var q=em.createNativeQuery(sql);
        for(int i=0;i<args.length;i++)q.setParameter(i+1,args[i]);
        return q.getResultList();
    }
    private int update(String sql,Object... args){
        var q=em.createNativeQuery(sql);
        for(int i=0;i<args.length;i++)q.setParameter(i+1,args[i]);
        return q.executeUpdate();
    }
    private static final String STUDENT_SCOPE="""
      FROM exams e JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id
      JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=e.tenant_id AND ay.is_current
      JOIN users u ON u.id=?1 AND u.tenant_id=e.tenant_id AND u.account_status='active'
      JOIN students st ON st.user_id=u.id AND st.school_id=u.school_id AND st.enrollment_status='active'
      JOIN schools s ON s.id=st.school_id AND s.tenant_id=e.tenant_id AND s.status='active'
      JOIN enrollments en ON en.student_id=st.id AND en.school_id=s.id AND en.academic_year_id=ay.id AND en.grade_id=sub.grade_id AND en.status='approved'
      JOIN class_sections cs ON cs.id=en.class_section_id AND cs.school_id=s.id AND cs.grade_id=en.grade_id AND cs.academic_year_id=ay.id
      WHERE e.tenant_id=?2 AND s.id=?3 AND (e.exam_scope='central' OR e.school_id=s.id)
      """;
    private void requireStudent(TaizUserPrincipal p){
        if(p==null||!"student".equals(p.roleCode())||p.schoolId()==null||p.tenantId()==null)throw new TenantAccessException("حساب طالب غير مخول");
    }
    @GetMapping("/exams")
    @PreAuthorize("hasAnyRole('STUDENT','GOVERNORATE_ADMIN','EXAM_COMMITTEE','SCHOOL_PRINCIPAL','CENTRAL_OPS')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> listExams(@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        List<Object[]> data;
        if("student".equals(p.roleCode())){
            requireStudent(p);
            data=rows("SELECT e.id,e.exam_scope,e.title_ar,e.duration_minutes,e.total_marks,e.status,sub.name_ar,e.created_by,e.approved_by "+STUDENT_SCOPE+
                " AND e.status='active' AND e.approved_by IS NOT NULL AND e.opens_at IS NOT NULL AND EXISTS(SELECT 1 FROM official_exam_items i WHERE i.exam_id=e.id) ORDER BY e.created_at DESC LIMIT 100",p.userId(),p.tenantId(),p.schoolId());
        }else{
            data=rows("""
              SELECT e.id,e.exam_scope,e.title_ar,e.duration_minutes,e.total_marks,e.status,sub.name_ar,e.created_by,e.approved_by
              FROM exams e JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id
              WHERE e.tenant_id=?1 AND (?2 IN ('governorate_admin','central_ops','exam_committee') OR (?2='school_principal' AND e.school_id=CAST(?3 AS uuid) AND e.exam_scope='school'))
              ORDER BY e.created_at DESC LIMIT 100
              """,p.tenantId(),p.roleCode(),p.schoolId());
        }
        List<Map<String,Object>> result=new ArrayList<>();
        for(var r:data)result.add(Map.of("id",r[0],"exam_scope",r[1],"title_ar",r[2],"duration_minutes",r[3],"total_marks",r[4],"status",r[5],"subject_name_ar",r[6],"created_by",r[7],"approved_by",r[8]==null?"":r[8]));
        return result;
    }
    private List<Object[]> paper(UUID examId){
        var data=rows("""
            SELECT v.id,q.question_type,v.question_body_encrypted,CAST(v.options_json AS text),v.marks,v.correct_answer_hash
            FROM official_exam_items i JOIN exams e ON e.id=i.exam_id
            JOIN question_versions v ON v.id=i.question_version_id AND v.is_locked
            JOIN questions q ON q.id=v.question_id AND q.subject_id=e.subject_id
            JOIN users author ON author.id=q.created_by AND author.tenant_id=e.tenant_id
            WHERE i.exam_id=?1 ORDER BY i.position
            """,examId);
        if(data.isEmpty()||data.size()>100)throw new IllegalArgumentException("لم تُجهز ورقة أسئلة معتمدة للاختبار");
        for(var r:data){
            if(!Set.of("mcq","true_false").contains(r[1])||((BigDecimal)r[4]).signum()<=0||!keys(r).contains(r[5]))
                throw new IllegalArgumentException("ورقة الاختبار غير صالحة للتصحيح الموضوعي");
        }
        return data;
    }
    private List<Map<String,String>> options(Object[] r){
        try{
            List<Map<String,String>> opts=json.readValue((String)r[3],new TypeReference<List<Map<String,String>>>(){});
            if(opts==null||opts.size()<2||opts.size()>6||opts.stream().anyMatch(o->o==null||o.get("key")==null||o.get("key").isBlank()||o.get("key").length()>50||o.get("text")==null||o.get("text").isBlank())
                ||opts.stream().map(o->o.get("key")).distinct().count()!=opts.size())throw new IllegalArgumentException();
            return opts.stream().map(o->Map.of("key",o.get("key"),"text",o.get("text"))).toList();
        }catch(Exception e){throw new IllegalArgumentException("خيارات سؤال غير صالحة");}
    }
    private Set<String> keys(Object[] r){
        Set<String> keys=new HashSet<>();for(var o:options(r))keys.add(o.get("key"));return keys;
    }
    private void validatePaper(UUID id,List<Object[]> paper,BigDecimal total){
        BigDecimal sum=paper.stream().map(r->(BigDecimal)r[4]).reduce(BigDecimal.ZERO,BigDecimal::add);
        if(sum.compareTo(total)!=0)throw new IllegalArgumentException("مجموع درجات الورقة لا يطابق الدرجة العظمى");
    }
    @PostMapping("/exams/{id}/approve")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','EXAM_COMMITTEE','SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String,Object>> approveExam(@PathVariable("id") UUID examId,@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        var data=rows("SELECT id,school_id,exam_scope,created_by,title_ar,status,total_marks FROM exams WHERE id=?1 AND tenant_id=?2 FOR UPDATE",examId,p.tenantId());
        if(data.isEmpty())throw new TenantAccessException("الاختبار خارج نطاقك");
        var r=data.getFirst();
        if(Objects.equals(r[3],p.userId()))throw new TenantAccessException("لا يجوز لمنشئ الاختبار اعتماده بنفسه");
        if(!List.of("governorate_admin","school_principal").contains(p.roleCode())||
           ("governorate_admin".equals(p.roleCode())&&!"central".equals(r[2]))||
           ("school_principal".equals(p.roleCode())&&(!"school".equals(r[2])||p.schoolId()==null||!Objects.equals(r[1],p.schoolId()))))
            throw new TenantAccessException("الاختبار خارج نطاق الاعتماد");
        if(!"under_review".equals(r[5]))throw new IllegalArgumentException("الاختبار ليس في مرحلة المراجعة");
        validatePaper(examId,paper(examId),(BigDecimal)r[6]);
        if(rows("SELECT id,status FROM exams WHERE id=?1 AND opens_at>clock_timestamp() AND closes_at>=opens_at+make_interval(mins=>duration_minutes)",examId).isEmpty())
            throw new IllegalArgumentException("موعد الاختبار غير صالح للاعتماد");
        if(update("UPDATE exams SET status='active',approved_by=?1 WHERE id=?2 AND status='under_review'",p.userId(),examId)!=1)
            throw new IllegalArgumentException("تغيرت حالة الاختبار");
        auditLogService.log(p.userId(),p.tenantId(),(UUID)r[1],"EXAM_APPROVED","exams",examId,"{}",null);
        return ResponseEntity.ok(Map.of("exam_id",examId,"status","active","message_ar","تم اعتماد الاختبار"));
    }
    private Object[] eligible(UUID id,TaizUserPrincipal p){
        requireStudent(p);
        var r=rows("SELECT e.id,e.title_ar,e.duration_minutes,e.total_marks,st.id,s.id,e.status "+STUDENT_SCOPE+
            " AND e.id=?4 AND e.approved_by IS NOT NULL AND e.status='active' AND e.opens_at<=clock_timestamp() AND e.closes_at IS NOT NULL FOR SHARE OF e FOR UPDATE OF st",p.userId(),p.tenantId(),p.schoolId(),id);
        if(r.isEmpty())throw new TenantAccessException("الاختبار غير متاح لقيدك الدراسي");
        return r.getFirst();
    }
    private Object[] session(UUID exam,UUID student){
        var data=rows("""
            SELECT id,session_state,GREATEST(0,FLOOR(EXTRACT(EPOCH FROM (deadline_at-clock_timestamp()))))::int
            FROM exam_sessions WHERE exam_id=?1 AND student_id=?2 FOR UPDATE
            """,exam,student);
        return data.isEmpty()?null:data.getFirst();
    }
    @PostMapping("/exams/{id}/start")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String,Object>> startOrResumeExamSession(@PathVariable("id") UUID examId,@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        var e=eligible(examId,p);
        var paper=paper(examId);validatePaper(examId,paper,(BigDecimal)e[3]);
        UUID student=(UUID)e[4];var s=session(examId,student);boolean resumed=s!=null;
        if(s==null){
            update("""
              INSERT INTO exam_sessions(exam_id,student_id,school_id,started_at,deadline_at,remaining_seconds)
              SELECT ?1,?2,?3,clock_timestamp(),LEAST(e.closes_at,clock_timestamp()+make_interval(mins=>?4)),?4*60
              FROM exams e WHERE e.id=?1 AND e.closes_at>clock_timestamp()
              """,examId,student,e[5],((Number)e[2]).intValue());
            s=session(examId,student);
            if(s==null)throw new IllegalArgumentException("انتهت نافذة الاختبار");
        }
        if(!List.of("in_progress","interrupted_saved").contains(s[1]))throw new IllegalArgumentException("الجلسة مغلقة ولا يمكن إعادة فتحها");
        UUID sid=(UUID)s[0];int seconds=((Number)s[2]).intValue();
        if(seconds<=0)throw new IllegalArgumentException("انتهى وقت الاختبار؛ لا يمكن استئناف الإجابة");
        Map<String,String> saved=new HashMap<>();
        for(var a:rows("SELECT question_version_id,answer_payload->>'selected' FROM exam_answers WHERE exam_session_id=?1",sid))
            if(a[1]!=null&&paper.stream().anyMatch(r->r[0].equals(a[0])))saved.put(a[0].toString(),a[1].toString());
        List<Map<String,Object>> questions=new ArrayList<>();
        for(var q:paper)questions.add(Map.of("question_version_id",q[0],"question_type",q[1],"question_body",q[2],"options",options(q),"marks",q[4]));
        return ResponseEntity.ok(Map.of("session_id",sid,"exam_id",examId,"title_ar",e[1],"duration_minutes",e[2],"total_marks",e[3],
            "remaining_seconds",seconds,"resumed_after_interruption",resumed,"saved_answers",saved,"questions",questions,"message_ar","الوقت محسوب من الخادم؛ استعدت الإجابات المحفوظة إن وجدت"));
    }
    private void save(UUID sid,List<Object[]> paper,List<AnswerItem> answers){
        if(answers==null||answers.size()>paper.size())throw new IllegalArgumentException("عدد الإجابات غير صالح");
        Map<UUID,Set<String>> allowed=new HashMap<>();
        for(var r:paper)allowed.put((UUID)r[0],keys(r));
        Set<UUID> seen=new HashSet<>();
        for(var a:answers){
            if(a==null||!allowed.containsKey(a.questionVersionId())||!allowed.get(a.questionVersionId()).contains(a.selectedOption())||!seen.add(a.questionVersionId()))
                throw new IllegalArgumentException("إجابة لا تنتمي إلى ورقة الاختبار");
            String encoded;
            try{encoded=json.writeValueAsString(Map.of("selected",a.selectedOption()));}catch(Exception ex){throw new IllegalArgumentException("تعذر حفظ الإجابة");}
            update("""
              INSERT INTO exam_answers(exam_session_id,question_version_id,answer_payload,saved_at)
              VALUES (?1,?2,CAST(?3 AS jsonb),clock_timestamp())
              ON CONFLICT(exam_session_id,question_version_id) DO UPDATE SET answer_payload=EXCLUDED.answer_payload,saved_at=EXCLUDED.saved_at
              """,sid,a.questionVersionId(),encoded);
        }
    }
    @PostMapping("/exams/{id}/sessions/heartbeat")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String,Object>> saveHeartbeat(@PathVariable("id") UUID examId,@Valid @RequestBody HeartbeatPayload payload,@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        var e=eligible(examId,p);var s=session(examId,(UUID)e[4]);
        if(s==null||!List.of("in_progress","interrupted_saved").contains(s[1])||((Number)s[2]).intValue()<=0)
            throw new IllegalArgumentException("لا توجد جلسة متاحة للحفظ");
        var paper=paper(examId);validatePaper(examId,paper,(BigDecimal)e[3]);UUID sid=(UUID)s[0];
        save(sid,paper,payload.answers());
        if(update("""
          UPDATE exam_sessions SET last_heartbeat_at=clock_timestamp(),remaining_seconds=GREATEST(0,FLOOR(EXTRACT(EPOCH FROM (deadline_at-clock_timestamp()))))::int
          WHERE id=?1 AND deadline_at>clock_timestamp()
          """,sid)!=1)throw new IllegalArgumentException("انتهت مدة الاختبار");
        int seconds=((Number)session(examId,(UUID)e[4])[2]).intValue();
        return ResponseEntity.ok(Map.of("session_id",sid,"saved_count",payload.answers().size(),"remaining_seconds",seconds,"message_ar","حفظ الخادم الإجابات"));
    }
    @PostMapping("/exams/{id}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String,Object>> submitExam(@PathVariable("id") UUID examId,@Valid @RequestBody SubmitPayload payload,@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        var e=eligible(examId,p);UUID student=(UUID)e[4];var s=session(examId,student);
        if(s==null)throw new IllegalArgumentException("لا توجد جلسة");
        UUID sid=(UUID)s[0];
        if("submitted".equals(s[1]))return ResponseEntity.ok(Map.of("session_id",sid,"message_ar","تم تسليم الاختبار مسبقاً؛ النتيجة بانتظار الاعتماد"));
        if(!List.of("in_progress","interrupted_saved").contains(s[1]))throw new IllegalArgumentException("الجلسة مغلقة");
        var paper=paper(examId);validatePaper(examId,paper,(BigDecimal)e[3]);
        if(((Number)s[2]).intValue()>0){
            save(sid,paper,payload.answers());
            if(update("UPDATE exam_sessions SET session_state='submitted',submitted_at=clock_timestamp(),remaining_seconds=0 WHERE id=?1 AND deadline_at>clock_timestamp()",sid)!=1)
                throw new IllegalArgumentException("انتهى الوقت؛ أعد التسليم لاعتماد المحفوظ سابقاً");
        }else{
            update("UPDATE exam_sessions SET session_state='submitted',submitted_at=clock_timestamp(),remaining_seconds=0 WHERE id=?1",sid);
        }
        BigDecimal score=BigDecimal.ZERO;
        for(var a:rows("SELECT question_version_id,answer_payload->>'selected' FROM exam_answers WHERE exam_session_id=?1",sid))
            for(var q:paper)if(q[0].equals(a[0])&&Objects.equals(q[5],a[1]))score=score.add((BigDecimal)q[4]);
        update("INSERT INTO exam_grades(exam_session_id,student_id,school_id,auto_score,manual_score,final_score,is_published) VALUES (?1,?2,?3,?4,0,?4,FALSE)",sid,student,e[5],score);
        return ResponseEntity.ok(Map.of("session_id",sid,"message_ar","تم تسليم الاختبار؛ النتيجة بانتظار المراجعة والاعتماد"));
    }
    @GetMapping("/results")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> getMyPublishedResults(@AuthenticationPrincipal TaizUserPrincipal p){
        installExamScope(p);
        requireStudent(p);
        var data=rows("""
          SELECT e.title_ar,sub.name_ar,eg.final_score,e.total_marks,eg.graded_at
          FROM exam_grades eg JOIN exam_sessions es ON es.id=eg.exam_session_id AND es.student_id=eg.student_id AND es.school_id=eg.school_id
          JOIN exams e ON e.id=es.exam_id JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id
          JOIN students st ON st.id=eg.student_id JOIN users u ON u.id=st.user_id AND u.tenant_id=e.tenant_id
          WHERE u.id=?1 AND e.tenant_id=?2 AND st.school_id=?3 AND eg.school_id=?3 AND eg.is_published AND e.status='published'
          ORDER BY eg.graded_at DESC LIMIT 100
          """,p.userId(),p.tenantId(),p.schoolId());
        List<Map<String,Object>> result=new ArrayList<>();for(var r:data)result.add(Map.of("exam_title_ar",r[0],"subject_name_ar",r[1],"final_score",r[2],"total_marks",r[3],"graded_at",r[4].toString()));return result;
    }
}
