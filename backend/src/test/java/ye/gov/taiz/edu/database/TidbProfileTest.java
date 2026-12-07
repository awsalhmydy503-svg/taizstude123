package ye.gov.taiz.edu.database;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.io.InputStream;
import java.util.Properties;
import static org.junit.jupiter.api.Assertions.*;

/** No remote connection. Verifies the optional driver and fail-closed profile. */
@EnabledIfSystemProperty(named = "taiz.tidb.profile.test", matches = "true")
class TidbProfileTest {
    @Test void driverAndTlsProfileArePresent() throws Exception {
        assertNotNull(Class.forName("com.mysql.cj.jdbc.Driver"));
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application-tidb.properties")) {
            assertNotNull(in);
            p.load(in);
        }
        String url=p.getProperty("spring.datasource.url");
        assertTrue(url.startsWith("jdbc:mysql://"));
        assertTrue(url.contains("sslMode=VERIFY_IDENTITY"));
        assertEquals("${DB_PASSWORD}",p.getProperty("spring.datasource.password"));
        assertEquals("validate",p.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("classpath:db/migration-tidb",p.getProperty("spring.flyway.locations"));
        assertEquals("true",p.getProperty("spring.flyway.fail-on-missing-locations"));
    }
}
