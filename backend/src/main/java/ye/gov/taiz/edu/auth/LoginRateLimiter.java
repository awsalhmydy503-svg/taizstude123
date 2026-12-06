package ye.gov.taiz.edu.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class LoginRateLimiter {
    public enum Decision { ALLOWED, LIMITED, UNAVAILABLE }

    // Atomic per-key counters with expiry; do not use a client-supplied forwarded IP.
    // Shared hash tag also keeps the two keys in one Redis Cluster slot.
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
        local ip=tonumber(redis.call('GET',KEYS[1]) or '0')
        local pair=tonumber(redis.call('GET',KEYS[2]) or '0')
        if ip>=tonumber(ARGV[1]) or pair>=tonumber(ARGV[2]) then return 0 end
        for i=1,2 do
          local n=redis.call('INCR',KEYS[i])
          if n==1 or redis.call('TTL',KEYS[i])<0 then
            redis.call('EXPIRE',KEYS[i],tonumber(ARGV[3]))
          end
        end
        return 1
        """, Long.class);

    private final StringRedisTemplate redis;
    public LoginRateLimiter(StringRedisTemplate redis) { this.redis=redis; }

    public Decision admit(String remoteAddress,String username) {
        if(remoteAddress==null || remoteAddress.isBlank() || username==null || username.isBlank())
            return Decision.UNAVAILABLE;
        try {
            String ip=hash(remoteAddress);
            String pair=hash(remoteAddress+String.valueOf((char)0)+username);
            Long result=redis.execute(RESERVE,List.of("taiz:login:{"+ip+"}:ip","taiz:login:{"+ip+"}:pair:"+pair),
                    "300","12","60");
            if(Long.valueOf(1).equals(result))return Decision.ALLOWED;
            if(Long.valueOf(0).equals(result))return Decision.LIMITED;
            return Decision.UNAVAILABLE;
        } catch(Exception ex) {
            return Decision.UNAVAILABLE;
        }
    }

    // Separate budget for public account applications/status checks; never consume login quotas.
    public Decision admitRegistration(String remoteAddress,String operation) {
        if(remoteAddress==null||remoteAddress.isBlank()||!List.of("submit","track","activate").contains(operation))return Decision.UNAVAILABLE;
        try {
            String ip=hash(remoteAddress);
            Long result=redis.execute(RESERVE,List.of("taiz:registration:{"+ip+"}:ip","taiz:registration:{"+ip+"}:"+operation),
                "60","track".equals(operation)?"60":"12","60");
            if(Long.valueOf(1).equals(result))return Decision.ALLOWED;
            if(Long.valueOf(0).equals(result))return Decision.LIMITED;
            return Decision.UNAVAILABLE;
        }catch(Exception ex){return Decision.UNAVAILABLE;}
    }

    private static String hash(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
