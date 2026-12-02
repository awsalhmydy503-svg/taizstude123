package ye.gov.taiz.edu.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/live-sessions/{sessionId}/interactions")
public class LessonInteractionController {
    private final JdbcTemplate db;
    public LessonInteractionController(JdbcTemplate db){this.db=db;}

    private void authorize(UUID id,TaizUserPrincipal p,boolean write){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!List.of("student","lecturer").contains(p.roleCode()))
            throw new TenantAccessException("التفاعل متاح للمعلم والطلاب المخولين");
        var rows=db.queryForList("""
            SELECT ls.id FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
            JOIN schools s ON s.id=vc.school_id AND s.status='active'
            JOIN teachers t ON t.id=vc.lecturer_id AND t.school_id=s.id
            JOIN users tu ON tu.id=t.user_id AND tu.tenant_id=s.tenant_id AND tu.school_id=s.id AND tu.account_status='active'
            JOIN class_sections cs ON cs.id=vc.class_section_id AND cs.school_id=s.id
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
            JOIN users u ON u.id=? AND u.tenant_id=s.tenant_id AND u.school_id=s.id AND u.account_status='active'
            WHERE ls.id=? AND s.id=? AND s.tenant_id=? AND ls.session_status='live' AND vc.room_scope='school'
              AND ((?='lecturer' AND t.user_id=u.id) OR
                (?='student' AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                    WHERE st.user_id=u.id AND st.school_id=s.id AND st.enrollment_status='active'
                    AND e.school_id=s.id AND e.class_section_id=cs.id AND e.academic_year_id=ay.id AND e.status='approved')))
            """+(write?" FOR UPDATE OF ls":""),p.userId(),id,p.schoolId(),p.tenantId(),p.roleCode(),p.roleCode());
        if(rows.isEmpty())throw new TenantAccessException("الحصة غير مفتوحة أو خارج نطاقك");
    }
    @GetMapping
    @PreAuthorize("hasAnyRole('LECTURER','STUDENT')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(@PathVariable UUID sessionId,@AuthenticationPrincipal TaizUserPrincipal p){
        authorize(sessionId,p,false);
        if("student".equals(p.roleCode()))return db.queryForList("""
            SELECT id,kind,question,status,reply,created_at,resolved_at
            FROM lesson_interactions WHERE session_id=? AND student_user_id=?
            ORDER BY (status='pending') DESC,created_at DESC LIMIT 100
            """,sessionId,p.userId());
        return db.queryForList("""
            SELECT i.id,i.kind,i.question,i.status,i.reply,i.created_at,i.resolved_at,u.full_name_ar AS student_name
            FROM lesson_interactions i JOIN users u ON u.id=i.student_user_id
            WHERE i.session_id=? AND u.school_id=? AND u.tenant_id=?
            ORDER BY (i.status='pending') DESC,CASE WHEN i.status='pending' THEN i.created_at END ASC,i.created_at DESC LIMIT 200
            """,sessionId,p.schoolId(),p.tenantId());
    }
    public record Submission(@NotBlank String kind,@Size(max=500) String question){}
    @PostMapping
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> submit(@PathVariable UUID sessionId,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Submission req){
        authorize(sessionId,p,true);
        if(!"student".equals(p.roleCode()))throw new TenantAccessException("هذا الإجراء خاص بالطالب");
        String q=req.question()==null?"":req.question().trim();
        if(!List.of("hand","question").contains(req.kind())||q.length()>500||("question".equals(req.kind())&&q.isBlank())||("hand".equals(req.kind())&&!q.isEmpty()))
            throw new IllegalArgumentException("تحقق من نوع الطلب ونص السؤال");
        if("hand".equals(req.kind())){
            var old=db.queryForList("SELECT id FROM lesson_interactions WHERE session_id=? AND student_user_id=? AND kind='hand' AND status='pending'",sessionId,p.userId());
            if(!old.isEmpty())return Map.of("id",old.getFirst().get("id"),"message_ar","طلب رفع اليد موجود مسبقاً");
        }
        Integer count=db.queryForObject("SELECT COUNT(*) FROM lesson_interactions WHERE session_id=? AND student_user_id=? AND status='pending'",Integer.class,sessionId,p.userId());
        if(count!=null&&count>=3)throw new IllegalArgumentException("لديك ثلاثة طلبات معلقة؛ انتظر رد المعلم");
        Boolean recent=db.queryForObject("SELECT EXISTS(SELECT 1 FROM lesson_interactions WHERE session_id=? AND student_user_id=? AND created_at>NOW()-INTERVAL '5 seconds')",Boolean.class,sessionId,p.userId());
        if(Boolean.TRUE.equals(recent))throw new IllegalArgumentException("انتظر قليلاً قبل إرسال طلب آخر");
        Integer total=db.queryForObject("SELECT COUNT(*) FROM lesson_interactions WHERE session_id=? AND student_user_id=?",Integer.class,sessionId,p.userId());
        if(total!=null&&total>=30)throw new IllegalArgumentException("بلغت الحد المسموح للطلبات في الحصة");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO lesson_interactions(id,session_id,student_user_id,kind,question) VALUES (?,?,?,?,?)",id,sessionId,p.userId(),req.kind(),q);
        return Map.of("id",id,"message_ar","تم إرسال الطلب إلى المعلم");
    }
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> cancel(@PathVariable UUID sessionId,@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        authorize(sessionId,p,true);
        if(!"student".equals(p.roleCode()))throw new TenantAccessException("هذا الإجراء خاص بالطالب");
        if(db.update("UPDATE lesson_interactions SET status='cancelled',resolved_at=NOW() WHERE id=? AND session_id=? AND student_user_id=? AND status='pending'",id,sessionId,p.userId())!=1)
            throw new IllegalArgumentException("الطلب غير متاح للإلغاء");
        return Map.of("message_ar","تم إلغاء الطلب");
    }
    public record Resolution(@NotBlank String decision,@Size(max=500) String reply){}
    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> resolve(@PathVariable UUID sessionId,@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Resolution req){
        authorize(sessionId,p,true);
        if(!"lecturer".equals(p.roleCode()))throw new TenantAccessException("المعلم المكلف فقط");
        String reply=req.reply()==null?"":req.reply().trim();
        if(!List.of("answered","dismissed").contains(req.decision())||reply.length()>500||("dismissed".equals(req.decision())&&!reply.isEmpty()))
            throw new IllegalArgumentException("تحقق من الإجراء والرد");
        if(db.update("UPDATE lesson_interactions SET status=?,reply=?,resolved_at=NOW() WHERE id=? AND session_id=? AND status='pending'",req.decision(),reply, id,sessionId)!=1)
            throw new IllegalArgumentException("الطلب غير متاح أو تمت معالجته");
        return Map.of("message_ar","تم تحديث الطلب");
    }
}
