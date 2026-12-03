package ye.gov.taiz.edu.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterTest {
    private final String secret = UUID.randomUUID().toString() + UUID.randomUUID();
    private final JwtTokenProvider tokens = new JwtTokenProvider(secret, 60000);
    private final ActiveRoleService roles = mock(ActiveRoleService.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokens, roles);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private TaizUserPrincipal principal(String role) {
        UUID tenant=UUID.randomUUID();
        boolean central=List.of("governorate_admin","central_ops","exam_committee","noc_soc_engineer").contains(role);
        boolean districtOnly=List.of("district_director","supervisor").contains(role);
        return new TaizUserPrincipal(UUID.randomUUID(),"synthetic-user","حساب اختبار",role,tenant,
            central?null:UUID.randomUUID(),central||districtOnly?null:UUID.randomUUID());
    }

    private Authentication request(String header) throws Exception {
        SecurityContextHolder.clearContext();
        var req=new MockHttpServletRequest("GET","/users/me");
        if(header!=null)req.addHeader("Authorization",header);
        var result=new AtomicReference<Authentication>();
        var calls=new AtomicInteger();
        try {
            filter.doFilterInternal(req,new MockHttpServletResponse(),(request,response)->{
                calls.incrementAndGet();
                result.set(SecurityContextHolder.getContext().getAuthentication());
            });
            assertEquals(1,calls.get(),"Filter must continue exactly once");
            return result.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void signedTokensPreserveIdentityAndGrantOnlyCurrentRole() throws Exception {
        for(String role:List.of("governorate_admin","central_ops","district_director","school_principal",
            "lecturer","student","guardian","exam_committee","supervisor","noc_soc_engineer")){
            var p=principal(role);
            when(roles.isActive(p)).thenReturn(true);
            var auth=request("Bearer "+tokens.generateToken(p));
            assertNotNull(auth,role);
            assertTrue(auth.isAuthenticated(),role);
            assertEquals(p,auth.getPrincipal(),role);
            assertEquals(1,auth.getAuthorities().size(),role);
            assertEquals("ROLE_"+role.toUpperCase(Locale.ROOT),auth.getAuthorities().iterator().next().getAuthority());
            verify(roles).isActive(p);
        }
    }

    @Test
    void signedTokenCannotRetainRevokedRole() throws Exception {
        var p=principal("lecturer");
        var token="Bearer "+tokens.generateToken(p);
        when(roles.isActive(p)).thenReturn(true,false);
        assertNotNull(request(token));
        assertNull(request(token));
        verify(roles,times(2)).isActive(p);
    }

    @Test
    void malformedExpiredAndWrongSignatureTokensNeverReachRoleLookup() throws Exception {
        var p=principal("student");
        var other=new JwtTokenProvider(UUID.randomUUID().toString()+UUID.randomUUID(),60000);
        var expired=new JwtTokenProvider(secret,-60000);
        for(String header:List.of("Bearer invalid","Bearer "+other.generateToken(p),
                "Bearer "+expired.generateToken(p),"Basic invalid","Bearer ")){
            assertNull(request(header));
        }
        assertNull(request(null));
        verifyNoInteractions(roles);
    }

    @Test
    void roleStoreFailureDoesNotAuthenticate() throws Exception {
        var p=principal("school_principal");
        when(roles.isActive(p)).thenThrow(new IllegalStateException("synthetic role store failure"));
        assertNull(request("Bearer "+tokens.generateToken(p)));
        verify(roles).isActive(p);
    }
}
