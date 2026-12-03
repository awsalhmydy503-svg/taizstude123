package ye.gov.taiz.edu.security;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DemoAccountPolicyTest {
    @Test void knownSeedAccountsDeniedUnlessExplicitlyEnabled() {
        var locked=new DemoAccountPolicy(false);
        var preview=new DemoAccountPolicy(true);
        for(String user:List.of("admin.taiz","dir.mudhaffar","principal.thawra","teacher.sabri","teacher.taizzi",
                "student.ahmed","student.yousef","student.shaab","exam.committee","guardian.ali",
                "student.sara","supervisor.taiz","noc.engineer")) {
            assertFalse(locked.permits(user));
            assertTrue(preview.permits(user));
        }
        assertFalse(locked.permits(null));
        assertTrue(locked.permits("authorized.new.account"));
    }
    @Test void oldSeedTokenCannotReachRoleLookup() {
        var db=mock(JdbcTemplate.class);
        var roles=new ActiveRoleService(db,new DemoAccountPolicy(false));
        var principal=new TaizUserPrincipal(UUID.randomUUID(),"student.ahmed","Synthetic","student",
                UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        assertFalse(roles.isActive(principal));
        verifyNoInteractions(db);
    }
}
