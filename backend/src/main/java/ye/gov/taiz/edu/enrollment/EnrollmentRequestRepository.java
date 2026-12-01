package ye.gov.taiz.edu.enrollment;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface EnrollmentRequestRepository extends JpaRepository<EnrollmentRequestEntity, UUID> {
    List<EnrollmentRequestEntity> findBySchoolIdOrderByCreatedAtDesc(UUID schoolId);
    List<EnrollmentRequestEntity> findAllByOrderByCreatedAtDesc();
}
