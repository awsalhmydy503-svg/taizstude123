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
import java.util.*;

@RestController
@RequestMapping("/lesson-videos")
public class LessonVideoController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public LessonVideoController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}
    private void scope(TaizUserPrincipal p){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!List.of("student","lecturer","school_principal").contains(p.roleCode())
          || !Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM schools s JOIN users u ON u.school_id=s.id AND u.tenant_id=s.tenant_id
          WHERE s.id=? AND s.tenant_id=? AND s.status='active' AND u.id=? AND u.account_status='active')
          """,Boolean.class,p.schoolId(),p.tenantId(),p.userId())))
            throw new TenantAccessException("أرشيف المدرسة غير متاح لهذا الحساب");
    }
    private static final String BASE="""
       FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
       JOIN schools s ON s.id=vc.school_id
       JOIN class_sections cs ON cs.id=vc.class_section_id AND cs.school_id=s.id
       JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
       JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=s.tenant_id
       JOIN teachers t ON t.id=vc.lecturer_id AND t.school_id=s.id
       JOIN users u ON u.id=t.user_id AND u.tenant_id=s.tenant_id AND u.school_id=s.id
       LEFT JOIN courses c ON c.id=vc.course_id AND c.school_id=s.id
       LEFT JOIN subjects sub ON sub.id=c.subject_id AND sub.tenant_id=s.tenant_id
       LEFT JOIN lesson_video_archive a ON a.session_id=ls.id
       WHERE s.id=? AND s.tenant_id=? AND s.status='active' AND vc.room_scope='school' AND ls.session_status='ended'
       """;
    @GetMapping
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p){
        scope(p);
        String select="""
          SELECT ls.id AS session_id,vc.title_ar,g.code AS grade_code,g.name_ar AS grade_name,
            cs.section_name,COALESCE(sub.name_ar,c.title_ar,vc.title_ar) AS subject_ar,
            u.full_name_ar AS teacher_name,ls.scheduled_start,a.youtube_video_id,
            COALESCE(a.review_status,'not_submitted') AS review_status
          """;
        String order=" ORDER BY ls.scheduled_start DESC,ls.id LIMIT 500";
        return switch(p.roleCode()){
            case "school_principal" -> db.queryForList(select+BASE+order,p.schoolId(),p.tenantId());
            case "lecturer" -> db.queryForList(select+BASE+" AND t.user_id=?"+order,p.schoolId(),p.tenantId(),p.userId());
            default -> db.queryForList(select+BASE+"""
              AND a.review_status='published' AND EXISTS(
                SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                WHERE st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active'
                AND e.school_id=s.id AND e.status='approved' AND e.class_section_id=cs.id
                AND e.academic_year_id=ay.id AND e.grade_id=g.id)
              """+order,p.schoolId(),p.tenantId(),p.userId());
        };
    }
    public record Video(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{11}") String videoId){}
    @PostMapping("/{id}")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> submit(@AuthenticationPrincipal TaizUserPrincipal p,@PathVariable UUID id,@Valid @RequestBody Video req){
        scope(p);
        if(!"lecturer".equals(p.roleCode()))throw new TenantAccessException("المعلم المكلف فقط");
        if(req.videoId()==null||!req.videoId().matches("[A-Za-z0-9_-]{11}"))throw new IllegalArgumentException("معرف فيديو يوتيوب غير صالح");
        if(db.queryForList("SELECT ls.id "+BASE+" AND t.user_id=? AND ls.id=? FOR UPDATE OF ls",p.schoolId(),p.tenantId(),p.userId(),id).isEmpty())
            throw new TenantAccessException("الحصة غير منتهية أو ليست ضمن صلاحيتك");
        int n=db.update("""
          INSERT INTO lesson_video_archive(session_id,youtube_video_id,submitted_by) VALUES (?,?,?)
          ON CONFLICT(session_id) DO UPDATE SET youtube_video_id=EXCLUDED.youtube_video_id,submitted_by=EXCLUDED.submitted_by,
          submitted_at=NOW(),review_status='pending',reviewed_by=NULL,reviewed_at=NULL
          WHERE lesson_video_archive.review_status<>'published'
          """,id,req.videoId(),p.userId());
        if(n!=1)throw new IllegalArgumentException("اسحب اعتماد الفيديو السابق قبل استبداله");
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"LESSON_VIDEO_SUBMITTED","lesson_video_archive",id,"{}",null);
        return Map.of("message_ar","تم إرسال رابط التسجيل للمراجعة");
    }
    public record Review(@NotBlank String decision,boolean privacyReviewed,
                         @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{11}") String expectedVideoId){}
    @PostMapping("/{id}/review")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public Map<String,Object> review(@AuthenticationPrincipal TaizUserPrincipal p,@PathVariable UUID id,@Valid @RequestBody Review req){
        scope(p);
        if(!"school_principal".equals(p.roleCode()))throw new TenantAccessException("مراجعة الفيديو من صلاحية إدارة المدرسة");
        if(!List.of("published","withdrawn").contains(req.decision())||("published".equals(req.decision())&&!req.privacyReviewed()))
            throw new IllegalArgumentException("يجب مراجعة التسجيل والتحقق من الخصوصية قبل إتاحته");
        if(db.queryForList("SELECT ls.id "+BASE+" AND ls.id=? FOR UPDATE OF ls",p.schoolId(),p.tenantId(),id).isEmpty())
            throw new TenantAccessException("الحصة خارج نطاق المدرسة");
        if(req.expectedVideoId()==null||!req.expectedVideoId().matches("[A-Za-z0-9_-]{11}"))
            throw new IllegalArgumentException("يجب تحديد الفيديو الذي تمت مراجعته");
        String expected="published".equals(req.decision())?"pending":"published";
        if(db.update("UPDATE lesson_video_archive SET review_status=?,reviewed_by=?,reviewed_at=NOW() WHERE session_id=? AND review_status=? AND youtube_video_id=?",req.decision(),p.userId(),id,expected,req.expectedVideoId())!=1)
            throw new IllegalArgumentException("تغير الرابط أو حالة التسجيل؛ حدّث الأرشيف وراجع الفيديو من جديد");
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"LESSON_VIDEO_"+req.decision().toUpperCase(Locale.ROOT),"lesson_video_archive",id,"{}",null);
        return Map.of("message_ar","published".equals(req.decision())?"تم اعتماد رابط الدرس داخل المنصة":"تم إخفاء الرابط من المنصة؛ راجع خصوصية الفيديو في يوتيوب أيضاً");
    }
}
