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

@EnabledIfEnvironmentVariable(named = "TAIZ_TEST_LOCAL_TIDB", matches = "true")
class TidbSupportTest {
    @Test
    void opensAndUpdatesScopedTicketUsingConnectorJ() {
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:14000/taiz_schema_fixture", "root", "");
        var db = new JdbcTemplate(source);
        var roles = new ActiveRoleService(db, new DemoAccountPolicy(false));
        var controller = new OperationsNocController(db, roles, mock(AuditLogService.class));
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
            var response = controller.openSupportTicket(
                    new OperationsNocController.CreateSupportTicketPayload("school_network","P1","بلاغ اختبار"),principal);
            UUID ticket = (UUID) response.getBody().get("ticket_id");
            assertEquals(1, controller.listTickets(principal).size());
            assertEquals(1, ((Number)controller.getNocDashboard(principal).get("urgent_open")).intValue());
            var change = new OperationsNocController.Transition("assigned","تمت الإحالة",0);
            controller.transition(ticket, change, principal);
            assertThrows(IllegalArgumentException.class, () -> controller.transition(ticket, change, principal));
            assertEquals("assigned", controller.listTickets(principal).getFirst().get("status"));
        });
    }
}
