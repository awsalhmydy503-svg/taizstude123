package ye.gov.taiz.edu.auth;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EducationCardControllerTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final ActiveRoleService roles=mock(ActiveRoleService.class);
    private final EducationCardController controller=new EducationCardController(db,roles);
    private final UUID user=UUID.randomUUID(),tenant=UUID.randomUUID(),district=UUID.randomUUID(),school=UUID.randomUUID();
    private TaizUserPrincipal principal(String role){return new TaizUserPrincipal(user,"synthetic","اختبار",role,tenant,district,school);}
    @Test void unauthorizedAndInactiveAccountsCannotReadCards(){
        assertThrows(TenantAccessException.class,()->controller.card(null));
        assertThrows(TenantAccessException.class,()->controller.card(principal("guardian")));
        assertThrows(TenantAccessException.class,()->controller.card(principal("student")));
        verifyNoInteractions(db);
    }
    @Test void studentCardUsesOnlyAuthenticatedScopeAndDisablesCaching(){
        var p=principal("student");when(roles.isActive(p)).thenReturn(true);
        when(db.queryForList(contains("FROM students st"),eq(user),eq(tenant),eq(school)))
            .thenReturn(List.of(Map.of("education_number","SYN-1","full_name_ar","اختبار")));
        var result=controller.card(p);
        assertEquals(true,result.getBody().get("available"));
        assertEquals("student",result.getBody().get("role"));
        assertEquals("no-store",result.getHeaders().getCacheControl());
        verify(db).queryForList(contains("WHERE u.id=? AND u.tenant_id=? AND sc.id=?"),eq(user),eq(tenant),eq(school));
    }
    @Test void missingOrAmbiguousTeacherRecordIsNotIssued(){
        var p=principal("lecturer");when(roles.isActive(p)).thenReturn(true);
        when(db.queryForList(contains("FROM teachers t"),eq(user),eq(tenant),eq(school)))
            .thenReturn(List.of(),List.of(Map.of("education_number","A"),Map.of("education_number","B")));
        for(int i=0;i<2;i++){
            var result=controller.card(p);
            assertEquals(false,result.getBody().get("available"));
            assertFalse(result.getBody().containsKey("education_number"));
            assertEquals("no-store",result.getHeaders().getCacheControl());
        }
    }
}
