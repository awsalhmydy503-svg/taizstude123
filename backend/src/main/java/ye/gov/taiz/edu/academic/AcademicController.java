package ye.gov.taiz.edu.academic;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.*;

@RestController
@RequestMapping("/schools/me")
public class AcademicController {

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;
    private final SchoolManagementController management;

    public AcademicController(AuditLogService auditLogService, SchoolManagementController management) {
        this.auditLogService = auditLogService;
        this.management=management;
    }

    public record CreateSectionPayload(@NotBlank String gradeCode, @NotBlank String sectionName) {}
    public record CreateTimetableSlotPayload(
            @NotNull UUID classSectionId,
            @NotNull UUID courseId,
            @NotNull UUID teacherId,
            @NotBlank String dayOfWeek,
            int periodNumber,
            @NotBlank String startTime,
            @NotBlank String endTime
    ) {}

    @GetMapping("/overview")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    public Map<String, Object> getSchoolAcademicOverview(@AuthenticationPrincipal TaizUserPrincipal principal) {
        management.scope(principal,false);
        if (principal.schoolId() == null) {
            throw new TenantAccessException("هذا الحساب غير مرتبط بمدرسة محددة");
        }

        @SuppressWarnings("unchecked")
        List<Object[]> schoolRows = em.createNativeQuery(
                "SELECT s.id, s.ministry_code, s.name_ar, d.name_ar FROM schools s JOIN districts d ON d.id = s.district_id WHERE s.id = :sid")
                .setParameter("sid", principal.schoolId())
                .getResultList();

        @SuppressWarnings("unchecked")
        List<Object[]> sectionRows = em.createNativeQuery("""
                SELECT cs.id, g.code, g.name_ar, cs.section_name
                FROM class_sections cs
                JOIN grades g ON g.id = cs.grade_id
                WHERE cs.school_id = :sid
                ORDER BY g.sort_order, cs.section_name
                """)
                .setParameter("sid", principal.schoolId())
                .getResultList();

        List<Map<String, Object>> sections = new ArrayList<>();
        for (Object[] r : sectionRows) {
            sections.add(Map.of(
                    "id", r[0],
                    "grade_code", r[1],
                    "grade_name_ar", r[2],
                    "section_name", r[3]
            ));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> courseRows = em.createNativeQuery("""
                SELECT c.id, c.title_ar, cs.section_name, u.full_name_ar, t.id
                FROM courses c
                JOIN class_sections cs ON cs.id = c.class_section_id
                LEFT JOIN teacher_assignments ta ON ta.course_id = c.id
                LEFT JOIN teachers t ON t.id = ta.teacher_id
                LEFT JOIN users u ON u.id = t.user_id
                WHERE c.school_id = :sid AND c.is_active = TRUE
                ORDER BY c.title_ar
                """)
                .setParameter("sid", principal.schoolId())
                .getResultList();

        List<Map<String, Object>> courses = new ArrayList<>();
        for (Object[] r : courseRows) {
            courses.add(Map.of(
                    "id", r[0],
                    "title_ar", r[1],
                    "section_name", r[2],
                    "teacher_name_ar", r[3] != null ? r[3] : "غير مسند",
                    "teacher_id", r[4] != null ? r[4] : ""
            ));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> slotRows = em.createNativeQuery("""
                SELECT ts.id, ts.day_of_week, ts.period_number, ts.start_time, ts.end_time,
                       c.title_ar, cs.section_name, u.full_name_ar
                FROM timetable_slots ts
                JOIN courses c ON c.id = ts.course_id
                JOIN class_sections cs ON cs.id = ts.class_section_id
                JOIN teachers t ON t.id = ts.teacher_id
                JOIN users u ON u.id = t.user_id
                WHERE ts.school_id = :sid
                ORDER BY ts.day_of_week, ts.period_number
                """)
                .setParameter("sid", principal.schoolId())
                .getResultList();

        List<Map<String, Object>> timetable = new ArrayList<>();
        for (Object[] r : slotRows) {
            timetable.add(Map.of(
                    "id", r[0],
                    "day_of_week", r[1],
                    "period_number", r[2],
                    "start_time", r[3],
                    "end_time", r[4],
                    "course_title_ar", r[5],
                    "section_name", r[6],
                    "teacher_name_ar", r[7]
            ));
        }

        Object[] sInfo = schoolRows.isEmpty() ? new Object[]{"", "", "مدرسة", "تعز"} : schoolRows.get(0);
        return Map.of(
                "school", Map.of(
                        "id", sInfo[0],
                        "ministry_code", sInfo[1],
                        "name_ar", sInfo[2],
                        "district_name_ar", sInfo[3]
                ),
                "sections", sections,
                "courses", courses,
                "timetable", timetable
        );
    }

    @PostMapping("/sections")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> createSection(
            @Valid @RequestBody CreateSectionPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        management.scope(principal,true);
        if(payload.sectionName().trim().length()>50 || payload.sectionName().isBlank()) throw new IllegalArgumentException("اسم الشعبة غير صالح");
        UUID newId = UUID.randomUUID();
        int inserted = em.createNativeQuery("""
                INSERT INTO class_sections (id, school_id, academic_year_id, grade_id, section_name)
                SELECT :id, :sid, ay.id, g.id, :secName
                FROM academic_years ay
                JOIN grades g ON g.tenant_id = ay.tenant_id AND g.code = :gradeCode
                JOIN schools s ON s.id=:sid AND s.tenant_id=ay.tenant_id
                WHERE ay.tenant_id = :tid AND ay.is_current = TRUE
                  AND (s.education_stage='combined' OR s.education_stage=g.stage)
                  AND NOT EXISTS(SELECT 1 FROM class_sections cs WHERE cs.school_id=s.id AND cs.academic_year_id=ay.id AND cs.grade_id=g.id AND cs.section_name=:secName)
                """)
                .setParameter("id", newId)
                .setParameter("sid", principal.schoolId())
                .setParameter("secName", payload.sectionName().trim())
                .setParameter("gradeCode", payload.gradeCode())
                .setParameter("tid", principal.tenantId())
                .executeUpdate();

        if (inserted == 0) {
            throw new IllegalArgumentException("تعذر إنشاء الشعبة الدراسية؛ تحقق من رمز الصف");
        }

        auditLogService.log(principal.userId(), principal.tenantId(), principal.schoolId(),
                "CLASS_SECTION_CREATED", "class_sections", newId,
                "{}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", newId,
                "message_ar", "تم إنشاء الشعبة الدراسية داخل المدرسة بنجاح"
        ));
    }

    @PostMapping("/timetable")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> createTimetableSlot(
            @Valid @RequestBody CreateTimetableSlotPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        management.scope(principal,true);
        if(!List.of("saturday","sunday","monday","tuesday","wednesday","thursday").contains(payload.dayOfWeek()) || payload.periodNumber()<1 || payload.periodNumber()>8 || !payload.startTime().matches("[0-2][0-9]:[0-5][0-9]") || !payload.endTime().matches("[0-2][0-9]:[0-5][0-9]") || !java.time.LocalTime.parse(payload.startTime()).isBefore(java.time.LocalTime.parse(payload.endTime()))) throw new IllegalArgumentException("توقيت الحصة غير صالح");
        UUID slotId = UUID.randomUUID();
        int inserted=em.createNativeQuery("""
                INSERT INTO timetable_slots (id, school_id, class_section_id, course_id, teacher_id, day_of_week, period_number, start_time, end_time)
                SELECT :id,:sid,cs.id,c.id,t.id,:day,:period,:startTime,:endTime
                FROM courses c JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=c.school_id AND cs.academic_year_id=c.academic_year_id
                JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
                JOIN teacher_assignments ta ON ta.course_id=c.id
                JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
                JOIN users u ON u.id=t.user_id AND u.school_id=t.school_id AND u.tenant_id=ay.tenant_id AND u.account_status='active'
                WHERE c.id=:courseId AND cs.id=:secId AND t.id=:teacherId AND c.school_id=:sid AND c.is_active
                  AND NOT EXISTS(SELECT 1 FROM timetable_slots ts WHERE ts.school_id=c.school_id AND ts.day_of_week=:day
                    AND (ts.teacher_id=t.id OR ts.class_section_id=cs.id) AND (ts.period_number=:period OR (ts.start_time<:endTime AND ts.end_time>:startTime)))
                """)
                .setParameter("id", slotId)
                .setParameter("sid", principal.schoolId())
                .setParameter("secId", payload.classSectionId())
                .setParameter("courseId", payload.courseId())
                .setParameter("teacherId", payload.teacherId())
                .setParameter("day", payload.dayOfWeek())
                .setParameter("period", payload.periodNumber())
                .setParameter("startTime", payload.startTime())
                .setParameter("endTime", payload.endTime())
                .executeUpdate();
        if(inserted!=1)throw new IllegalArgumentException("تعارض في الجدول أو المقرر أو المعلم خارج نطاق المدرسة");
        auditLogService.log(principal.userId(),principal.tenantId(),principal.schoolId(),"TIMETABLE_SLOT_CREATED","timetable_slots",slotId,"{}",null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", slotId,
                "message_ar", "تمت إضافة الحصة إلى الجدول الدراسي للمدرسة بنجاح"
        ));
    }
}
