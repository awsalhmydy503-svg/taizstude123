package ye.gov.taiz.edu.attendance;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class AttendanceReportPeriodTest {
 @Test void weekStartsSaturday(){
  var dates=AttendanceReportController.dates(LocalDate.of(2026,12,7),"week");
  assertEquals(LocalDate.of(2026,12,5),dates[0]);assertEquals(LocalDate.of(2026,12,12),dates[1]);
 }
 @Test void monthUsesExclusiveNextMonth(){
  var dates=AttendanceReportController.dates(LocalDate.of(2028,2,20),"month");
  assertEquals(LocalDate.of(2028,2,1),dates[0]);assertEquals(LocalDate.of(2028,3,1),dates[1]);
 }
 @Test void invalidPeriodRejected(){assertThrows(IllegalArgumentException.class,()->AttendanceReportController.dates(LocalDate.now(),"year"));}
}
