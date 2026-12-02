package ye.gov.taiz.edu;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.supervision.SupervisionController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * اختبار عزل نطاق التوجيه والرقابة (الفصل 12 و 27 من SDD V2.0):
 * يثبت أن الموجه التربوي لا يستطيع تقييم مدرسة خارج نطاق تكليفه.
 */
class SupervisorScopeIsolationTest {

    @Test
    void supervisorCannotEvaluateUnassignedSchool() {
        EntityManager em = Mockito.mock(EntityManager.class);
        AuditLogService audit = Mockito.mock(AuditLogService.class);
        var roles=Mockito.mock(ye.gov.taiz.edu.security.ActiveRoleService.class);
        SupervisionController controller = new SupervisionController(audit,roles);
        ReflectionTestUtils.setField(controller, "em", em);

        UUID supervisorId = UUID.randomUUID();
        UUID unassignedSchoolId = UUID.randomUUID();

        Query supQuery = Mockito.mock(Query.class);
        Query assignQuery = Mockito.mock(Query.class);

        when(em.createNativeQuery("SELECT id FROM supervisors WHERE user_id = :uid")).thenReturn(supQuery);
        when(supQuery.setParameter(anyString(), Mockito.any())).thenReturn(supQuery);
        when(supQuery.getResultList()).thenReturn(List.of(supervisorId));

        when(em.createNativeQuery("SELECT COUNT(*) FROM supervisor_assignments sa JOIN schools s ON s.id=sa.school_id JOIN districts d ON d.id=s.district_id WHERE sa.supervisor_id=:supId AND sa.school_id=:schId AND s.tenant_id=:tenant AND s.district_id=:district AND s.status='active' AND d.tenant_id=s.tenant_id AND d.is_active"))
                .thenReturn(assignQuery);
        when(assignQuery.setParameter(anyString(), Mockito.any())).thenReturn(assignQuery);
        when(assignQuery.getSingleResult()).thenReturn(0);

        TaizUserPrincipal supervisor = new TaizUserPrincipal(
                UUID.randomUUID(), "supervisor.taiz", "موجه تربوي",
                "supervisor", UUID.randomUUID(), UUID.randomUUID(), null
        );

        when(roles.isActive(supervisor)).thenReturn(true);
        assertThrows(TenantAccessException.class, () ->
                controller.createInspectionVisit(
                        new SupervisionController.CreateInspectionVisitPayload(
                                unassignedSchoolId, "virtual", Map.of(), "توصية", ""
                        ),
                        supervisor
                )
        );
    }
}
