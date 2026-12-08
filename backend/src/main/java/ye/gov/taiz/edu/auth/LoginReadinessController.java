package ye.gov.taiz.edu.auth;

import java.util.Map;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public readiness for login; reports no connection details or account data. */
@RestController
public class LoginReadinessController {
    private final JdbcTemplate db;
    private final RedisConnectionFactory redis;
    public LoginReadinessController(JdbcTemplate db, RedisConnectionFactory redis) {
        this.db=db;
        this.redis=redis;
    }

    @GetMapping("/auth/readiness")
    public ResponseEntity<Map<String,String>> readiness() {
        try {
            if (!Integer.valueOf(1).equals(db.queryForObject("SELECT 1",Integer.class)))
                return unavailable();
            try (var connection=redis.getConnection()) {
                if (!"PONG".equalsIgnoreCase(connection.ping())) return unavailable();
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status","UP"));
        } catch (RuntimeException ex) {
            return unavailable();
        }
    }
    private static ResponseEntity<Map<String,String>> unavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .cacheControl(CacheControl.noStore()).body(Map.of("status","DOWN"));
    }
}
