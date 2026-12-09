package ye.gov.taiz.edu.auth;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.academic.TeacherSpecializationController;
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class DonorDemoFixturesIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:16-alpine")
      .withDatabaseName("taiz_education_isolated_demo_db");

    @Test void donorFixturesAreScopedAndRepeatable() {
        var source=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(source).load().migrate();
        var db=new JdbcTemplate(source);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        var bootstrap=new DemoAccountBootstrap(db,new BCryptPasswordEncoder(),
          "Integration-test-only-Password-1234",Base64.getEncoder().encodeToString(new byte[20]),
          Base64.getEncoder().encodeToString(new byte[32]),true);
        tx.executeWithoutResult(s->{try{bootstrap.run(null);}catch(Exception e){throw new IllegalStateException(e);}});
        var u=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='demo.taiz'");
        UUID user=(UUID)u.get("id"),tenant=(UUID)u.get("tenant_id"),district=(UUID)u.get("district_id"),school=(UUID)u.get("school_id");
        int nonDemoSchools=db.queryForObject("SELECT count(*) FROM schools WHERE tenant_id<>?",Integer.class,tenant);
        int nonDemoUsers=db.queryForObject("SELECT count(*) FROM users WHERE tenant_id<>?",Integer.class,tenant);
        var fixtures=new DonorDemoFixtures(db);
        // Release 46 already has two distinct teaching courses in the home ninth-grade section.
        // Preserve their existing homework/session references; release 49 must not add duplicates.
        tx.executeWithoutResult(s->db.execute(DonorDemoFixtures.SQL));
        int legacyDuplicateGroups=db.queryForObject("SELECT count(*) FROM (SELECT c.school_id,c.class_section_id,c.subject_id,c.academic_year_id FROM courses c JOIN schools s ON s.id=c.school_id WHERE s.tenant_id=? GROUP BY c.school_id,c.class_section_id,c.subject_id,c.academic_year_id HAVING count(*)>1) q",Integer.class,tenant);
        assertEquals(1,legacyDuplicateGroups);
        for(int i=0;i<2;i++)tx.executeWithoutResult(s->fixtures.populate());
        assertEquals(23,db.queryForObject("SELECT count(*) FROM districts WHERE tenant_id=?",Integer.class,tenant));
        assertEquals(46,db.queryForObject("SELECT count(*) FROM schools WHERE tenant_id=?",Integer.class,tenant));
        assertEquals(23,db.queryForObject("SELECT count(*) FROM (SELECT district_id FROM schools WHERE tenant_id=? GROUP BY district_id HAVING count(*)=2) x",Integer.class,tenant));
        assertEquals(184,db.queryForObject("SELECT count(*) FROM students st JOIN users u ON u.id=st.user_id WHERE u.tenant_id=? AND u.username LIKE 'donor.%'",Integer.class,tenant));
        assertEquals(46,db.queryForObject("SELECT count(*) FROM courses WHERE id IN (SELECT md5('DONOR-D'||lpad(k::text,2,'0')||'-S'||j||'-course')::uuid FROM generate_series(1,23) k CROSS JOIN generate_series(1,2) j)",Integer.class));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM user_roles ur JOIN users u ON u.id=ur.user_id WHERE u.username LIKE 'donor.%'",Integer.class));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM users WHERE username LIKE 'donor.%' AND (tenant_id<>? OR phone IS NOT NULL OR email IS NOT NULL OR password_hash<>'!LOCKED-NO-CREDENTIAL!')",Integer.class,tenant));
        assertEquals(nonDemoSchools,db.queryForObject("SELECT count(*) FROM schools WHERE tenant_id<>?",Integer.class,tenant));
        assertEquals(nonDemoUsers,db.queryForObject("SELECT count(*) FROM users WHERE tenant_id<>?",Integer.class,tenant));
        assertEquals(2,db.queryForObject("SELECT count(*) FROM guardian_student_links WHERE guardian_id=(SELECT id FROM guardians WHERE user_id=?) AND verification_status='verified'",Integer.class,user));
        assertTrue(db.queryForObject("SELECT count(*) FROM attendance_records WHERE school_id=?",Integer.class,school)>=5);
        assertTrue(db.queryForObject("SELECT count(*) FROM exams WHERE tenant_id=? AND status='draft'",Integer.class,tenant)>=47);
        assertEquals(12,db.queryForObject("SELECT count(*) FROM grades WHERE tenant_id=?",Integer.class,tenant));
        assertEquals(46,db.queryForObject("SELECT count(*) FROM (SELECT cs.school_id FROM class_sections cs JOIN schools s ON s.id=cs.school_id WHERE s.tenant_id=? GROUP BY cs.school_id HAVING count(DISTINCT cs.grade_id)=12) q",Integer.class,tenant));
        assertEquals(legacyDuplicateGroups,db.queryForObject("SELECT count(*) FROM (SELECT c.school_id,c.class_section_id,c.subject_id,c.academic_year_id FROM courses c JOIN schools s ON s.id=c.school_id WHERE s.tenant_id=? GROUP BY c.school_id,c.class_section_id,c.subject_id,c.academic_year_id HAVING count(*)>1) q",Integer.class,tenant));
        assertEquals(138,db.queryForObject("SELECT count(*) FROM school_studios ss JOIN schools s ON s.id=ss.school_id WHERE s.tenant_id=? AND ss.enabled",Integer.class,tenant));
        var roles=new ActiveRoleService(db,new DemoAccountPolicy(false));
        var ctl=new TeacherSpecializationController(db,roles);
        var teacher=new TaizUserPrincipal(user,"demo.taiz","Demo","lecturer",tenant,district,school);
        var principal=new TaizUserPrincipal(user,"demo.taiz","Demo","school_principal",tenant,district,school);
        UUID g1=db.queryForObject("SELECT id FROM grades WHERE tenant_id=? AND sort_order=1",UUID.class,tenant);
        UUID g4=db.queryForObject("SELECT id FROM grades WHERE tenant_id=? AND sort_order=4",UUID.class,tenant);
        UUID g4subject=db.queryForObject("SELECT id FROM subjects WHERE grade_id=? ORDER BY id LIMIT 1",UUID.class,g4);
        Integer assignedBefore=db.queryForObject("SELECT count(*) FROM teacher_assignments a JOIN teachers t ON t.id=a.teacher_id WHERE t.user_id=?",Integer.class,user);
        assertEquals(Boolean.TRUE,ctl.mine(teacher).get("needs_setup"));
        tx.executeWithoutResult(s->ctl.save(teacher,new TeacherSpecializationController.Declaration(List.of(
          new TeacherSpecializationController.Choice(g1,true,List.of()),
          new TeacherSpecializationController.Choice(g4,false,List.of(g4subject))))));
        assertEquals(Boolean.FALSE,ctl.mine(teacher).get("needs_setup"));
        assertEquals(2,ctl.school(principal).size());
        assertThrows(IllegalArgumentException.class,()->tx.executeWithoutResult(s->ctl.save(teacher,new TeacherSpecializationController.Declaration(List.of(new TeacherSpecializationController.Choice(g4,true,List.of()))))));
        assertThrows(IllegalArgumentException.class,()->tx.executeWithoutResult(s->ctl.save(teacher,new TeacherSpecializationController.Declaration(List.of(new TeacherSpecializationController.Choice(g1,false,List.of(g4subject)))))));
        assertEquals(assignedBefore,db.queryForObject("SELECT count(*) FROM teacher_assignments a JOIN teachers t ON t.id=a.teacher_id WHERE t.user_id=?",Integer.class,user));
        assertEquals(2,ctl.school(principal).size());
        for(String role:List.of("governorate_admin","central_ops","exam_committee","noc_soc_engineer","district_director","supervisor","school_principal","lecturer","student","guardian"))
            assertTrue(roles.isActive(new TaizUserPrincipal(user,"demo.taiz","Demo",role,tenant,district,school)),role);
    }

    @Test void refusesProductionDatabaseBeforeWriting() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("taiz_elearning");
        assertThrows(IllegalStateException.class,()->new DonorDemoFixtures(db).populate());
        verify(db,never()).execute(anyString());
    }
}
