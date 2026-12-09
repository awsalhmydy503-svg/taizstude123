package ye.gov.taiz.edu.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Rehearse the actual production login over TLS without changing the primary
 * DataSource or making any data writes. All comparisons stay in memory; logs
 * report only aggregate results, never record content, identifiers or hashes.
 */
@Component
@ConditionalOnProperty(name="taiz.supabase.application-probe.enabled",havingValue="true")
public class SupabaseApplicationRuntimeProbe implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(SupabaseApplicationRuntimeProbe.class);
    static final String LOGIN="taiz_application_runtime_login";
    private final DataSource primary;
    private final String password,caPath;

    public SupabaseApplicationRuntimeProbe(DataSource primary,
        @Value("${TAIZ_SUPABASE_CUTOVER_PASSWORD:}") String password,
        @Value("${TAIZ_SUPABASE_PROBE_CA_PATH:/etc/secrets/prod-ca-2021.crt}") String caPath){
        this.primary=primary;this.password=password;this.caPath=caPath;
    }

    record Snapshot(Map<String,String> columns, Map<String,String> records,
                    Map<String,String> sequences,String migrations,long rows){}

    static String ident(String value) {
        if(value==null||!value.matches("[a-z_][a-z_0-9]*"))
            throw new IllegalArgumentException("Unexpected database identifier");
        return "\"" + value + "\"";
    }
    static void beginReadOnly(Connection c) throws SQLException{
        c.setReadOnly(true);c.setAutoCommit(false);
        try(var s=c.createStatement()){
            s.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY");
            s.execute("SET LOCAL TIME ZONE 'UTC'");
            s.execute("SET LOCAL bytea_output='hex'");
            s.execute("SET LOCAL statement_timeout='30s'");
        }
    }
    private static String fingerprint(Connection c,String query) throws Exception{
        var digest=MessageDigest.getInstance("SHA-256");
        long rows=0;
        try(var s=c.createStatement()){
            s.setFetchSize(512);s.setQueryTimeout(35);
            try(var r=s.executeQuery(query)){
                while(r.next()){
                    digest.update(r.getString(1).getBytes(StandardCharsets.US_ASCII));
                    digest.update((byte)0);rows++;
                }
            }
        }
        return rows+":"+HexFormat.of().formatHex(digest.digest());
    }
    static Snapshot snapshot(Connection c,String schema) throws Exception{
        if(!schema.equals("public")&&!schema.equals("taiz_app"))
            throw new IllegalArgumentException("Unexpected application schema");
        var columns=new TreeMap<String,String>();
        var records=new TreeMap<String,String>();
        var sequences=new TreeMap<String,String>();
        try(var p=c.prepareStatement("""
            SELECT table_name,string_agg(column_name||':'||udt_name,',' ORDER BY column_name)
            FROM information_schema.columns WHERE table_schema=?
            AND table_name IN(SELECT table_name FROM information_schema.tables WHERE table_schema=? AND table_type='BASE TABLE')
            GROUP BY table_name ORDER BY table_name
            """)){
            p.setString(1,schema);p.setString(2,schema);
            try(var r=p.executeQuery()){while(r.next())columns.put(r.getString(1),r.getString(2));}
        }
        String version;
        try(var s=c.createStatement();var r=s.executeQuery("SELECT version FROM "+ident(schema)+".flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1")){
            if(!r.next())throw new IllegalStateException("Missing migration version");
            version=r.getString(1);
        }
        int expected=switch(version){case "25"->64;case "26"->65;default->throw new IllegalStateException("Unsupported migration version");};
        if(columns.size()!=expected||!columns.containsKey("flyway_schema_history")||columns.containsKey("emergency_response_cases")!=version.equals("26"))
            throw new IllegalStateException("Unexpected table catalog");
        long rows=0;
        for(String table:columns.keySet()){
            if(table.equals("flyway_schema_history"))continue;
            String source=ident(schema)+"."+ident(table);
            String fp=fingerprint(c,"SELECT encode(sha256(convert_to(to_jsonb(t)::text,'UTF8')),'hex') AS h FROM "+source+" t ORDER BY h");
            records.put(table,fp);
            rows+=Long.parseLong(fp.substring(0,fp.indexOf(':')));
        }
        try(var p=c.prepareStatement("SELECT sequencename FROM pg_sequences WHERE schemaname=? ORDER BY sequencename")){
            p.setString(1,schema);
            try(var r=p.executeQuery()){while(r.next())sequences.put(r.getString(1),"");}
        }
        for(String seq:sequences.keySet()){
            try(var s=c.createStatement();var r=s.executeQuery("SELECT last_value,is_called FROM "+ident(schema)+"."+ident(seq))){
                if(!r.next())throw new IllegalStateException("Sequence unavailable");
                sequences.put(seq,r.getLong(1)+":"+r.getBoolean(2));
            }
        }
        String migrations=fingerprint(c,"SELECT encode(sha256(convert_to(to_jsonb(t)::text,'UTF8')),'hex') FROM (SELECT version,script,checksum,success FROM "+ident(schema)+".flyway_schema_history ORDER BY installed_rank)t");
        return new Snapshot(columns,records,sequences,migrations,rows);
    }
    static boolean scalar(Connection c,String sql) throws SQLException{
        try(var s=c.createStatement();var r=s.executeQuery(sql)){return r.next()&&r.getBoolean(1)&&!r.wasNull();}
    }
    static boolean verifyRuntimeRoles(Connection c) throws SQLException{
        if(!scalar(c,"""
            SELECT current_user='taiz_application_runtime_login' AND session_user=current_user
              AND current_schema()='taiz_app'
              AND NOT has_schema_privilege(current_user,'taiz_app','CREATE')
              AND NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname=current_user
                 AND (rolsuper OR rolbypassrls OR rolcreatedb OR rolcreaterole))
              AND (SELECT count(*) FROM pg_auth_members m JOIN pg_roles r ON r.oid=m.roleid
                 JOIN pg_roles u ON u.oid=m.member WHERE u.rolname=current_user
                 AND r.rolname IN ('taiz_school_platform_runtime','taiz_library_runtime','taiz_attendance_runtime')
                 AND m.set_option AND NOT m.inherit_option)=3
              AND has_column_privilege(current_user,'taiz_app.audit_logs','actor_user_id','INSERT')
            """))return false;
        String[][] gates={
            {"taiz_school_platform_runtime","school_platforms","school_id","users"},
            {"taiz_library_runtime","school_library_books","id","attendance_records"},
            {"taiz_attendance_runtime","attendance_records","id","school_library_books"}
        };
        try(var s=c.createStatement()){
            s.execute("SELECT set_config('app.current_user_id','',true),set_config('app.current_tenant_id','',true),set_config('app.current_school_id','',true),set_config('app.current_role','',true),set_config('app.current_district_id','',true)");
            for(String[] g:gates){
                s.execute("SET LOCAL ROLE "+ident(g[0]));
                try{
                    if(!scalar(c,"SELECT current_user='"+g[0]+"' AND NOT has_any_column_privilege(current_user,'taiz_app."+g[3]+"','SELECT') AND (SELECT count("+ident(g[2])+") FROM taiz_app."+ident(g[1])+")=0"))
                        return false;
                }finally{s.execute("SET LOCAL ROLE NONE");}
            }
        }
        return scalar(c,"SELECT current_user=session_user");
    }
    @Override public void run(ApplicationArguments args){
        if(password.isBlank()||caPath.isBlank()||!Files.isReadable(Path.of(caPath))){
            log.warn("TAIZ_APPLICATION_RUNTIME_PROBE=MISSING_CONFIG");return;
        }
        try(var source=primary.getConnection()){
            var p=SupabaseBackendTlsProbe.connectionProperties(password,caPath);
            p.setProperty("user",LOGIN+".qrqmvchtfxetqxafwrin");
            p.setProperty("ApplicationName","taiz-production-cutover-rehearsal");
            try(var target=DriverManager.getConnection(SupabaseBackendTlsProbe.URL,p)){
                beginReadOnly(source);beginReadOnly(target);
                try{
                    var old=snapshot(source,"public");
                    var next=snapshot(target,"taiz_app");
                    boolean roles=verifyRuntimeRoles(target);
                    boolean matches=old.equals(next);
                    if(next.records().containsKey("emergency_response_cases")){
                        roles=roles&&scalar(target,"SELECT has_table_privilege(current_user,'taiz_app.emergency_response_cases','SELECT') AND has_table_privilege(current_user,'taiz_app.emergency_response_cases','INSERT') AND has_table_privilege(current_user,'taiz_app.emergency_response_cases','UPDATE') AND NOT has_table_privilege(current_user,'taiz_app.emergency_response_cases','DELETE') AND NOT has_table_privilege(current_user,'taiz_app.emergency_response_cases','TRUNCATE')");
                    }
                    log.info("TAIZ_APPLICATION_RUNTIME_PROBE roles={} full_data_parity={} tables={} source_rows={} target_rows={}",
                        roles?"PASS":"FAIL",matches?"MATCH":"DIFFER",old.records.size(),old.rows,next.rows);
                }finally{source.rollback();target.rollback();}
            }
        }catch(Exception e){log.warn("TAIZ_APPLICATION_RUNTIME_PROBE=FAILED type={}",e.getClass().getSimpleName());}
    }
}
