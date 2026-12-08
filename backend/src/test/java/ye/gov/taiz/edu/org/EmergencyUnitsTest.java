package ye.gov.taiz.edu.org;

import java.util.UUID;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;

class EmergencyUnitsTest {
    private static final UUID USER=UUID.randomUUID(),TENANT=UUID.randomUUID(),DISTRICT=UUID.randomUUID();
    private TaizUserPrincipal principal(String role,UUID district,UUID tenant){
        return new TaizUserPrincipal(USER,"fixture","Test",role,tenant,district,null);
    }
    @Test void fiveUnitsAreAvailableOnlyInExistingAdministrativeScope(){
        for(String role:List.of("governorate_admin","central_ops","district_director")){
            var units=EmergencyUnits.forPrincipal(principal(role,DISTRICT,TENANT));
            assertEquals(5,units.size());
            assertEquals(Set.of("emergency-operations","emergency-platforms","emergency-alternatives","emergency-training","emergency-evaluation"),
                units.stream().map(EmergencyUnits.Unit::id).collect(java.util.stream.Collectors.toSet()));
            for(var unit:units){
                assertFalse(unit.services().isEmpty());
                assertTrue(Set.of("school-directory","account-readiness","platform-registry","inspection-followups","learning-reports").containsAll(unit.services()));
            }
        }
    }
    @Test void otherRolesAndMissingScopesAreDenied(){
        for(String role:List.of("student","guardian","lecturer","school_principal","supervisor","exam_committee","noc_soc_engineer","unknown")){
            assertThrows(TenantAccessException.class,()->EmergencyUnits.forPrincipal(principal(role,DISTRICT,TENANT)));
        }
        assertThrows(TenantAccessException.class,()->EmergencyUnits.forPrincipal(principal("district_director",null,TENANT)));
        assertThrows(TenantAccessException.class,()->EmergencyUnits.forPrincipal(principal("central_ops",null,null)));
        assertThrows(TenantAccessException.class,()->EmergencyUnits.forPrincipal(null));
    }
}
