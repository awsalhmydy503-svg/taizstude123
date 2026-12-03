package ye.gov.taiz.edu.supervision;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.security.ActiveRoleService;

import java.util.*;

@RestController
public class SupervisionController {

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;
    private final ActiveRoleService roles;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final List<String> REQUIRED_AXES = List.of(
            "study_regularity",
            "teaching_quality",
            "teacher_performance",
            "student_level",
            "tech_infrastructure",
            "stream_quality",
            "school_admin",
            "curriculum_execution",
            "exams_integrity",
            "learning_environment"
    );

    public SupervisionController(AuditLogService auditLogService, ActiveRoleService roles) {
        this.auditLogService = auditLogService;
        this.roles=roles;
    }
    private void active(TaizUserPrincipal p){
        if(p==null||!roles.isActive(p))throw new TenantAccessException("الحساب أو نطاقه غير نشط");
    }

    public record CreateInspectionVisitPayload(
            @NotNull UUID schoolId,
            @NotBlank String visitType,
            @NotNull Map<String, Integer> axesScores,
            @NotBlank String recommendations,
            String evidenceNotes
    ) {}

    /**
     * المدارس المكلف بمتابعتها الموجه التربوي فقط
     */
    @GetMapping("/supervision/my-schools")
    @PreAuthorize("hasAnyRole('SUPERVISOR', 'GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'DISTRICT_DIRECTOR')")
    public List<Map<String, Object>> getAssignedSchools(@AuthenticationPrincipal TaizUserPrincipal principal) {
        active(principal);
        String sql = """
                SELECT sc.id, sc.ministry_code, sc.name_ar, d.name_ar AS district_name
                FROM schools sc
                JOIN districts d ON d.id = sc.district_id
                WHERE sc.tenant_id=:tenant AND sc.status='active' AND d.tenant_id=sc.tenant_id AND d.is_active AND (:roleCode IN ('governorate_admin', 'central_ops')
                   OR (:roleCode = 'district_director' AND sc.district_id = :distId)
                   OR (:roleCode='supervisor' AND sc.district_id=:distId AND sc.id IN (
                       SELECT sa.school_id
                       FROM supervisor_assignments sa
                       JOIN supervisors sup ON sup.id = sa.supervisor_id
                       WHERE sup.user_id = :uid
                   )))
                ORDER BY sc.name_ar ASC
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("tenant",principal.tenantId())
                .setParameter("roleCode", principal.roleCode())
                .setParameter("distId", principal.districtId())
                .setParameter("uid", principal.userId())
                .getResultList();

        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(Map.of(
                    "id", r[0],
                    "ministry_code", r[1],
                    "name_ar", r[2],
                    "district_name_ar", r[3]
            ));
        }
        return result;
    }

    /**
     * تسجيل زيارة توجيهية وتقييم المدرسة عبر المحاور العشرة المستقلة (الفصل 12.3)
     */
    @PostMapping("/inspection-visits")
    @PreAuthorize("hasRole('SUPERVISOR')")
    @Transactional
    public ResponseEntity<Map<String, Object>> createInspectionVisit(
            @Valid @RequestBody CreateInspectionVisitPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        active(principal);
        if(!"supervisor".equals(principal.roleCode()))throw new TenantAccessException("الموجه فقط");
        @SuppressWarnings("unchecked")
        List<UUID> supIds = em.createNativeQuery(
                "SELECT id FROM supervisors WHERE user_id = :uid")
                .setParameter("uid", principal.userId())
                .getResultList();

        if (supIds.isEmpty()) {
            throw new TenantAccessException("حساب الموجه التربوي غير مفعّل");
        }
        UUID supervisorId = supIds.get(0);

        // التحقق من أن المدرسة ضمن نطاق تكليف الموجه
        Number assignedCount = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM supervisor_assignments sa JOIN schools s ON s.id=sa.school_id JOIN districts d ON d.id=s.district_id WHERE sa.supervisor_id=:supId AND sa.school_id=:schId AND s.tenant_id=:tenant AND s.district_id=:district AND s.status='active' AND d.tenant_id=s.tenant_id AND d.is_active")
                .setParameter("supId", supervisorId)
                .setParameter("schId", payload.schoolId())
                .setParameter("tenant",principal.tenantId()).setParameter("district",principal.districtId())
                .getSingleResult();

        if (assignedCount.intValue() == 0) {
            throw new TenantAccessException("غير مصرح لك بتقييم هذه المدرسة؛ المدرسة خارج نطاق تكليفك التوجيهي");
        }

        if(payload.visitType()==null||!Set.of("field","virtual").contains(payload.visitType())||payload.axesScores()==null||!payload.axesScores().keySet().equals(new HashSet<>(REQUIRED_AXES))||payload.recommendations()==null||payload.recommendations().isBlank()||payload.recommendations().length()>4000||(payload.evidenceNotes()!=null&&payload.evidenceNotes().length()>4000))throw new IllegalArgumentException("تحقق من بيانات الزيارة والمحاور والتوصيات");
        // التحقق من اكتمال المحاور العشرة المستقلة
        for (String axis : REQUIRED_AXES) {
            Integer val = payload.axesScores().get(axis);
            if (val == null || val < 0 || val > 100) {
                throw new IllegalArgumentException("يجب تقييم جميع المحاور العشرة المستقلة بدرجة بين 0 و 100 (المحور الناقص: " + axis + ")");
            }
        }

        String axesJson;
        try {
            axesJson = objectMapper.writeValueAsString(payload.axesScores());
        } catch (Exception e) {
            throw new IllegalArgumentException("تعذر معالجة درجات المحاور");
        }

        UUID visitId = UUID.randomUUID();
        em.createNativeQuery("""
                INSERT INTO inspection_visits
                (id, supervisor_id, school_id, visit_type, scheduled_date, axes_scores, recommendations, evidence_notes, follow_up_date, completion_percentage, status)
                VALUES (:id, :supId, :schId, :vType, CURRENT_DATE, CAST(:axes AS jsonb), :recs, :ev, CURRENT_DATE + INTERVAL '14 days', 0, 'completed')
                """)
                .setParameter("id", visitId)
                .setParameter("supId", supervisorId)
                .setParameter("schId", payload.schoolId())
                .setParameter("vType", payload.visitType())
                .setParameter("axes", axesJson)
                .setParameter("recs", payload.recommendations())
                .setParameter("ev", payload.evidenceNotes() != null ? payload.evidenceNotes() : "")
                .executeUpdate();

        auditLogService.log(principal.userId(), principal.tenantId(), payload.schoolId(),
                "INSPECTION_VISIT_SUBMITTED", "inspection_visits", visitId,
                "{\"visit_type\":\"" + payload.visitType() + "\"}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "visit_id", visitId,
                "status", "completed",
                "message_ar", "تم اعتماد تقرير الزيارة التوجيهية وتقييم المحاور العشرة المستقلة بنجاح"
        ));
    }

    /**
     * استعراض تقارير الزيارات التوجيهية بمحاورها العشرة المستقلة
     */
    @GetMapping("/inspection-visits")
    @PreAuthorize("hasAnyRole('SUPERVISOR', 'GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'DISTRICT_DIRECTOR', 'SCHOOL_PRINCIPAL')")
    public List<Map<String, Object>> listInspectionVisits(@AuthenticationPrincipal TaizUserPrincipal principal) {
        active(principal);
        String sql = """
                SELECT iv.id, sc.name_ar AS school_name, u.full_name_ar AS supervisor_name,
                       iv.visit_type, iv.scheduled_date, CAST(iv.axes_scores AS text),
                       iv.recommendations, iv.completion_percentage, iv.status
                FROM inspection_visits iv
                JOIN schools sc ON sc.id = iv.school_id
                JOIN supervisors sup ON sup.id = iv.supervisor_id
                JOIN users u ON u.id = sup.user_id
                JOIN districts d ON d.id=sc.district_id
                WHERE sc.tenant_id=:tenant AND sc.status='active' AND d.tenant_id=sc.tenant_id AND d.is_active AND (:roleCode IN ('governorate_admin', 'central_ops')
                   OR (:roleCode = 'school_principal' AND iv.school_id = :schId)
                   OR (:roleCode = 'district_director' AND sc.district_id = :distId)
                   OR (:roleCode = 'supervisor' AND sc.district_id=:distId AND EXISTS(SELECT 1 FROM supervisor_assignments sa JOIN supervisors ss ON ss.id=sa.supervisor_id WHERE sa.school_id=sc.id AND ss.user_id=:uid)))
                ORDER BY iv.scheduled_date DESC,iv.id LIMIT 200
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("tenant",principal.tenantId())
                .setParameter("roleCode", principal.roleCode())
                .setParameter("schId", principal.schoolId())
                .setParameter("distId", principal.districtId())
                .setParameter("uid", principal.userId())
                .getResultList();

        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Integer> axes = Map.of();
            try {
                axes = objectMapper.readValue(r[5].toString(), new TypeReference<>() {});
            } catch (Exception ignored) {}

            list.add(Map.of(
                    "id", r[0],
                    "school_name_ar", r[1],
                    "supervisor_name_ar", r[2],
                    "visit_type", r[3],
                    "scheduled_date", r[4].toString(),
                    "axes_scores", axes,
                    "recommendations", r[6] != null ? r[6] : "",
                    "completion_percentage", r[7],
                    "status", r[8]
            ));
        }
        return list;
    }
}
