package ye.gov.taiz.edu.security;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CorsOriginsTest {
    @Test void explicitHttpsAndLoopbackOriginsOnly() {
        for(String origin:List.of("https://school.example","https://school.example:8443",
                "http://localhost:3000","http://127.0.0.1:3000","http://[::1]:3000")) {
            assertEquals(List.of(origin),CorsOrigins.parse(origin));
        }
        assertEquals(List.of("https://a.example","https://b.example"),
            CorsOrigins.parse(" https://a.example , https://b.example,https://a.example "));
        for(String origin:new String[]{null,"","*","https://*.example","http://public.example",
                "http://localhost.evil.example:3000","https://example.com/","https://example.com/a",
                "https://example.com?x=1","https://example.com#x","https://x@example.com",
                "https://example.com:0","https://example.com:65536","https://example.com:",
                "https://example.com,","null","file:///tmp/a","//example.com","https://example.com, *",
                "http://192.168.1.2:3000","https://example.com:0443","https://example.com\\foo"}) {
            assertThrows(IllegalArgumentException.class,()->CorsOrigins.parse(origin));
        }
    }

    @Test void configuredCorsRejectsUnknownOrigins() {
        var security=new SecurityConfig(mock(JwtAuthenticationFilter.class),
            "https://school.example,http://127.0.0.1:3000");
        var request=new MockHttpServletRequest("OPTIONS","/users/me");
        var cfg=security.corsConfigurationSource().getCorsConfiguration(request);
        assertNotNull(cfg);
        assertEquals("https://school.example",cfg.checkOrigin("https://school.example"));
        assertEquals("http://127.0.0.1:3000",cfg.checkOrigin("http://127.0.0.1:3000"));
        assertNull(cfg.checkOrigin("https://unknown.example"));
        assertNull(cfg.checkOrigin("https://school.example.evil.example"));
        assertNull(cfg.checkOrigin("null"));
        assertThrows(IllegalArgumentException.class,()->new SecurityConfig(mock(JwtAuthenticationFilter.class),"*"));
    }
}
