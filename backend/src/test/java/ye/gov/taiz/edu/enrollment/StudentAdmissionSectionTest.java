package ye.gov.taiz.edu.enrollment;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

class StudentAdmissionSectionTest {
    @Test void selectedSectionMustBelongToRequestedGradeAndSchool() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        StudentAdmission admission=new StudentAdmission(db,mock(PasswordEncoder.class));
        EnrollmentRequestEntity req=new EnrollmentRequestEntity();
        req.setTenantId(UUID.randomUUID()); req.setSchoolId(UUID.randomUUID());
        req.setDistrictId(UUID.randomUUID()); req.setRequestedRole("student");
        req.setRequestedGradeCode("G09");req.setPhone("700000001");
        req.setFullNameAr("طالب اختبار اصطناعي فقط"); req.setGender("male");
        req.setRegistrationPasswordHash("synthetic-hash");
        UUID section=UUID.randomUUID();
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        when(db.queryForList(contains("cs.id=CAST(? AS uuid)"),eq(req.getSchoolId()),eq(req.getTenantId()),eq(9),eq(section),eq(section))).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class,()->admission.activate(req,UUID.randomUUID(),section));
        verify(db).queryForList(contains("cs.id=CAST(? AS uuid)"),eq(req.getSchoolId()),eq(req.getTenantId()),eq(9),eq(section),eq(section));
    }
    @Test void readinessFlagNeverExposesHash() throws Exception {
        EnrollmentRequestEntity req=new EnrollmentRequestEntity();
        req.setRegistrationPasswordHash("secret-hash");
        assertTrue(req.isAccountProvisionable());
        String json=new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writeValueAsString(req);
        assertFalse(json.contains("secret-hash"));
        req.setRequestStatus("approved");
        assertFalse(req.isAccountProvisionable());
    }
}
