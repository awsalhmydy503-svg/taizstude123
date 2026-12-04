package ye.gov.taiz.edu.academic;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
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
           || req.periodNumber()<1 || req.periodNumber()>7 ||
           req.startTime()==null || req.endTime()==null ||
           !req.startTime().matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]") ||
           !req.endTime().matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]") ||
           req.startTime().compareTo(req.endTime())>=0)
            throw new IllegalArgumentException("تحقق من اليوم ورقم الحصة (1–7) ووقت البداية والنهاية");
        if ((req.periodNumber()==1 && !req.startTime().equals("08:00")) ||
            (req.periodNumber()>1 && req.startTime().compareTo("08:00")<=0))
            throw new IllegalArgumentException("تبدأ الحصة الأولى الساعة 08:00 بتوقيت اليمن، والحصص التالية بعدها");
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> myTimetable(TaizUserPrincipal p){
        if(p==null || p.schoolId()==null || p.tenantId()==null || p.userId()==null ||
            !List.of("student","lecturer").contains(p.roleCode()==null?"":p.roleCode()))
            throw new TenantAccessException("الجدول خارج نطاق صلاحيتك");
        return db.queryForList("""
            SELECT ts.id,ts.day_of_week,ts.period_number,ts.start_time,ts.end_time,
                   c.title_ar AS course_title_ar,cs.section_name,g.name_ar AS grade_name_ar,
                   u.full_name_ar AS teacher_name_ar
            FROM timetable_slots ts
            JOIN courses c ON c.id=ts.course_id AND c.school_id=ts.school_id
                AND c.class_section_id=ts.class_section_id AND c.is_active
            JOIN class_sections cs ON cs.id=ts.class_section_id AND cs.school_id=ts.school_id
                AND cs.academic_year_id=c.academic_year_id
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current
            JOIN schools s ON s.id=ts.school_id AND s.tenant_id=ay.tenant_id
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=s.tenant_id
            JOIN teachers t ON t.id=ts.teacher_id AND t.school_id=s.id
            JOIN teacher_assignments ta ON ta.teacher_id=t.id AND ta.course_id=c.id
            JOIN users u ON u.id=t.user_id AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active'
            WHERE s.id=? AND s.tenant_id=?
              AND (s.education_stage='combined' OR s.education_stage=g.stage)
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                WHERE ur.user_id=u.id AND r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=s.id
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
              AND ((?='lecturer' AND t.user_id=?) OR (?='student' AND EXISTS(
                  SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                  WHERE st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active'
                  AND e.school_id=s.id AND e.class_section_id=cs.id AND e.academic_year_id=ay.id
                  AND e.status='approved')))
            ORDER BY CASE ts.day_of_week WHEN 'saturday' THEN 1 WHEN 'sunday' THEN 2
                WHEN 'monday' THEN 3 WHEN 'tuesday' THEN 4 WHEN 'wednesday' THEN 5
                WHEN 'thursday' THEN 6 ELSE 7 END,ts.period_number,ts.start_time,ts.id
            """,p.schoolId(),p.tenantId(),p.roleCode(),p.userId(),p.roleCode(),p.userId());
    }

    @Transactional
    public Map<String,Object> create(TaizUserPrincipal p,AcademicController.CreateTimetableSlotPayload req){
        UUID sid=management.scope(p,true);
        validate(req);
        // Serialize timetable writes for the same school before checking conflicts.
        if(db.queryForList("SELECT id FROM schools WHERE id=? AND tenant_id=? FOR UPDATE",sid,p.tenantId()).isEmpty())
            throw new TenantAccessException("المدرسة خارج نطاق صلاحيتك");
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
            AND NOT EXISTS(SELECT 1 FROM timetable_slots ts WHERE ts.school_id=c.school_id
              AND ts.class_section_id=cs.id AND ts.day_of_week=?
              AND ((ts.period_number<? AND ts.end_time>?) OR (ts.period_number>? AND ts.start_time<?)))
          """,id,req.dayOfWeek(),req.periodNumber(),req.startTime(),req.endTime(),
          req.courseId(),req.classSectionId(),req.teacherId(),sid,p.tenantId(),req.dayOfWeek(),req.periodNumber(),req.endTime(),req.startTime(),
          req.dayOfWeek(),req.periodNumber(),req.startTime(),req.periodNumber(),req.endTime());
        if(n!=1)throw new IllegalArgumentException("تعارض في الجدول أو أن المعلم غير مسند للمقرر أو أن البيانات خارج نطاق المدرسة");
        audit.log(p.userId(),p.tenantId(),sid,"TIMETABLE_SLOT_CREATED","timetable_slots",id,"{}",null);
        return Map.of("id",id,"message_ar","تم حفظ الحصة في الجدول الأسبوعي");
    }
}
