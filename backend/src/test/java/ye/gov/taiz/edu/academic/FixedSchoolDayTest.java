package ye.gov.taiz.edu.academic;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FixedSchoolDayTest {
 @Test void startsAtEightAndFollowsPeriodCount(){
  var p=new TimetableService.DayPeriod(UUID.randomUUID(),UUID.randomUUID());
  var section=UUID.randomUUID();
  var four=TimetableService.expandDay(new TimetableService.FixedDay(section,"saturday",45,Collections.nCopies(4,p)));
  assertEquals("08:00",four.getFirst().startTime());
  assertEquals("11:00",four.getLast().endTime());
  assertEquals(4,four.getLast().periodNumber());
  var seven=TimetableService.expandDay(new TimetableService.FixedDay(section,"sunday",45,Collections.nCopies(7,p)));
  assertEquals("13:15",seven.getLast().endTime());
  assertThrows(IllegalArgumentException.class,()->TimetableService.expandDay(new TimetableService.FixedDay(section,"saturday",45,Collections.nCopies(8,p))));
 }
}
