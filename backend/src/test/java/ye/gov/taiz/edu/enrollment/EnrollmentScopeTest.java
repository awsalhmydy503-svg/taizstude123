package ye.gov.taiz.edu.enrollment;

import org.junit.jupiter.api.Test;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.org.SchoolRepository;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EnrollmentScopeTest {
    private final EnrollmentRequestRepository requests=mock(EnrollmentRequestRepository.class);
    private final ActiveRoleService roles=mock(ActiveRoleService.class);
    private final EnrollmentController controller=new EnrollmentController(requests,
            mock(SchoolRepository.class),mock(AuditLogService.class),roles);
    private final UUID tenant=UUID.randomUUID(), district=UUID.randomUUID(), school=UUID.randomUUID();

    private TaizUserPrincipal principal(String role, UUID t, UUID d, UUID s) {
        return new TaizUserPrincipal(UUID.randomUUID(),"fixture","اختبار",role,t,d,s);
    }
    private EnrollmentRequestEntity request(String role) {
        var r=new EnrollmentRequestEntity();
        r.setRequestedRole(role);
        return r;
    }

    @Test void schoolQueriesOnlyItsTenantAndSchoolAndFiltersOfficeRequests() {
        var p=principal("school_principal",tenant,district,school);
        when(roles.isActive(p)).thenReturn(true);
        var student=request("student");
        when(requests.findByTenantIdAndSchoolIdOrderByCreatedAtDesc(tenant,school))
                .thenReturn(List.of(student,request("school_principal"),request("supervisor")));
        assertEquals(List.of(student),controller.listRequests(p));
        verify(requests).findByTenantIdAndSchoolIdOrderByCreatedAtDesc(tenant,school);
        verifyNoMoreInteractions(requests);
    }

    @Test void districtAndOfficeQueriesHaveExplicitTenantBoundaries() {
        var d=principal("district_director",tenant,district,null);
        var o=principal("governorate_admin",tenant,null,null);
        var c=principal("central_ops",tenant,null,null);
        when(roles.isActive(any())).thenReturn(true);
        controller.listRequests(d);
        controller.listRequests(o);
        controller.listRequests(c);
        verify(requests).findByTenantIdAndDistrictIdOrderByCreatedAtDesc(tenant,district);
        verify(requests,times(2)).findByTenantIdOrderByCreatedAtDesc(tenant);
        verifyNoMoreInteractions(requests);
    }

    @Test void inactiveMissingScopeAndUnexpectedRolesFailBeforeRepositoryAccess() {
        assertThrows(TenantAccessException.class,()->controller.listRequests(null));
        var inactive=principal("school_principal",tenant,district,school);
        assertThrows(TenantAccessException.class,()->controller.listRequests(inactive));
        for(var p:List.of(principal("student",tenant,district,school),
                principal("lecturer",tenant,district,school),
                principal("school_principal",tenant,district,null),
                principal("district_director",tenant,null,null),
                principal("governorate_admin",null,null,null))) {
            when(roles.isActive(p)).thenReturn(true);
            assertThrows(TenantAccessException.class,()->controller.listRequests(p));
        }
        verifyNoInteractions(requests);
    }

    @Test void schoolCannotReviewAnOutOfScopeOrOfficeRequest() {
        var p=principal("school_principal",tenant,district,school);
        when(roles.isActive(p)).thenReturn(true);
        UUID id=UUID.randomUUID();
        var decision=new EnrollmentController.DecisionPayload("approved",null);
        when(requests.findForReview(id,tenant,school)).thenReturn(java.util.Optional.empty());
        assertThrows(TenantAccessException.class,()->controller.decideEnrollment(id,decision,p));
        when(requests.findForReview(id,tenant,school)).thenReturn(java.util.Optional.of(request("school_principal")));
        assertThrows(TenantAccessException.class,()->controller.decideEnrollment(id,decision,p));
        verify(requests,times(2)).findForReview(id,tenant,school);
        verifyNoMoreInteractions(requests);
    }
}
