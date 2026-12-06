package ye.gov.taiz.edu.enrollment;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfEnvironmentVariable(named="TAIZ_TEST_LOCAL_TIDB",matches="true")
class TidbAdmissionIntegrationTest {
    @Test void studentAccountAndEnrollmentAreAtomicAndScopeChecked() {
        var source=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:14000/taiz_schema_fixture","root","");
        var db=new JdbcTemplate(source);
        var admission=new StudentAdmission(db,mock(PasswordEncoder.class));
        ReflectionTestUtils.setField(admission,"tidb",true);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status->{
            status.setRollbackOnly();
            var fixture=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='fixture.user'");
            UUID reviewer=UUID.fromString(fixture.get("id").toString());
            String tenant=fixture.get("tenant_id").toString(), school=fixture.get("school_id").toString();
            db.update("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('student','طالب',7)");
            db.update("UPDATE academic_years SET is_current=TRUE WHERE tenant_id=? AND code='Y1'",tenant);
            String section=UUID.randomUUID().toString();
            db.update("""
                INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name)
                SELECT ?,?,y.id,g.id,'اختبار' FROM academic_years y JOIN grades g ON g.tenant_id=y.tenant_id
                WHERE y.tenant_id=? AND y.code='Y1' AND g.code='G1'
                """,section,school,tenant);
            var req=new EnrollmentRequestEntity();
            req.setTenantId(UUID.fromString(tenant)); req.setSchoolId(UUID.fromString(school));
            req.setDistrictId(UUID.fromString(fixture.get("district_id").toString()));
            req.setRequestedRole("student"); req.setRequestedGradeCode("G01");
            req.setPhone("700900001"); req.setFullNameAr("طالب اختبار اصطناعي");
            req.setGender("male"); req.setRegistrationPasswordHash("synthetic-hash");
            admission.activate(req,reviewer,UUID.fromString(section));
            assertEquals(1,db.queryForObject("""
                SELECT COUNT(*) FROM users u JOIN students s ON s.user_id=u.id
                JOIN enrollments e ON e.student_id=s.id JOIN user_roles ur ON ur.user_id=u.id
                JOIN roles r ON r.id=ur.role_id
                WHERE u.username=? AND u.tenant_id=? AND s.school_id=? AND e.class_section_id=?
                  AND e.status='approved' AND r.code='student' AND ur.scope_id=u.id AND ur.scope_type='self'
                """,Integer.class,req.getPhone(),tenant,school,section));
            assertThrows(IllegalArgumentException.class,()->admission.activate(req,reviewer,UUID.fromString(section)));
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM users WHERE username=?",Integer.class,req.getPhone()));
        });
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM users WHERE username='700900001'",Integer.class));
    }
}
