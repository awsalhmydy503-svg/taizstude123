package ye.gov.taiz.edu.org;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "schools")
public class SchoolEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "district_id", nullable = false)
    private UUID districtId;

    @Column(name = "ministry_code", nullable = false, unique = true)
    private String ministryCode;

    @Column(name = "name_ar", nullable = false)
    private String nameAr;

    @Column(name = "school_type", nullable = false)
    private String schoolType;

    @Column(name = "education_stage", nullable = false)
    private String educationStage;

    @Column(name = "status", nullable = false)
    private String status = "active";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getDistrictId() { return districtId; }
    public void setDistrictId(UUID districtId) { this.districtId = districtId; }
    public String getMinistryCode() { return ministryCode; }
    public void setMinistryCode(String ministryCode) { this.ministryCode = ministryCode; }
    public String getNameAr() { return nameAr; }
    public void setNameAr(String nameAr) { this.nameAr = nameAr; }
    public String getSchoolType() { return schoolType; }
    public void setSchoolType(String schoolType) { this.schoolType = schoolType; }
    public String getEducationStage() { return educationStage; }
    public void setEducationStage(String educationStage) { this.educationStage = educationStage; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}
