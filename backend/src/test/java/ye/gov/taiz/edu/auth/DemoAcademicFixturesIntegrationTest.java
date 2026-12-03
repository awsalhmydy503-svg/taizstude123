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
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class DemoAcademicFixturesIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:16-alpine")
        .withDatabaseName("taiz_education_isolated_demo_db");

    @Test void freshIsolatedDatabaseSupportsDemoLearningAndDoesNotDuplicateOnRestart() {
        var source=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(source).load().migrate();
        var db=new JdbcTemplate(source);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        int initialSchools=db.queryForObject("SELECT COUNT(*) FROM schools",Integer.class);
        var bootstrap=new DemoAccountBootstrap(db,new BCryptPasswordEncoder(),
          "Integration-test-only-Password-1234",Base64.getEncoder().encodeToString(new byte[20]),
          Base64.getEncoder().encodeToString(new byte[32]),true);
        for(int i=0;i<2;i++)tx.executeWithoutResult(s->{try{bootstrap.run(null);}catch(Exception e){throw new IllegalStateException(e);}});
        var u=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='demo.taiz'");
        UUID user=(UUID)u.get("id"),tenant=(UUID)u.get("tenant_id"),district=(UUID)u.get("district_id"),school=(UUID)u.get("school_id");
        assertEquals(initialSchools+1,db.queryForObject("SELECT COUNT(*) FROM schools",Integer.class));
        var roles=new ActiveRoleService(db,new DemoAccountPolicy(false));
        for(String role:List.of("governorate_admin","central_ops","exam_committee","noc_soc_engineer","district_director","supervisor","school_principal","lecturer","student","guardian"))
            assertTrue(roles.isActive(new TaizUserPrincipal(user,"demo.taiz","Demo",role,tenant,district,school)),role);
        assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM enrollments WHERE school_id=? AND status='approved'",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_homework h JOIN courses c ON c.id=h.course_id WHERE c.school_id=?",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM practice_attempts a JOIN practice_quizzes q ON q.id=a.quiz_id JOIN courses c ON c.id=q.course_id WHERE c.school_id=?",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM guardian_student_links WHERE school_id=? AND verification_status='verified'",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id WHERE vc.school_id=? AND ls.session_status='scheduled'",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM supervisor_assignments WHERE school_id=?",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM inspection_visits WHERE school_id=?",Integer.class,school));
        var ops=new ye.gov.taiz.edu.ops.OperationsNocController(db,roles,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var engineer=new TaizUserPrincipal(user,"demo.taiz","Demo","noc_soc_engineer",tenant,district,school);
        assertEquals(1L,((Number)ops.getNocDashboard(engineer).get("tickets_open")).longValue());
        var tickets=ops.listTickets(engineer);
        assertEquals(1,tickets.size());
        ops.transition((UUID)tickets.getFirst().get("id"),new ye.gov.taiz.edu.ops.OperationsNocController.Transition("assigned","اختبار الإسناد",0),engineer);
        assertEquals("assigned",ops.listTickets(engineer).getFirst().get("status"));
        var library=new ye.gov.taiz.edu.library.SchoolLibraryController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var principal=new TaizUserPrincipal(user,"demo.taiz","Demo","student",tenant,district,school);
        var books=library.list(principal);
        assertEquals(1,books.size());
        byte[] pdf=library.download(principal,(UUID)books.getFirst().get("id")).getBody();
        assertNotNull(pdf);
        assertTrue(new String(pdf,java.nio.charset.StandardCharsets.US_ASCII).startsWith("%PDF-1.4"));
        var guardian=new ye.gov.taiz.edu.guardian.GuardianController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        assertEquals(1,guardian.getMyVerifiedChildren(new TaizUserPrincipal(user,"demo.taiz","Demo","guardian",tenant,district,school)).size());
    }
}
