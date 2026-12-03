package ye.gov.taiz.edu.auth;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import ye.gov.taiz.edu.security.TotpService;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DemoAccountBootstrapTest {
    @Test void refusesNonIsolatedDatabaseBeforeAnyWrite() {
        var db=mock(JdbcTemplate.class);
        var bootstrap=new DemoAccountBootstrap(db,mock(PasswordEncoder.class),"","","",false);
        assertThrows(IllegalStateException.class,()->bootstrap.run(null));
        verifyNoInteractions(db);
    }
    @Test void refusesProductionEvenWithIsolationFlag() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("taiz_elearning");
        var bootstrap=new DemoAccountBootstrap(db,mock(PasswordEncoder.class),"","","",true);
        assertThrows(IllegalStateException.class,()->bootstrap.run(null));
        verify(db).queryForObject("SELECT current_database()",String.class);
        verifyNoMoreInteractions(db);
    }
    @Test void refusesWeakPasswordBeforeAnyWrite() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("taiz_education_isolated_demo_db");
        when(db.queryForList(anyString(),eq(String.class))).thenReturn(List.of());
        var bootstrap=new DemoAccountBootstrap(db,mock(PasswordEncoder.class),"weak","","",true);
        assertThrows(IllegalStateException.class,()->bootstrap.run(null));
        verify(db).queryForObject("SELECT current_database()",String.class);
        verify(db).queryForObject(contains("pg_advisory_xact_lock"),eq(Integer.class));
        verify(db).queryForList(anyString(),eq(String.class));
        verifyNoMoreInteractions(db);
    }
    @Test void refusesExistingUsernameOutsideDemoTenant() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("taiz_education_isolated_demo_db");
        when(db.queryForList(anyString(),eq(String.class))).thenReturn(List.of("REAL"));
        var bootstrap=new DemoAccountBootstrap(db,mock(PasswordEncoder.class),"","","",true);
        assertThrows(IllegalStateException.class,()->bootstrap.run(null));
        verify(db).queryForObject("SELECT current_database()",String.class);
        verify(db).queryForObject(contains("pg_advisory_xact_lock"),eq(Integer.class));
        verify(db).queryForList(anyString(),eq(String.class));
        verifyNoMoreInteractions(db);
    }
    @Test void encryptedMfaUsesCompatibleUserBoundFormat() throws Exception {
        var db=mock(JdbcTemplate.class);
        byte[] key=new byte[32], raw=new byte[20];
        new java.security.SecureRandom().nextBytes(key);
        new java.security.SecureRandom().nextBytes(raw);
        String k=Base64.getEncoder().encodeToString(key);
        UUID user=UUID.randomUUID();
        String encrypted=DemoAccountBootstrap.encrypt(user,Base64.getEncoder().encodeToString(raw),k);
        var service=new TotpService(db,k);
        String code=TotpService.code(raw,Instant.now().getEpochSecond()/30);
        when(db.update(anyString(),anyLong(),eq(user),eq(encrypted),anyLong())).thenReturn(1);
        assertTrue(service.verifyAndConsume(user,encrypted,code));
        assertFalse(service.verifyAndConsume(UUID.randomUUID(),encrypted,code));
    }
}
