package ye.gov.taiz.edu.auth;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TotpService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginRateLimiterTest {
    @Test void redisAdmissionIsFailClosed() {
        var redis=mock(StringRedisTemplate.class);
        var limiter=new LoginRateLimiter(redis);
        when(redis.execute(any(RedisScript.class),anyList(),eq("300"),eq("12"),eq("60")))
            .thenReturn(1L,0L,null).thenThrow(new IllegalStateException("unavailable"));
        assertEquals(LoginRateLimiter.Decision.ALLOWED,limiter.admit("127.0.0.1","synthetic"));
        assertEquals(LoginRateLimiter.Decision.LIMITED,limiter.admit("127.0.0.1","synthetic"));
        assertEquals(LoginRateLimiter.Decision.UNAVAILABLE,limiter.admit("127.0.0.1","synthetic"));
        assertEquals(LoginRateLimiter.Decision.UNAVAILABLE,limiter.admit("127.0.0.1","synthetic"));
        assertEquals(LoginRateLimiter.Decision.UNAVAILABLE,limiter.admit(null,"synthetic"));
        assertEquals(LoginRateLimiter.Decision.UNAVAILABLE,limiter.admit("127.0.0.1"," "));
        verify(redis,times(4)).execute(any(RedisScript.class),anyList(),eq("300"),eq("12"),eq("60"));
    }

    @Test void blockedLoginNeverReachesDatabaseOrPasswordCheck() {
        var encoder=mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("dummy");
        var jwt=mock(JwtTokenProvider.class);
        var audit=mock(AuditLogService.class);
        var totp=mock(TotpService.class);
        var limiter=mock(LoginRateLimiter.class);
        var controller=new AuthController(encoder,jwt,audit,totp,limiter,new ye.gov.taiz.edu.security.DemoAccountPolicy(false),true);
        var http=new MockHttpServletRequest();
        http.setRemoteAddr("127.0.0.1");
        http.addHeader("X-Forwarded-For","203.0.113.10");
        var req=new AuthController.LoginRequest(" synthetic ","test",null);
        when(limiter.admit("127.0.0.1","synthetic")).thenReturn(
            LoginRateLimiter.Decision.LIMITED,LoginRateLimiter.Decision.UNAVAILABLE);
        var limited=controller.login(req,http);
        assertEquals(429,limited.getStatusCode().value());
        assertEquals("60",limited.getHeaders().getFirst("Retry-After"));
        var unavailable=controller.login(req,http);
        assertEquals(503,unavailable.getStatusCode().value());
        verify(encoder,never()).matches(anyString(),anyString());
        verifyNoInteractions(jwt,audit,totp);
    }
}
