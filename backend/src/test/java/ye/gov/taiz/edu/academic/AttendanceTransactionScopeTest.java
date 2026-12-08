package ye.gov.taiz.edu.academic;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.flywaydb.core.Flyway;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class AttendanceTransactionScopeTest {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");
    @Test void scopeIsTransactionLocalAndRequiresVerifiedPrincipal() {
        var source=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(source).load().migrate();
        var db=new JdbcTemplate(source);
        var roles=mock(ActiveRoleService.class);
        var controller=new AttendanceManagementController(db,roles);
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"attendanceTransactionScope",true);
        var p=new TaizUserPrincipal(UUID.randomUUID(),"fixture","Fixture","lecturer",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        when(roles.isActive(p)).thenReturn(true);
        try {
            assertThrows(TenantAccessException.class,()->controller.sessions(p));
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,List.of()));
            assertThrows(IllegalStateException.class,()->controller.sessions(p));
            tx.executeWithoutResult(status->{
                assertTrue(controller.sessions(p).isEmpty());
                assertEquals(p.userId().toString(),db.queryForObject("SELECT current_setting('app.current_user_id',true)",String.class));
                assertEquals(p.tenantId().toString(),db.queryForObject("SELECT current_setting('app.current_tenant_id',true)",String.class));
                assertEquals(p.schoolId().toString(),db.queryForObject("SELECT current_setting('app.current_school_id',true)",String.class));
                assertEquals("lecturer",db.queryForObject("SELECT current_setting('app.current_role',true)",String.class));
            });
            String after=db.queryForObject("SELECT current_setting('app.current_user_id',true)",String.class);
            assertTrue(after==null || after.isEmpty());
            when(roles.isActive(p)).thenReturn(false);
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.sessions(p)));
        } finally {SecurityContextHolder.clearContext();}
    }
}
