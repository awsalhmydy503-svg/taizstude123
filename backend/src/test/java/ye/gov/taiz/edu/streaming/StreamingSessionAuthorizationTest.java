package ye.gov.taiz.edu.streaming;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class StreamingSessionAuthorizationTest {
    @Test void noSessionUpdateWhenManagerIsOutsideScope() {
        var em=mock(EntityManager.class);
        var q=mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(q);
        when(q.setParameter(anyString(),any())).thenReturn(q);
        when(q.getResultList()).thenReturn(List.of());
        var c=new StreamingClassroomController(mock(AuditLogService.class),"http://localhost:8888","http://localhost:8889");
        ReflectionTestUtils.setField(c,"em",em);
        var p=new TaizUserPrincipal(UUID.randomUUID(),"test","اختبار","lecturer",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        UUID session=UUID.randomUUID();
        assertThrows(TenantAccessException.class,()->c.startSession(session,p));
        assertThrows(TenantAccessException.class,()->c.endSession(session,p));
        verify(q,never()).executeUpdate();
    }
}
