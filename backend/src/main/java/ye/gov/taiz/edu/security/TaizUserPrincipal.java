package ye.gov.taiz.edu.security;

import java.util.UUID;

public record TaizUserPrincipal(
        UUID userId,
        String username,
        String fullNameAr,
        String roleCode,
        UUID tenantId,
        UUID districtId,
        UUID schoolId
) {}
