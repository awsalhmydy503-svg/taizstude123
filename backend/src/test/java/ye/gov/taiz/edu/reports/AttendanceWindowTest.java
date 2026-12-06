package ye.gov.taiz.edu.reports;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class AttendanceWindowTest {
 @Test void allHasNoBounds() {
   var w=LearningReportController.attendanceWindow("all",LocalDate.of(2026,12,7));
   assertNull(w.start()); assertNull(w.end());
 }
 @Test void dayUsesYemenOffsetAndExclusiveEnd() {
   var w=LearningReportController.attendanceWindow("day",LocalDate.of(2026,12,7));
   assertEquals(OffsetDateTime.parse("2026-12-07T00:00:00+03:00"),w.start());
   assertEquals(w.start().plusDays(1),w.end());
 }
 @Test void weekStartsSaturday() {
   var w=LearningReportController.attendanceWindow("week",LocalDate.of(2026,12,7));
   assertEquals(LocalDate.of(2026,12,5),w.start().toLocalDate());
   assertEquals(LocalDate.of(2026,12,12),w.end().toLocalDate());
 }
 @Test void monthHandlesYearBoundary() {
   var w=LearningReportController.attendanceWindow("month",LocalDate.of(2026,12,31));
   assertEquals(LocalDate.of(2026,12,1),w.start().toLocalDate());
   assertEquals(LocalDate.of(2027,1,1),w.end().toLocalDate());
 }
 @Test void invalidPeriodRejected() {
   assertThrows(ResponseStatusException.class,()->LearningReportController.attendanceWindow("invalid",LocalDate.of(2026,12,7)));
 }
}
