package ye.gov.taiz.edu.org;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class EmergencyResponseControllerTest {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");
    @Test void scopeAndLifecycleAreEnforcedAgainstActualDatabase(){
        var owner=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(owner).schemas("taiz_app").defaultSchema("taiz_app").load().migrate();
        String url=postgres.getJdbcUrl()+(postgres.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=taiz_app";
        var ds=new DriverManagerDataSource(url,postgres.getUsername(),postgres.getPassword());
        var db=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var audit=mock(AuditLogService.class);
        var c=new EmergencyResponseController(db,audit);
        UUID tenant=UUID.randomUUID(),foreignTenant=UUID.randomUUID(),district=UUID.randomUUID(),otherDistrict=UUID.randomUUID(),foreignDistrict=UUID.randomUUID(),school=UUID.randomUUID(),peer=UUID.randomUUID(),foreign=UUID.randomUUID(),user=UUID.randomUUID();
        for(UUID t:List.of(tenant,foreignTenant))
            db.update("INSERT INTO tenants(id,code,name_ar) VALUES(?,?,?)",t,"T-"+t.toString().substring(0,8),"Fixture");
        for(UUID d:List.of(district,otherDistrict,foreignDistrict))
            db.update("INSERT INTO districts(id,tenant_id,code,name_ar) VALUES(?,?,?,?)",d,d.equals(foreignDistrict)?foreignTenant:tenant,"D-"+d.toString().substring(0,8),"Fixture");
        for(UUID s:List.of(school,peer,foreign))
            db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES(?,?,?,?,?,'public','combined','active')",s,s.equals(foreign)?foreignTenant:tenant,s.equals(foreign)?foreignDistrict:s.equals(peer)?otherDistrict:district,"S-"+s,"Fixture");
        db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status) VALUES(?,?,?,?,?,'Fixture','!LOCKED-NO-CREDENTIAL!','active')",user,tenant,district,school,"fixture.emergency");
        var director=new TaizUserPrincipal(user,"fixture.emergency","Fixture","district_director",tenant,district,school);
        var admin=new TaizUserPrincipal(user,"fixture.emergency","Fixture","governorate_admin",tenant,null,null);
        var outside=new TaizUserPrincipal(user,"fixture.emergency","Fixture","district_director",tenant,otherDistrict,peer);
        var student=new TaizUserPrincipal(user,"fixture.emergency","Fixture","student",tenant,district,school);
        UUID id=UUID.randomUUID();
        assertThrows(TenantAccessException.class,()->tx.execute(s->c.list(student)));
        assertThrows(TenantAccessException.class,()->tx.execute(s->c.create(director,draft(UUID.randomUUID(),peer))));
        assertThrows(TenantAccessException.class,()->tx.execute(s->c.create(admin,draft(UUID.randomUUID(),foreign))));
        assertEquals("draft",tx.execute(s->c.create(director,draft(id,school))).get("state"));
        var duplicate=assertThrows(ResponseStatusException.class,()->tx.execute(s->c.create(admin,draft(UUID.randomUUID(),school))));
        assertEquals(HttpStatus.CONFLICT,duplicate.getStatusCode());
        assertEquals(1,((List<?>)tx.execute(s->c.list(director)).get("cases")).size());
        assertEquals(0,((List<?>)tx.execute(s->c.list(outside)).get("cases")).size());
        assertThrows(TenantAccessException.class,()->tx.execute(s->c.transition(id,outside,new EmergencyResponseController.Transition(1,"activate",null))));
        assertThrows(TenantAccessException.class,()->tx.execute(s->c.transition(id,director,new EmergencyResponseController.Transition(1,"activate",null))));
        assertEquals("active",tx.execute(s->c.transition(id,admin,new EmergencyResponseController.Transition(1,"activate",null))).get("state"));
        assertThrows(ResponseStatusException.class,()->tx.execute(s->c.transition(id,admin,new EmergencyResponseController.Transition(1,"resolve","done"))));
        assertThrows(IllegalArgumentException.class,()->tx.execute(s->c.transition(id,admin,new EmergencyResponseController.Transition(2,"resolve"," "))));
        assertEquals("resolved",tx.execute(s->c.transition(id,admin,new EmergencyResponseController.Transition(2,"resolve","Service restored"))).get("state"));
        assertEquals("Service restored",db.queryForObject("SELECT closure_note FROM emergency_response_cases WHERE id=?",String.class,id));
        assertTrue(Boolean.TRUE.equals(db.queryForObject("SELECT activated_at IS NOT NULL AND closed_at>=activated_at FROM emergency_response_cases WHERE id=?",Boolean.class,id)));
        UUID second=UUID.randomUUID();
        tx.execute(s->c.create(director,draft(second,school)));
        assertEquals("cancelled",tx.execute(s->c.transition(second,admin,new EmergencyResponseController.Transition(1,"cancel","Corrected report"))).get("state"));
        assertThrows(ResponseStatusException.class,()->tx.execute(s->c.transition(second,admin,new EmergencyResponseController.Transition(2,"activate",null))));
        assertEquals(2,db.queryForObject("SELECT count(*)::int FROM emergency_response_cases WHERE school_id=?",Integer.class,school));
        verify(audit,times(5)).log(eq(user),eq(tenant),eq(school),anyString(),eq("emergency_response_cases"),any(UUID.class),anyString(),isNull());
        assertTrue(Boolean.TRUE.equals(db.queryForObject("SELECT relrowsecurity FROM pg_class WHERE oid='taiz_app.emergency_response_cases'::regclass",Boolean.class)));
    }
    private static EmergencyResponseController.Create draft(UUID id,UUID school){
        return new EmergencyResponseController.Create(id,school,"Connectivity outage","connectivity","high","asynchronous","Distribute approved offline learning materials.");
    }
}
