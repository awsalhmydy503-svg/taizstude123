package ye.gov.taiz.edu.org;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class SchoolPlatformRuntimePolicyTest {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");

    @Test void platformEndpointScopesAndGrantsOnActualRestrictedConnection() {
        var owner=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(owner).schemas("taiz_app").defaultSchema("taiz_app").load().migrate();
        String url=postgres.getJdbcUrl()+(postgres.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=taiz_app";
        var db=new JdbcTemplate(new DriverManagerDataSource(url,postgres.getUsername(),postgres.getPassword()));
        UUID tenant=UUID.randomUUID(), foreignTenant=UUID.randomUUID(), district=UUID.randomUUID(), otherDistrict=UUID.randomUUID(),
            foreignDistrict=UUID.randomUUID(), school=UUID.randomUUID(), peer=UUID.randomUUID(), outside=UUID.randomUUID(), foreign=UUID.randomUUID(), user=UUID.randomUUID();
        for(UUID t:List.of(tenant,foreignTenant))
            db.update("INSERT INTO tenants(id,code,name_ar) VALUES (?,?,?)",t,"T-"+t.toString().substring(0,8),"Fixture");
        for(UUID d:List.of(district,otherDistrict,foreignDistrict))
            db.update("INSERT INTO districts(id,tenant_id,code,name_ar) VALUES (?,?,?,?)",d,d.equals(foreignDistrict)?foreignTenant:tenant,"D-"+d.toString().substring(0,8),"Fixture");
        for(UUID s:List.of(school,peer,outside,foreign))
            db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES (?,?,?,?,?,'public','combined','active')",
                s,s.equals(foreign)?foreignTenant:tenant,s.equals(foreign)?foreignDistrict:s.equals(outside)?otherDistrict:district,"S-"+s,"Fixture");
        db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status) VALUES (?,?,?,?,?,'Fixture','!LOCKED-NO-CREDENTIAL!','active')",
            user,tenant,district,school,"fixture.platform");
        String password=UUID.randomUUID().toString()+UUID.randomUUID().toString();
        db.execute("CREATE ROLE taiz_school_platform_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD '"+password+"'");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
            new org.springframework.core.io.ClassPathResource("supabase/school-platform-runtime-policy.sql")).execute(db.getDataSource());
        var source=new DriverManagerDataSource(url,"taiz_school_platform_runtime",password);
        var runtime=new JdbcTemplate(source);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        var audit=mock(AuditLogService.class);
        var controller=new SchoolPlatformController(runtime,audit);
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"transactionScope",true);
        var director=new TaizUserPrincipal(user,"fixture.platform","Fixture","district_director",tenant,district,school);
        var principal=new TaizUserPrincipal(user,"fixture.platform","Fixture","school_principal",tenant,district,school);
        var admin=new TaizUserPrincipal(user,"fixture.platform","Fixture","governorate_admin",tenant,district,school);
        assertEquals("taiz_school_platform_runtime",runtime.queryForObject("SELECT session_user",String.class));
        assertEquals(0,runtime.queryForObject("SELECT count(school_id)::int FROM school_platforms",Integer.class));
        assertFalse(runtime.queryForObject("SELECT has_any_column_privilege(current_user,'taiz_app.users','SELECT')",Boolean.class));
        try {
            assertThrows(TenantAccessException.class,()->controller.list(director));
            authenticate(director);
            assertThrows(IllegalStateException.class,()->controller.list(director));
            assertEquals(2,tx.execute(status->controller.list(director)).size());
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.detail(outside,director)));
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.register(foreign,new SchoolPlatformController.ExternalLink("https://example.edu"),director)));
            assertEquals("pending_review",tx.execute(status->controller.register(peer,new SchoolPlatformController.ExternalLink("https://example.edu"),director)).get("verification_status"));
            tx.execute(status->controller.register(peer,new SchoolPlatformController.ExternalLink("https://updated.example.edu"),director));
            assertEquals("https://updated.example.edu",db.queryForObject("SELECT platform_url FROM school_external_platforms WHERE school_id=?",String.class,peer));
            tx.executeWithoutResult(status->{
                controller.list(director);
                assertEquals(1,runtime.update("""
                    INSERT INTO audit_logs(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address)
                    VALUES(?,?,?,'EXTERNAL_PLATFORM_REGISTERED','school_external_platforms',?,'{}'::jsonb,'127.0.0.1'::inet)
                    """,user,tenant,peer,peer));
            });
            authenticate(principal);
            assertEquals(true,tx.execute(status->controller.own(principal)).get("libraryProvisioned"));
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.detail(peer,principal)));
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.register(school,new SchoolPlatformController.ExternalLink("https://example.edu"),principal)));
            authenticate(admin);
            assertEquals(3,tx.execute(status->controller.list(admin)).size());
            assertThrows(TenantAccessException.class,()->tx.execute(status->controller.detail(foreign,admin)));
        } finally { SecurityContextHolder.clearContext(); }
        assertEquals(0,runtime.queryForObject("SELECT count(school_id)::int FROM school_platforms",Integer.class));
        db.execute("ALTER ROLE taiz_school_platform_runtime NOLOGIN");
        var routed=new SchoolPlatformController(db,audit);
        org.springframework.test.util.ReflectionTestUtils.setField(routed,"scopedRuntimeRoles",true);
        var routedTx=new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource()));
        try{
            authenticate(director);
            routedTx.executeWithoutResult(s->{
                assertEquals(2,routed.list(director).size());
                assertEquals("taiz_school_platform_runtime",db.queryForObject("SELECT current_user",String.class));
            });
            assertThrows(TenantAccessException.class,()->routedTx.execute(s->routed.detail(outside,director)));
            assertEquals("pending_review",routedTx.execute(s->routed.register(peer,new SchoolPlatformController.ExternalLink("https://routed.example.edu"),director)).get("verification_status"));
            assertEquals(postgres.getUsername(),db.queryForObject("SELECT current_user",String.class));
        }finally{SecurityContextHolder.clearContext();}
    }

    private static void authenticate(TaizUserPrincipal p) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
}
