package ye.gov.taiz.edu.security;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

class TotpServiceTest {
    @Test void matchesRfc6238Sha1Vector() throws Exception {
        assertEquals("287082",TotpService.code("12345678901234567890".getBytes(StandardCharsets.US_ASCII),1));
    }
    @Test void rejectsUnprovisionedAndMalformedCodeWithoutDatabaseWrite() {
        var db=mock(JdbcTemplate.class);
        var service=new TotpService(db,"");
        assertFalse(service.verifyAndConsume(UUID.randomUUID(),null,"123456"));
        assertFalse(service.verifyAndConsume(UUID.randomUUID(),"invalid","abcdef"));
        verifyNoInteractions(db);
    }
}
