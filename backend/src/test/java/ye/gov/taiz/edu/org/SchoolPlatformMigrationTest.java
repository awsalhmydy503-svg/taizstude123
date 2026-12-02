package ye.gov.taiz.edu.org;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class SchoolPlatformMigrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void upgradeFromV8BackfillsAndProvisionsNewSchoolsAtomically() {
        var source = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var db = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target(MigrationVersion.fromVersion("8")).load().migrate();
        int existing = db.queryForObject("SELECT COUNT(*) FROM schools", Integer.class);
        assertTrue(existing > 0, "V8 must contain seed schools");

        Flyway.configure().dataSource(source).load().migrate();
        assertEquals(existing, db.queryForObject("SELECT COUNT(*) FROM school_platforms",Integer.class));
        assertEquals(existing, db.queryForObject("SELECT COUNT(*) FROM school_libraries",Integer.class));
        assertEquals(0, db.queryForObject("""
            SELECT COUNT(*) FROM schools s WHERE
            (SELECT COUNT(*) FROM school_studios st WHERE st.school_id=s.id AND st.enabled)
                <> CASE s.education_stage WHEN 'combined' THEN 3 WHEN 'basic' THEN 2 ELSE 1 END
            """,Integer.class));

        UUID school=UUID.randomUUID();
        db.update("""
            INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
            SELECT ?,tenant_id,id,?,'مدرسة اختبار','public','combined','active'
            FROM districts ORDER BY code LIMIT 1
            """,school,"TEST-"+school);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_platforms WHERE school_id=?",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_libraries WHERE school_id=?",Integer.class,school));
        assertEquals(3,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,school));

        db.update("UPDATE schools SET education_stage='secondary' WHERE id=?",school);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,school));
        assertEquals("secondary",db.queryForObject("SELECT stage FROM school_studios WHERE school_id=? AND enabled",String.class,school));

        UUID rolledBack = UUID.randomUUID();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status -> {
            db.update("""
                INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
                SELECT ?,tenant_id,id,?,'مدرسة اختبار التراجع','public','basic','pending'
                FROM districts ORDER BY code LIMIT 1
                """,rolledBack,"TEST-"+rolledBack);
            assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,rolledBack));
            status.setRollbackOnly();
        });
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_platforms WHERE school_id=?",Integer.class,rolledBack));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_libraries WHERE school_id=?",Integer.class,rolledBack));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=?",Integer.class,rolledBack));

        // Exercise V10 using seeded active users bound to their actual schools.
        var principals=db.queryForList("""
            SELECT u.id,u.tenant_id,u.school_id,u.district_id FROM users u
            JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
            JOIN schools s ON s.id=u.school_id
            WHERE r.code='school_principal' AND u.account_status='active' AND s.status='active'
            ORDER BY u.id
            """);
        assertFalse(principals.isEmpty());
        var a=principals.getFirst();
        var principal=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)a.get("id"),"test","اختبار","school_principal",(UUID)a.get("tenant_id"),(UUID)a.get("district_id"),(UUID)a.get("school_id"));
        var ctl=new ye.gov.taiz.edu.library.SchoolLibraryController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        String grade=db.queryForObject("SELECT CASE education_stage WHEN 'secondary' THEN 'G10' ELSE 'G01' END FROM schools WHERE id=?",String.class,principal.schoolId());
        byte[] bytes="%PDF-1.4 test fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var file=new org.springframework.mock.web.MockMultipartFile("file","fixture.pdf","application/pdf",bytes);
        UUID id=tx.execute(status -> {
            try{return (UUID)ctl.upload(principal,"كتاب تجريبي","رياضيات",grade,1,file).getBody().get("id");}
            catch(java.io.IOException e){throw new RuntimeException(e);}
        });
        assertTrue(ctl.list(principal).stream().anyMatch(b->id.equals(b.get("id"))));
        assertArrayEquals(bytes,ctl.download(principal,id).getBody());
        var other=new ye.gov.taiz.edu.security.TaizUserPrincipal(principal.userId(),"test","اختبار","school_principal",principal.tenantId(),principal.districtId(),school);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->ctl.download(other,id));
        tx.executeWithoutResult(status->ctl.remove(principal,id));
        assertFalse(ctl.list(principal).stream().anyMatch(b->id.equals(b.get("id"))));

        var governor=db.queryForMap("SELECT id,tenant_id FROM users WHERE username='admin.taiz'");
        var admin=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)governor.get("id"),"admin","اختبار","governorate_admin",(UUID)governor.get("tenant_id"),null,null);
        var center=new ControlCenterController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var all=(java.util.List<?>)center.overview(admin).get("schools");
        assertEquals(existing+1,all.size());
        UUID districtId=db.queryForObject("SELECT district_id FROM schools WHERE id=?",UUID.class,school);
        var director=new ye.gov.taiz.edu.security.TaizUserPrincipal(UUID.randomUUID(),"dir","اختبار","district_director",admin.tenantId(),districtId,null);
        var scoped=(java.util.List<java.util.Map<String,Object>>)center.overview(director).get("schools");
        assertFalse(scoped.isEmpty());
        assertTrue(scoped.stream().allMatch(row->districtId.equals(row.get("district_id"))));
        var outside=new ye.gov.taiz.edu.security.TaizUserPrincipal(UUID.randomUUID(),"other","اختبار","governorate_admin",UUID.randomUUID(),null,null);
        assertTrue(((java.util.List<?>)center.overview(outside).get("schools")).isEmpty());
        db.update("UPDATE schools SET status='pending' WHERE id=?",school);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->center.approve(school,director));
        assertThrows(IllegalArgumentException.class,()->center.approve(school,outside));
        tx.executeWithoutResult(status->center.approve(school,admin));
        assertEquals("active",db.queryForObject("SELECT status FROM schools WHERE id=?",String.class,school));
        assertThrows(IllegalArgumentException.class,()->center.approve(school,admin));

    }
}
