package ye.gov.taiz.edu.database;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SupabaseBackendTlsProbeTest {
    @Test void connectionRequiresFullCertificateVerificationAndBoundedTimeouts() {
        var p=SupabaseBackendTlsProbe.connectionProperties("synthetic-only","/tmp/test-ca.crt");
        assertEquals("verify-full",p.getProperty("sslmode"));
        assertEquals("/tmp/test-ca.crt",p.getProperty("sslrootcert"));
        assertEquals("taiz_app",p.getProperty("currentSchema"));
        assertEquals("10",p.getProperty("connectTimeout"));
        assertEquals("10",p.getProperty("socketTimeout"));
        assertEquals(SupabaseBackendTlsProbe.USER,p.getProperty("user"));
        assertFalse(SupabaseBackendTlsProbe.URL.contains("?"));
        assertFalse(SupabaseBackendTlsProbe.URL.contains("synthetic-only"));
    }
    @Test void missingConfigurationDoesNotBlockExistingApplication() {
        assertDoesNotThrow(()->new SupabaseBackendTlsProbe("","").run(null));
    }
}
