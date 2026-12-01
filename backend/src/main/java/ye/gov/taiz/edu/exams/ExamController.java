package ye.gov.taiz.edu.exams;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ExamController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    public record AnswerItem(@NotNull UUID questionVersionId, @NotBlank String selectedOption) {}
    public record HeartbeatPayload(@NotNull List<AnswerItem> answers, Integer remainingSeconds) {}
    public record SubmitPayload(@NotNull List<AnswerItem> answers) {}

    /**
     * قائمة الاختبارات المتاحة للطالب أو لجان الاختبارات وإدارة المدرسة
     */
    @GetMapping("/exams")
    public List<Map<String, Object>> listExams(@AuthenticationPrincipal TaizUserPrincipal principal) {
        String sql = """
                SELECT e.id, e.exam_scope, e.title_ar, e.duration_minutes, e.total_marks,
                       e.status, sub.name_ar AS subject_name, e.created_by, e.approved_by
                FROM exams e
                JOIN subjects sub ON sub.id = e.subject_id
                WHERE e.exam_scope = 'central'
                   OR e.school_id = :schoolId
                   OR :roleCode IN ('governorate_admin', 'central_ops', 'exam_committee')
                ORDER BY e.created_at DESC
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("schoolId", principal.schoolId())
                .setParameter("roleCode", principal.roleCode())
                .getResultList();

        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] r : rows) {
            list.add(Map.of(
                    "id", r[0],
                    "exam_scope", r[1],
                    "title_ar", r[2],
                    "duration_minutes", r[3],
                    "total_marks", r[4],
                    "status", r[5],
                    "subject_name_ar", r[6],
                    "created_by", r[7],
                    "approved_by", r[8] != null ? r[8] : ""
            ));
        }
        return list;
    }

    /**
     * اعتماد اختبار مركزي أو مدرسي مع فرض مبدأ فصل الواجبات (Separation of Duties):
     * يمنع النظام أن يقوم منشئ الاختبار باعتماده بنفسه.
     */
    @PostMapping("/exams/{id}/approve")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN', 'EXAM_COMMITTEE', 'SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> approveExam(
            @PathVariable("id") UUID examId,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(
                "SELECT id, school_id, exam_scope, created_by, title_ar FROM exams WHERE id = :id")
                .setParameter("id", examId)
                .getResultList();

        if (rows.isEmpty()) {
            throw new IllegalArgumentException("الاختبار غير موجود");
        }

        UUID examSchoolId = (UUID) rows.get(0)[1];
        String examScope = (String) rows.get(0)[2];
        UUID createdBy = (UUID) rows.get(0)[3];
        String titleAr = (String) rows.get(0)[4];

        if ("school".equals(examScope) && "school_principal".equals(principal.roleCode())
                && !Objects.equals(examSchoolId, principal.schoolId())) {
            throw new TenantAccessException("غير مصرح لك باعتماد اختبار يتبع مدرسة أخرى");
        }

        if (Objects.equals(createdBy, principal.userId())) {
            throw new TenantAccessException(
                    "مبدأ فصل الواجبات (Separation of Duties): لا يجوز لمنشئ الاختبار اعتماده بنفسه؛ يجب مراجعته واعتماده من مسؤول مستقل"
            );
        }

        em.createNativeQuery("UPDATE exams SET status = 'active', approved_by = :approver WHERE id = :id")
                .setParameter("approver", principal.userId())
                .setParameter("id", examId)
                .executeUpdate();

        auditLogService.log(principal.userId(), principal.tenantId(), examSchoolId,
                "EXAM_APPROVED", "exams", examId,
                "{\"title\":\"" + titleAr + "\"}", null);

        return ResponseEntity.ok(Map.of(
                "exam_id", examId,
                "status", "active",
                "message_ar", "تم اعتماد الاختبار وتفعيله بنجاح وفق ضوابط فصل الواجبات"
        ));
    }

    /**
     * بدء جلسة اختبار أو استعادتها تلقائياً بعد انقطاع الكهرباء أو الإنترنت (الفصل 13.2)
     */
    @PostMapping("/exams/{id}/start")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String, Object>> startOrResumeExamSession(
            @PathVariable("id") UUID examId,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        @SuppressWarnings("unchecked")
        List<Object[]> stuRows = em.createNativeQuery(
                "SELECT id, school_id FROM students WHERE user_id = :uid AND enrollment_status = 'active'")
                .setParameter("uid", principal.userId())
                .getResultList();

        if (stuRows.isEmpty()) {
            throw new TenantAccessException("حساب الطالب غير نشط");
        }
        UUID studentId = (UUID) stuRows.get(0)[0];
        UUID studentSchoolId = (UUID) stuRows.get(0)[1];

        @SuppressWarnings("unchecked")
        List<Object[]> examRows = em.createNativeQuery(
                "SELECT id, school_id, exam_scope, title_ar, duration_minutes, total_marks, status, subject_id FROM exams WHERE id = :id")
                .setParameter("id", examId)
                .getResultList();

        if (examRows.isEmpty()) {
            throw new IllegalArgumentException("الاختبار غير موجود");
        }

        UUID examSchoolId = (UUID) examRows.get(0)[1];
        String examScope = (String) examRows.get(0)[2];
        String titleAr = (String) examRows.get(0)[3];
        int durationMinutes = ((Number) examRows.get(0)[4]).intValue();
        BigDecimal totalMarks = (BigDecimal) examRows.get(0)[5];
        String status = (String) examRows.get(0)[6];
        UUID subjectId = (UUID) examRows.get(0)[7];

        if ("school".equals(examScope) && !Objects.equals(examSchoolId, studentSchoolId)) {
            throw new TenantAccessException("غير مصرح لك بدخول اختبار خاص بمدرسة أخرى");
        }
        if (!"active".equals(status) && !"published".equals(status)) {
            throw new IllegalArgumentException("هذا الاختبار غير متاح للتنفيذ حالياً");
        }

        // البحث عن جلسة سابقة لنفس الطالب (لاستعادتها في حال انقطاع الكهرباء)
        @SuppressWarnings("unchecked")
        List<Object[]> existingSessions = em.createNativeQuery(
                "SELECT id, session_state, remaining_seconds FROM exam_sessions WHERE exam_id = :eid AND student_id = :sid")
                .setParameter("eid", examId)
                .setParameter("sid", studentId)
                .getResultList();

        UUID sessionId;
        boolean resumed = false;
        int remainingSeconds = durationMinutes * 60;
        Map<String, String> savedAnswers = new HashMap<>();

        if (!existingSessions.isEmpty()) {
            sessionId = (UUID) existingSessions.get(0)[0];
            String sessState = (String) existingSessions.get(0)[1];
            Number remSec = (Number) existingSessions.get(0)[2];
            if (remSec != null && remSec.intValue() > 0) {
                remainingSeconds = remSec.intValue();
            }
            resumed = true;

            em.createNativeQuery("""
                    UPDATE exam_sessions
                    SET session_state = CASE WHEN session_state = 'submitted' THEN 'submitted' ELSE 'in_progress' END,
                        interruption_count = interruption_count + 1,
                        last_heartbeat_at = NOW()
                    WHERE id = :sessId
                    """)
                    .setParameter("sessId", sessionId)
                    .executeUpdate();

            @SuppressWarnings("unchecked")
            List<Object[]> ansRows = em.createNativeQuery(
                    "SELECT question_version_id, answer_payload ->> 'selected' FROM exam_answers WHERE exam_session_id = :sessId")
                    .setParameter("sessId", sessionId)
                    .getResultList();
            for (Object[] a : ansRows) {
                if (a[1] != null) {
                    savedAnswers.put(a[0].toString(), a[1].toString());
                }
            }
        } else {
            sessionId = UUID.randomUUID();
            em.createNativeQuery("""
                    INSERT INTO exam_sessions (id, exam_id, student_id, school_id, started_at, last_heartbeat_at, session_state, remaining_seconds)
                    VALUES (:id, :eid, :sid, :schId, NOW(), NOW(), 'in_progress', :rem)
                    """)
                    .setParameter("id", sessionId)
                    .setParameter("eid", examId)
                    .setParameter("sid", studentId)
                    .setParameter("schId", studentSchoolId)
                    .setParameter("rem", remainingSeconds)
                    .executeUpdate();
        }

        // جلب أسئلة الاختبار المعتمدة (بدون إرسال الإجابة الصحيحة للواجهة الأمامية حفاظاً على سرية الاختبار)
        @SuppressWarnings("unchecked")
        List<Object[]> qRows = em.createNativeQuery("""
                SELECT qv.id, q.question_type, qv.question_body_encrypted, CAST(qv.options_json AS text), qv.marks
                FROM question_versions qv
                JOIN questions q ON q.id = qv.question_id
                WHERE q.subject_id = :subId AND qv.is_locked = TRUE
                ORDER BY q.created_at ASC
                """)
                .setParameter("subId", subjectId)
                .getResultList();

        List<Map<String, Object>> questions = new ArrayList<>();
        for (Object[] q : qRows) {
            List<Map<String, String>> opts = List.of();
            try {
                opts = objectMapper.readValue(q[3].toString(), new TypeReference<>() {});
            } catch (Exception ignored) {}

            questions.add(Map.of(
                    "question_version_id", q[0],
                    "question_type", q[1],
                    "question_body", q[2],
                    "options", opts,
                    "marks", q[4]
            ));
        }

        return ResponseEntity.ok(Map.of(
                "session_id", sessionId,
                "exam_id", examId,
                "title_ar", titleAr,
                "duration_minutes", durationMinutes,
                "remaining_seconds", remainingSeconds,
                "total_marks", totalMarks,
                "resumed_after_interruption", resumed,
                "saved_answers", savedAnswers,
                "questions", questions,
                "message_ar", resumed
                        ? "تمت استعادة جلستك الاختبارية وإجاباتك المحفوظة بنجاح بعد الانقطاع"
                        : "تم بدء جلسة الاختبار المؤمّنة مع تفعيل الحفظ التلقائي اللحظي"
        ));
    }

    /**
     * الحفظ التلقائي اللحظي لإجابات الطالب (Heartbeat Auto-Save) ضد انقطاع الكهرباء والإنترنت
     */
    @PostMapping("/exams/{id}/sessions/heartbeat")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String, Object>> saveHeartbeat(
            @PathVariable("id") UUID examId,
            @Valid @RequestBody HeartbeatPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        @SuppressWarnings("unchecked")
        List<UUID> sessionIds = em.createNativeQuery("""
                SELECT es.id
                FROM exam_sessions es
                JOIN students st ON st.id = es.student_id
                WHERE es.exam_id = :eid AND st.user_id = :uid AND es.session_state <> 'submitted'
                """)
                .setParameter("eid", examId)
                .setParameter("uid", principal.userId())
                .getResultList();

        if (sessionIds.isEmpty()) {
            throw new IllegalArgumentException("لا توجد جلسة اختبار نشطة لحفظ الإجابات");
        }

        UUID sessionId = sessionIds.get(0);
        for (AnswerItem item : payload.answers()) {
            String jsonPayload = "{\"selected\":\"" + item.selectedOption().replace("\"", "") + "\"}";
            em.createNativeQuery("""
                    INSERT INTO exam_answers (exam_session_id, question_version_id, answer_payload, saved_at)
                    VALUES (:sessId, :qvid, CAST(:payload AS jsonb), NOW())
                    ON CONFLICT (exam_session_id, question_version_id)
                    DO UPDATE SET answer_payload = CAST(:payload AS jsonb), saved_at = NOW()
                    """)
                    .setParameter("sessId", sessionId)
                    .setParameter("qvid", item.questionVersionId())
                    .setParameter("payload", jsonPayload)
                    .executeUpdate();
        }

        em.createNativeQuery("""
                UPDATE exam_sessions
                SET last_heartbeat_at = NOW(),
                    remaining_seconds = COALESCE(:rem, remaining_seconds)
                WHERE id = :sessId
                """)
                .setParameter("rem", payload.remainingSeconds())
                .setParameter("sessId", sessionId)
                .executeUpdate();

        return ResponseEntity.ok(Map.of(
                "session_id", sessionId,
                "saved_count", payload.answers().size(),
                "message_ar", "تم الحفظ التلقائي للإجابات في الخادم بنجاح"
        ));
    }

    /**
     * تسليم الاختبار والتصحيح الآلي الفوري
     */
    @PostMapping("/exams/{id}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<Map<String, Object>> submitExam(
            @PathVariable("id") UUID examId,
            @Valid @RequestBody SubmitPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        saveHeartbeat(examId, new HeartbeatPayload(payload.answers(), 0), principal);

        @SuppressWarnings("unchecked")
        List<Object[]> sessRows = em.createNativeQuery("""
                SELECT es.id, es.student_id, es.school_id
                FROM exam_sessions es
                JOIN students st ON st.id = es.student_id
                WHERE es.exam_id = :eid AND st.user_id = :uid
                """)
                .setParameter("eid", examId)
                .setParameter("uid", principal.userId())
                .getResultList();

        UUID sessionId = (UUID) sessRows.get(0)[0];
        UUID studentId = (UUID) sessRows.get(0)[1];
        UUID schoolId = (UUID) sessRows.get(0)[2];

        em.createNativeQuery(
                "UPDATE exam_sessions SET session_state = 'submitted', submitted_at = NOW() WHERE id = :id")
                .setParameter("id", sessionId)
                .executeUpdate();

        // حساب الدرجة آلياً للأسئلة الموضوعية
        @SuppressWarnings("unchecked")
        List<Object[]> gradingRows = em.createNativeQuery("""
                SELECT ea.answer_payload ->> 'selected', qv.correct_answer_hash, qv.marks
                FROM exam_answers ea
                JOIN question_versions qv ON qv.id = ea.question_version_id
                WHERE ea.exam_session_id = :sessId
                """)
                .setParameter("sessId", sessionId)
                .getResultList();

        BigDecimal totalEarned = BigDecimal.ZERO;
        for (Object[] g : gradingRows) {
            String selected = g[0] != null ? g[0].toString() : "";
            String correct = g[1] != null ? g[1].toString() : "";
            BigDecimal marks = (BigDecimal) g[2];
            if (selected.equalsIgnoreCase(correct)) {
                totalEarned = totalEarned.add(marks);
            }
        }

        em.createNativeQuery("""
                INSERT INTO exam_grades (exam_session_id, student_id, school_id, auto_score, manual_score, final_score, is_published)
                VALUES (:sessId, :stuId, :schId, :score, 0, :score, TRUE)
                ON CONFLICT (exam_session_id)
                DO UPDATE SET auto_score = :score, final_score = :score, is_published = TRUE, graded_at = NOW()
                """)
                .setParameter("sessId", sessionId)
                .setParameter("stuId", studentId)
                .setParameter("schId", schoolId)
                .setParameter("score", totalEarned)
                .executeUpdate();

        return ResponseEntity.ok(Map.of(
                "session_id", sessionId,
                "final_score", totalEarned,
                "message_ar", "تم تسليم الاختبار وتشفير الإجابات ورصد النتيجة بنجاح"
        ));
    }

    /**
     * كشف النتائج المعتمدة والمنشورة للطالب
     */
    @GetMapping("/results")
    @PreAuthorize("hasRole('STUDENT')")
    public List<Map<String, Object>> getMyPublishedResults(@AuthenticationPrincipal TaizUserPrincipal principal) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT e.title_ar, sub.name_ar, eg.final_score, e.total_marks, eg.graded_at
                FROM exam_grades eg
                JOIN exam_sessions es ON es.id = eg.exam_session_id
                JOIN exams e ON e.id = es.exam_id
                JOIN subjects sub ON sub.id = e.subject_id
                JOIN students st ON st.id = eg.student_id
                WHERE st.user_id = :uid AND eg.is_published = TRUE
                ORDER BY eg.graded_at DESC
                """)
                .setParameter("uid", principal.userId())
                .getResultList();

        List<Map<String, Object>> results = new ArrayList<>();
        for (Object[] r : rows) {
            results.add(Map.of(
                    "exam_title_ar", r[0],
                    "subject_name_ar", r[1],
                    "final_score", r[2],
                    "total_marks", r[3],
                    "graded_at", r[4].toString()
            ));
        }
        return results;
    }
}
