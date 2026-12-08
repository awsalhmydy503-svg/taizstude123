package ye.gov.taiz.edu.database;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class SupabaseRuntimePreflightTest {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:17-alpine");
    @Test void comparesDirectoryIdentityNotJustCounts() throws Exception {
        try(var connection=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var sql=connection.createStatement()){
            sql.execute("CREATE TABLE schools(id uuid PRIMARY KEY)");
            sql.execute("INSERT INTO schools VALUES ('00000000-0000-0000-0000-000000000001'),('00000000-0000-0000-0000-000000000002')");
            var before=SupabaseRuntimePreflight.directory(connection,"schools");
            assertEquals(2,before.rows());
            assertEquals(before,SupabaseRuntimePreflight.directory(connection,"schools"));
            sql.execute("UPDATE schools SET id='00000000-0000-0000-0000-000000000003' WHERE id='00000000-0000-0000-0000-000000000002'");
            var after=SupabaseRuntimePreflight.directory(connection,"schools");
            assertEquals(before.rows(),after.rows());
            assertNotEquals(before,after);
            assertThrows(IllegalArgumentException.class,()->SupabaseRuntimePreflight.directory(connection,"users"));
        }
    }
}
