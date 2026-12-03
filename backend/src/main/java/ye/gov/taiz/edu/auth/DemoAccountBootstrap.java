package ye.gov.taiz.edu.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

@Component
@ConditionalOnProperty(name="taiz.demo.bootstrap.enabled",havingValue="true")
public class DemoAccountBootstrap implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final String password, secret, key;
    private final boolean isolated;
    public DemoAccountBootstrap(JdbcTemplate db, PasswordEncoder encoder,
        @Value("${TAIZ_DEMO_PASSWORD:}") String password,
        @Value("${TAIZ_DEMO_TOTP_SECRET_BASE64:}") String secret,
        @Value("${taiz.security.mfa-key:}") String key,
        @Value("${TAIZ_DEMO_ISOLATED_DATABASE:false}") boolean isolated) {
        this.db=db;this.encoder=encoder;this.password=password;this.secret=secret;this.key=key;this.isolated=isolated;
    }
    @Override @Transactional(rollbackFor=Exception.class)
    public void run(ApplicationArguments args) throws Exception {
        if(!isolated) throw new IllegalStateException("Demo bootstrap requires an explicitly isolated database");
        if(!"taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class)))
            throw new IllegalStateException("Demo bootstrap is restricted to the designated preview database");
        db.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(72419021)) AS demo_lock",Integer.class);
        // Never overwrite a real or previously provisioned account.
        var existing=db.queryForList("SELECT t.code FROM users u JOIN tenants t ON t.id=u.tenant_id WHERE u.username='demo.taiz'",String.class);
        if(!existing.isEmpty()) {
            if(existing.size()!=1 || !"TAIZ-DEMO".equals(existing.get(0))) throw new IllegalStateException("Demo username conflict");
            return;
        }
        int bytes=password.getBytes(StandardCharsets.UTF_8).length;
        if(bytes<24 || bytes>72 || password.chars().distinct().count()<12)
            throw new IllegalStateException("A strong private demo password is required");
        UUID tenant=UUID.randomUUID(), district=UUID.randomUUID(), school=UUID.randomUUID(), user=UUID.randomUUID();
        String encrypted=encrypt(user,secret,key);
        db.update("INSERT INTO tenants(id,code,name_ar,name_en) VALUES (?,'TAIZ-DEMO','بيئة عرض اصطناعية','Synthetic demo')",tenant);
        db.update("INSERT INTO districts(id,tenant_id,code,name_ar) VALUES (?,?,'TAIZ-DEMO-D','مديرية العرض')",district,tenant);
        db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES (?,?,?,'TAIZ-DEMO-S','مدرسة العرض','model','combined','active')",school,tenant,district);
        db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,mfa_enabled,mfa_secret_encrypted,account_status) VALUES (?,?,?,?,'demo.taiz','مستخدم العرض التجريبي',?,true,?,'active')",user,tenant,district,school,encoder.encode(password),encrypted);
        grant(user,tenant,"governorate","governorate_admin","central_ops","exam_committee","noc_soc_engineer");
        grant(user,district,"district","district_director","supervisor");
        grant(user,school,"school","school_principal","lecturer");
        grant(user,user,"self","student","guardian");
    }
    private void grant(UUID user,UUID scope,String type,String... roles) {
        for(String role:roles) {
            if(db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,?,? FROM roles WHERE code=?",user,type,scope,role)!=1)
                throw new IllegalStateException("Required demo role is missing");
        }
    }
    static String encrypt(UUID user,String secret,String key) throws java.security.GeneralSecurityException {
        byte[] raw=Base64.getDecoder().decode(secret), aes=Base64.getDecoder().decode(key);
        try {
            if(raw.length<20 || aes.length!=32) throw new java.security.GeneralSecurityException("Invalid MFA configuration");
            byte[] iv=new byte[12];new SecureRandom().nextBytes(iv);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,iv));
            cipher.updateAAD(user.toString().getBytes(StandardCharsets.UTF_8));
            byte[] encrypted=cipher.doFinal(raw);
            byte[] data=Arrays.copyOf(iv,iv.length+encrypted.length);
            System.arraycopy(encrypted,0,data,iv.length,encrypted.length);
            return "v1:"+Base64.getEncoder().encodeToString(data);
        } finally {Arrays.fill(raw,(byte)0);Arrays.fill(aes,(byte)0);}
    }
}
