package ye.gov.taiz.edu.enrollment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ye.gov.taiz.edu.security.ActiveRoleService;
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
    private final ActiveRoleService activeRoles;

    public EnrollmentController(EnrollmentRequestRepository requestRepository,
                                SchoolRepository schoolRepository,
                                AuditLogService auditLogService, ActiveRoleService activeRoles) {
        this.requestRepository = requestRepository;
        this.schoolRepository = schoolRepository;
        this.auditLogService = auditLogService;
        this.activeRoles=activeRoles;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private StudentAdmission admission;

    @org.springframework.beans.factory.annotation.Autowired
    private ye.gov.taiz.edu.org.DistrictRepository districts;
    private static final List<String> SCHOOL_REVIEW = List.of("student","lecturer","guardian");
    private static final List<String> OFFICE_REVIEW = List.of("school_principal","supervisor","governorate_admin");

    public record SelfRegistrationPayload(
            UUID schoolId,
            @NotBlank @Size(max=250) String fullNameAr,
            @NotBlank @Size(max=30) String phone,
            @Size(max=20) String requestedGradeCode,
            @Size(max=250) String guardianNameAr,
            @Size(max=30) String guardianPhone,
            String gender, @Size(min=8,max=64) String password, UUID districtId, String role
    ) {}

    public record DecisionPayload(
            @NotBlank String decision,
            @Size(max=1000) String notes,
            UUID classSectionId
    ) {
        public DecisionPayload(String decision,String notes) { this(decision,notes,null); }
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> submitSelfRegistration(
            @Valid @RequestBody SelfRegistrationPayload payload) {
        String role=payload.role()==null ? "student" : payload.role();
        if (!SCHOOL_REVIEW.contains(role) && !OFFICE_REVIEW.contains(role)) throw new IllegalArgumentException("صفة غير معتمدة");
        EnrollmentRequestEntity entity=new EnrollmentRequestEntity();
        entity.setRequestedRole(role);
        if (SCHOOL_REVIEW.contains(role) || role.equals("school_principal")) {
            if(payload.schoolId()==null) throw new IllegalArgumentException("اختر المدرسة");
            SchoolEntity school=schoolRepository.findById(payload.schoolId()).orElseThrow();
            if(!"active".equals(school.getStatus())) throw new IllegalArgumentException("المدرسة غير متاحة");
            entity.setSchoolId(school.getId());
            entity.setTenantId(school.getTenantId());
            entity.setDistrictId(school.getDistrictId());
            if(role.equals("student")) {
                if(payload.requestedGradeCode()==null || !payload.requestedGradeCode().matches("G(0[1-9]|1[0-2])")) throw new IllegalArgumentException("اختر الصف");
                int grade=Integer.parseInt(payload.requestedGradeCode().substring(1));
                if(("basic".equals(school.getEducationStage())&&grade>9)||("secondary".equals(school.getEducationStage())&&grade<10))throw new IllegalArgumentException("الصف غير متاح في هذه المدرسة");
            }
        } else {
            if(payload.districtId()==null) throw new IllegalArgumentException("اختر المديرية");
            var district=districts.findById(payload.districtId()).filter(x->x.isActive()).orElseThrow();
            entity.setTenantId(district.getTenantId());
            entity.setDistrictId(district.getId());
        }
        entity.setFullNameAr(payload.fullNameAr());
        entity.setPhone(payload.phone());
        entity.setRequestedGradeCode(payload.requestedGradeCode());
        entity.setGuardianNameAr(payload.guardianNameAr());
        entity.setGuardianPhone(payload.guardianPhone());
        if (payload.role()!=null || payload.password() != null || payload.gender() != null || payload.districtId() != null) {
            if (payload.password() == null || payload.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
                || !entity.getDistrictId().equals(payload.districtId()) || !List.of("male","female").contains(java.util.Objects.toString(payload.gender(),""))
                || payload.fullNameAr().trim().split("\\s+").length < 4 || !payload.phone().matches("7[0-9]{8}"))
                throw new IllegalArgumentException("تحقق من الاسم الرباعي ورقم الهاتف والمديرية والجنس وكلمة المرور");
            entity.setGender(payload.gender());
            entity.setRegistrationPasswordHash(admission.hash(payload.password()));
        }
        entity.setRequestStatus("pending");

        EnrollmentRequestEntity saved = requestRepository.save(entity);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "request_id", saved.getId(),
                "status", saved.getRequestStatus(),
                "message_ar", SCHOOL_REVIEW.contains(role) ? "طلبك قيد المراجعة لدى إدارة المدرسة" : "طلبك قيد المراجعة لدى مكتب التربية والتعليم"
        ));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'DISTRICT_DIRECTOR', 'SCHOOL_PRINCIPAL')")
    @Transactional(readOnly = true)
    public List<EnrollmentRequestEntity> listRequests(@AuthenticationPrincipal TaizUserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || !activeRoles.isActive(principal))
            throw new TenantAccessException("حساب غير مخول");
        if ("school_principal".equals(principal.roleCode())) {
            if(principal.schoolId()==null)throw new TenantAccessException("الحساب غير مرتبط بمدرسة");
            return requestRepository.findByTenantIdAndSchoolIdOrderByCreatedAtDesc(principal.tenantId(),principal.schoolId()).stream().filter(x->SCHOOL_REVIEW.contains(x.getRequestedRole())).toList();
        }
        if("district_director".equals(principal.roleCode())){
            if(principal.districtId()==null)throw new TenantAccessException("الحساب غير مرتبط بمديرية");
            return requestRepository.findByTenantIdAndDistrictIdOrderByCreatedAtDesc(principal.tenantId(),principal.districtId());
        }
        if (!List.of("governorate_admin", "central_ops").contains(principal.roleCode()))
            throw new TenantAccessException("الدور غير مخول بعرض الطلبات");
        return requestRepository.findByTenantIdOrderByCreatedAtDesc(principal.tenantId());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('SCHOOL_PRINCIPAL','GOVERNORATE_ADMIN')")
    @Transactional
    public ResponseEntity<Map<String, Object>> decideEnrollment(
            @PathVariable("id") UUID requestId,
            @Valid @RequestBody DecisionPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        if(principal==null || !activeRoles.isActive(principal)) throw new TenantAccessException("حساب غير مخول");
        boolean office="governorate_admin".equals(principal.roleCode());
        if(!office && (!"school_principal".equals(principal.roleCode()) || principal.schoolId()==null))
            throw new TenantAccessException("حساب غير مخول");
        var review=office ? requestRepository.findByIdAndTenantId(requestId,principal.tenantId())
            : requestRepository.findForReview(requestId,principal.tenantId(),principal.schoolId());
        EnrollmentRequestEntity req=review.filter(x->(office ? OFFICE_REVIEW : SCHOOL_REVIEW).contains(x.getRequestedRole()))
            .orElseThrow(()->new TenantAccessException("الطلب خارج نطاق الاعتماد"));
        if(!"pending".equals(req.getRequestStatus()))throw new IllegalArgumentException("سبق اتخاذ قرار بشأن هذا الطلب؛ لا يمكن تكرار الاعتماد");
        if(payload.notes()!=null&&payload.notes().length()>1000)throw new IllegalArgumentException("الملاحظات طويلة جداً");

        String newStatus = switch (payload.decision()) {
            case "approved" -> "approved";
            case "rejected" -> "rejected";
            case "returned_for_correction" -> "returned_for_correction";
            default -> throw new IllegalArgumentException("قرار الاعتماد غير صالح");
        };

        boolean provision = "approved".equals(newStatus) && req.registrationPasswordHash()!=null;
        if(payload.classSectionId()!=null && (!provision || !"student".equals(req.getRequestedRole())))
            throw new IllegalArgumentException("اختيار الشعبة متاح عند قبول طالب مسجل بكلمة مرور فقط");
        if (provision) admission.activate(req,principal.userId(),payload.classSectionId());
        if (!"returned_for_correction".equals(newStatus)) req.setRegistrationPasswordHash(null);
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
                "message_ar", provision ? "تم قبول الطلب وإنشاء الحساب المرتبط برقم الهاتف" : "approved".equals(newStatus)
                        ? "تم اعتماد الطلب للمراجعة الإدارية؛ لم يتم إنشاء حساب الطالب أو ربط ولي الأمر بعد"
                        : "تم تحديث حالة طلب التسجيل بنجاح"
        ));
    }
}
