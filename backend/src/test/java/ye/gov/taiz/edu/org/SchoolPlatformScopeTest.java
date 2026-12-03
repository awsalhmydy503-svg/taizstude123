package ye.gov.taiz.edu.org;

import org.junit.jupiter.api.Test;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SchoolPlatformScopeTest {
    private final UUID tenant=UUID.randomUUID(), district=UUID.randomUUID(), school=UUID.randomUUID();
    private TaizUserPrincipal principal(String role, UUID t, UUID d, UUID s) {
        return new TaizUserPrincipal(UUID.randomUUID(),"test","اختبار",role,t,d,s);
    }
    @Test void districtCannotManageOtherDistrict() {
        var p=principal("district_director",tenant,district,null);
        assertTrue(SchoolPlatformController.mayManage(p,tenant,district));
        assertFalse(SchoolPlatformController.mayManage(p,tenant,UUID.randomUUID()));
    }
    @Test void administratorCannotCrossTenant() {
        assertFalse(SchoolPlatformController.mayManage(principal("governorate_admin",tenant,null,null),UUID.randomUUID(),district));
    }
    @Test void principalOnlyReadsOwnPlatform() {
        var p=principal("school_principal",tenant,district,school);
        assertTrue(SchoolPlatformController.mayRead(p,tenant,district,school));
        assertFalse(SchoolPlatformController.mayRead(p,tenant,district,UUID.randomUUID()));
        assertFalse(SchoolPlatformController.mayManage(p,tenant,district));
    }
    @Test void externalRegistrationRejectsUnsafeSchemesAndCredentials() {
        assertEquals("https://school.example.edu",SchoolPlatformController.validatedUrl("https://school.example.edu"));
        for(String url: ListHolder.INVALID) assertThrows(IllegalArgumentException.class,()->SchoolPlatformController.validatedUrl(url));
    }
    private static class ListHolder {
        static final String[] INVALID={"http://example.org","javascript:alert(1)","https://user:pass@example.org","https://example.org/?token=x"};
    }
}
