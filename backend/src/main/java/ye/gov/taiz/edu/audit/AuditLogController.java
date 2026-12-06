package ye.gov.taiz.edu.audit;

import org.springframework.beans.factory.annotation.Value;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/audit-logs")
public class AuditLogController {

    @Value("${taiz.database.tidb:false}")
    private boolean tidb;

    @PersistenceContext
    private EntityManager em;

    @GetMapping
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN', 'CENTRAL_OPS', 'NOC_SOC_ENGINEER')")
    public List<Map<String, Object>> recentAuditLogs() {
        String sql = """
                SELECT al.id, COALESCE(u.username, 'system') AS actor, al.action_code,
                       al.target_table, CAST(al.new_values AS %s), al.created_at
                FROM audit_logs al
                LEFT JOIN users u ON u.id = al.actor_user_id
                ORDER BY al.created_at DESC
                LIMIT 30
                """.formatted(tidb ? "CHAR CHARACTER SET utf8mb4" : "text");
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql).getResultList();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] r : rows) {
            list.add(Map.of(
                    "id", r[0],
                    "actor_username", r[1],
                    "action_code", r[2],
                    "target_table", r[3],
                    "details", r[4] != null ? r[4] : "{}",
                    "created_at", r[5].toString()
            ));
        }
        return list;
    }
}
