package ye.gov.taiz.edu.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Optional, one-shot secondary database probe. Never changes the primary DataSource,
 * creates a session in the application, or reads actual user records.
 */
@Component
@ConditionalOnProperty(name="taiz.supabase.probe.enabled",havingValue="true")
public class SupabaseBackendTlsProbe implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(SupabaseBackendTlsProbe.class);
    static final String URL="jdbc:postgresql://aws-1-eu-central-1.pooler.supabase.com:5432/postgres";
    static final String USER="taiz_backend_probe_login.qrqmvchtfxetqxafwrin";
    private final String password;
    private final String caPath;
    public SupabaseBackendTlsProbe(
        @Value("${TAIZ_SUPABASE_PROBE_PASSWORD:}") String password,
        @Value("${TAIZ_SUPABASE_PROBE_CA_PATH:/etc/secrets/prod-ca-2021.crt}") String caPath) {
        this.password=password;
        this.caPath=caPath;
    }

    static Properties connectionProperties(String password,String caPath) {
        var p=new Properties();
        p.setProperty("user",USER);
        p.setProperty("password",password);
        p.setProperty("sslmode","verify-full");
        p.setProperty("sslrootcert",caPath);
        p.setProperty("currentSchema","taiz_app");
        p.setProperty("connectTimeout","10");
        p.setProperty("socketTimeout","10");
        p.setProperty("ApplicationName","taiz-backend-readonly-probe");
        return p;
    }

    static final String GATE="""
        WITH perms AS (
          SELECT count(*) FILTER (WHERE has_any_column_privilege(current_user,c.oid,'SELECT')) AS readable,
                 count(*) FILTER (WHERE has_table_privilege(current_user,c.oid,'INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER')
                    OR has_any_column_privilege(current_user,c.oid,'INSERT,UPDATE')) AS writable
          FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname='taiz_app' AND c.relkind IN ('r','p')
        )
        SELECT current_user='taiz_backend_probe_login'
          AND session_user='taiz_backend_probe_login'
          AND current_setting('transaction_read_only')='on'
          AND current_setting('default_transaction_read_only')='on'
          AND NOT has_schema_privilege(current_user,'taiz_app','CREATE')
          AND NOT has_any_column_privilege(current_user,'taiz_app.users','SELECT')
          AND NOT has_any_column_privilege(current_user,'taiz_app.students','SELECT')
          AND perms.readable=3 AND perms.writable=0
          AND (SELECT count(*) FROM taiz_app.schools)>0
          AND (SELECT count(*) FROM taiz_app.districts)>0
          AND (SELECT count(*) FROM taiz_app.flyway_schema_history WHERE success)>=25
        FROM perms
        """;

    @Override public void run(ApplicationArguments args) {
        try {
            if(password.isBlank() || caPath.isBlank() || !Files.isReadable(Path.of(caPath))) {
                log.warn("TAIZ_SUPABASE_PROBE=MISSING_CONFIG");
                return;
            }
            try(var connection=DriverManager.getConnection(URL,connectionProperties(password,caPath))) {
                connection.setReadOnly(true);
                connection.setAutoCommit(false);
                try(var statement=connection.createStatement()) {
                    statement.setQueryTimeout(10);
                    statement.execute("SET TRANSACTION READ ONLY");
                    try(var result=statement.executeQuery(GATE)) {
                        boolean passed=result.next() && result.getBoolean(1) && !result.wasNull();
                        if(passed) log.info("TAIZ_SUPABASE_PROBE=PASS");
                        else log.warn("TAIZ_SUPABASE_PROBE=PERMISSION_GATE_FAILED");
                    }
                } finally { connection.rollback(); }
            }
        } catch(SQLException ex) {
            // Do not log the URL, exception message, credentials, certificate or query data.
            log.warn("TAIZ_SUPABASE_PROBE=SQL_FAILED");
        } catch(RuntimeException ex) {
            log.warn("TAIZ_SUPABASE_PROBE=CONFIG_FAILED");
        }
    }
}
