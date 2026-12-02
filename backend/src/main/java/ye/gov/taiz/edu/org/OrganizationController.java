package ye.gov.taiz.edu.org;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class OrganizationController {

    private final DistrictRepository districtRepository;
    private final SchoolRepository schoolRepository;
    private final AuditLogService auditLogService;

    public OrganizationController(DistrictRepository districtRepository,
                                  SchoolRepository schoolRepository,
                                  AuditLogService auditLogService) {
        this.districtRepository = districtRepository;
        this.schoolRepository = schoolRepository;
        this.auditLogService = auditLogService;
    }

    public record CreateSchoolRequest(
            @NotNull UUID districtId,
            @NotBlank @jakarta.validation.constraints.Size(max=50) String ministryCode,
            @NotBlank @jakarta.validation.constraints.Size(max=250) String nameAr,
            @NotBlank String schoolType,
            @NotBlank String educationStage
    ) {}

    @GetMapping("/districts")
    public List<DistrictEntity> listDistricts() {
        return districtRepository.findAllByOrderByCodeAsc();
    }

    @GetMapping("/schools")
    public List<SchoolEntity> listSchools(
            @RequestParam(value = "district_id", required = false) UUID districtId,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        if (principal != null) {
            if ("district_director".equals(principal.roleCode()) && principal.districtId() != null) {
                return schoolRepository.findByDistrictIdOrderByNameArAsc(principal.districtId());
            }
            if ("school_principal".equals(principal.roleCode()) && principal.schoolId() != null) {
                return schoolRepository.findById(principal.schoolId()).map(List::of).orElse(List.of());
            }
        }
        if (districtId != null) {
            return schoolRepository.findByDistrictIdOrderByNameArAsc(districtId);
        }
        return schoolRepository.findAllByOrderByNameArAsc();
    }

    @PostMapping("/schools")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'DISTRICT_DIRECTOR')")
    @Transactional
    public ResponseEntity<SchoolEntity> createSchool(
            @Valid @RequestBody CreateSchoolRequest req,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        if ("district_director".equals(principal.roleCode())
                && !req.districtId().equals(principal.districtId())) {
            throw new TenantAccessException("لا يمكن لمدير المديرية إضافة مدرسة خارج نطاق مديريته");
        }

        DistrictEntity district = districtRepository.findById(req.districtId())
                .orElseThrow(() -> new IllegalArgumentException("المديرية غير موجودة"));
        if (!principal.tenantId().equals(district.getTenantId()) || !district.isActive()) {
            throw new TenantAccessException("المديرية خارج النطاق أو غير نشطة");
        }
        if (!List.of("basic","secondary","combined").contains(req.educationStage()) ||
                !List.of("public","private","model").contains(req.schoolType())) {
            throw new IllegalArgumentException("نوع المدرسة أو مرحلتها غير صالح");
        }
        SchoolEntity school = new SchoolEntity();
        school.setTenantId(principal.tenantId());
        school.setDistrictId(req.districtId());
        school.setMinistryCode(req.ministryCode().trim());
        school.setNameAr(req.nameAr().trim());
        school.setSchoolType(req.schoolType());
        school.setEducationStage(req.educationStage());
        school.setStatus("governorate_admin".equals(principal.roleCode()) ? "active" : "pending");

        SchoolEntity saved = schoolRepository.saveAndFlush(school);
        auditLogService.log(principal.userId(), principal.tenantId(), saved.getId(),
                "SCHOOL_CREATED", "schools", saved.getId(),
                "{}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/stats/public")
    public Map<String, Object> publicStats() {
        return Map.of(
                "directorates_count", districtRepository.count(),
                "active_schools_count", schoolRepository.count(),
                "target_students", 700000,
                "target_concurrent_rooms", 1000
        );
    }
}
