package ye.gov.taiz.edu.enrollment;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRequestRepository extends JpaRepository<EnrollmentRequestEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from EnrollmentRequestEntity e where e.id=:id and e.tenantId=:tenant and e.schoolId=:school")
    Optional<EnrollmentRequestEntity> findForReview(@Param("id") UUID id,@Param("tenant") UUID tenant,@Param("school") UUID school);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EnrollmentRequestEntity> findByIdAndTenantId(UUID id, UUID tenantId);
    List<EnrollmentRequestEntity> findBySchoolIdOrderByCreatedAtDesc(UUID schoolId);
    List<EnrollmentRequestEntity> findAllByOrderByCreatedAtDesc();
    List<EnrollmentRequestEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<EnrollmentRequestEntity> findByTenantIdAndDistrictIdOrderByCreatedAtDesc(UUID tenantId,UUID districtId);
    List<EnrollmentRequestEntity> findByTenantIdAndSchoolIdOrderByCreatedAtDesc(UUID tenantId,UUID schoolId);
}
