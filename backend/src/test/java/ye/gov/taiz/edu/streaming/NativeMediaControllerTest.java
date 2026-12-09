package ye.gov.taiz.edu.streaming;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class NativeMediaControllerTest {
    final ObjectMapper json=new ObjectMapper();
    @Test void tokensAreRestrictedToOneRoomAndStudentCannotPublish() throws Exception {
        UUID room=UUID.randomUUID();
        for(boolean teacher:List.of(true,false)){
            String token=NativeMediaController.sign(json,"test-key","test-only-secret-at-least-32-characters",room,"synthetic-"+teacher,teacher,1000);
            String[] parts=token.split("\\.");
            assertEquals(3,parts.length);
            var payload=json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            assertEquals("taiz-demo-"+room,payload.get("video").get("room").asText());
            assertEquals(teacher,payload.get("video").get("canPublish").asBoolean());
            assertFalse(payload.get("video").get("canPublishData").asBoolean());
            assertEquals(1120,payload.get("exp").asLong());
            var mac=javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec("test-only-secret-at-least-32-characters".getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            assertArrayEquals(mac.doFinal((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII)),Base64.getUrlDecoder().decode(parts[2]));
        }
    }
    @Test void rejectsUnconfiguredOrInsecureService(){
        assertFalse(NativeMediaController.validConfig("","", ""));
        assertFalse(NativeMediaController.validConfig("ws://example.test","key","a".repeat(32)));
        assertFalse(NativeMediaController.validConfig("wss://example.test/?token=x","key","a".repeat(32)));
        assertTrue(NativeMediaController.validConfig("wss://example.test","key","a".repeat(32)));
    }
    @Test void rejectsProductionEvenWhenMediaConfigured(){
        var db=mock(JdbcTemplate.class);var roles=mock(ActiveRoleService.class);
        var p=new TaizUserPrincipal(UUID.randomUUID(),"demo.taiz","Test","student",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        when(roles.isActive(p)).thenReturn(true);
        when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("taiz_elearning");
        var controller=new NativeMediaController(db,roles,json,"wss://example.test","key","a".repeat(32));
        assertFalse(controller.readiness(p).get("configured"));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->controller.token(UUID.randomUUID(),p));
    }
}
