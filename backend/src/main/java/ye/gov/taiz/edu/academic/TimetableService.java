package ye.gov.taiz.edu.academic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@Service
public class TimetableService {
    private final JdbcTemplate db;
    private final SchoolManagementController management;
    private final AuditLogService audit;
    public TimetableService(JdbcTemplate db,SchoolManagementController management,AuditLogService audit){
        this.db=db;this.management=management;this.audit=audit;
    }

    public static void validate(AcademicController.CreateTimetableSlotPayload req){
        if(req==null || req.classSectionId()==null || req.courseId()==null || req.teacherId()==null ||
           req.dayOfWeek()==null || !List.of("saturday","sunday","monday","tuesday","wednesday","thursday").contains(req.dayOfWeek())
           || req.periodNumber()<1 || req.periodNumber()>8 ||
           req.startTime()==null || req.endTime()==null ||
           !req.startTime().matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]") ||
           !req.endTime().matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]") ||
           req.startTime().compareTo(req.endTime())>=0)
            throw new IllegalArgumentException("تحقق من اليوم ورقم الحصة ووقت البداية والنهاية");
    }

    public record DayPeriod(UUID courseId,UUID teacherId){}
    public record FixedDay(UUID classSectionId,String dayOfWeek,int lessonMinutes,List<DayPeriod> periods){}

    static List<AcademicController.CreateTimetableSlotPayload> expandDay(FixedDay day){
        if(day==null||day.classSectionId()==null||day.periods()==null||day.periods().isEmpty()||
            day.periods().size()>7||day.lessonMinutes()<15||day.lessonMinutes()>90)
            throw new IllegalArgumentException("حدد شعبة ويومًا ومن حصة إلى سبع حصص بمدة بين 15 و90 دقيقة");
        var result=new ArrayList<AcademicController.CreateTimetableSlotPayload>();
        var start=java.time.LocalTime.of(8,0);
        for(int i=0;i<day.periods().size();i++){
            DayPeriod p=day.periods().get(i);
            if(p==null)throw new IllegalArgumentException("اختر مقررًا ومعلمًا لكل حصة");
            var end=start.plusMinutes(day.lessonMinutes());
            var slot=new AcademicController.CreateTimetableSlotPayload(day.classSectionId(),p.courseId(),p.teacherId(),
                day.dayOfWeek(),i+1,start.toString(),end.toString());
            validate(slot);
            result.add(slot);start=end;
        }
        return result;
    }

    @Transactional
    public Map<String,Object> createFixedDay(TaizUserPrincipal p,FixedDay day){
        var sid=management.scope(p,true);
        var slots=expandDay(day);
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM timetable_slots ts
              JOIN class_sections cs ON cs.id=ts.class_section_id AND cs.school_id=ts.school_id
              JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current AND ay.tenant_id=?
              WHERE ts.school_id=? AND ts.class_section_id=? AND ts.day_of_week=?)
            """,Boolean.class,p.tenantId(),sid,day.classSectionId(),day.dayOfWeek())))
            throw new IllegalArgumentException("توجد حصص لهذا اليوم والشعبة؛ لم يتم تعديل الجدول القائم");
        for(var slot:slots)create(p,slot);
        return Map.of("count",slots.size(),"message_ar","تم حفظ اليوم الدراسي الأسبوعي من الساعة الثامنة صباحًا");
    }

    @Transactional
    public Map<String,Object> create(TaizUserPrincipal p,AcademicController.CreateTimetableSlotPayload req){
        UUID sid=management.scope(p,true);
        validate(req);
        UUID id=UUID.randomUUID();
        int n=db.update("""
          INSERT INTO timetable_slots(id,school_id,class_section_id,course_id,teacher_id,day_of_week,period_number,start_time,end_time)
          SELECT ?,c.school_id,cs.id,c.id,t.id,?,?,?,?
          FROM courses c JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=c.school_id AND cs.academic_year_id=c.academic_year_id
          JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
          JOIN teacher_assignments ta ON ta.course_id=c.id
          JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
          JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.tenant_id=ay.tenant_id AND u.account_status='active'
          JOIN schools s ON s.id=c.school_id AND s.tenant_id=ay.tenant_id
          JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
          WHERE c.id=? AND cs.id=? AND t.id=? AND c.school_id=? AND ay.tenant_id=? AND c.is_active
            AND (s.education_stage='combined' OR s.education_stage=g.stage)
            AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.code='lecturer'
              AND ur.scope_type='school' AND ur.scope_id=s.id AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
            AND NOT EXISTS(SELECT 1 FROM timetable_slots ts JOIN class_sections sc ON sc.id=ts.class_section_id
              WHERE ts.school_id=c.school_id AND sc.academic_year_id=ay.id AND ts.day_of_week=?
                AND (ts.teacher_id=t.id OR ts.class_section_id=cs.id)
                AND (ts.period_number=? OR (ts.start_time<? AND ts.end_time>?)))
          """,id,req.dayOfWeek(),req.periodNumber(),req.startTime(),req.endTime(),
          req.courseId(),req.classSectionId(),req.teacherId(),sid,p.tenantId(),req.dayOfWeek(),req.periodNumber(),req.endTime(),req.startTime());
        if(n!=1)throw new IllegalArgumentException("تعارض في الجدول أو أن المعلم غير مسند للمقرر أو أن البيانات خارج نطاق المدرسة");
        audit.log(p.userId(),p.tenantId(),sid,"TIMETABLE_SLOT_CREATED","timetable_slots",id,"{}",null);
        return Map.of("id",id,"message_ar","تم حفظ الحصة في الجدول الأسبوعي");
    }
}
