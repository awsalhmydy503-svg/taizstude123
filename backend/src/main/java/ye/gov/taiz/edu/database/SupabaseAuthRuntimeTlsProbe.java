package ye.gov.taiz.edu.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** A separate, optional auth-runtime connectivity gate. Never routes user traffic
 * or changes the primary DataSource. No credential or personal record is logged. */
@Component
@ConditionalOnProperty(name="taiz.supabase.auth-probe.enabled",havingValue="true")
public class SupabaseAuthRuntimeTlsProbe implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(SupabaseAuthRuntimeTlsProbe.class);
    private final String password, caPath;
    public SupabaseAuthRuntimeTlsProbe(
        @Value("${TAIZ_SUPABASE_AUTH_PROBE_PASSWORD:}") String password,
        @Value("${TAIZ_SUPABASE_PROBE_CA_PATH:/etc/secrets/prod-ca-2021.crt}") String caPath) {
        this.password=password;
        this.caPath=caPath;
    }

    static final String GATE="""
        WITH perms AS (
          SELECT count(*) FILTER (WHERE has_any_column_privilege(current_user,c.oid,'SELECT')) AS readable,
                 count(*) FILTER (WHERE has_table_privilege(current_user,c.oid,'INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER')
                    OR has_any_column_privilege(current_user,c.oid,'INSERT,UPDATE')) AS writable
          FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname='taiz_app' AND c.relkind IN ('r','p')
        )
        SELECT current_user='taiz_auth_rehearsal_login'
          AND session_user=current_user
          AND current_schema()='taiz_app'
          AND current_setting('transaction_read_only')='on'
          AND current_setting('default_transaction_read_only')='off'
          AND NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=current_user
                AND (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole))
          AND NOT has_schema_privilege(current_user,'taiz_app','CREATE')
          AND perms.readable=6 AND perms.writable=2
          AND has_column_privilege(current_user,'taiz_app.users','password_hash','SELECT')
          AND has_column_privilege(current_user,'taiz_app.users','mfa_last_step','UPDATE')
          AND has_column_privilege(current_user,'taiz_app.audit_logs','actor_user_id','INSERT')
          AND has_sequence_privilege(current_user,'taiz_app.audit_logs_id_seq','USAGE')
          AND NOT has_column_privilege(current_user,'taiz_app.users','national_or_emp_id','SELECT')
          AND NOT has_column_privilege(current_user,'taiz_app.users','account_status','UPDATE')
          AND NOT has_table_privilege(current_user,'taiz_app.users','DELETE')
          AND NOT has_any_column_privilege(current_user,'taiz_app.students','SELECT')
          AND (SELECT count(id) FROM taiz_app.users)=0
          AND (SELECT count(id) FROM taiz_app.schools)=0
        FROM perms
        """;

    /** Caller supplies a fresh connection. Opens only a rolled-back read-only transaction. */
    public static boolean verifyReadOnly(Connection connection) throws SQLException {
        if(!connection.getAutoCommit()) throw new SQLException("Fresh connection required");
        connection.setReadOnly(true);
        connection.setAutoCommit(false);
        try(var statement=connection.createStatement()) {
            statement.setQueryTimeout(10);
            statement.execute("SET TRANSACTION READ ONLY");
            try(var result=statement.executeQuery(GATE)) {
                return result.next() && result.getBoolean(1) && !result.wasNull();
            }
        } finally {
            connection.rollback();
            connection.setAutoCommit(true);
            connection.setReadOnly(false);
        }
    }

    @Override public void run(ApplicationArguments args) {
        try {
            if(password.isBlank() || caPath.isBlank() || !Files.isReadable(Path.of(caPath))) {
                log.warn("TAIZ_SUPABASE_AUTH_PROBE=MISSING_CONFIG"); return;
            }
            var properties=SupabaseBackendTlsProbe.connectionProperties(password,caPath);
            properties.setProperty("user","taiz_auth_rehearsal_login.qrqmvchtfxetqxafwrin");
            properties.setProperty("ApplicationName","taiz-auth-runtime-probe");
            try(var connection=DriverManager.getConnection(SupabaseBackendTlsProbe.URL,properties)) {
                if(verifyReadOnly(connection)) log.info("TAIZ_SUPABASE_AUTH_PROBE=PASS");
                else log.warn("TAIZ_SUPABASE_AUTH_PROBE=PERMISSION_GATE_FAILED");
            }
        } catch(SQLException ex) {
            log.warn("TAIZ_SUPABASE_AUTH_PROBE=SQL_FAILED");
        } catch(RuntimeException ex) {
            log.warn("TAIZ_SUPABASE_AUTH_PROBE=CONFIG_FAILED");
        }
    }
}
