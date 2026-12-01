package ye.gov.taiz.edu.guardian;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;

    public GuardianController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    public record LinkChildPayload(@NotBlank String studentNumber, @NotBlank String relationshipType) {}

    /**
     * عرض ملفات الأبناء المرتبطين والموثقين فقط لولي الأمر (الفصل 11.1 و 11.3)
     */
    @GetMapping("/my-children")
    @PreAuthorize("hasRole('GUARDIAN')")
    public List<Map<String, Object>> getMyVerifiedChildren(@AuthenticationPrincipal TaizUserPrincipal principal) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT st.id AS student_id, st.student_number, u.full_name_ar,
                       sc.name_ar AS school_name, g.name_ar AS grade_name, cs.section_name,
                       gsl.relationship_type, gsl.verification_status
                FROM guardian_student_links gsl
                JOIN guardians gd ON gd.id = gsl.guardian_id
                JOIN students st ON st.id = gsl.student_id
                JOIN users u ON u.id = st.user_id
                JOIN schools sc ON sc.id = st.school_id
                LEFT JOIN enrollments e ON e.student_id = st.id AND e.status = 'approved'
                LEFT JOIN grades g ON g.id = e.grade_id
                LEFT JOIN class_sections cs ON cs.id = e.class_section_id
                WHERE gd.user_id = :uid AND gsl.verification_status = 'verified'
                ORDER BY st.student_number ASC
                """)
                .setParameter("uid", principal.userId())
                .getResultList();

        List<Map<String, Object>> children = new ArrayList<>();
        for (Object[] r : rows) {
            UUID studentId = (UUID) r[0];

            Number attendanceCount = (Number) em.createNativeQuery(
                    "SELECT COUNT(*) FROM attendance_records WHERE student_id = :sid AND status = 'present'")
                    .setParameter("sid", studentId)
                    .getSingleResult();

            @SuppressWarnings("unchecked")
            List<Object[]> gradeRows = em.createNativeQuery("""
                    SELECT e.title_ar, eg.final_score, e.total_marks
                    FROM exam_grades eg
                    JOIN exam_sessions es ON es.id = eg.exam_session_id
                    JOIN exams e ON e.id = es.exam_id
                    WHERE eg.student_id = :sid AND eg.is_published = TRUE
                    ORDER BY eg.graded_at DESC
                    """)
                    .setParameter("sid", studentId)
                    .getResultList();

            List<Map<String, Object>> publishedGrades = new ArrayList<>();
            for (Object[] gr : gradeRows) {
                publishedGrades.add(Map.of(
                        "exam_title_ar", gr[0],
                        "final_score", gr[1],
                        "total_marks", gr[2]
                ));
            }

            children.add(Map.of(
                    "student_id", studentId,
                    "student_number", r[1],
                    "full_name_ar", r[2],
                    "school_name_ar", r[3],
                    "grade_name_ar", r[4] != null ? r[4] : "غير محدد",
                    "section_name", r[5] != null ? r[5] : "—",
                    "relationship_type", r[6],
                    "verification_status", r[7],
                    "attended_lessons_count", attendanceCount.intValue(),
                    "published_grades", publishedGrades
            ));
        }
        return children;
    }

    /**
     * طلب ربط ابن/ابنة جديد بملف ولي الأمر (يخضع لتحقق واعتماد إدارة المدرسة)
     */
    @PostMapping("/links")
    @PreAuthorize("hasRole('GUARDIAN')")
    @Transactional
    public ResponseEntity<Map<String, Object>> requestChildLink(
            @Valid @RequestBody LinkChildPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        @SuppressWarnings("unchecked")
        List<UUID> guardianIds = em.createNativeQuery(
                "SELECT id FROM guardians WHERE user_id = :uid")
                .setParameter("uid", principal.userId())
                .getResultList();

        if (guardianIds.isEmpty()) {
            throw new TenantAccessException("لم يتم العثور على ملف ولي أمر نشط لهذا الحساب");
        }

        @SuppressWarnings("unchecked")
        List<Object[]> studentRows = em.createNativeQuery(
                "SELECT id, school_id FROM students WHERE student_number = :snum")
                .setParameter("snum", payload.studentNumber().trim())
                .getResultList();

        if (studentRows.isEmpty()) {
            throw new IllegalArgumentException("الرقم المدرسي للطالب غير صحيح أو غير مسجل");
        }

        UUID guardianId = guardianIds.get(0);
        UUID studentId = (UUID) studentRows.get(0)[0];
        UUID schoolId = (UUID) studentRows.get(0)[1];

        UUID linkId = UUID.randomUUID();
        em.createNativeQuery("""
                INSERT INTO guardian_student_links (id, guardian_id, student_id, school_id, relationship_type, verification_status)
                VALUES (:id, :gid, :sid, :schId, :rel, 'pending')
                ON CONFLICT (guardian_id, student_id) DO NOTHING
                """)
                .setParameter("id", linkId)
                .setParameter("gid", guardianId)
                .setParameter("sid", studentId)
                .setParameter("schId", schoolId)
                .setParameter("rel", payload.relationshipType())
                .executeUpdate();

        auditLogService.log(principal.userId(), principal.tenantId(), schoolId,
                "GUARDIAN_LINK_REQUESTED", "guardian_student_links", linkId,
                "{\"student_number\":\"" + payload.studentNumber() + "\"}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "link_id", linkId,
                "verification_status", "pending",
                "message_ar", "تم إرسال طلب ربط الطالب بنجاح، وسيظهر ملفه بعد تحقق واعتماد إدارة المدرسة"
        ));
    }
}
