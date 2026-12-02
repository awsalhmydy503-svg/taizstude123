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
    }
}
