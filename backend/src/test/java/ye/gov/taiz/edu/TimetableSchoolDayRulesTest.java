package ye.gov.taiz.edu;

import org.junit.jupiter.api.Test;
import ye.gov.taiz.edu.academic.AcademicController.CreateTimetableSlotPayload;
import ye.gov.taiz.edu.academic.TimetableService;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class TimetableSchoolDayRulesTest {
    private CreateTimetableSlotPayload slot(int period,String start,String end){
        return new CreateTimetableSlotPayload(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
                "saturday",period,start,end);
    }

    @Test void acceptsFirstAndSeventhPeriod(){
        assertDoesNotThrow(()->TimetableService.validate(slot(1,"08:00","08:45")));
        assertDoesNotThrow(()->TimetableService.validate(slot(7,"12:30","13:15")));
    }

    @Test void rejectsEighthAndZeroPeriod(){
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(8,"13:15","14:00")));
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(0,"08:00","08:45")));
    }

    @Test void firstPeriodMustStartAtEight(){
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(1,"07:59","08:45")));
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(1,"08:01","08:45")));
    }

    @Test void laterPeriodMustStartAfterEightAndEndAfterStart(){
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(2,"08:00","08:45")));
        assertThrows(IllegalArgumentException.class,()->TimetableService.validate(slot(2,"08:45","08:45")));
    }
}
