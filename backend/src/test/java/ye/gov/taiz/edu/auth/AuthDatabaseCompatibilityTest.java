package ye.gov.taiz.edu.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TotpService;
import java.util.Collections;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthDatabaseCompatibilityTest {
    @Test void decodesPostgresAndTidbTypes() {
        UUID id=UUID.randomUUID();
        assertEquals(id,AuthController.databaseUuid(id));
        assertEquals(id,AuthController.databaseUuid(id.toString()));
        assertNull(AuthController.databaseUuid(null));
        assertThrows(IllegalArgumentException.class,()->AuthController.databaseUuid("invalid"));
        assertTrue(AuthController.databaseBoolean(true));
        assertTrue(AuthController.databaseBoolean((byte)1));
        assertFalse(AuthController.databaseBoolean(0));
        assertThrows(IllegalArgumentException.class,()->AuthController.databaseBoolean(2));
    }

    @Test void tidbLoginStillChecksPasswordRoleAndMfa() {
        var password=mock(PasswordEncoder.class);
        var jwt=mock(JwtTokenProvider.class);
        var audit=mock(AuditLogService.class);
        var totp=mock(TotpService.class);
        var limiter=mock(LoginRateLimiter.class);
        var policy=mock(DemoAccountPolicy.class);
        var controller=new AuthController(password,jwt,audit,totp,limiter,policy,true);
        var em=mock(EntityManager.class);
        var query=mock(Query.class);
        var request=mock(HttpServletRequest.class);
        ReflectionTestUtils.setField(controller,"entityManager",em);
        ReflectionTestUtils.setField(controller,"tidb",true);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(limiter.admit(anyString(),anyString())).thenReturn(LoginRateLimiter.Decision.ALLOWED);
        when(policy.permits("fixture.teacher")).thenReturn(true);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(),any())).thenReturn(query);
        UUID user=UUID.randomUUID(),tenant=UUID.randomUUID();
        when(query.getResultList()).thenReturn(Collections.singletonList(new Object[]{
            user.toString(),"fixture.teacher","معلم اختبار","fixture-hash",1,"active",
            tenant.toString(),null,null,"lecturer","fixture-encrypted"
        }));
        when(password.matches("fixture-password","fixture-hash")).thenReturn(true);
        var payload=new AuthController.LoginRequest("fixture.teacher","fixture-password","123456","lecturer");
        assertEquals(401,controller.login(payload,request).getStatusCode().value());
        verify(totp).verifyAndConsume(user,"fixture-encrypted","123456");
        verifyNoInteractions(jwt,audit);
        verify(em).createNativeQuery(argThat((String sql)->sql.contains("r.code = :requestedRole")&&!sql.contains("AS varchar")));
        verify(query).setParameter("requestedRole","lecturer");
        when(totp.verifyAndConsume(user,"fixture-encrypted","123456")).thenReturn(true);
        when(jwt.generateToken(any())).thenReturn("fixture-token");
        assertEquals(200,controller.login(payload,request).getStatusCode().value());
        verify(jwt).generateToken(any());
        verify(audit).log(eq(user),eq(tenant),isNull(),eq("USER_LOGIN_SUCCESS"),eq("users"),eq(user),anyString(),eq("127.0.0.1"));
    }
}
