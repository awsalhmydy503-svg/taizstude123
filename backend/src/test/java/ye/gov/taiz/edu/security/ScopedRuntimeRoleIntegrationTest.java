package ye.gov.taiz.edu.security;

import java.util.List;
import java.util.UUID;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class ScopedRuntimeRoleIntegrationTest {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:17-alpine");
    @Test void fixedRolesAreIsolatedAndResetOnCommitAndRollback(){
        var owner=new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()));
        owner.execute("CREATE SCHEMA taiz_app");
        String password=UUID.randomUUID().toString();
        owner.execute("CREATE ROLE routing_fixture LOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS PASSWORD '"+password+"'");
        owner.execute("GRANT USAGE ON SCHEMA taiz_app TO routing_fixture");
        var roleNames=List.of("taiz_school_platform_runtime","taiz_library_runtime","taiz_attendance_runtime");
        var roleTypes=ScopedRuntimeRole.values();
        UUID user=UUID.randomUUID(),tenant=UUID.randomUUID(),school=UUID.randomUUID(),other=UUID.randomUUID();
        for(int i=0;i<roleNames.size();i++){
            String role=roleNames.get(i),table="taiz_app.fixture_"+i;
            owner.execute("CREATE ROLE "+role+" NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS");
            owner.execute("GRANT "+role+" TO routing_fixture WITH INHERIT FALSE, SET TRUE");
            owner.execute("GRANT USAGE ON SCHEMA taiz_app TO "+role);
            owner.execute("CREATE TABLE "+table+"(id int PRIMARY KEY,school_id uuid)");
            owner.update("INSERT INTO "+table+" VALUES(1,?),(2,?)",school,other);
            owner.execute("ALTER TABLE "+table+" ENABLE ROW LEVEL SECURITY");
            owner.execute("GRANT SELECT ON "+table+" TO "+role);
            owner.execute("CREATE POLICY own_school ON "+table+" FOR SELECT TO "+role+
                " USING (school_id=NULLIF(current_setting('app.current_school_id',true),'')::uuid)");
        }
        var cfg=new HikariConfig();
        cfg.setJdbcUrl(pg.getJdbcUrl());cfg.setUsername("routing_fixture");cfg.setPassword(password);
        cfg.setSchema("taiz_app");cfg.setMaximumPoolSize(1);cfg.setMinimumIdle(0);
        try(var pool=new HikariDataSource(cfg)){
            var db=new JdbcTemplate(pool);
            var tx=new TransactionTemplate(new DataSourceTransactionManager(pool));
            assertThrows(IllegalStateException.class,()->ScopedRuntimeRole.LIBRARY.activate(db));
            assertThrows(IllegalStateException.class,()->tx.executeWithoutResult(s->ScopedRuntimeRole.LIBRARY.activate(db)));
            for(int i=0;i<roleNames.size();i++){
                final int index=i;
                tx.executeWithoutResult(s->{
                    setIdentity(db,user,tenant,school);
                    roleTypes[index].activate(db);
                    assertEquals(roleNames.get(index),db.queryForObject("SELECT current_user",String.class));
                    assertEquals(List.of(1),db.queryForList("SELECT id FROM fixture_"+index,Integer.class));
                });
                assertClean(db);
                assertThrows(IllegalStateException.class,()->tx.executeWithoutResult(s->{
                    setIdentity(db,user,tenant,other);
                    roleTypes[index].activate(db);
                    assertEquals(List.of(2),db.queryForList("SELECT id FROM fixture_"+index,Integer.class));
                    throw new IllegalStateException("intentional rollback");
                }));
                assertClean(db);
                assertThrows(org.springframework.dao.DataAccessException.class,()->tx.executeWithoutResult(s->{
                    setIdentity(db,user,tenant,school);
                    roleTypes[index].activate(db);
                    db.queryForList("SELECT id FROM fixture_"+((index+1)%3));
                }));
                assertClean(db);
            }
            owner.execute("REVOKE taiz_library_runtime FROM routing_fixture");
            assertThrows(org.springframework.dao.DataAccessException.class,()->tx.executeWithoutResult(s->{
                setIdentity(db,user,tenant,school);
                ScopedRuntimeRole.LIBRARY.activate(db);
            }));
            assertClean(db);
        }
    }
    private static void setIdentity(JdbcTemplate db,UUID user,UUID tenant,UUID school){
        db.queryForObject("SELECT set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),set_config('app.current_school_id',?,true),set_config('app.current_role','school_principal',true)",(rs,n)->true,user.toString(),tenant.toString(),school.toString());
    }
    private static void assertClean(JdbcTemplate db){
        assertEquals("routing_fixture",db.queryForObject("SELECT current_user",String.class));
        String scope=db.queryForObject("SELECT current_setting('app.current_school_id',true)",String.class);
        assertTrue(scope==null||scope.isEmpty());
        assertThrows(org.springframework.dao.DataAccessException.class,()->db.queryForList("SELECT id FROM fixture_0"));
    }
}
