package ye.gov.taiz.edu.audit;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuditLogService {

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public void log(UUID actorUserId, UUID tenantId, UUID schoolId,
                    String actionCode, String targetTable, UUID targetId,
                    String newValuesJson, String ipAddress) {
        String sql = "INSERT INTO audit_logs (actor_user_id, tenant_id, school_id, action_code, target_table, target_id, new_values, ip_address) " +
                     "VALUES (:actorId, :tenantId, :schoolId, :actionCode, :targetTable, :targetId, CAST(:newValues AS jsonb), CAST(:ip AS inet))";
        entityManager.createNativeQuery(sql)
                .setParameter("actorId", actorUserId)
                .setParameter("tenantId", tenantId)
                .setParameter("schoolId", schoolId)
                .setParameter("actionCode", actionCode)
                .setParameter("targetTable", targetTable)
                .setParameter("targetId", targetId)
                .setParameter("newValues", newValuesJson != null ? newValuesJson : "{}")
                .setParameter("ip", ipAddress != null ? ipAddress : "127.0.0.1")
                .executeUpdate();
    }
}
