package ye.gov.taiz.edu.streaming;

import com.fasterxml.jackson.databind.ObjectMapper;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;

/** Native media admission is deliberately disabled until a dedicated demo SFU is configured. */
@RestController
public class NativeMediaController {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    private final ObjectMapper json;
    private final String url,key,secret;
    public NativeMediaController(JdbcTemplate db,ActiveRoleService roles,ObjectMapper json,
        @Value("${TAIZ_NATIVE_MEDIA_URL:}") String url,
        @Value("${TAIZ_NATIVE_MEDIA_KEY:}") String key,
        @Value("${TAIZ_NATIVE_MEDIA_SECRET:}") String secret){
        this.db=db;this.roles=roles;this.json=json;this.url=url;this.key=key;this.secret=secret;
    }
    static boolean validConfig(String url,String key,String secret){
        try{
            URI u=URI.create(url);
            return "wss".equals(u.getScheme()) && u.getHost()!=null && u.getUserInfo()==null
                && u.getQuery()==null && u.getFragment()==null && !key.isBlank() && secret.length()>=32;
        }catch(Exception e){return false;}
    }
    @GetMapping("/native-media/readiness")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    public Map<String,Boolean> readiness(@AuthenticationPrincipal TaizUserPrincipal p){
        if(!roles.isActive(p))throw new TenantAccessException("الحساب غير نشط");
        return Map.of("configured",isolated(p)&&validConfig(url,key,secret));
    }
    private boolean isolated(TaizUserPrincipal p){
        return "taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class))
            && Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM tenants WHERE id=? AND code='TAIZ-DEMO' AND is_active)",Boolean.class,p.tenantId()));
    }
    @PostMapping("/live-sessions/{id}/native-media")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    public ResponseEntity<Map<String,Object>> token(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p) throws Exception{
        if(!roles.isActive(p)||!isolated(p))throw new TenantAccessException("البث الأصلي مخصص لبيئة العرض المعزولة");
        if(!validConfig(url,key,secret))throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"لم يتم إعداد خادم الوسائط");
        boolean teacher="lecturer".equals(p.roleCode());
        boolean allowed=Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
              JOIN teachers t ON t.id=vc.lecturer_id JOIN users u ON u.id=t.user_id
              WHERE ls.id=? AND ls.session_status='live' AND u.tenant_id=?
              AND ( (CAST(? AS boolean) AND t.user_id=? AND (vc.school_id=CAST(? AS uuid) OR vc.room_scope='central_shared'))
              OR (NOT CAST(? AS boolean) AND EXISTS(SELECT 1 FROM students st JOIN enrollments en ON en.student_id=st.id AND en.status='approved'
                JOIN academic_years ay ON ay.id=en.academic_year_id AND ay.is_current AND ay.tenant_id=u.tenant_id
                WHERE st.user_id=? AND st.school_id=CAST(? AS uuid) AND en.school_id=st.school_id AND st.enrollment_status='active'
                  AND (vc.room_scope='central_shared' OR (vc.school_id=st.school_id AND en.class_section_id=vc.class_section_id))))))
            """,Boolean.class,id,p.tenantId(),teacher,p.userId(),p.schoolId(),teacher,p.userId(),p.schoolId()));
        if(!allowed)throw new TenantAccessException("الحصة خارج نطاق صلاحيتك أو انتهت");
        // Different identities let the same public demo account demonstrate teacher and student on two phones.
        String identity=p.userId()+"-"+p.roleCode();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "server_url",url,"participant_token",sign(json,key,secret,id,identity,teacher,Instant.now().getEpochSecond())));
    }
    static String sign(ObjectMapper json,String key,String secret,UUID session,String identity,boolean teacher,long now) throws Exception{
        var encoder=Base64.getUrlEncoder().withoutPadding();
        String header=encoder.encodeToString(json.writeValueAsBytes(Map.of("alg","HS256","typ","JWT")));
        Map<String,Object> grant=Map.of("roomJoin",true,"room","taiz-demo-"+session,"canPublish",teacher,"canSubscribe",true,
            "canPublishData",false,"canUpdateOwnMetadata",false);
        String claims=encoder.encodeToString(json.writeValueAsBytes(Map.of("iss",key,"sub",identity,"nbf",now-5,"exp",now+120,"video",grant)));
        String message=header+"."+claims;
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        return message+"."+encoder.encodeToString(mac.doFinal(message.getBytes(StandardCharsets.US_ASCII)));
    }
}
