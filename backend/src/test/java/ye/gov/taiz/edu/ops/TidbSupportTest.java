package ye.gov.taiz.edu.ops;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@EnabledIfEnvironmentVariable(named = "TAIZ_TEST_LOCAL_TIDB", matches = "true")
class TidbSupportTest {
    @Test
    void opensAndUpdatesScopedTicketUsingConnectorJ() {
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:14000/taiz_schema_fixture", "root", "");
        var db = new JdbcTemplate(source);
        var roles = new ActiveRoleService(db, new DemoAccountPolicy(false));
        var audit = mock(AuditLogService.class);
        var controller = new OperationsNocController(db, roles, audit);
        ReflectionTestUtils.setField(roles, "tidb", true);
        ReflectionTestUtils.setField(controller, "tidb", true);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            var principal = db.queryForObject("""
                    SELECT id,tenant_id,district_id,school_id FROM users WHERE username='fixture.user'
                    """, (row, i) -> new TaizUserPrincipal(UUID.fromString(row.getString(1)), "fixture.user",
                    "اختبار", "central_ops", UUID.fromString(row.getString(2)), UUID.fromString(row.getString(3)),
                    UUID.fromString(row.getString(4))));
            assertNotNull(principal);
            db.update("UPDATE users SET account_status='active' WHERE id=?", principal.userId().toString());
            db.update("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('central_ops','العمليات',1)");
            db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,'governorate',? FROM roles WHERE code='central_ops'",
                    principal.userId().toString(), principal.tenantId().toString());
            assertTrue(roles.isActive(principal));
            var wrongScope = new TaizUserPrincipal(principal.userId(), principal.username(), principal.fullNameAr(),
                    principal.roleCode(), UUID.randomUUID(), principal.districtId(), principal.schoolId());
            assertThrows(TenantAccessException.class, () -> controller.listTickets(wrongScope));
            // A genuine active operator from another tenant must not see or modify this tenant's tickets.
            String otherTenant = UUID.randomUUID().toString();
            String otherUser = UUID.randomUUID().toString();
            db.update("INSERT INTO tenants(id,code,name_ar) VALUES(?, 'TIDB_OTHER', 'مؤسسة ثانية')", otherTenant);
            db.update("INSERT INTO users(id,tenant_id,username,full_name_ar,password_hash,account_status) VALUES(?,?,'fixture.other.ops','مشغل آخر','!unusable','active')",
                    otherUser, otherTenant);
            db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,'governorate',? FROM roles WHERE code='central_ops'",
                    otherUser, otherTenant);
            var other = new TaizUserPrincipal(UUID.fromString(otherUser), "fixture.other.ops", "مشغل آخر",
                    "central_ops", UUID.fromString(otherTenant), null, null);
            assertTrue(roles.isActive(other));
            var response = controller.openSupportTicket(
                    new OperationsNocController.CreateSupportTicketPayload("school_network","P1","بلاغ اختبار"),principal);
            UUID ticket = (UUID) response.getBody().get("ticket_id");
            assertEquals(1, controller.listTickets(principal).size());
            assertEquals(1, ((Number)controller.getNocDashboard(principal).get("urgent_open")).intValue());
            var change = new OperationsNocController.Transition("assigned","تمت الإحالة",0);
            assertTrue(controller.listTickets(other).isEmpty());
            assertEquals(0L, ((Number)controller.getNocDashboard(other).get("urgent_open")).longValue());
            assertThrows(TenantAccessException.class, () -> controller.transition(ticket, change, other));
            controller.transition(ticket, change, principal);
            assertThrows(IllegalArgumentException.class, () -> controller.transition(ticket, change, principal));
            var finalTicket = controller.listTickets(principal).getFirst();
            assertEquals("assigned", finalTicket.get("status"));
            assertEquals(1, ((Number) finalTicket.get("revision")).intValue());
            assertEquals("تمت الإحالة", finalTicket.get("last_notes"));
            assertEquals(1L, db.queryForObject("SELECT COUNT(*) FROM support_ticket_history WHERE ticket_id=?", Long.class, ticket.toString()).longValue());
            verify(audit).log(principal.userId(), principal.tenantId(), principal.schoolId(),
                    "SUPPORT_TICKET_OPENED", "support_tickets", ticket, "{}", null);
            verify(audit).log(principal.userId(), principal.tenantId(), principal.schoolId(),
                    "SUPPORT_TICKET_TRANSITION", "support_tickets", ticket, "{}", null);
            db.update("UPDATE user_roles SET valid_until=CURRENT_TIMESTAMP(6) WHERE user_id=?", otherUser);
            assertFalse(roles.isActive(other));
            assertThrows(TenantAccessException.class, () -> controller.listTickets(other));
        });
    }
}
