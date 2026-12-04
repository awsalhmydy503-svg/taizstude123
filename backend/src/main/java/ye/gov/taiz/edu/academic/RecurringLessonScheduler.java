package ye.gov.taiz.edu.academic;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnProperty(name="TAIZ_WEEKLY_AUTO_SCHEDULE",havingValue="true")
public class RecurringLessonScheduler {
    private static final Logger LOG=LoggerFactory.getLogger(RecurringLessonScheduler.class);
    private static final ZoneId ZONE=ZoneId.of("Asia/Aden");
    private final JdbcTemplate db;
    private final LessonSchedulingService scheduling;
    private final boolean isolated;
    public RecurringLessonScheduler(JdbcTemplate db,LessonSchedulingService scheduling,
       @org.springframework.beans.factory.annotation.Value("${TAIZ_DEMO_ISOLATED_DATABASE:false}") boolean isolated){
        this.db=db;this.scheduling=scheduling;this.isolated=isolated;
    }

    @Scheduled(initialDelay=30000,fixedDelay=300000)
    public void generate(){
        if(!isolated||!"taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class))){
            LOG.warn("Recurring lesson scheduler skipped: isolated demo database not confirmed");
            return;
        }
        LocalDate today=LocalDate.now(ZONE);
        var candidates=db.queryForList("""
            SELECT ts.id AS slot_id, s.id AS school_id, s.tenant_id, d.lesson_date::date AS lesson_date
            FROM timetable_slots ts
            JOIN schools s ON s.id=ts.school_id AND s.status='active'
            JOIN tenants te ON te.id=s.tenant_id AND te.code='TAIZ-DEMO' AND te.is_active
            JOIN class_sections cs ON cs.id=ts.class_section_id AND cs.school_id=s.id
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
            JOIN courses c ON c.id=ts.course_id AND c.class_section_id=cs.id AND c.school_id=s.id AND c.academic_year_id=ay.id AND c.is_active
            JOIN teachers t ON t.id=ts.teacher_id AND t.school_id=s.id
            JOIN teacher_assignments ta ON ta.course_id=c.id AND ta.teacher_id=t.id
            JOIN users u ON u.id=t.user_id AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active'
            CROSS JOIN generate_series(CAST(? AS date),CAST(? AS date),INTERVAL '1 day') AS d(lesson_date)
            WHERE d.lesson_date::date BETWEEN ay.start_date AND ay.end_date
              AND ts.day_of_week=CASE EXTRACT(DOW FROM d.lesson_date)
                WHEN 0 THEN 'sunday' WHEN 1 THEN 'monday' WHEN 2 THEN 'tuesday'
                WHEN 3 THEN 'wednesday' WHEN 4 THEN 'thursday' WHEN 6 THEN 'saturday' ELSE 'friday' END
              AND (d.lesson_date::date + CAST(ts.start_time AS time)) AT TIME ZONE 'Asia/Aden' > NOW()
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=s.id
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
              AND NOT EXISTS(SELECT 1 FROM live_sessions ls WHERE ls.timetable_slot_id=ts.id AND ls.lesson_date=d.lesson_date::date)
              AND NOT EXISTS(SELECT 1 FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
                WHERE vc.school_id=s.id AND (vc.lecturer_id=t.id OR vc.class_section_id=cs.id)
                AND ls.session_status IN ('scheduled','live')
                AND ls.scheduled_start < ((d.lesson_date::date + CAST(ts.end_time AS time)) AT TIME ZONE 'Asia/Aden')
                AND ls.scheduled_end > ((d.lesson_date::date + CAST(ts.start_time AS time)) AT TIME ZONE 'Asia/Aden'))
            ORDER BY d.lesson_date,ts.start_time,ts.id LIMIT 100
            """,today,today.plusDays(2));
        int completed=0,failed=0;
        for(var row:candidates){
            try{
                Object raw=row.get("lesson_date");
                LocalDate date=raw instanceof LocalDate local?local:((java.sql.Date)raw).toLocalDate();
                scheduling.scheduleRecurring((UUID)row.get("school_id"),(UUID)row.get("tenant_id"),(UUID)row.get("slot_id"),date);
                completed++;
            }catch(RuntimeException e){
                failed++;
                LOG.warn("Recurring lesson skipped for slot {} ({})",row.get("slot_id"),e.getClass().getSimpleName());
            }
        }
        if(!candidates.isEmpty())LOG.info("Recurring lesson scan: processed={}, skipped={}",completed,failed);
    }
}
