package ye.gov.taiz.edu.exams;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/official-exams")
@PreAuthorize("hasAnyRole('LECTURER','SCHOOL_PRINCIPAL','EXAM_COMMITTEE','GOVERNORATE_ADMIN')")
public class OfficialExamManagement {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AuditLogService audit;
    public OfficialExamManagement(JdbcTemplate db,ObjectMapper json,AuditLogService audit){this.db=db;this.json=json;this.audit=audit;}
    private void check(TaizUserPrincipal p){
        if(p==null||p.tenantId()==null||!Set.of("lecturer","school_principal","exam_committee","governorate_admin").contains(p.roleCode()))
            throw new TenantAccessException("غير مخول بإدارة الاختبارات");
        if(!Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
            WHERE u.id=? AND u.tenant_id=? AND u.account_status='active' AND r.code=?
            AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW())
            AND ((r.code IN ('lecturer','school_principal') AND u.school_id=CAST(? AS uuid) AND ur.scope_type='school' AND ur.scope_id=u.school_id
              AND EXISTS(SELECT 1 FROM schools s WHERE s.id=u.school_id AND s.tenant_id=u.tenant_id AND s.status='active'))
              OR (r.code IN ('exam_committee','governorate_admin') AND ur.scope_type='governorate' AND ur.scope_id=u.tenant_id)))
            """,Boolean.class,p.userId(),p.tenantId(),p.roleCode(),p.schoolId())))throw new TenantAccessException("حساب الإدارة غير نشط أو خارج النطاق");
    }
    private List<Map<String,Object>> subjects(TaizUserPrincipal p){
        if("lecturer".equals(p.roleCode()))return db.queryForList("""
            SELECT DISTINCT sub.id,sub.name_ar,g.name_ar AS grade_name
            FROM subjects sub JOIN grades g ON g.id=sub.grade_id AND g.tenant_id=sub.tenant_id
            JOIN courses c ON c.subject_id=sub.id AND c.is_active
            JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current AND ay.tenant_id=sub.tenant_id
            JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
            WHERE sub.tenant_id=? AND c.school_id=? AND t.user_id=? ORDER BY grade_name,sub.name_ar
            """,p.tenantId(),p.schoolId(),p.userId());
        if("exam_committee".equals(p.roleCode()))return db.queryForList("""
            SELECT sub.id,sub.name_ar,g.name_ar AS grade_name FROM subjects sub JOIN grades g ON g.id=sub.grade_id AND g.tenant_id=sub.tenant_id
            WHERE sub.tenant_id=? AND sub.is_central_exam_subject ORDER BY g.name_ar,sub.name_ar
            """,p.tenantId());
        return List.of();
    }
    private static final String ACCESS="""
      e.tenant_id=? AND ((?='lecturer' AND e.created_by=? AND e.exam_scope='school' AND e.school_id=CAST(? AS uuid))
      OR (?='school_principal' AND e.exam_scope='school' AND e.school_id=CAST(? AS uuid))
      OR (? IN ('exam_committee','governorate_admin') AND e.exam_scope='central'))
      """;
    private Object[] args(TaizUserPrincipal p){return new Object[]{p.tenantId(),p.roleCode(),p.userId(),p.schoolId(),p.roleCode(),p.schoolId(),p.roleCode()};}
    private Object[] append(Object[] a,Object b){Object[] out=Arrays.copyOf(a,a.length+1);out[a.length]=b;return out;}
    @GetMapping
    @Transactional(readOnly=true)
    public Map<String,Object> overview(@AuthenticationPrincipal TaizUserPrincipal p){
        check(p);
        var exams=db.queryForList("""
          SELECT e.id,e.title_ar,e.status,e.exam_scope,e.total_marks,e.duration_minutes,e.opens_at,e.closes_at,sub.name_ar AS subject_name,
            (e.created_by=CAST(? AS uuid)) AS is_creator,
            (SELECT COUNT(*) FROM official_exam_items i WHERE i.exam_id=e.id) AS question_count,
            (SELECT COUNT(*) FROM exam_sessions es WHERE es.exam_id=e.id) AS started_count,
            (SELECT COUNT(*) FROM exam_sessions es WHERE es.exam_id=e.id AND es.session_state='submitted') AS submitted_count
          FROM exams e JOIN subjects sub ON sub.id=e.subject_id AND sub.tenant_id=e.tenant_id WHERE
          """+ACCESS+" ORDER BY e.created_at DESC LIMIT 100",prepend(p.userId(),args(p)));
        return Map.of("role",p.roleCode(),"subjects",subjects(p),"exams",exams);
    }
    private Object[] prepend(Object first,Object[] a){Object[] out=new Object[a.length+1];out[0]=first;System.arraycopy(a,0,out,1,a.length);return out;}
    public record Item(@NotBlank @Size(max=1000) String prompt,@NotBlank String kind,
       @NotNull @Size(min=2,max=4) List<String> options,@Min(0) @Max(3) int correctIndex,@Min(1) @Max(100) int marks){}
    public record Create(@NotNull UUID subjectId,@NotBlank @Size(max=250) String title,@Min(5) @Max(180) int duration,
       @NotNull OffsetDateTime opensAt,@NotNull OffsetDateTime closesAt,@NotNull @Size(min=1,max=30) List<@Valid Item> items){}
    @PostMapping
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Create req){
        check(p);
        if(!Set.of("lecturer","exam_committee").contains(p.roleCode()))throw new TenantAccessException("إنشاء الورقة للمعلم أو لجنة الاختبارات");
        if(req.subjectId()==null||subjects(p).stream().noneMatch(r->req.subjectId().equals(r.get("id"))))throw new TenantAccessException("المادة خارج نطاقك");
        if(req.title()==null||req.title().isBlank()||req.title().length()>250||req.duration()<5||req.duration()>180||
          req.opensAt()==null||req.closesAt()==null||!req.opensAt().isAfter(OffsetDateTime.now())||
          req.closesAt().isBefore(req.opensAt().plusMinutes(req.duration()))||req.closesAt().isAfter(req.opensAt().plusDays(7))||
          req.items()==null||req.items().isEmpty()||req.items().size()>30)throw new IllegalArgumentException("تحقق من موعد الاختبار ومدته والأسئلة");
        int total=0;
        for(var i:req.items()){
            if(i==null||i.prompt()==null||i.prompt().isBlank()||i.prompt().length()>1000||i.kind()==null||!Set.of("mcq","true_false").contains(i.kind())||
               i.options()==null||i.options().size()!=(i.kind().equals("mcq")?4:2)||i.correctIndex()<0||i.correctIndex()>=i.options().size()||
               i.options().stream().anyMatch(o->o==null||o.isBlank()||o.length()>300)||i.options().stream().map(String::trim).distinct().count()!=i.options().size()||
               (i.kind().equals("true_false")&&!i.options().equals(List.of("صواب","خطأ")))||i.marks()<1||i.marks()>100)throw new IllegalArgumentException("سؤال أو خيارات غير صالحة");
            total+=i.marks();
        }
        var years=db.queryForList("SELECT id FROM academic_years WHERE tenant_id=? AND is_current AND ? BETWEEN start_date AND end_date AND ? BETWEEN start_date AND end_date",
            p.tenantId(),req.opensAt().atZoneSameInstant(java.time.ZoneId.of("Asia/Aden")).toLocalDate(),req.closesAt().atZoneSameInstant(java.time.ZoneId.of("Asia/Aden")).toLocalDate());
        if(years.size()!=1)throw new IllegalArgumentException("الموعد خارج العام الدراسي الحالي");
        UUID id=UUID.randomUUID();boolean central="exam_committee".equals(p.roleCode());
        db.update("""
            INSERT INTO exams(id,tenant_id,school_id,subject_id,academic_year_id,exam_scope,title_ar,duration_minutes,total_marks,status,created_by,opens_at,closes_at)
            VALUES (?,?,?,?,?,?,?,?,?,'under_review',?,?,?)
            """,id,p.tenantId(),central?null:p.schoolId(),req.subjectId(),years.getFirst().get("id"),central?"central":"school",req.title().trim(),req.duration(),total,p.userId(),req.opensAt(),req.closesAt());
        int pos=0;
        for(var i:req.items()){
            UUID question=UUID.randomUUID(),version=UUID.randomUUID();
            List<Map<String,String>> opts=new ArrayList<>();
            for(int j=0;j<i.options().size();j++)opts.add(Map.of("key",String.valueOf(j),"text",i.options().get(j).trim()));
            String encoded;
            try{encoded=json.writeValueAsString(opts);}catch(Exception e){throw new IllegalArgumentException("تعذر ترميز الخيارات");}
            db.update("INSERT INTO questions(id,subject_id,question_type,difficulty_level,created_by) VALUES (?,?,?,2,?)",question,req.subjectId(),i.kind(),p.userId());
            db.update("INSERT INTO question_versions(id,question_id,version_number,question_body_encrypted,options_json,correct_answer_hash,marks,is_locked) VALUES (?,?,1,?,CAST(? AS jsonb),?,?,TRUE)",
              version,question,i.prompt().trim(),encoded,String.valueOf(i.correctIndex()),i.marks());
            db.update("INSERT INTO official_exam_items(exam_id,question_version_id,position) VALUES (?,?,?)",id,version,++pos);
        }
        audit.log(p.userId(),p.tenantId(),central?null:p.schoolId(),"OFFICIAL_EXAM_CREATED","exams",id,"{}",null);
        return Map.of("id",id,"message_ar","تم إرسال ورقة الاختبار للمراجعة");
    }
    private Map<String,Object> exam(UUID id,TaizUserPrincipal p,boolean lock){
        check(p);var result=db.queryForList("SELECT e.* FROM exams e WHERE "+ACCESS+" AND e.id=?"+(lock?" FOR UPDATE OF e":""),append(args(p),id));
        if(result.isEmpty())throw new TenantAccessException("الاختبار خارج نطاقك");return result.getFirst();
    }
    @GetMapping("/{id}/paper")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> paper(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        exam(id,p,false);
        return db.queryForList("""
          SELECT i.position,q.question_type,v.question_body_encrypted AS prompt,v.options_json::text AS options_json,v.correct_answer_hash AS correct_key,v.marks
          FROM official_exam_items i JOIN question_versions v ON v.id=i.question_version_id JOIN questions q ON q.id=v.question_id
          WHERE i.exam_id=? ORDER BY i.position
          """,id);
    }
    @PostMapping("/{id}/publish")
    @Transactional
    public Map<String,Object> publish(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        var e=exam(id,p,true);
        if(!Set.of("school_principal","governorate_admin").contains(p.roleCode())||p.userId().equals(e.get("created_by")))
            throw new TenantAccessException("النشر لمسؤول مستقل");
        if(!"active".equals(e.get("status"))||e.get("approved_by")==null||
            !Boolean.TRUE.equals(db.queryForObject("SELECT closes_at<=clock_timestamp() FROM exams WHERE id=?",Boolean.class,id)))
            throw new IllegalArgumentException("لا يمكن نشر النتائج قبل انتهاء الاختبار المعتمد");
        if(db.queryForObject("SELECT COUNT(*) FROM official_exam_items WHERE exam_id=?",Integer.class,id)==0)
            throw new IllegalArgumentException("لا توجد ورقة معتمدة");
        if(db.queryForObject("SELECT COUNT(*) FROM exam_sessions WHERE exam_id=? AND session_state NOT IN ('submitted','in_progress','interrupted_saved')",Integer.class,id)>0)
            throw new IllegalArgumentException("توجد جلسات تحتاج معالجة مستقلة");
        // Finalize only answers received before the fixed session deadline.
        int finalized=db.update("""
            UPDATE exam_sessions SET session_state='submitted',submitted_at=clock_timestamp(),remaining_seconds=0
            WHERE exam_id=? AND session_state IN ('in_progress','interrupted_saved') AND deadline_at<=clock_timestamp()
            """,id);
        if(db.queryForObject("SELECT COUNT(*) FROM exam_sessions WHERE exam_id=? AND session_state<>'submitted'",Integer.class,id)>0)
            throw new IllegalArgumentException("توجد جلسات لم تنته بعد");
        db.update("""
          INSERT INTO exam_grades(exam_session_id,student_id,school_id,auto_score,manual_score,final_score,is_published)
          SELECT es.id,es.student_id,es.school_id,
            COALESCE(SUM(CASE WHEN a.answer_payload->>'selected'=v.correct_answer_hash THEN v.marks ELSE 0 END),0),0,
            COALESCE(SUM(CASE WHEN a.answer_payload->>'selected'=v.correct_answer_hash THEN v.marks ELSE 0 END),0),FALSE
          FROM exam_sessions es JOIN official_exam_items i ON i.exam_id=es.exam_id JOIN question_versions v ON v.id=i.question_version_id
          LEFT JOIN exam_answers a ON a.exam_session_id=es.id AND a.question_version_id=v.id AND a.saved_at<=es.deadline_at
          WHERE es.exam_id=? AND es.session_state='submitted'
          GROUP BY es.id,es.student_id,es.school_id ON CONFLICT(exam_session_id) DO NOTHING
          """,id);
        int published=db.update("UPDATE exam_grades SET is_published=TRUE WHERE exam_session_id IN (SELECT id FROM exam_sessions WHERE exam_id=?) AND NOT is_published",id);
        if(published==0)throw new IllegalArgumentException("لا توجد درجات جديدة للنشر");
        db.update("UPDATE exams SET status='published',published_at=clock_timestamp() WHERE id=?",id);
        audit.log(p.userId(),p.tenantId(),(UUID)e.get("school_id"),"OFFICIAL_EXAM_RESULTS_PUBLISHED","exams",id,"{}",null);
        return Map.of("message_ar","تم نشر النتائج","published_count",published,"finalized_count",finalized);
    }
}
