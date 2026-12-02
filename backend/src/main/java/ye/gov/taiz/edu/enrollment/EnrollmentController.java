package ye.gov.taiz.edu.enrollment;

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
import ye.gov.taiz.edu.org.SchoolEntity;
import ye.gov.taiz.edu.org.SchoolRepository;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/enrollment-requests")
public class EnrollmentController {

    private final EnrollmentRequestRepository requestRepository;
    private final SchoolRepository schoolRepository;
    private final AuditLogService auditLogService;

    public EnrollmentController(EnrollmentRequestRepository requestRepository,
                                SchoolRepository schoolRepository,
                                AuditLogService auditLogService) {
        this.requestRepository = requestRepository;
        this.schoolRepository = schoolRepository;
        this.auditLogService = auditLogService;
    }

    public record SelfRegistrationPayload(
            @NotNull UUID schoolId,
            @NotBlank String fullNameAr,
            @NotBlank String phone,
            @NotBlank String requestedGradeCode,
            String guardianNameAr,
            String guardianPhone
    ) {}

    public record DecisionPayload(
            @NotBlank String decision,
            String notes
    ) {}

    @PostMapping
    public ResponseEntity<Map<String, Object>> submitSelfRegistration(
            @Valid @RequestBody SelfRegistrationPayload payload) {
        SchoolEntity school = schoolRepository.findById(payload.schoolId())
                .orElseThrow(() -> new IllegalArgumentException("المدرسة المحددة غير موجودة في دليل المنصة"));

        if(!"active".equals(school.getStatus()) || !payload.requestedGradeCode().matches("G(0[1-9]|1[0-2])")) throw new IllegalArgumentException("المدرسة أو الصف غير متاح للتسجيل");
        int grade=Integer.parseInt(payload.requestedGradeCode().substring(1));
        if(("basic".equals(school.getEducationStage())&&grade>9)||("secondary".equals(school.getEducationStage())&&grade<10))throw new IllegalArgumentException("الصف غير متاح في هذه المدرسة");
        EnrollmentRequestEntity entity = new EnrollmentRequestEntity();
        entity.setTenantId(school.getTenantId());
        entity.setDistrictId(school.getDistrictId());
        entity.setSchoolId(school.getId());
        entity.setFullNameAr(payload.fullNameAr());
        entity.setPhone(payload.phone());
        entity.setRequestedGradeCode(payload.requestedGradeCode());
        entity.setGuardianNameAr(payload.guardianNameAr());
        entity.setGuardianPhone(payload.guardianPhone());
        entity.setRequestStatus("pending");

        EnrollmentRequestEntity saved = requestRepository.save(entity);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "request_id", saved.getId(),
                "status", saved.getRequestStatus(),
                "message_ar", "تم استلام طلب التسجيل وإحالته إلى إدارة المدرسة للتحقق والاعتماد"
        ));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'DISTRICT_DIRECTOR', 'SCHOOL_PRINCIPAL')")
    public List<EnrollmentRequestEntity> listRequests(@AuthenticationPrincipal TaizUserPrincipal principal) {
        if ("school_principal".equals(principal.roleCode())) {
            if(principal.schoolId()==null)throw new TenantAccessException("الحساب غير مرتبط بمدرسة");
            return requestRepository.findByTenantIdAndSchoolIdOrderByCreatedAtDesc(principal.tenantId(),principal.schoolId());
        }
        if("district_director".equals(principal.roleCode())){
            if(principal.districtId()==null)throw new TenantAccessException("الحساب غير مرتبط بمديرية");
            return requestRepository.findByTenantIdAndDistrictIdOrderByCreatedAtDesc(principal.tenantId(),principal.districtId());
        }
        return requestRepository.findByTenantIdOrderByCreatedAtDesc(principal.tenantId());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> decideEnrollment(
            @PathVariable("id") UUID requestId,
            @Valid @RequestBody DecisionPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        EnrollmentRequestEntity req = requestRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("طلب التسجيل غير موجود"));

        if (!req.getSchoolId().equals(principal.schoolId()) || !req.getTenantId().equals(principal.tenantId())) {
            throw new TenantAccessException("غير مصرح لك باعتماد أو مراجعة طلب تسجيل يتبع مدرسة أخرى");
        }

        String newStatus = switch (payload.decision()) {
            case "approved" -> "approved";
            case "rejected" -> "rejected";
            case "returned_for_correction" -> "returned_for_correction";
            default -> throw new IllegalArgumentException("قرار الاعتماد غير صالح");
        };

        req.setRequestStatus(newStatus);
        req.setReviewNotes(payload.notes());
        req.setReviewedBy(principal.userId());
        req.setReviewedAt(Instant.now());
        requestRepository.save(req);

        auditLogService.log(principal.userId(), principal.tenantId(), principal.schoolId(),
                "ENROLLMENT_" + newStatus.toUpperCase(), "enrollment_requests", req.getId(),
                "{}", null);

        return ResponseEntity.ok(Map.of(
                "request_id", req.getId(),
                "status", req.getRequestStatus(),
                "message_ar", "approved".equals(newStatus)
                        ? "تم اعتماد الطلب للمراجعة الإدارية؛ لم يتم إنشاء حساب الطالب أو ربط ولي الأمر بعد"
                        : "تم تحديث حالة طلب التسجيل بنجاح"
        ));
    }
}
