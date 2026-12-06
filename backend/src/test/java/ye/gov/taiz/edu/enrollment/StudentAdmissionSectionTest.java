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

    @Test void tidbUsesStringIdsAndRetainsSectionScope() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        StudentAdmission admission=new StudentAdmission(db,mock(PasswordEncoder.class));
        org.springframework.test.util.ReflectionTestUtils.setField(admission,"tidb",true);
        EnrollmentRequestEntity req=new EnrollmentRequestEntity();
        req.setTenantId(UUID.randomUUID()); req.setSchoolId(UUID.randomUUID());
        req.setDistrictId(UUID.randomUUID()); req.setRequestedRole("student");
        req.setRequestedGradeCode("G09"); req.setPhone("700000001");
        req.setFullNameAr("طالب اختبار اصطناعي"); req.setGender("male");
        req.setRegistrationPasswordHash("synthetic-hash");
        UUID section=UUID.randomUUID();
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        when(db.queryForList(contains("cs.id=?"),eq(req.getSchoolId().toString()),
                eq(req.getTenantId().toString()),eq(9),eq(section.toString()),eq(section.toString())))
                .thenReturn(List.of());
        assertThrows(IllegalArgumentException.class,()->admission.activate(req,UUID.randomUUID(),section));
        verify(db).queryForList(contains("cs.id=?"),eq(req.getSchoolId().toString()),
                eq(req.getTenantId().toString()),eq(9),eq(section.toString()),eq(section.toString()));
        verify(db,never()).update(contains("INSERT INTO students"),any(Object[].class));
        verify(db,never()).update(contains("INSERT INTO enrollments"),any(Object[].class));
    }

    @Test void tidbDuplicateAccountStopsBeforeRoleGrant() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        StudentAdmission admission=new StudentAdmission(db,mock(PasswordEncoder.class));
        org.springframework.test.util.ReflectionTestUtils.setField(admission,"tidb",true);
        EnrollmentRequestEntity req=new EnrollmentRequestEntity();
        req.setRequestedRole("guardian");
        req.setTenantId(UUID.randomUUID()); req.setSchoolId(UUID.randomUUID());
        req.setDistrictId(UUID.randomUUID()); req.setPhone("700000001");
        req.setFullNameAr("اختبار"); req.setRegistrationPasswordHash("synthetic-hash");
        when(db.update(contains("INSERT INTO users"),any(Object[].class)))
            .thenThrow(new org.springframework.dao.DuplicateKeyException("fixture"));
        assertThrows(IllegalArgumentException.class,()->admission.activate(req,UUID.randomUUID()));
        verify(db,never()).update(contains("INSERT INTO user_roles"),any(Object[].class));
        verify(db,never()).update(contains("INSERT INTO guardians"),any(Object[].class));
    }
}
