package ye.gov.taiz.edu;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.exams.ExamController;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * اختبار فصل الواجبات في الاختبارات (الفصل 13.2 و 27 من SDD V2.0):
 * يثبت أن منشئ الاختبار لا يستطيع اعتماد اختباره بنفسه.
 */
class ExamSeparationOfDutiesTest {

    @Test
    void examCreatorCannotApproveOwnExam() {
        EntityManager em = Mockito.mock(EntityManager.class);
        AuditLogService audit = Mockito.mock(AuditLogService.class);
        ExamController controller = new ExamController(audit);
        ReflectionTestUtils.setField(controller, "em", em);

        UUID examId = UUID.randomUUID();
        UUID schoolId = UUID.randomUUID();
        UUID creatorUserId = UUID.randomUUID();

        Query mockQuery = Mockito.mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.setParameter(Mockito.anyInt(), Mockito.any())).thenReturn(mockQuery);

        Object[] examRow = new Object[]{
                examId, schoolId, "school", creatorUserId, "اختبار الفيزياء الشهري"
        };
        when(mockQuery.getResultList()).thenReturn(List.<Object[]>of(examRow));

        TaizUserPrincipal sameCreatorTryingToApprove = new TaizUserPrincipal(
                creatorUserId, "principal.thawra", "مدير المدرسة",
                "school_principal", UUID.randomUUID(), UUID.randomUUID(), schoolId
        );

        assertThrows(TenantAccessException.class, () ->
                controller.approveExam(examId, sameCreatorTryingToApprove)
        );
    }
}
