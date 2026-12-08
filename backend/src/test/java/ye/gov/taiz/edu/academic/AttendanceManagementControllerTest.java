package ye.gov.taiz.edu.academic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttendanceManagementControllerTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final ActiveRoleService roles=mock(ActiveRoleService.class);
    private final AttendanceManagementController controller=new AttendanceManagementController(db,roles);
    private final UUID user=UUID.randomUUID(), tenant=UUID.randomUUID(), district=UUID.randomUUID(),
        school=UUID.randomUUID(), session=UUID.randomUUID(), section=UUID.randomUUID(), year=UUID.randomUUID(),
        student=UUID.randomUUID(), record=UUID.randomUUID();
    private final TaizUserPrincipal lecturer=new TaizUserPrincipal(user,"synthetic","اختبار","lecturer",tenant,district,school);
    @BeforeEach void setup(){when(roles.isActive(lecturer)).thenReturn(true);}
    private void sessionWith(String status){
        when(db.queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session)))
            .thenReturn(List.of(Map.of("class_section_id",section,"academic_year_id",year,"session_status",status)));
    }
    private void studentInScope(boolean allowed){
        when(db.queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(school),eq(tenant),eq(section),eq(year),eq(student)))
            .thenReturn(allowed);
    }
    private AttendanceManagementController.Mark mark(String status,String expected){
        return new AttendanceManagementController.Mark(student,status,expected);
    }
    @Test void deniedRolesAndInactiveUsersCannotReachDatabase(){
        var guardian=new TaizUserPrincipal(user,"synthetic","اختبار","guardian",tenant,district,school);
        assertThrows(TenantAccessException.class,()->controller.sessions(guardian));
        when(roles.isActive(lecturer)).thenReturn(false);
        assertThrows(TenantAccessException.class,()->controller.sessions(lecturer));
        verifyNoInteractions(db);
    }
    @Test void crossSchoolOrUnassignedSessionIsRejected(){
        when(db.queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session))).thenReturn(List.of());
        assertThrows(TenantAccessException.class,()->controller.mark(session,lecturer,mark("present",null)));
        verify(db).queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session));
        verifyNoMoreInteractions(db);
    }
    @Test void liveLessonCannotRecordAbsenceOrExcuse(){
        sessionWith("live");
        for(String status:List.of("absent","excused")){
            var e=assertThrows(ResponseStatusException.class,()->controller.mark(session,lecturer,mark(status,null)));
            assertEquals(400,e.getStatusCode().value());
        }
        verify(db,times(2)).queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session));
        verifyNoMoreInteractions(db);
    }
    @Test void studentOutsideRosterCannotBeMarked(){
        sessionWith("ended");studentInScope(false);
        assertThrows(TenantAccessException.class,()->controller.mark(session,lecturer,mark("absent",null)));
        verify(db).queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session));
        verify(db).queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(school),eq(tenant),eq(section),eq(year),eq(student));
        verifyNoMoreInteractions(db);
    }
    @Test void staleStatusRejectedWithoutWrite(){
        sessionWith("ended");studentInScope(true);
        when(db.queryForList(contains("SELECT id,status FROM attendance_records"),eq(student),eq(session),eq(school)))
            .thenReturn(List.of(Map.of("id",record,"status","present")));
        var e=assertThrows(ResponseStatusException.class,()->controller.mark(session,lecturer,mark("absent",null)));
        assertEquals(409,e.getStatusCode().value());
        verify(db).queryForList(contains("FOR UPDATE OF ls"),eq(school),eq(tenant),eq("lecturer"),eq(user),eq(session));
        verify(db).queryForObject(contains("SELECT EXISTS"),eq(Boolean.class),eq(school),eq(tenant),eq(section),eq(year),eq(student));
        verify(db).queryForList(contains("SELECT id,status FROM attendance_records"),eq(student),eq(session),eq(school));
        verifyNoMoreInteractions(db);
    }
    @Test void validMarkWritesAndAudits(){
        sessionWith("ended");studentInScope(true);
        when(db.queryForList(contains("SELECT id,status FROM attendance_records"),eq(student),eq(session),eq(school))).thenReturn(List.of());
        when(db.queryForObject(contains("INSERT INTO attendance_records"),eq(UUID.class),eq(student),eq(school),eq(session),eq("absent"))).thenReturn(record);
        assertEquals("absent",controller.mark(session,lecturer,mark("absent",null)).get("status"));
        verify(db).update(contains("ATTENDANCE_MARKED"),eq(user),eq(tenant),eq(school),eq(record),isNull(),eq("absent"));
    }
}
