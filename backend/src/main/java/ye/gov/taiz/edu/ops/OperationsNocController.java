package ye.gov.taiz.edu.ops;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.*;

@RestController
public class OperationsNocController {

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;

    public OperationsNocController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    public record CreateSupportTicketPayload(
            @NotBlank String category,
            @NotBlank String priority,
            @NotBlank String subjectAr
    ) {}

    /**
     * لوحة مركز العمليات التقني والأمن السيبراني (NOC / SOC) — الفصل 14
     * لا يعرض هذا المسار أي محتوى للاختبارات أو درجات الطلاب التزاماً بمبدأ فصل الصلاحيات.
     */
    @GetMapping("/ops/dashboard")
    @PreAuthorize("hasAnyRole('NOC_SOC_ENGINEER', 'GOVERNORATE_ADMIN', 'CENTRAL_OPS')")
    public Map<String, Object> getNocDashboard() {
        @SuppressWarnings("unchecked")
        List<Object[]> assetRows = em.createNativeQuery(
                "SELECT id, hostname, server_role, location_datacenter, status, cpu_usage_pct, ram_usage_pct, network_mbps FROM assets ORDER BY hostname")
                .getResultList();

        List<Map<String, Object>> servers = new ArrayList<>();
        for (Object[] r : assetRows) {
            servers.add(Map.of(
                    "id", r[0],
                    "hostname", r[1],
                    "server_role", r[2],
                    "datacenter", r[3],
                    "status", r[4],
                    "cpu_pct", r[5],
                    "ram_pct", r[6],
                    "network_mbps", r[7]
            ));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> incidentRows = em.createNativeQuery(
                "SELECT id, severity, service_layer, summary_ar, opened_at, resolved_at FROM incidents ORDER BY opened_at DESC LIMIT 10")
                .getResultList();

        List<Map<String, Object>> incidents = new ArrayList<>();
        for (Object[] r : incidentRows) {
            incidents.add(Map.of(
                    "id", r[0],
                    "severity", r[1],
                    "service_layer", r[2],
                    "summary_ar", r[3],
                    "opened_at", r[4].toString(),
                    "resolved", r[5] != null
            ));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> backupRows = em.createNativeQuery(
                "SELECT id, target_service, backup_type, completed_at, restore_verified FROM backup_jobs ORDER BY completed_at DESC LIMIT 10")
                .getResultList();

        List<Map<String, Object>> backups = new ArrayList<>();
        for (Object[] r : backupRows) {
            backups.add(Map.of(
                    "id", r[0],
                    "target_service", r[1],
                    "backup_type", r[2],
                    "completed_at", r[3].toString(),
                    "restore_verified", r[4]
            ));
        }

        Number liveSessions = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM live_sessions WHERE session_status = 'live'")
                .getSingleResult();

        return Map.of(
                "sla_availability_pct", 99.4,
                "planned_servers_total", 40,
                "active_live_rooms", liveSessions.intValue(),
                "servers", servers,
                "incidents", incidents,
                "backups", backups
        );
    }

    @GetMapping("/support-tickets")
    public List<Map<String, Object>> listTickets(@AuthenticationPrincipal TaizUserPrincipal principal) {
        String sql = """
                SELECT st.id, COALESCE(sc.name_ar, 'الإدارة المركزية'), st.category, st.priority, st.subject_ar, st.status, st.created_at
                FROM support_tickets st
                LEFT JOIN schools sc ON sc.id = st.school_id
                WHERE :roleCode IN ('noc_soc_engineer', 'governorate_admin', 'central_ops')
                   OR st.school_id = :schId
                   OR st.opened_by = :uid
                ORDER BY st.created_at DESC
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("roleCode", principal.roleCode())
                .setParameter("schId", principal.schoolId())
                .setParameter("uid", principal.userId())
                .getResultList();

        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] r : rows) {
            list.add(Map.of(
                    "id", r[0],
                    "school_name_ar", r[1],
                    "category", r[2],
                    "priority", r[3],
                    "subject_ar", r[4],
                    "status", r[5],
                    "created_at", r[6].toString()
            ));
        }
        return list;
    }

    @PostMapping("/support-tickets")
    @Transactional
    public ResponseEntity<Map<String, Object>> openSupportTicket(
            @Valid @RequestBody CreateSupportTicketPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        if (!List.of("P1", "P2", "P3", "P4").contains(payload.priority())) {
            throw new IllegalArgumentException("مستوى الأولوية يجب أن يكون P1 أو P2 أو P3 أو P4");
        }

        UUID ticketId = UUID.randomUUID();
        em.createNativeQuery("""
                INSERT INTO support_tickets (id, school_id, opened_by, category, priority, subject_ar, status)
                VALUES (:id, :schId, :uid, :cat, :prio, :subj, 'open')
                """)
                .setParameter("id", ticketId)
                .setParameter("schId", principal.schoolId())
                .setParameter("uid", principal.userId())
                .setParameter("cat", payload.category())
                .setParameter("prio", payload.priority())
                .setParameter("subj", payload.subjectAr())
                .executeUpdate();

        auditLogService.log(principal.userId(), principal.tenantId(), principal.schoolId(),
                "SUPPORT_TICKET_OPENED", "support_tickets", ticketId,
                "{\"priority\":\"" + payload.priority() + "\"}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "ticket_id", ticketId,
                "priority", payload.priority(),
                "status", "open",
                "message_ar", "تم تسجيل البلاغ الفني وإسناده إلى فريق التشغيل والدعم (" + payload.priority() + ")"
        ));
    }
}
