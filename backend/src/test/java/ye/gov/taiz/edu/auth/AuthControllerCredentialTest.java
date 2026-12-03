package ye.gov.taiz.edu.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TotpService;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthControllerCredentialTest {
    @Test void unknownOrInvalidPasswordNeverRevealsAccountStatus() {
        var encoder=mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("dummy-hash");
        var jwt=mock(JwtTokenProvider.class);
        var audit=mock(AuditLogService.class);
        var totp=mock(TotpService.class);
        var limiter=mock(LoginRateLimiter.class);
        when(limiter.admit(anyString(),anyString())).thenReturn(LoginRateLimiter.Decision.ALLOWED);
        var controller=new AuthController(encoder,jwt,audit,totp,limiter,new ye.gov.taiz.edu.security.DemoAccountPolicy(false),true);
        var em=mock(EntityManager.class);
        var query=mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(),any())).thenReturn(query);
        ReflectionTestUtils.setField(controller,"entityManager",em);
        var request=new AuthController.LoginRequest("synthetic","incorrect",null);
        var http=new MockHttpServletRequest();
        when(query.getResultList()).thenReturn(List.of());
        var absent=controller.login(request,http);
        assertEquals(401,absent.getStatusCode().value());
        verify(encoder).matches("incorrect","dummy-hash");
        for(String status:List.of("locked","disabled","pending_verification","active")){
            Object[] row={UUID.randomUUID(),"synthetic","اختبار","stored-hash",false,status,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"student",null};
            when(query.getResultList()).thenReturn(java.util.Collections.singletonList(row));
            when(encoder.matches("incorrect","stored-hash")).thenReturn(false);
            var denied=controller.login(request,http);
            assertEquals(401,denied.getStatusCode().value());
            assertEquals(absent.getBody(),denied.getBody());
            if(!status.equals("active")){
                when(encoder.matches("incorrect","stored-hash")).thenReturn(true);
                assertEquals(403,controller.login(request,http).getStatusCode().value());
            }
        }
        verifyNoInteractions(jwt,audit,totp);
    }


    @Test void publicPhoneAliasRequiresExplicitIsolatedDemoAndKeepsPrivateMfa() {
        var encoder=mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("dummy-hash");
        when(encoder.matches("test-password","alias-hash")).thenReturn(true);
        when(encoder.matches("test-password","stored-hash")).thenReturn(true);
        var jwt=mock(JwtTokenProvider.class);
        when(jwt.generateToken(any())).thenReturn("synthetic-token");
        var audit=mock(AuditLogService.class);
        var totp=mock(TotpService.class);
        var limiter=mock(LoginRateLimiter.class);
        when(limiter.admit(anyString(),anyString())).thenReturn(LoginRateLimiter.Decision.ALLOWED);
        var controller=new AuthController(encoder,jwt,audit,totp,limiter,new ye.gov.taiz.edu.security.DemoAccountPolicy(false),true);
        var em=mock(EntityManager.class);
        var query=mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(),any())).thenReturn(query);
        Object[] row={UUID.randomUUID(),"demo.taiz","synthetic","stored-hash",true,"active",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"governorate_admin","encrypted"};
        when(query.getResultList()).thenReturn(java.util.Collections.singletonList(row));
        ReflectionTestUtils.setField(controller,"entityManager",em);
        ReflectionTestUtils.setField(controller,"demoPhone","700000000");
        ReflectionTestUtils.setField(controller,"demoPhonePasswordHash","alias-hash");
        ReflectionTestUtils.setField(controller,"isolatedDemo",true);
        var http=new MockHttpServletRequest();
        var alias=new AuthController.LoginRequest("700000000","test-password",null,"governorate_admin");
        assertEquals(401,controller.login(alias,http).getStatusCode().value());
        ReflectionTestUtils.setField(controller,"publicDemoPhoneLogin",true);
        assertEquals(200,controller.login(alias,http).getStatusCode().value());
        verify(em,atLeastOnce()).createNativeQuery(argThat(s->s.contains("current_database()='taiz_education_isolated_demo_db'") && s.contains("ten.code='TAIZ-DEMO'")));
        assertEquals(401,controller.login(new AuthController.LoginRequest("demo.taiz","test-password",null,"governorate_admin"),http).getStatusCode().value());
        ReflectionTestUtils.setField(controller,"isolatedDemo",false);
        assertEquals(401,controller.login(alias,http).getStatusCode().value());
        assertEquals(401,controller.login(new AuthController.LoginRequest("700000000","wrong",null,"governorate_admin"),http).getStatusCode().value());
    }

    @Test void loginInputHasBoundedLength() {
        try(var factory=Validation.buildDefaultValidatorFactory()){
            var validator=factory.getValidator();
            assertTrue(validator.validate(new AuthController.LoginRequest("synthetic","example",null)).isEmpty());
            assertFalse(validator.validate(new AuthController.LoginRequest("x".repeat(129),"example",null)).isEmpty());
            assertFalse(validator.validate(new AuthController.LoginRequest("synthetic","x".repeat(257),null)).isEmpty());
            assertFalse(validator.validate(new AuthController.LoginRequest("synthetic","example","1".repeat(17))).isEmpty());
            assertFalse(validator.validate(new AuthController.LoginRequest(" ","example",null)).isEmpty());
        }
    }
}
