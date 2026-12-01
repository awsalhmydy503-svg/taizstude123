package ye.gov.taiz.edu.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long expirationMs;

    public JwtTokenProvider(
            @Value("${taiz.jwt.secret}") String secret,
            @Value("${taiz.jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(TaizUserPrincipal principal) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        var builder = Jwts.builder()
                .subject(principal.userId().toString())
                .claim("username", principal.username())
                .claim("full_name_ar", principal.fullNameAr())
                .claim("role_code", principal.roleCode())
                .claim("tenant_id", principal.tenantId().toString())
                .issuedAt(now)
                .expiration(expiry);

        if (principal.districtId() != null) {
            builder.claim("district_id", principal.districtId().toString());
        }
        if (principal.schoolId() != null) {
            builder.claim("school_id", principal.schoolId().toString());
        }

        return builder.signWith(key).compact();
    }

    public TaizUserPrincipal parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String distStr = claims.get("district_id", String.class);
        String schStr = claims.get("school_id", String.class);

        return new TaizUserPrincipal(
                UUID.fromString(claims.getSubject()),
                claims.get("username", String.class),
                claims.get("full_name_ar", String.class),
                claims.get("role_code", String.class),
                UUID.fromString(claims.get("tenant_id", String.class)),
                distStr != null ? UUID.fromString(distStr) : null,
                schStr != null ? UUID.fromString(schStr) : null
        );
    }
}
