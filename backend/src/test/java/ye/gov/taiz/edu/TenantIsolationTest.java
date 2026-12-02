package ye.gov.taiz.edu;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.enrollment.EnrollmentController;
import ye.gov.taiz.edu.enrollment.EnrollmentRequestEntity;
import ye.gov.taiz.edu.enrollment.EnrollmentRequestRepository;
import ye.gov.taiz.edu.org.SchoolRepository;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

class TenantIsolationTest {

    @Test
    void schoolPrincipalCannotApproveRequestFromAnotherSchool() {
        EnrollmentRequestRepository reqRepo = Mockito.mock(EnrollmentRequestRepository.class);
        SchoolRepository schoolRepo = Mockito.mock(SchoolRepository.class);
        AuditLogService auditService = Mockito.mock(AuditLogService.class);

        var activeRoles = Mockito.mock(ye.gov.taiz.edu.security.ActiveRoleService.class);
        EnrollmentController controller = new EnrollmentController(reqRepo, schoolRepo, auditService, activeRoles);

        UUID tenantId = UUID.randomUUID();
        UUID districtId = UUID.randomUUID();
        UUID schoolA = UUID.randomUUID();
        UUID schoolB = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        EnrollmentRequestEntity requestInSchoolB = new EnrollmentRequestEntity();
        requestInSchoolB.setTenantId(tenantId);
        requestInSchoolB.setDistrictId(districtId);
        requestInSchoolB.setSchoolId(schoolB);
        requestInSchoolB.setFullNameAr("طالب في المدرسة ب");

        when(reqRepo.findForReview(requestId,tenantId,schoolA)).thenReturn(Optional.empty());

        TaizUserPrincipal principalOfSchoolA = new TaizUserPrincipal(
                UUID.randomUUID(), "principal.a", "مدير المدرسة أ",
                "school_principal", tenantId, districtId, schoolA
        );

        when(activeRoles.isActive(principalOfSchoolA)).thenReturn(true);
        assertThrows(TenantAccessException.class, () ->
                controller.decideEnrollment(
                        requestId,
                        new EnrollmentController.DecisionPayload("approved", "محاولة تجاوز نطاق المدرسة"),
                        principalOfSchoolA
                )
        );
        Mockito.verify(reqRepo).findForReview(requestId,tenantId,schoolA);
        Mockito.verifyNoInteractions(auditService);
    }
}
