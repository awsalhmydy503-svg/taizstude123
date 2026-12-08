package ye.gov.taiz.edu.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Read-only cutover preflight. Compares public directory identifiers and
 * verifies installed RLS objects. Never copies records, changes the primary
 * DataSource, logs identifiers, or treats directory parity as full data parity. */
@Component
@ConditionalOnProperty(name="taiz.supabase.runtime-preflight.enabled",havingValue="true")
public class SupabaseRuntimePreflight implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(SupabaseRuntimePreflight.class);
    private final DataSource primary;
    private final String password,caPath;
    public SupabaseRuntimePreflight(DataSource primary,
        @Value("${TAIZ_SUPABASE_PROBE_PASSWORD:}") String password,
        @Value("${TAIZ_SUPABASE_PROBE_CA_PATH:/etc/secrets/prod-ca-2021.crt}") String caPath){
        this.primary=primary;this.password=password;this.caPath=caPath;
    }
    record Fingerprint(long rows,String sha256){}
    static Fingerprint directory(Connection connection,String table) throws Exception {
        if(!table.equals("schools")&&!table.equals("districts"))throw new IllegalArgumentException("Directory table required");
        var digest=MessageDigest.getInstance("SHA-256");
        long count=0;
        try(var statement=connection.createStatement()){
            statement.setQueryTimeout(10);
            try(var rows=statement.executeQuery("SELECT id::text FROM "+table+" ORDER BY id::text")){
                while(rows.next()){
                    digest.update(rows.getString(1).getBytes(StandardCharsets.US_ASCII));
                    digest.update((byte)0);count++;
                }
            }
        }
        return new Fingerprint(count,HexFormat.of().formatHex(digest.digest()));
    }
    static final String ROLE_GATE="""
        SELECT
         (SELECT count(*) FROM pg_roles WHERE rolname IN
          ('taiz_school_platform_runtime','taiz_library_runtime','taiz_attendance_runtime')
          AND NOT(rolcanlogin OR rolbypassrls OR rolsuper OR rolcreaterole OR rolcreatedb))=3
         AND (SELECT count(*) FROM pg_policies WHERE schemaname='taiz_app'
          AND (policyname LIKE 'attendance_%' OR policyname LIKE 'library_%' OR policyname LIKE 'platform_%'))=55
         AND (SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname='taiz_app' AND c.relrowsecurity AND c.relname IN
          ('academic_years','teachers','live_sessions','school_platforms','school_studios',
           'school_libraries','school_external_platforms','school_library_books'))=8
        """;
    @Override public void run(ApplicationArguments args){
        if(password.isBlank()||caPath.isBlank()||!Files.isReadable(Path.of(caPath))){
            log.warn("TAIZ_RUNTIME_PREFLIGHT=MISSING_CONFIG");return;
        }
        try(var source=primary.getConnection();
            var destination=DriverManager.getConnection(SupabaseBackendTlsProbe.URL,
                SupabaseBackendTlsProbe.connectionProperties(password,caPath))){
            source.setReadOnly(true);destination.setReadOnly(true);
            source.setAutoCommit(false);destination.setAutoCommit(false);
            try{
                try(var a=source.createStatement();var b=destination.createStatement()){
                    a.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY");
                    b.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY");
                }
                boolean roles;
                try(var statement=destination.createStatement()){
                    statement.setQueryTimeout(10);
                    try(var result=statement.executeQuery(ROLE_GATE)){roles=result.next()&&result.getBoolean(1);}
                }
                boolean schoolParity=directory(source,"schools").equals(directory(destination,"schools"));
                boolean districtParity=directory(source,"districts").equals(directory(destination,"districts"));
                log.info("TAIZ_RUNTIME_PREFLIGHT roles={} school_ids={} district_ids={} full_data_parity=NOT_VERIFIED",
                    roles?"PASS":"FAIL",schoolParity?"MATCH":"DIFFER",districtParity?"MATCH":"DIFFER");
            }finally{source.rollback();destination.rollback();}
        }catch(Exception e){log.warn("TAIZ_RUNTIME_PREFLIGHT=FAILED");}
    }
}
