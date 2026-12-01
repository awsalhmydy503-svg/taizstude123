package ye.gov.taiz.edu.org;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface SchoolRepository extends JpaRepository<SchoolEntity, UUID> {
    List<SchoolEntity> findByDistrictIdOrderByNameArAsc(UUID districtId);
    List<SchoolEntity> findAllByOrderByNameArAsc();
}
