package ye.gov.taiz.edu.org;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "districts")
public class DistrictEntity {
    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "code", nullable = false, unique = true)
    private String code;

    @Column(name = "name_ar", nullable = false)
    private String nameAr;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getCode() { return code; }
    public String getNameAr() { return nameAr; }
    public boolean isActive() { return isActive; }
}
