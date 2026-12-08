package ye.gov.taiz.edu.org;

import java.util.List;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

/** The five emergency education units are workspaces, not new account roles.
 * Existing role and tenant checks continue to govern every linked operation. */
final class EmergencyUnits {
    record Unit(String id, List<String> services) {
        Unit { services = List.copyOf(services); }
    }
    private static final List<Unit> UNITS = List.of(
        new Unit("emergency-operations", List.of("school-directory","account-readiness")),
        new Unit("emergency-platforms", List.of("platform-registry","school-directory")),
        new Unit("emergency-alternatives", List.of("platform-registry","account-readiness")),
        new Unit("emergency-training", List.of("account-readiness","inspection-followups")),
        new Unit("emergency-evaluation", List.of("learning-reports","inspection-followups"))
    );

    static List<Unit> forPrincipal(TaizUserPrincipal p) {
        if (p == null || p.userId() == null || p.tenantId() == null || p.roleCode() == null)
            throw new TenantAccessException("الحساب خارج نطاق الإدارة");
        switch(p.roleCode()) {
            case "governorate_admin", "central_ops": return UNITS;
            case "district_director":
                if (p.districtId() != null) return UNITS;
                break;
            default: break;
        }
        throw new TenantAccessException("وحدات الاستجابة خارج نطاق صلاحية الحساب");
    }
    private EmergencyUnits() {}
}
