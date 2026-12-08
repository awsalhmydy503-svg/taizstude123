package ye.gov.taiz.edu.security;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class ScopedJdbcTransactionIntegrationTest {
    @Container static final PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:17-alpine");

    @Test void schoolScopeDoesNotLeakAcrossPooledConnectionsOrRollback() {
        var owner = new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()));
        UUID tenant = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        var pa = new TaizUserPrincipal(UUID.randomUUID(),"fixture.a","A","lecturer",tenant,null,a);
        var pb = new TaizUserPrincipal(UUID.randomUUID(),"fixture.b","B","lecturer",tenant,null,b);
        String fixturePassword = UUID.randomUUID().toString();
        owner.execute("CREATE ROLE fixture_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB PASSWORD '"+fixturePassword+"'");
        owner.execute("CREATE TABLE scope_fixture(id int PRIMARY KEY, tenant_id uuid NOT NULL, school_id uuid NOT NULL, value int NOT NULL)");
        owner.update("INSERT INTO scope_fixture VALUES(1,?,?,10),(2,?,?,20)",tenant,a,tenant,b);
        owner.execute("ALTER TABLE scope_fixture ENABLE ROW LEVEL SECURITY");
        owner.execute("GRANT SELECT,UPDATE ON scope_fixture TO fixture_runtime");
        owner.execute("""
            CREATE POLICY scope_fixture_policy ON scope_fixture TO fixture_runtime
            USING (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid
                   AND school_id=NULLIF(current_setting('app.current_school_id',true),'')::uuid)
            WITH CHECK (tenant_id=NULLIF(current_setting('app.current_tenant_id',true),'')::uuid
                   AND school_id=NULLIF(current_setting('app.current_school_id',true),'')::uuid)
            """);
        var cfg = new HikariConfig();
        cfg.setJdbcUrl(pg.getJdbcUrl()); cfg.setUsername("fixture_runtime");
        cfg.setPassword(fixturePassword); cfg.setMaximumPoolSize(1); cfg.setMinimumIdle(0);
        try (var pool = new HikariDataSource(cfg)) {
            var raw = new JdbcTemplate(pool);
            var roles = mock(ActiveRoleService.class);
            when(roles.isActive(pa)).thenReturn(true);
            when(roles.isActive(pb)).thenReturn(true);
            var scoped = new ScopedJdbcTransaction(pool,roles);
            assertEquals("fixture_runtime",raw.queryForObject("SELECT current_user",String.class));
            assertThrows(AccessDeniedException.class,()->scoped.execute(db->db.queryForList("SELECT id FROM scope_fixture")));
            authenticate(pa);
            assertEquals(List.of(1),scoped.execute(db->db.queryForList("SELECT id FROM scope_fixture",Integer.class)));
            assertEquals(0,raw.queryForObject("SELECT count(*)::int FROM scope_fixture",Integer.class));
            authenticate(pb);
            assertEquals(List.of(2),scoped.execute(db->db.queryForList("SELECT id FROM scope_fixture",Integer.class)));
            assertEquals(Integer.valueOf(0),scoped.execute(db->db.update("UPDATE scope_fixture SET value=99 WHERE id=1")));
            assertThrows(IllegalStateException.class,()->scoped.execute(db->{
                db.update("UPDATE scope_fixture SET value=99 WHERE id=2");
                throw new IllegalStateException("rollback fixture");
            }));
            assertEquals(0,raw.queryForObject("SELECT count(*)::int FROM scope_fixture",Integer.class));
            assertEquals(Integer.valueOf(20),scoped.execute(db->db.queryForObject("SELECT value FROM scope_fixture",Integer.class)));
            when(roles.isActive(pb)).thenReturn(false);
            assertThrows(AccessDeniedException.class,()->scoped.execute(db->db.queryForList("SELECT id FROM scope_fixture")));
            assertEquals(0,raw.queryForObject("SELECT count(*)::int FROM scope_fixture",Integer.class));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void authenticate(TaizUserPrincipal p) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
}
