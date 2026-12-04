package ye.gov.taiz.edu.academic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.time.*;
import java.util.*;

@Service
public class LessonSchedulingService {
    private final JdbcTemplate db;
    private final SchoolManagementController management;
    private final AuditLogService audit;
    private static final ZoneId ZONE=ZoneId.of("Asia/Aden");
    public LessonSchedulingService(JdbcTemplate db,SchoolManagementController management,AuditLogService audit){
        this.db=db;this.management=management;this.audit=audit;
    }
    @Transactional
    public Map<String,Object> schedule(TaizUserPrincipal p,UUID slot,LocalDate date){
        UUID sid=management.scope(p,true);
        return scheduleScoped(sid,p.tenantId(),p.userId(),slot,date,false);
    }

    // Called only by the opt-in isolated recurring scheduler, never by an HTTP controller.
    @Transactional
    public Map<String,Object> scheduleRecurring(UUID sid,UUID tenant,UUID slot,LocalDate date){
        if(!"taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class)))
            throw new IllegalStateException("Recurring scheduling is restricted to the isolated demo database");
        var schools=db.queryForList("""
            SELECT s.id FROM schools s JOIN tenants t ON t.id=s.tenant_id
            WHERE s.id=? AND t.id=? AND s.status='active' AND t.code='TAIZ-DEMO' AND t.is_active
            FOR UPDATE OF s
            """,sid,tenant);
        if(schools.isEmpty())throw new IllegalArgumentException("المدرسة خارج البيئة التجريبية");
        return scheduleScoped(sid,tenant,null,slot,date,true);
    }

    private Map<String,Object> scheduleScoped(UUID sid,UUID tenant,UUID actor,UUID slot,LocalDate date,boolean automatic){
        if(date==null)throw new IllegalArgumentException("حدد تاريخ الحصة");
        var rows=db.queryForList("""
            SELECT ts.id,ts.class_section_id,ts.course_id,ts.teacher_id,ts.day_of_week,ts.start_time,ts.end_time,c.title_ar
            FROM timetable_slots ts
            JOIN courses c ON c.id=ts.course_id AND c.school_id=ts.school_id AND c.class_section_id=ts.class_section_id AND c.is_active
            JOIN class_sections cs ON cs.id=ts.class_section_id AND cs.school_id=ts.school_id AND cs.academic_year_id=c.academic_year_id
            JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
            JOIN schools s ON s.id=ts.school_id AND s.tenant_id=ay.tenant_id
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
            JOIN teachers t ON t.id=ts.teacher_id AND t.school_id=ts.school_id
            JOIN teacher_assignments ta ON ta.teacher_id=t.id AND ta.course_id=c.id
            JOIN users u ON u.id=t.user_id AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active'
            WHERE ts.id=? AND ts.school_id=? AND s.tenant_id=? AND ? BETWEEN ay.start_date AND ay.end_date
              AND (s.education_stage='combined' OR s.education_stage=g.stage)
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                 WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=s.id
                 AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
            """,slot,sid,tenant,date);
        if(rows.isEmpty())throw new IllegalArgumentException("الحصة غير متاحة أو خارج العام الدراسي الحالي");
        var r=rows.getFirst();
        if(!date.getDayOfWeek().name().equalsIgnoreCase((String)r.get("day_of_week")))
            throw new IllegalArgumentException("تاريخ الحصة لا يطابق يومها في الجدول الأسبوعي");
        OffsetDateTime start,end;
        try{
            start=date.atTime(LocalTime.parse((String)r.get("start_time"))).atZone(ZONE).toOffsetDateTime();
            end=date.atTime(LocalTime.parse((String)r.get("end_time"))).atZone(ZONE).toOffsetDateTime();
        }catch(DateTimeException e){throw new IllegalArgumentException("توقيت الحصة غير صالح");}
        if(!start.isBefore(end))throw new IllegalArgumentException("توقيت الحصة غير صالح");
        var existing=db.queryForList("SELECT id AS session_id,session_status FROM live_sessions WHERE timetable_slot_id=? AND lesson_date=?",slot,date);
        if(!existing.isEmpty())return Map.of("session_id",existing.getFirst().get("session_id"),"session_status",existing.getFirst().get("session_status"),"message_ar","توجد جلسة لهذا الموعد مسبقاً");
        if(!start.isAfter(OffsetDateTime.now(ZONE)))throw new IllegalArgumentException("اختر موعداً مستقبلياً");
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
              WHERE vc.school_id=? AND (vc.lecturer_id=? OR vc.class_section_id=?)
                AND ls.session_status IN ('scheduled','live') AND ls.scheduled_start<? AND ls.scheduled_end>?)
            """,Boolean.class,sid,r.get("teacher_id"),r.get("class_section_id"),end,start)))
            throw new IllegalArgumentException("يتعارض هذا الموعد مع جلسة بث مجدولة للمعلم أو الشعبة");
        UUID room=UUID.randomUUID(),session=UUID.randomUUID();
        String code="ROOM-"+room;
        db.update("""
            INSERT INTO virtual_classrooms(id,school_id,class_section_id,course_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash,max_bitrate_kbps,allow_low_bandwidth_audio)
            VALUES (?,?,?,?,?,'school',?,?,?,1200,TRUE)
            """,room,sid,r.get("class_section_id"),r.get("course_id"),r.get("teacher_id"),code,r.get("title_ar"),"unconfigured");
        db.update("""
            INSERT INTO live_sessions(id,classroom_id,scheduled_start,scheduled_end,session_status,timetable_slot_id,lesson_date)
            VALUES (?,?,?,?,'scheduled',?,?)
            """,session,room,start,end,slot,date);
        audit.log(actor,tenant,sid,automatic?"TIMETABLE_SESSION_AUTO_SCHEDULED":"TIMETABLE_SESSION_SCHEDULED","live_sessions",session,"{}",null);
        return Map.of("session_id",session,"session_status","scheduled","message_ar","تمت جدولة الحصة؛ ستظهر للمعلم والطلاب المخولين");
    }
}
