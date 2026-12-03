package ye.gov.taiz.edu;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.streaming.StreamingClassroomController;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * اختبار العزل الصفي للمدارس (المرحلة الثانية):
 * يثبت أن القاعة الصفية الخاصة بمدرسة الثورة (A) محمية ولا يستطيع طالب من مدرسة أخرى (B) دخولها.
 */
class SchoolClassroomIsolationTest {

    @Test
    void studentFromAnotherSchoolCannotJoinPrivateSchoolClassroom() {
        EntityManager em = Mockito.mock(EntityManager.class);
        AuditLogService audit = Mockito.mock(AuditLogService.class);
        StreamingClassroomController controller = new StreamingClassroomController(
                audit, "http://localhost:8888", "http://localhost:8889"
        );
        ReflectionTestUtils.setField(controller, "em", em);

        UUID tenantId = UUID.randomUUID();
        UUID districtA = UUID.randomUUID();
        UUID districtB = UUID.randomUUID();
        UUID schoolA = UUID.randomUUID();
        UUID schoolB = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();
        UUID sectionId = UUID.randomUUID();
        UUID lecturerUserId = UUID.randomUUID();

        Query mockQuery = Mockito.mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.setParameter(anyString(), Mockito.any())).thenReturn(mockQuery);

        Object[] sessionRow = new Object[]{
                sessionId, classroomId, schoolA, sectionId,
                "school", "ROOM-TZ01-G09A-MATH", "الرياضيات - الصف التاسع (أ)", "live", lecturerUserId
        };
        when(mockQuery.getResultList()).thenReturn(List.<Object[]>of(sessionRow));

        TaizUserPrincipal studentFromSchoolB = new TaizUserPrincipal(
                UUID.randomUUID(), "student.shaab", "طارق الأغبري",
                "student", tenantId, districtB, schoolB
        );

        assertThrows(TenantAccessException.class, () ->
                controller.joinLiveSession(sessionId, false, studentFromSchoolB)
        );
        Mockito.verify(mockQuery, Mockito.never()).executeUpdate();
        Mockito.verify(em, Mockito.times(1)).createNativeQuery(anyString());
    }
}
