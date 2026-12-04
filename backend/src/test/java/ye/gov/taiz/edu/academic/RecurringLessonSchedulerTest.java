package ye.gov.taiz.edu.academic;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class RecurringLessonSchedulerTest {
 @Test void disabledIsolationNeverQueriesOrSchedules(){
    var db=mock(JdbcTemplate.class);var service=mock(LessonSchedulingService.class);
    new RecurringLessonScheduler(db,service,false).generate();
    verifyNoInteractions(db,service);
 }
 @Test void refusesNonDemoDatabase(){
    var db=mock(JdbcTemplate.class);var service=mock(LessonSchedulingService.class);
    when(db.queryForObject("SELECT current_database()",String.class)).thenReturn("production");
    new RecurringLessonScheduler(db,service,true).generate();
    verify(db).queryForObject("SELECT current_database()",String.class);
    verifyNoMoreInteractions(db);verifyNoInteractions(service);
 }
}
