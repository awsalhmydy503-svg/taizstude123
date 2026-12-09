package ye.gov.taiz.edu.database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers
class SupabaseApplicationRuntimeProbeTest {
 @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:17-alpine");
 @Test void verifiesActualLoginAndFullSnapshotWithoutOwnerPrivileges() throws Exception {
   var ds=new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
   Flyway.configure().dataSource(ds).schemas("taiz_app").defaultSchema("taiz_app").target("25").load().migrate();
   var db=new JdbcTemplate(ds);
   for(String role:new String[]{"taiz_school_platform_runtime","taiz_library_runtime","taiz_attendance_runtime"})
      db.execute("CREATE ROLE "+role+" NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS");
   for(String script:new String[]{"school-platform-runtime-policy.sql","library-runtime-policy.sql","attendance-runtime-policy.sql"})
      new ResourceDatabasePopulator(new ClassPathResource("supabase/"+script)).execute(ds);
   Path migration=Path.of("../database/supabase/stage-production-core-runtime.sql");
   if(!Files.exists(migration))migration=Path.of("database/supabase/stage-production-core-runtime.sql");
   new ResourceDatabasePopulator(new FileSystemResource(migration)).execute(ds);
   String password=UUID.randomUUID().toString()+UUID.randomUUID();
   db.execute("ALTER ROLE taiz_application_runtime_login LOGIN PASSWORD '"+password+"'");
   String url=pg.getJdbcUrl()+(pg.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=taiz_app";
   try(var source=DriverManager.getConnection(url,pg.getUsername(),pg.getPassword());
       var target=DriverManager.getConnection(url,"taiz_application_runtime_login",password)){
       SupabaseApplicationRuntimeProbe.beginReadOnly(source);
       SupabaseApplicationRuntimeProbe.beginReadOnly(target);
       var old=SupabaseApplicationRuntimeProbe.snapshot(source,"taiz_app");
       var next=SupabaseApplicationRuntimeProbe.snapshot(target,"taiz_app");
       assertEquals(63,old.records().size());
       assertEquals(old,next);
       assertTrue(SupabaseApplicationRuntimeProbe.verifyRuntimeRoles(target));
       source.rollback();target.rollback();
   }
   Flyway.configure().dataSource(ds).schemas("taiz_app").defaultSchema("taiz_app").target("26").load().migrate();
   Path stage26=Path.of("../database/supabase/stage-emergency-v26-runtime.sql");
   if(!Files.exists(stage26))stage26=Path.of("database/supabase/stage-emergency-v26-runtime.sql");
   new ResourceDatabasePopulator(new FileSystemResource(stage26)).execute(ds);
   try(var source=DriverManager.getConnection(url,pg.getUsername(),pg.getPassword());
       var target=DriverManager.getConnection(url,"taiz_application_runtime_login",password)){
       SupabaseApplicationRuntimeProbe.beginReadOnly(source);
       SupabaseApplicationRuntimeProbe.beginReadOnly(target);
       var old=SupabaseApplicationRuntimeProbe.snapshot(source,"taiz_app");
       var next=SupabaseApplicationRuntimeProbe.snapshot(target,"taiz_app");
       assertEquals(64,old.records().size());
       assertTrue(old.records().containsKey("emergency_response_cases"));
       assertEquals(old,next);
       assertTrue(SupabaseApplicationRuntimeProbe.verifyRuntimeRoles(target));
       assertTrue(SupabaseApplicationRuntimeProbe.scalar(target,"SELECT has_table_privilege(current_user,'taiz_app.emergency_response_cases','SELECT') AND has_table_privilege(current_user,'taiz_app.emergency_response_cases','INSERT') AND has_table_privilege(current_user,'taiz_app.emergency_response_cases','UPDATE') AND NOT has_table_privilege(current_user,'taiz_app.emergency_response_cases','DELETE') AND NOT has_table_privilege(current_user,'taiz_app.emergency_response_cases','TRUNCATE')"));
       source.rollback();target.rollback();
   }
   assertThrows(IllegalArgumentException.class,()->SupabaseApplicationRuntimeProbe.ident("schools;DROP TABLE schools"));
 }
}
