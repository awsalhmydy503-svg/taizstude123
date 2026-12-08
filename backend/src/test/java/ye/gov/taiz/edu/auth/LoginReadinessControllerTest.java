package ye.gov.taiz.edu.auth;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginReadinessControllerTest {
    @Test void databaseAndRedisMustBothRespond() {
        var db=mock(JdbcTemplate.class);
        var factory=mock(RedisConnectionFactory.class);
        var connection=mock(RedisConnection.class);
        when(db.queryForObject("SELECT 1",Integer.class)).thenReturn(1);
        when(factory.getConnection()).thenReturn(connection);
        when(connection.ping()).thenReturn("PONG");
        var response=new LoginReadinessController(db,factory).readiness();
        assertEquals(200,response.getStatusCode().value());
        assertEquals("UP",response.getBody().get("status"));
        assertEquals("no-store",response.getHeaders().getCacheControl());
        verify(connection).close();
    }
    @Test void redisFailureDoesNotExposeDetails() {
        var db=mock(JdbcTemplate.class);
        var factory=mock(RedisConnectionFactory.class);
        when(db.queryForObject("SELECT 1",Integer.class)).thenReturn(1);
        when(factory.getConnection()).thenThrow(new IllegalStateException("private host"));
        var response=new LoginReadinessController(db,factory).readiness();
        assertEquals(503,response.getStatusCode().value());
        assertEquals(java.util.Map.of("status","DOWN"),response.getBody());
    }
    @Test void databaseFailureDoesNotTryRedis() {
        var db=mock(JdbcTemplate.class);
        var factory=mock(RedisConnectionFactory.class);
        when(db.queryForObject("SELECT 1",Integer.class)).thenThrow(new IllegalStateException("private database"));
        var response=new LoginReadinessController(db,factory).readiness();
        assertEquals(503,response.getStatusCode().value());
        verifyNoInteractions(factory);
    }
}
