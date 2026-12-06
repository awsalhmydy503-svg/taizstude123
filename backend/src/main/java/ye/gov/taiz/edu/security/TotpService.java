package ye.gov.taiz.edu.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
public class TotpService {
    private final JdbcTemplate db;
    private final String encryptionKey;
    @Value("${taiz.database.tidb:false}")
    private boolean tidb;
    public TotpService(JdbcTemplate db,@Value("${taiz.security.mfa-key:}") String encryptionKey) {
        this.db=db;this.encryptionKey=encryptionKey;
    }
    public static String code(byte[] secret,long step) throws java.security.GeneralSecurityException {
        Mac mac=Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret,"HmacSHA1"));
        byte[] h=mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
        int i=h[h.length-1]&15;
        int v=((h[i]&127)<<24)|((h[i+1]&255)<<16)|((h[i+2]&255)<<8)|(h[i+3]&255);
        return String.format(Locale.ROOT,"%06d",v%1000000);
    }
    private byte[] decrypt(UUID user,String encoded) throws java.security.GeneralSecurityException {
        byte[] key=Base64.getDecoder().decode(encryptionKey);
        if(key.length!=32||encoded==null||!encoded.startsWith("v1:"))throw new java.security.GeneralSecurityException("MFA not provisioned");
        byte[] data=Base64.getDecoder().decode(encoded.substring(3));
        if(data.length<29)throw new java.security.GeneralSecurityException("Invalid ciphertext");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(data,0,12)));
        cipher.updateAAD(user.toString().getBytes(StandardCharsets.UTF_8));
        return cipher.doFinal(Arrays.copyOfRange(data,12,data.length));
    }
    public boolean verifyAndConsume(UUID user,String encoded,String supplied) {
        if(supplied==null||!supplied.matches("[0-9]{6}"))return false;
        byte[] secret=null;
        try {
            secret=decrypt(user,encoded);
            if(secret.length<20)return false;
            long current=Instant.now().getEpochSecond()/30;
            for(long step=current-1;step<=current+1;step++){
                if(MessageDigest.isEqual(code(secret,step).getBytes(StandardCharsets.US_ASCII),supplied.getBytes(StandardCharsets.US_ASCII))){
                    return db.update("""
                        UPDATE users SET mfa_last_step=? WHERE id=? AND mfa_enabled
                          AND mfa_secret_encrypted=? AND (mfa_last_step IS NULL OR mfa_last_step<?)
                        """,step,tidb ? user.toString() : user,encoded,step)==1;
                }
            }
            return false;
        }catch(java.security.GeneralSecurityException|IllegalArgumentException e){return false;}
        finally{if(secret!=null)Arrays.fill(secret,(byte)0);}
    }
}
