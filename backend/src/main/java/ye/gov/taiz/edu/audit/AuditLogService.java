package ye.gov.taiz.edu.audit;

import org.springframework.beans.factory.annotation.Value;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuditLogService {

    @Value("${taiz.database.tidb:false}")
    private boolean tidb;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public void log(UUID actorUserId, UUID tenantId, UUID schoolId,
                    String actionCode, String targetTable, UUID targetId,
                    String newValuesJson, String ipAddress) {
        String payloadAndAddress = tidb ? ":newValues, :ip" : "CAST(:newValues AS jsonb), CAST(:ip AS inet)";
        String sql = "INSERT INTO audit_logs (actor_user_id, tenant_id, school_id, action_code, target_table, target_id, new_values, ip_address) " +
                     "VALUES (:actorId, :tenantId, :schoolId, :actionCode, :targetTable, :targetId, " + payloadAndAddress + ")";
        entityManager.createNativeQuery(sql)
                .setParameter("actorId", tidb && actorUserId != null ? actorUserId.toString() : actorUserId)
                .setParameter("tenantId", tidb && tenantId != null ? tenantId.toString() : tenantId)
                .setParameter("schoolId", tidb && schoolId != null ? schoolId.toString() : schoolId)
                .setParameter("actionCode", actionCode)
                .setParameter("targetTable", targetTable)
                .setParameter("targetId", tidb && targetId != null ? targetId.toString() : targetId)
                .setParameter("newValues", newValuesJson != null ? newValuesJson : "{}")
                .setParameter("ip", ipAddress != null ? ipAddress : "127.0.0.1")
                .executeUpdate();
    }
}
