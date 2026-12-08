package ye.gov.taiz.edu.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.*;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthTransactionScopeTest {
    @Test void unverifiedPasswordNeverInstallsAuthenticatedScope() {
        var fixture = new Fixture();
        when(fixture.encoder.matches("bad", "fixture-hash")).thenReturn(false);
        try {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            assertEquals(401,fixture.controller.login(new AuthController.LoginRequest("fixture","bad",null),new MockHttpServletRequest()).getStatusCode().value());
            verify(fixture.lookup).setParameter("username","fixture");
            verify(fixture.em,never()).createNativeQuery(contains("app.login_lookup_username', '', true"));
            verifyNoInteractions(fixture.jwt,fixture.audit,fixture.totp);
        } finally { TransactionSynchronizationManager.setActualTransactionActive(false); }
    }

    @Test void verifiedStudentInstallsIdentityBeforeTokenAndAudit() {
        var fixture = new Fixture();
        when(fixture.encoder.matches("good","fixture-hash")).thenReturn(true);
        when(fixture.jwt.generateToken(any(TaizUserPrincipal.class))).thenReturn("fixture-token");
        try {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            assertEquals(200,fixture.controller.login(new AuthController.LoginRequest("fixture","good",null),new MockHttpServletRequest()).getStatusCode().value());
            var order=inOrder(fixture.lookup,fixture.credentials,fixture.encoder,fixture.identity,fixture.jwt,fixture.audit);
            order.verify(fixture.lookup).getSingleResult();
            order.verify(fixture.credentials).getResultList();
            order.verify(fixture.encoder).matches("good","fixture-hash");
            order.verify(fixture.identity).setParameter("uid",fixture.uid.toString());
            order.verify(fixture.identity).setParameter("tenant",fixture.tenant.toString());
            order.verify(fixture.identity).setParameter("role","student");
            order.verify(fixture.identity).getSingleResult();
            order.verify(fixture.jwt).generateToken(any(TaizUserPrincipal.class));
            order.verify(fixture.audit).log(eq(fixture.uid),eq(fixture.tenant),eq(fixture.school),eq("USER_LOGIN_SUCCESS"),eq("users"),eq(fixture.uid),anyString(),any());
        } finally { TransactionSynchronizationManager.setActualTransactionActive(false); }
    }

    @Test void rejectsLookupOutsideTransaction() {
        var fixture=new Fixture();
        assertThrows(IllegalStateException.class,()->fixture.controller.login(new AuthController.LoginRequest("fixture","bad",null),new MockHttpServletRequest()));
        verify(fixture.em,never()).createNativeQuery(anyString());
    }

    private static final class Fixture {
        final UUID uid=UUID.randomUUID(), tenant=UUID.randomUUID(), school=UUID.randomUUID();
        final PasswordEncoder encoder=mock(PasswordEncoder.class);
        final JwtTokenProvider jwt=mock(JwtTokenProvider.class);
        final AuditLogService audit=mock(AuditLogService.class);
        final TotpService totp=mock(TotpService.class);
        final EntityManager em=mock(EntityManager.class);
        final Query lookup=mock(Query.class), credentials=mock(Query.class), identity=mock(Query.class);
        final AuthController controller;
        Fixture() {
            when(encoder.encode(anyString())).thenReturn("dummy");
            var limiter=mock(LoginRateLimiter.class);
            when(limiter.admit(anyString(),anyString())).thenReturn(LoginRateLimiter.Decision.ALLOWED);
            controller=new AuthController(encoder,jwt,audit,totp,limiter,new DemoAccountPolicy(false),true);
            ReflectionTestUtils.setField(controller,"entityManager",em);
            ReflectionTestUtils.setField(controller,"authTransactionScope",true);
            when(em.isJoinedToTransaction()).thenReturn(true);
            when(em.createNativeQuery(contains("app.login_lookup_username', :username"))).thenReturn(lookup);
            when(em.createNativeQuery(contains("FROM users u"))).thenReturn(credentials);
            when(em.createNativeQuery(contains("app.login_lookup_username', '', true"))).thenReturn(identity);
            for(Query q:List.of(lookup,credentials,identity))when(q.setParameter(anyString(),any())).thenReturn(q);
            when(credentials.getResultList()).thenReturn(List.<Object[]>of(new Object[]{uid,"fixture","Fixture","fixture-hash",false,"active",tenant,UUID.randomUUID(),school,"student",null}));
        }
    }
}
