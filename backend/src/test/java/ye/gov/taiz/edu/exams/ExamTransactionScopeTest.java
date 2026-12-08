package ye.gov.taiz.edu.exams;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExamTransactionScopeTest {
    @Test void examScopeRejectsUnauthenticatedAndMissingTransaction() {
        var em=mock(EntityManager.class);
        var c=new ExamController(mock(AuditLogService.class));
        ReflectionTestUtils.setField(c,"em",em);
        ReflectionTestUtils.setField(c,"examTransactionScope",true);
        var p=student();
        try {
            SecurityContextHolder.clearContext();
            assertThrows(TenantAccessException.class,()->c.getMyPublishedResults(p));
            authenticate(p);
            assertThrows(IllegalStateException.class,()->c.getMyPublishedResults(p));
            verifyNoInteractions(em);
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test void examScopeIsInstalledBeforeResultQuery() {
        var em=mock(EntityManager.class);
        var scope=mock(Query.class);
        var results=mock(Query.class);
        var c=new ExamController(mock(AuditLogService.class));
        ReflectionTestUtils.setField(c,"em",em);
        ReflectionTestUtils.setField(c,"examTransactionScope",true);
        var p=student();
        when(em.isJoinedToTransaction()).thenReturn(true);
        when(em.createNativeQuery(contains("set_config"))).thenReturn(scope);
        when(em.createNativeQuery(contains("FROM exam_grades"))).thenReturn(results);
        when(scope.setParameter(anyInt(),any())).thenReturn(scope);
        when(results.setParameter(anyInt(),any())).thenReturn(results);
        when(results.getResultList()).thenReturn(List.of());
        try {
            authenticate(p);
            TransactionSynchronizationManager.setActualTransactionActive(true);
            assertTrue(c.getMyPublishedResults(p).isEmpty());
            var order=inOrder(em,scope,results);
            order.verify(em).createNativeQuery(contains("set_config"));
            order.verify(scope).setParameter(1,p.userId().toString());
            order.verify(scope).setParameter(2,p.tenantId().toString());
            order.verify(scope).setParameter(3,"student");
            order.verify(scope).setParameter(4,p.districtId().toString());
            order.verify(scope).setParameter(5,p.schoolId().toString());
            order.verify(scope).getSingleResult();
            order.verify(em).createNativeQuery(contains("FROM exam_grades"));
            order.verify(results).getResultList();
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            SecurityContextHolder.clearContext();
        }
    }

    private static TaizUserPrincipal student() {
        return new TaizUserPrincipal(UUID.randomUUID(),"fixture","Fixture","student",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
    }
    private static void authenticate(TaizUserPrincipal p) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
}
