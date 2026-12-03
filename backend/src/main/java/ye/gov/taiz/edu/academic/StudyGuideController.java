package ye.gov.taiz.edu.academic;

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
@RequestMapping("/study-guide")
public class StudyGuideController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    public StudyGuideController(JdbcTemplate db,ActiveRoleService roles){this.db=db;this.roles=roles;}
    @GetMapping
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional(readOnly=true)
    public Map<String,Object> guide(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p==null||!"student".equals(p.roleCode())||!roles.isActive(p))
            throw new TenantAccessException("المراجعة متاحة للطالب فقط");
        var learner=db.queryForList("""
          SELECT st.id AS student_id,en.class_section_id,en.grade_id,ay.id AS year_id
          FROM students st JOIN schools s ON s.id=st.school_id AND s.tenant_id=? AND s.status='active'
          JOIN enrollments en ON en.student_id=st.id AND en.school_id=s.id AND en.status='approved'
          JOIN academic_years ay ON ay.id=en.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
          JOIN class_sections cs ON cs.id=en.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=ay.id AND cs.grade_id=en.grade_id
          WHERE st.user_id=? AND st.school_id=? AND st.enrollment_status='active'
          """,p.tenantId(),p.userId(),p.schoolId());
        if(learner.size()!=1)throw new TenantAccessException("يلزم قيد دراسي حالي معتمد");
        var l=learner.getFirst();
        UUID sid=(UUID)l.get("student_id"),section=(UUID)l.get("class_section_id"),year=(UUID)l.get("year_id");
        boolean exam=Boolean.TRUE.equals(db.queryForObject("""
          SELECT EXISTS(SELECT 1 FROM exam_sessions es JOIN exams e ON e.id=es.exam_id
          WHERE es.student_id=? AND es.school_id=? AND e.tenant_id=? AND e.status='active'
          AND es.session_state IN ('in_progress','interrupted_saved') AND es.deadline_at>clock_timestamp())
          """,Boolean.class,sid,p.schoolId(),p.tenantId()));
        if(exam)return Map.of("blocked",true,"topics",List.of(),"reviews",List.of(),"message_ar","تتوقف هذه المراجعة أثناء جلسة الاختبار الرسمي");
        // Only this student's completed practice attempts are used. No official paper or unsubmitted answer key.
        String evidence="""
          FROM practice_attempts a JOIN practice_quizzes q ON q.id=a.quiz_id
          JOIN courses c ON c.id=q.course_id AND c.school_id=? AND c.academic_year_id=? AND c.class_section_id=? AND c.is_active
          JOIN practice_quiz_items i ON i.quiz_id=q.id
          JOIN practice_questions b ON b.id=i.question_id AND b.course_id=q.course_id AND b.teacher_id=q.teacher_id
          WHERE a.student_id=? AND a.answers ? b.id::text
          """.replace("a.answers ? b.id::text","jsonb_exists(a.answers,b.id::text)");
        var topics=db.queryForList("""
          SELECT c.id AS course_id,c.title_ar AS course_title,b.topic,COUNT(*) AS answered,
            COUNT(*) FILTER(WHERE a.answers->>b.id::text=b.correct_index::text) AS correct
          """+evidence+"""
          GROUP BY c.id,c.title_ar,b.topic
          ORDER BY COUNT(*) FILTER(WHERE a.answers->>b.id::text<>b.correct_index::text) DESC,c.title_ar,b.topic
          LIMIT 30
          """,p.schoolId(),year,section,sid);
        var reviews=db.queryForList("""
          SELECT q.id AS quiz_id,c.id AS course_id,c.title_ar AS course_title,b.topic,b.prompt,b.explanation,
            b.options->>b.correct_index AS correct_answer,
            b.options->>CAST(a.answers->>b.id::text AS integer) AS selected_answer
          """+evidence+"""
          AND a.answers->>b.id::text<>b.correct_index::text
          ORDER BY a.submitted_at DESC,i.position LIMIT 30
          """,p.schoolId(),year,section,sid);
        return Map.of("blocked",false,"topics",topics,"reviews",reviews,"message_ar",
          topics.isEmpty()?"أكمل تدريباً منشوراً أولاً ليتمكن دليل المراجعة من اقتراح الموضوعات.":"هذه التوصيات مبنية على تدريباتك المكتملة فقط، وليست تشخيصاً شاملاً لمستواك.");
    }
}
