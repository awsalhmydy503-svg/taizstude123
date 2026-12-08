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
class AuthRuntimePolicyRehearsalTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
        .withDatabaseName("taiz_education_isolated_demo_db");

    @Test void runtimePoliciesSupportLookupMfaAndVerifiedIdentity() throws Exception {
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
        db.execute("CREATE ROLE taiz_auth_runtime NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("CREATE ROLE taiz_auth_rehearsal_login LOGIN INHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("GRANT taiz_auth_runtime TO taiz_auth_rehearsal_login");
        // Mirror the existing Supabase read-only probe group and its two login identities.
        db.execute("CREATE ROLE taiz_preflight NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("CREATE ROLE taiz_preflight_login LOGIN INHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("CREATE ROLE taiz_backend_probe_login LOGIN INHERIT NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("GRANT taiz_preflight TO taiz_preflight_login, taiz_backend_probe_login");
        db.execute("GRANT USAGE ON SCHEMA taiz_app TO taiz_preflight");
        db.execute("GRANT SELECT ON schools,districts,flyway_schema_history TO taiz_preflight");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
            new org.springframework.core.io.ClassPathResource("supabase/auth-runtime-policy.sql")).execute(source);
        for (String probe : java.util.List.of("taiz_preflight_login","taiz_backend_probe_login")) {
            tx.executeWithoutResult(status -> {
                db.execute("SET LOCAL ROLE "+probe);
                assertTrue(db.queryForObject("SELECT count(*)>0 FROM schools",Boolean.class));
                assertTrue(db.queryForObject("SELECT count(*)>0 FROM districts",Boolean.class));
                assertTrue(db.queryForObject("SELECT count(*)>=25 FROM flyway_schema_history WHERE success",Boolean.class));
                assertFalse(db.queryForObject("SELECT has_any_column_privilege(current_user,'taiz_app.users','SELECT')",Boolean.class));
                assertFalse(db.queryForObject("SELECT has_table_privilege(current_user,'taiz_app.schools','INSERT,UPDATE,DELETE,TRUNCATE')",Boolean.class));
            });
        }
        tx.executeWithoutResult(status -> {
            db.execute("SET LOCAL ROLE taiz_auth_rehearsal_login");
            assertEquals("taiz_auth_rehearsal_login",db.queryForObject("SELECT current_user",String.class));
            assertFalse(db.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','national_or_emp_id','SELECT')",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','account_status','UPDATE')",Boolean.class));
            assertFalse(db.queryForObject("SELECT has_table_privilege(current_user,'taiz_app.users','DELETE')",Boolean.class));
            assertEquals(0,db.queryForObject("SELECT count(id)::int FROM users",Integer.class));
            db.queryForObject("SELECT set_config('app.login_lookup_username',?,true)",String.class,"demo.taiz");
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

            setVerifiedScope(db,user,tenant,school);
            var principal=new TaizUserPrincipal(user,"demo.taiz",(String)row.get("full_name_ar"),
                "lecturer",tenant,district,school);
            var provider=new JwtTokenProvider(Base64.getEncoder().encodeToString(jwtBytes),3600000);
            var parsed=provider.parseToken(provider.generateToken(principal));
            assertEquals(user,parsed.userId());
            assertEquals(tenant,parsed.tenantId());
            assertEquals(school,parsed.schoolId());
            var activeRoles=new ActiveRoleService(db,new DemoAccountPolicy(false));
            org.springframework.test.util.ReflectionTestUtils.setField(activeRoles,"authTransactionScope",true);
            db.queryForObject("SELECT set_config('app.current_user_id','',true),set_config('app.current_tenant_id','',true)",(rs,n)->Boolean.TRUE);
            assertEquals(0,db.queryForObject("SELECT count(id)::int FROM users",Integer.class));
            assertTrue(activeRoles.isActive(parsed));
            assertEquals(0,db.queryForObject("SELECT count(id)::int FROM users",Integer.class),"JWT validation must not leave user scope installed");
            setVerifiedScope(db,user,tenant,school);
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
        // Exercise the real HTTP authentication filter on a separate physical
        // connection logged in as the non-owner runtime, not SET ROLE as owner.
        byte[] runtimeSecret = new byte[32];
        random.nextBytes(runtimeSecret);
        String runtimePassword = java.util.HexFormat.of().formatHex(runtimeSecret);
        db.execute("ALTER ROLE taiz_auth_rehearsal_login PASSWORD '" + runtimePassword + "'");
        var poolConfig = new com.zaxxer.hikari.HikariConfig();
        poolConfig.setJdbcUrl(url);
        poolConfig.setUsername("taiz_auth_rehearsal_login");
        poolConfig.setPassword(runtimePassword);
        poolConfig.setMaximumPoolSize(1);
        poolConfig.setMinimumIdle(0);
        try (var pool = new com.zaxxer.hikari.HikariDataSource(poolConfig)) {
            try (var connection=pool.getConnection()) {
                assertTrue(ye.gov.taiz.edu.database.SupabaseAuthRuntimeTlsProbe.verifyReadOnly(connection));
                assertTrue(connection.getAutoCommit());
                assertFalse(connection.isReadOnly());
            }
            var runtime = new JdbcTemplate(pool);
            assertEquals("taiz_auth_rehearsal_login", runtime.queryForObject("SELECT session_user",String.class));
            assertEquals("taiz_auth_rehearsal_login", runtime.queryForObject("SELECT current_user",String.class));
            assertFalse(runtime.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",Boolean.class));
            var active = new ActiveRoleService(runtime,new DemoAccountPolicy(false));
            org.springframework.test.util.ReflectionTestUtils.setField(active,"authTransactionScope",true);
            var tokens = new JwtTokenProvider(Base64.getEncoder().encodeToString(jwtBytes),3600000);
            var filter = new ye.gov.taiz.edu.security.JwtAuthenticationFilter(tokens,active);
            var valid = new TaizUserPrincipal(user,"demo.taiz","Synthetic","lecturer",tenant,district,school);
            String token = tokens.generateToken(valid);
            var auth = authenticate(filter,token,runtime);
            assertNotNull(auth);
            assertEquals(valid,auth.getPrincipal());
            assertEquals(1,auth.getAuthorities().size());
            assertEquals("ROLE_LECTURER",auth.getAuthorities().iterator().next().getAuthority());
            assertNull(authenticate(filter,tokens.generateToken(new TaizUserPrincipal(user,"demo.taiz","Synthetic","lecturer",tenant,district,UUID.randomUUID())),runtime));
            assertNull(authenticate(filter,tokens.generateToken(new TaizUserPrincipal(user,"demo.taiz","Synthetic","lecturer",UUID.randomUUID(),district,school)),runtime));
            // Demo bootstrap intentionally assigns all ten roles. Revoke the
            // administrative assignment explicitly before testing denial.
            assertEquals(1,db.update("DELETE FROM user_roles WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='governorate_admin')",user));
            assertNull(authenticate(filter,tokens.generateToken(new TaizUserPrincipal(user,"demo.taiz","Synthetic","governorate_admin",tenant,district,school)),runtime));
            assertNotNull(authenticate(filter,token,runtime),"Revoking another role must not revoke the lecturer role");
            assertNull(authenticate(filter,"invalid-token",runtime));
            db.update("UPDATE users SET account_status='locked' WHERE id=?",user);
            assertNull(authenticate(filter,token,runtime),"A previously valid token must not survive account lock");
        }

        tx.executeWithoutResult(status -> {
            db.execute("SET LOCAL ROLE taiz_auth_rehearsal_login");
            setVerifiedScope(db,user,tenant,school);
            var activeRoles=new ActiveRoleService(db,new DemoAccountPolicy(false));
            org.springframework.test.util.ReflectionTestUtils.setField(activeRoles,"authTransactionScope",true);
            var principal=new TaizUserPrincipal(user,"demo.taiz","Synthetic","lecturer",tenant,district,school);
            assertFalse(activeRoles.isActive(principal),"Locked accounts must not retain authorization");
        });
    }

    private static org.springframework.security.core.Authentication authenticate(
            ye.gov.taiz.edu.security.JwtAuthenticationFilter filter,String token,JdbcTemplate runtime) throws Exception {
        var holder=org.springframework.security.core.context.SecurityContextHolder.getContextHolderStrategy();
        holder.clearContext();
        var req=new org.springframework.mock.web.MockHttpServletRequest("GET","/users/me");
        req.addHeader("Authorization","Bearer "+token);
        var result=new java.util.concurrent.atomic.AtomicReference<org.springframework.security.core.Authentication>();
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        try {
            filter.doFilter(req,new org.springframework.mock.web.MockHttpServletResponse(),(request,response)->{
                calls.incrementAndGet();
                result.set(holder.getContext().getAuthentication());
                assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM users",Integer.class),
                    "JWT filter must not leak its lookup context into the next database transaction");
            });
            assertEquals(1,calls.get());
            return result.get();
        } finally { holder.clearContext(); }
    }

    private static void setVerifiedScope(JdbcTemplate db,UUID user,UUID tenant,UUID school) {
        db.queryForObject("SELECT set_config('app.login_lookup_username','',true),set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),set_config('app.current_school_id',?,true)",(rs,n)->Boolean.TRUE,user.toString(),tenant.toString(),school.toString());
    }
}
