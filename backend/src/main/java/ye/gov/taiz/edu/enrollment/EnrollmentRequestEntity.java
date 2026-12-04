package ye.gov.taiz.edu.enrollment;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "enrollment_requests")
public class EnrollmentRequestEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "district_id", nullable = false)
    private UUID districtId;

    @Column(name = "school_id")
    private UUID schoolId;

    @Column(name = "full_name_ar", nullable = false)
    private String fullNameAr;

    @Column(name = "phone", nullable = false)
    private String phone;

    @Column(name = "requested_grade_code")
    private String requestedGradeCode;

    @Column(name = "guardian_name_ar")
    private String guardianNameAr;

    @Column(name = "guardian_phone")
    private String guardianPhone;

    @Column(name = "relationship_type")
    private String relationshipType = "father";

    @Column(name = "request_status", nullable = false)
    private String requestStatus = "pending";

    @Column(name = "review_notes")
    private String reviewNotes;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    private String gender;
    @Column(name="requested_role")
    private String requestedRole = "student";
    public String getRequestedRole() { return requestedRole; }
    public void setRequestedRole(String value) { requestedRole=value; }
    @Column(name="registration_password_hash")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String registrationPasswordHash;
    public String getGender() { return gender; }
    public void setGender(String value) { gender = value; }
    void setRegistrationPasswordHash(String value) { registrationPasswordHash = value; }
    String registrationPasswordHash() { return registrationPasswordHash; }
    @com.fasterxml.jackson.annotation.JsonProperty(access=com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public boolean isAccountProvisionable() { return "pending".equals(requestStatus) && registrationPasswordHash != null; }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getDistrictId() { return districtId; }
    public void setDistrictId(UUID districtId) { this.districtId = districtId; }
    public UUID getSchoolId() { return schoolId; }
    public void setSchoolId(UUID schoolId) { this.schoolId = schoolId; }
    public String getFullNameAr() { return fullNameAr; }
    public void setFullNameAr(String fullNameAr) { this.fullNameAr = fullNameAr; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getRequestedGradeCode() { return requestedGradeCode; }
    public void setRequestedGradeCode(String requestedGradeCode) { this.requestedGradeCode = requestedGradeCode; }
    public String getGuardianNameAr() { return guardianNameAr; }
    public void setGuardianNameAr(String guardianNameAr) { this.guardianNameAr = guardianNameAr; }
    public String getGuardianPhone() { return guardianPhone; }
    public void setGuardianPhone(String guardianPhone) { this.guardianPhone = guardianPhone; }
    public String getRelationshipType() { return relationshipType; }
    public void setRelationshipType(String relationshipType) { this.relationshipType = relationshipType; }
    public String getRequestStatus() { return requestStatus; }
    public void setRequestStatus(String requestStatus) { this.requestStatus = requestStatus; }
    public String getReviewNotes() { return reviewNotes; }
    public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }
    public UUID getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(UUID reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
