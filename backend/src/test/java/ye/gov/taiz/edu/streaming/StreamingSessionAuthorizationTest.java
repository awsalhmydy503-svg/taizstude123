package ye.gov.taiz.edu.streaming;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class StreamingSessionAuthorizationTest {
    @Test void noSessionUpdateWhenManagerIsOutsideScope() {
        var em=mock(EntityManager.class);
        var q=mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(q);
        when(q.setParameter(anyString(),any())).thenReturn(q);
        when(q.getResultList()).thenReturn(List.of());
        var c=new StreamingClassroomController(mock(AuditLogService.class),"http://localhost:8888","http://localhost:8889");
        ReflectionTestUtils.setField(c,"em",em);
        var p=new TaizUserPrincipal(UUID.randomUUID(),"test","اختبار","lecturer",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        UUID session=UUID.randomUUID();
        assertThrows(TenantAccessException.class,()->c.startSession(session,p));
        assertThrows(TenantAccessException.class,()->c.endSession(session,p));
        verify(q,never()).executeUpdate();
        verify(em,times(2)).createNativeQuery(contains("FOR UPDATE OF ls"));
        verify(em,never()).createNativeQuery(contains("FOR SHARE OF ls"));
    }

    private TaizUserPrincipal principal(String role,UUID user,UUID tenant,UUID school){
        return new TaizUserPrincipal(user,"test","اختبار",role,tenant,UUID.randomUUID(),school);
    }
    @Test void joinScopeMatchesScheduleAndRejectsUnassignedTeachers(){
        UUID user=UUID.randomUUID(),tenant=UUID.randomUUID(),school=UUID.randomUUID(),section=UUID.randomUUID(),other=UUID.randomUUID();
        var teacher=principal("lecturer",user,tenant,school);
        var student=principal("student",user,tenant,school);
        var manager=principal("school_principal",user,tenant,school);
        assertDoesNotThrow(()->StreamingClassroomController.requireJoinScope(teacher,"school",school,section,user));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(teacher,"school",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(teacher,"school",other,section,user));
        assertDoesNotThrow(()->StreamingClassroomController.requireJoinScope(teacher,"central_shared",null,null,user));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(teacher,"central_shared",null,null,other));
        assertDoesNotThrow(()->StreamingClassroomController.requireJoinScope(student,"school",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(student,"school",other,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(student,"school",school,null,other));
        assertDoesNotThrow(()->StreamingClassroomController.requireJoinScope(student,"central_shared",null,null,other));
        assertDoesNotThrow(()->StreamingClassroomController.requireJoinScope(manager,"school",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(manager,"central_shared",null,null,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(student,"unknown",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(null,"school",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(principal("guardian",user,tenant,school),"school",school,section,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(principal("student",user,tenant,null),"central_shared",null,null,other));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(principal("lecturer",user,null,school),"school",school,section,user));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(principal("lecturer",null,tenant,school),"school",school,section,user));
        assertThrows(TenantAccessException.class,()->StreamingClassroomController.requireJoinScope(principal(null,user,tenant,school),"school",school,section,user));
    }
    @Test void unassignedTeacherJoinDoesNotWriteAttendanceOrParticipants(){
        var em=mock(EntityManager.class);
        var q=mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(q);
        when(q.setParameter(anyString(),any())).thenReturn(q);
        UUID user=UUID.randomUUID(),tenant=UUID.randomUUID(),school=UUID.randomUUID(),section=UUID.randomUUID(),session=UUID.randomUUID();
        when(q.getResultList()).thenReturn(java.util.Collections.singletonList(new Object[]{session,UUID.randomUUID(),school,section,"school","ROOM-test","حصة","live",UUID.randomUUID()}));
        var c=new StreamingClassroomController(mock(AuditLogService.class),"http://localhost:8888","http://localhost:8889");
        ReflectionTestUtils.setField(c,"em",em);
        assertThrows(TenantAccessException.class,()->c.joinLiveSession(session,false,principal("lecturer",user,tenant,school)));
        verify(q,never()).executeUpdate();
        verify(em).createNativeQuery(contains("FOR SHARE OF ls"));
        verify(em,never()).createNativeQuery(contains("FOR UPDATE OF ls"));
    }
}
