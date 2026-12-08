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
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.security.TotpService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

// Uses a disposable PostgreSQL database only. No production credentials or endpoints.
@Testcontainers
class SupabasePrivateSchemaAuthIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
        .withDatabaseName("taiz_education_isolated_demo_db");

    @Test void privateSchemaSupportsSyntheticPasswordMfaJwtAndAudit() throws Exception {
        var owner = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure().dataSource(owner).schemas("taiz_app").defaultSchema("taiz_app").load().migrate();
        String url = postgres.getJdbcUrl() + (postgres.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=taiz_app";
        var source = new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
        var db = new JdbcTemplate(source);
        assertEquals("taiz_app", db.queryForObject("SELECT current_schema()", String.class));
        var encoder = new BCryptPasswordEncoder();
        var random = new SecureRandom();
        byte[] secret = new byte[20], key = new byte[32], passwordBytes = new byte[32], jwtBytes = new byte[48];
        random.nextBytes(secret); random.nextBytes(key); random.nextBytes(passwordBytes); random.nextBytes(jwtBytes);
        String password = Base64.getEncoder().encodeToString(passwordBytes);
        String mfaKey = Base64.getEncoder().encodeToString(key);
        var bootstrap = new DemoAccountBootstrap(db, encoder, password,
            Base64.getEncoder().encodeToString(secret), mfaKey, true);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status -> {
            try { bootstrap.run(null); } catch (Exception e) { throw new IllegalStateException(e); }
        });

        // The database owner provisions synthetic fixtures, but MUST NOT run the auth flow.
        var ids=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='demo.taiz'");
        UUID user=(UUID)ids.get("id"), tenant=(UUID)ids.get("tenant_id"),
            district=(UUID)ids.get("district_id"), school=(UUID)ids.get("school_id");
        UUID lecturer=db.queryForObject("SELECT id FROM roles WHERE code='lecturer'",UUID.class);
        db.execute("CREATE ROLE taiz_rehearsal_app NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("GRANT USAGE ON SCHEMA taiz_app TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (id,username,full_name_ar,password_hash,mfa_enabled,account_status,tenant_id,district_id,school_id,mfa_secret_encrypted,mfa_last_step), UPDATE (mfa_last_step) ON users TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (user_id,role_id,valid_from,valid_until,scope_type,scope_id) ON user_roles TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (id,code,hierarchy_level) ON roles TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (id,is_active) ON tenants TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (id,tenant_id,is_active) ON districts TO taiz_rehearsal_app");
        db.execute("GRANT SELECT (id,tenant_id,district_id,status) ON schools TO taiz_rehearsal_app");
        db.execute("GRANT INSERT (actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address) ON audit_logs TO taiz_rehearsal_app");
        db.execute("GRANT USAGE ON SEQUENCE audit_logs_id_seq TO taiz_rehearsal_app");
        // These fixture-specific policies are confined to the disposable database.
        // They are not production policies and must never be applied to real accounts.
        for(String table:java.util.List.of("users","user_roles","roles","tenants","districts","schools","audit_logs"))
            db.execute("ALTER TABLE "+table+" ENABLE ROW LEVEL SECURITY");
        db.execute("CREATE POLICY rehearsal_user_select ON users FOR SELECT TO taiz_rehearsal_app USING (id='"+user+"')");
        db.execute("CREATE POLICY rehearsal_user_mfa ON users FOR UPDATE TO taiz_rehearsal_app USING (id='"+user+"') WITH CHECK (id='"+user+"')");
        db.execute("CREATE POLICY rehearsal_user_roles ON user_roles FOR SELECT TO taiz_rehearsal_app USING (user_id='"+user+"' AND role_id='"+lecturer+"')");
        db.execute("CREATE POLICY rehearsal_role ON roles FOR SELECT TO taiz_rehearsal_app USING (id='"+lecturer+"')");
        db.execute("CREATE POLICY rehearsal_tenant ON tenants FOR SELECT TO taiz_rehearsal_app USING (id='"+tenant+"')");
        db.execute("CREATE POLICY rehearsal_district ON districts FOR SELECT TO taiz_rehearsal_app USING (id='"+district+"')");
        db.execute("CREATE POLICY rehearsal_school ON schools FOR SELECT TO taiz_rehearsal_app USING (id='"+school+"')");
        db.execute("CREATE POLICY rehearsal_audit ON audit_logs FOR INSERT TO taiz_rehearsal_app WITH CHECK (actor_user_id='"+user+"' AND tenant_id='"+tenant+"' AND school_id='"+school+"' AND action_code='USER_LOGIN_SUCCESS')");
        tx.executeWithoutResult(status -> {
            db.execute("SET LOCAL ROLE taiz_rehearsal_app");
            assertEquals("taiz_rehearsal_app",db.queryForObject("SELECT current_user",String.class));
            assertFalse(db.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','national_or_emp_id','SELECT')",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','account_status','UPDATE')",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_table_privilege(current_user,'taiz_app.users','DELETE')",Boolean.class));
            assertEquals(0,db.queryForObject("SELECT count(id)::int FROM users WHERE username='demo.dependent'",Integer.class));
            var row = db.queryForMap("""
                SELECT u.id,u.username,u.full_name_ar,u.password_hash,u.mfa_enabled,
                       u.account_status,u.tenant_id,u.district_id,u.school_id,r.code,u.mfa_secret_encrypted
                FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
                JOIN tenants ten ON ten.id=u.tenant_id AND ten.is_active
                WHERE u.username=? AND r.code=? AND
                """ + ActiveRoleService.VALID_SCOPE, "demo.taiz", "lecturer");
            assertEquals(user,row.get("id"));
            assertEquals(tenant,row.get("tenant_id"));
            assertEquals("active",row.get("account_status"));
            assertEquals(true,row.get("mfa_enabled"));
            assertTrue(encoder.matches(password,(String)row.get("password_hash")));
            assertFalse(encoder.matches("incorrect",(String)row.get("password_hash")));
            var totp=new TotpService(db,mfaKey);
            String code=assertDoesNotThrow(()->TotpService.code(secret,Instant.now().getEpochSecond()/30));
            String encrypted=(String)row.get("mfa_secret_encrypted");
            assertFalse(totp.verifyAndConsume(user,encrypted,"invalid"));
            assertTrue(totp.verifyAndConsume(user,encrypted,code));
            assertFalse(totp.verifyAndConsume(user,encrypted,code),"MFA replay must be rejected");

            var principal=new TaizUserPrincipal(user,"demo.taiz",(String)row.get("full_name_ar"),
                "lecturer",tenant,district,school);
            var provider=new JwtTokenProvider(Base64.getEncoder().encodeToString(jwtBytes),3600000);
            var parsed=provider.parseToken(provider.generateToken(principal));
            assertEquals(user,parsed.userId());
            assertEquals(tenant,parsed.tenantId());
            assertEquals(school,parsed.schoolId());
            var activeRoles=new ActiveRoleService(db,new DemoAccountPolicy(false));
            assertTrue(activeRoles.isActive(parsed));
            assertFalse(activeRoles.isActive(new TaizUserPrincipal(user,"demo.taiz","Synthetic",
                "lecturer",tenant,district,UUID.randomUUID())),"Wrong school must be denied");

            assertEquals(1,db.update("""
                INSERT INTO audit_logs(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address)
                VALUES(?,?,?,'USER_LOGIN_SUCCESS','users',?,CAST(? AS jsonb),CAST(? AS inet))
                """,user,tenant,school,user,"{\"role\":\"lecturer\"}","127.0.0.1"));
        });
        assertEquals(1,db.queryForObject("""
            SELECT count(*)::int FROM audit_logs WHERE actor_user_id=? AND action_code='USER_LOGIN_SUCCESS'
            """,Integer.class,user));
        db.update("UPDATE users SET account_status='locked' WHERE id=?",user);
        tx.executeWithoutResult(status -> {
            db.execute("SET LOCAL ROLE taiz_rehearsal_app");
            var activeRoles=new ActiveRoleService(db,new DemoAccountPolicy(false));
            var principal=new TaizUserPrincipal(user,"demo.taiz","Synthetic","lecturer",tenant,district,school);
            assertFalse(activeRoles.isActive(principal),"Locked accounts must not retain authorization");
        });
    }
}
