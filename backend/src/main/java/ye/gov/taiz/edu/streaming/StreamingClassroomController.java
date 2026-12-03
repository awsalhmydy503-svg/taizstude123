package ye.gov.taiz.edu.streaming;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.time.Instant;
import java.util.*;

@RestController
public class StreamingClassroomController {

    @PersistenceContext
    private EntityManager em;

    private final AuditLogService auditLogService;
    private final String cdnBaseUrl;
    private final String webrtcBaseUrl;

    public StreamingClassroomController(
            AuditLogService auditLogService,
            @Value("${taiz.streaming.cdn-base-url:http://localhost:8888}") String cdnBaseUrl,
            @Value("${taiz.streaming.webrtc-base-url:http://localhost:8889}") String webrtcBaseUrl) {
        this.auditLogService = auditLogService;
        this.cdnBaseUrl = cdnBaseUrl;
        this.webrtcBaseUrl = webrtcBaseUrl;
    }

    public record CreateClassroomPayload(
            @NotNull UUID courseId,
            @NotNull UUID classSectionId,
            @NotBlank String titleAr,
            int durationMinutes
    ) {}

    public record AttendanceSyncItem(@NotNull UUID sessionId, @NotBlank String status, String recordedAt) {}
    public record AttendanceSyncPayload(@NotNull List<AttendanceSyncItem> records) {}

    /**
     * يجلب قاعات وجلسات البث الخاصة بمدرسة المستخدم وشعبته فقط،
     * بالإضافة إلى القاعات المركزية المشتركة التي يفتحها مكتب التربية بالمحافظة.
     */
    @GetMapping("/classrooms/my-schedule")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL', 'STUDENT')")
    public List<Map<String, Object>> getMySchoolSchedule(@AuthenticationPrincipal TaizUserPrincipal principal) {
        String sql = """
                SELECT ls.id AS session_id, vc.id AS classroom_id, vc.room_code, vc.room_scope,
                       vc.title_ar, ls.session_status, ls.peak_concurrent_viewers,
                       COALESCE(sc.name_ar, 'مكتب التربية والتعليم بالمحافظة (قاعة مركزية)') AS school_name,
                       COALESCE(cs.section_name, 'عام لجميع المدارس') AS section_name,
                       u.full_name_ar AS lecturer_name,
                       vc.school_id, vc.class_section_id,
                       CASE WHEN g.sort_order BETWEEN 1 AND 6 THEN 'primary' WHEN g.sort_order BETWEEN 7 AND 9 THEN 'middle' WHEN g.sort_order BETWEEN 10 AND 12 THEN 'secondary' ELSE 'shared' END,
                       ls.scheduled_start,ls.scheduled_end
                FROM live_sessions ls
                JOIN virtual_classrooms vc ON vc.id = ls.classroom_id
                LEFT JOIN schools sc ON sc.id = vc.school_id
                LEFT JOIN class_sections cs ON cs.id = vc.class_section_id
                LEFT JOIN grades g ON g.id = cs.grade_id
                JOIN teachers t ON t.id = vc.lecturer_id
                JOIN users u ON u.id = t.user_id
                WHERE u.tenant_id = :tid AND ls.session_status IN ('scheduled','live') AND (ls.session_status='live' OR ls.scheduled_end>NOW()) AND (
                    (:role = 'lecturer' AND t.user_id = :uid AND (vc.school_id = :schoolId OR vc.room_scope = 'central_shared'))
                    OR (:role = 'school_principal' AND vc.school_id = :schoolId)
                    OR (:role = 'student' AND (vc.room_scope = 'central_shared' OR
                        (vc.school_id = :schoolId AND EXISTS (
                            SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                            JOIN academic_years ay ON ay.id=e.academic_year_id
                            WHERE st.user_id=:uid AND st.school_id=:schoolId AND st.enrollment_status='active'
                            AND e.school_id=:schoolId AND e.status='approved' AND ay.is_current
                            AND ay.tenant_id=:tid AND e.class_section_id=vc.class_section_id
                        ))))
                )
                ORDER BY CASE ls.session_status WHEN 'live' THEN 1 WHEN 'scheduled' THEN 2 ELSE 3 END,
                         ls.scheduled_start ASC
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("schoolId", principal.schoolId())
                .setParameter("tid", principal.tenantId())
                .setParameter("uid", principal.userId())
                .setParameter("role", principal.roleCode())
                .getResultList();

        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(Map.ofEntries(
                    Map.entry("session_id", r[0]),
                    Map.entry("classroom_id", r[1]),
                    Map.entry("room_code", r[2]),
                    Map.entry("room_scope", r[3]),
                    Map.entry("title_ar", r[4]),
                    Map.entry("session_status", r[5]),
                    Map.entry("peak_concurrent_viewers", r[6]),
                    Map.entry("school_name_ar", r[7]),
                    Map.entry("section_name", r[8]),
                    Map.entry("lecturer_name_ar", r[9]),
                    Map.entry("school_id", r[10] != null ? r[10] : ""),
                    Map.entry("class_section_id", r[11] != null ? r[11] : ""),
                    Map.entry("studio_stage", r[12]),
                    Map.entry("scheduled_start",r[13].toString()),
                    Map.entry("scheduled_end",r[14].toString())
            ));
        }
        return result;
    }

    /**
     * إنشاء حصة بث مباشر جديدة داخل بوابة المدرسة للشعبة المحددة
     */
    @PostMapping("/classrooms")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> createSchoolLiveClass(
            @Valid @RequestBody CreateClassroomPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        if (principal.schoolId() == null) {
            throw new TenantAccessException("يجب أن يكون المعلم أو المدير تابعاً لمدرسة محددة");
        }

        @SuppressWarnings("unchecked")
        List<UUID> teacherIds = em.createNativeQuery(
                """
                SELECT t.id FROM teachers t JOIN teacher_assignments ta ON ta.teacher_id=t.id
                JOIN courses c ON c.id=ta.course_id JOIN class_sections cs ON cs.id=c.class_section_id
                JOIN schools s ON s.id=c.school_id JOIN users u ON u.id=t.user_id
                WHERE c.id=:cid AND cs.id=:sec AND c.school_id=:sid AND cs.school_id=:sid
                  AND t.school_id=:sid AND s.tenant_id=:tid AND u.tenant_id=:tid AND c.is_active
                  AND (u.id=:uid OR :role='school_principal')
                ORDER BY t.id LIMIT 1
                """)
                .setParameter("sid", principal.schoolId())
                .setParameter("cid", payload.courseId())
                .setParameter("sec", payload.classSectionId())
                .setParameter("tid", principal.tenantId())
                .setParameter("uid", principal.userId())
                .setParameter("role", principal.roleCode())
                .getResultList();

        if (teacherIds.isEmpty()) {
            throw new IllegalArgumentException("لا يوجد معلم مخول بتدريس هذه المادة والشعبة في المدرسة");
        }

        UUID roomId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        String roomCode = "ROOM-" + roomId;
        String streamKeyHash = "sha256:" + UUID.randomUUID();

        em.createNativeQuery("""
                INSERT INTO virtual_classrooms (id, school_id, class_section_id, course_id, lecturer_id, room_scope, room_code, title_ar, stream_key_hash, max_bitrate_kbps, allow_low_bandwidth_audio)
                VALUES (:id, :sid, :secId, :cid, :lid, 'school', :code, :title, :hash, 1200, TRUE)
                """)
                .setParameter("id", roomId)
                .setParameter("sid", principal.schoolId())
                .setParameter("secId", payload.classSectionId())
                .setParameter("cid", payload.courseId())
                .setParameter("lid", teacherIds.get(0))
                .setParameter("code", roomCode)
                .setParameter("title", payload.titleAr())
                .setParameter("hash", streamKeyHash)
                .executeUpdate();

        int mins = payload.durationMinutes() > 0 ? payload.durationMinutes() : 45;
        em.createNativeQuery("""
                INSERT INTO live_sessions (id, classroom_id, scheduled_start, scheduled_end, actual_start, session_status, cdn_manifest_path)
                VALUES (:sid, :rid, NOW(), NOW() + (:mins || ' minutes')::INTERVAL, NOW(), 'live', :manifest)
                """)
                .setParameter("sid", sessionId)
                .setParameter("rid", roomId)
                .setParameter("mins", String.valueOf(mins))
                .setParameter("manifest", "/live/" + roomCode + "/master.m3u8")
                .executeUpdate();

        auditLogService.log(principal.userId(), principal.tenantId(), principal.schoolId(),
                "SCHOOL_LIVE_CLASS_STARTED", "live_sessions", sessionId,
                "{\"room_code\":\"" + roomCode + "\"}", null);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "classroom_id", roomId,
                "session_id", sessionId,
                "room_code", roomCode,
                "session_status", "live",
                "message_ar", "تم إنشاء القاعة الصفية وبدء البث المباشر لطلاب الشعبة بنجاح"
        ));
    }

    @Value("${TAIZ_DEMO_ISOLATED_DATABASE:false}")
    private boolean isolatedDemo;

    @PostMapping("/classrooms/demo-test")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public ResponseEntity<Map<String,Object>> createDemoTestClass(@AuthenticationPrincipal TaizUserPrincipal p) {
        if (!isolatedDemo || p == null || !"demo.taiz".equals(p.username()) || !"lecturer".equals(p.roleCode()))
            throw new TenantAccessException("البث التجريبي الفوري متاح لحساب العرض فقط");
        if (!"taiz_education_isolated_demo_db".equals(em.createNativeQuery("SELECT current_database()").getSingleResult()))
            throw new TenantAccessException("بيئة العرض غير معزولة");
        var tenants=em.createNativeQuery("SELECT id FROM tenants WHERE id=:tid AND code='TAIZ-DEMO' AND is_active FOR UPDATE")
            .setParameter("tid",p.tenantId()).getResultList();
        if (tenants.isEmpty()) throw new TenantAccessException("حساب العرض خارج النطاق المسموح");
        @SuppressWarnings("unchecked")
        List<Object[]> live=em.createNativeQuery("""
            SELECT ls.id,vc.id,vc.room_code FROM live_sessions ls
            JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
            JOIN teachers t ON t.id=vc.lecturer_id
            WHERE t.user_id=:uid AND vc.school_id=:sid AND vc.room_scope='school'
              AND vc.title_ar='بث اختباري فوري' AND ls.session_status='live'
              AND ls.scheduled_end>NOW() ORDER BY ls.actual_start DESC LIMIT 1
            """).setParameter("uid",p.userId()).setParameter("sid",p.schoolId()).getResultList();
        if (!live.isEmpty()) {
            Object[] row=live.getFirst();
            return ResponseEntity.ok(Map.of("session_id",row[0],"classroom_id",row[1],"room_code",row[2],
                "session_status","live","message_ar","تم فتح الحصة التجريبية القائمة"));
        }
        @SuppressWarnings("unchecked")
        List<Object[]> courses=em.createNativeQuery("""
            SELECT c.id,c.class_section_id FROM courses c
            JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id
            JOIN schools s ON s.id=c.school_id
            WHERE t.user_id=:uid AND t.school_id=:sid AND c.school_id=:sid
              AND s.tenant_id=:tid AND c.is_active AND c.class_section_id IS NOT NULL
            ORDER BY c.id LIMIT 1
            """).setParameter("uid",p.userId()).setParameter("sid",p.schoolId()).setParameter("tid",p.tenantId()).getResultList();
        if(courses.isEmpty()) throw new IllegalArgumentException("لا توجد مادة تجريبية مرتبطة بالمعلم");
        Object[] course=courses.getFirst();
        return createSchoolLiveClass(new CreateClassroomPayload((UUID)course[0],(UUID)course[1],"بث اختباري فوري",45),p);
    }

    /**
     * بدء البث المباشر لحصة مجدولة من قبل المعلم
     */
    private Object[] requireSessionManager(UUID sessionId, TaizUserPrincipal p) {
        if (p==null || !List.of("lecturer","school_principal").contains(p.roleCode()))
            throw new TenantAccessException("غير مصرح بإدارة الحصة");
        @SuppressWarnings("unchecked")
        List<Object[]> rows=em.createNativeQuery("""
            SELECT vc.room_code,vc.title_ar,ls.session_status
            FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
            JOIN teachers t ON t.id=vc.lecturer_id JOIN users u ON u.id=t.user_id
            LEFT JOIN schools s ON s.id=vc.school_id
            WHERE ls.id=:id AND u.tenant_id=:tid
              AND ((:role='lecturer' AND t.user_id=:uid AND
                   (vc.school_id=:sid OR vc.room_scope='central_shared'))
                   OR (:role='school_principal' AND vc.school_id=:sid AND s.tenant_id=:tid))
            FOR UPDATE OF ls
            """).setParameter("id",sessionId).setParameter("tid",p.tenantId())
            .setParameter("role",p.roleCode()).setParameter("uid",p.userId())
            .setParameter("sid",p.schoolId()).getResultList();
        if(rows.isEmpty()) throw new TenantAccessException("الحصة خارج نطاق صلاحيتك");
        return rows.getFirst();
    }

    @PostMapping("/live-sessions/{id}/start")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> startSession(
            @PathVariable("id") UUID sessionId,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        Object[] room = requireSessionManager(sessionId, principal);
        String roomCode = (String) room[0];
        String titleAr = (String) room[1];
        int changed=em.createNativeQuery("UPDATE live_sessions SET session_status='live', actual_start=NOW() WHERE id=:id AND session_status='scheduled' AND scheduled_start<=NOW()+INTERVAL '15 minutes' AND scheduled_end>NOW()")
                .setParameter("id",sessionId).executeUpdate();
        if (changed!=1 && !"live".equals(room[2])) throw new IllegalArgumentException("لا يمكن بدء الحصة خارج موعدها؛ يسمح بالبدء قبل الموعد بخمس عشرة دقيقة");

        return ResponseEntity.ok(Map.of(
                "session_id", sessionId,
                "room_code", roomCode,
                "title_ar", titleAr,
                "session_status", "live",
                "hls_ingest_endpoint", cdnBaseUrl + "/live/" + roomCode + "/master.m3u8",
                "message_ar", "تم فتح جلسة الحصة في النظام؛ شغّل الكاميرا أو مشاركة الشاشة من الاستوديو"
        ));
    }

    /**
     * دخول الطالب أو المعلم إلى قاعة الدرس المباشر:
     * 1. يتحقق من العزل المؤسسي (أن الطالب ينتمي لنفس المدرسة ونفس الشعبة الدراسية).
     * 2. يُسجل حضور الطالب آلياً في سجل حضور مدرسته (attendance_records).
     * 3. يُعيد روابط البث التكيفي (LL-HLS / WebRTC) ومسار الصوت فقط (48 kbps) للإنترنت الضعيف.
     */
    static void requireJoinScope(TaizUserPrincipal p,String scope,UUID school,UUID section,UUID lecturerUser){
        if(p==null||p.userId()==null||p.tenantId()==null||p.roleCode()==null)
            throw new TenantAccessException("غير مصرح بدخول الحصة");
        boolean central="central_shared".equals(scope);
        boolean local="school".equals(scope)&&school!=null&&section!=null&&school.equals(p.schoolId());
        boolean allowed=switch(p.roleCode()){
            case "lecturer" -> (central||local)&&p.userId().equals(lecturerUser);
            case "school_principal" -> local;
            case "student" -> p.schoolId()!=null&&(central||local);
            default -> false;
        };
        if(!allowed)throw new TenantAccessException("الحصة خارج نطاق صلاحيتك");
    }

    @PostMapping("/live-sessions/{id}/join")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL', 'STUDENT')")
    @Transactional
    public ResponseEntity<Map<String, Object>> joinLiveSession(
            @PathVariable("id") UUID sessionId,
            @RequestParam(value = "low_bandwidth", defaultValue = "false") boolean lowBandwidth,
            @AuthenticationPrincipal TaizUserPrincipal principal) {

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT ls.id, vc.id, vc.school_id, vc.class_section_id, vc.room_scope,
                       vc.room_code, vc.title_ar, ls.session_status,t.user_id
                FROM live_sessions ls
                JOIN virtual_classrooms vc ON vc.id = ls.classroom_id
                JOIN teachers t ON t.id=vc.lecturer_id JOIN users u ON u.id=t.user_id
                WHERE ls.id = :id AND u.tenant_id=:tid
                FOR SHARE OF ls
                """)
                .setParameter("id", sessionId)
                .setParameter("tid", principal.tenantId())
                .getResultList();

        if (rows.isEmpty()) {
            throw new IllegalArgumentException("جلسة البث المطلوبة غير موجودة");
        }

        Object[] row = rows.get(0);
        UUID classroomId = (UUID) row[1];
        UUID roomSchoolId = (UUID) row[2];
        UUID roomSectionId = (UUID) row[3];
        String roomScope = (String) row[4];
        String roomCode = (String) row[5];
        String titleAr = (String) row[6];
        String sessionStatus = (String) row[7];

        requireJoinScope(principal,roomScope,roomSchoolId,roomSectionId,(UUID)row[8]);

        if (!"live".equals(sessionStatus)) throw new IllegalArgumentException("الحصة ليست في حالة بث مباشر");
        boolean attendanceRecorded = false;
        String studentNumber = "";

        // 2. إذا كان المستخدم طالباً: التحقق من قيده في الشعبة وتسجيل حضوره آلياً في كشف المدرسة
        if ("student".equals(principal.roleCode())) {
            @SuppressWarnings("unchecked")
            List<Object[]> stuRows = em.createNativeQuery("""
                    SELECT st.id, st.student_number, e.class_section_id
                    FROM students st
                    JOIN enrollments e ON e.student_id=st.id AND e.status='approved'
                    JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.is_current
                    WHERE st.user_id=:uid AND st.school_id=:sid AND e.school_id=:sid AND ay.tenant_id=:tid
                      AND st.enrollment_status='active'
                      AND (:central=TRUE OR e.class_section_id=CAST(:section AS uuid))
                    ORDER BY e.id
                    LIMIT 1
                    """)
                    .setParameter("uid", principal.userId())
                    .setParameter("sid", principal.schoolId())
                    .setParameter("tid", principal.tenantId())
                    .setParameter("central","central_shared".equals(roomScope))
                    .setParameter("section",roomSectionId)
                    .getResultList();

            if (stuRows.isEmpty()) {
                throw new TenantAccessException("ملف الطالب غير نشط أو لم يُعتمد قيده المدرسي بعد");
            }

            UUID studentId = (UUID) stuRows.get(0)[0];
            studentNumber = (String) stuRows.get(0)[1];
            UUID enrolledSectionId = (UUID) stuRows.get(0)[2];

            if ("school".equals(roomScope) && roomSectionId != null
                    && (enrolledSectionId == null || !roomSectionId.equals(enrolledSectionId))) {
                throw new TenantAccessException("هذه الحصة مخصصة لشعبة دراسية أخرى داخل المدرسة");
            }

            int inserted = em.createNativeQuery("""
                    INSERT INTO attendance_records (student_id, school_id, session_id, status, recorded_at)
                    VALUES (:stuId, :schId, :sessId, 'present', NOW())
                    ON CONFLICT (student_id, session_id) DO NOTHING
                    """)
                    .setParameter("stuId", studentId)
                    .setParameter("schId", roomSchoolId != null ? roomSchoolId : principal.schoolId())
                    .setParameter("sessId", sessionId)
                    .executeUpdate();

            // Keep administrative attendance statuses unchanged on reconnect.
            attendanceRecorded = inserted == 1;
            if (!attendanceRecorded) {
                attendanceRecorded = Boolean.TRUE.equals(em.createNativeQuery("""
                    SELECT EXISTS(SELECT 1 FROM attendance_records
                    WHERE student_id=:stuId AND session_id=:sessId AND school_id=:schId
                      AND status IN ('present','late'))
                    """).setParameter("stuId",studentId)
                    .setParameter("sessId",sessionId)
                    .setParameter("schId",roomSchoolId != null ? roomSchoolId : principal.schoolId())
                    .getSingleResult());
            }
        }

        em.createNativeQuery("""
                INSERT INTO session_participants (session_id, user_id, connection_mode)
                VALUES (:sessId, :uid, :mode)
                """)
                .setParameter("sessId", sessionId)
                .setParameter("uid", principal.userId())
                .setParameter("mode", lowBandwidth ? "low_bandwidth_audio" : "adaptive_video")
                .executeUpdate();

        String hlsUrl = cdnBaseUrl + "/live/" + roomCode + "/master.m3u8";
        String audioOnlyUrl = cdnBaseUrl + "/live/" + roomCode + "/audio_48k.m3u8";

        return ResponseEntity.ok(Map.ofEntries(
                Map.entry("session_id", sessionId),
                Map.entry("classroom_id", classroomId),
                Map.entry("room_code", roomCode),
                Map.entry("title_ar", titleAr),
                Map.entry("session_status", sessionStatus),
                Map.entry("hls_manifest_url", hlsUrl),
                Map.entry("audio_only_stream_url", audioOnlyUrl),
                Map.entry("webrtc_signaling_url", webrtcBaseUrl + "/" + roomCode),
                Map.entry("active_stream_url", lowBandwidth ? audioOnlyUrl : hlsUrl),
                Map.entry("bitrate_kbps", lowBandwidth ? 48 : 1200),
                Map.entry("attendance_recorded", attendanceRecorded),
                Map.entry("student_number", studentNumber),
                Map.entry("message_ar", attendanceRecorded
                        ? "تم دخولك قاعة الدرس بنجاح وتسجيل حضورك آلياً في سجل المدرسة"
                        : "student".equals(principal.roleCode())
                            ? "تم الدخول إلى الحصة؛ لم يُؤكد تسجيل الحضور، راجع إدارة المدرسة"
                            : "تم الاتصال بقاعة الدرس بنجاح")
        ));
    }

    /**
     * إنهاء الحصة وإغلاق جلسة البث
     */
    @PostMapping("/live-sessions/{id}/end")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String, Object>> endSession(
            @PathVariable("id") UUID sessionId,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        requireSessionManager(sessionId, principal);
        int changed=em.createNativeQuery("UPDATE live_sessions SET session_status='ended', actual_end=NOW() WHERE id=:id AND session_status='live'")
                .setParameter("id",sessionId).executeUpdate();
        if(changed!=1) throw new IllegalArgumentException("يمكن إنهاء الحصة المباشرة فقط");

        Number count = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM attendance_records WHERE session_id = :id AND status='present'")
                .setParameter("id", sessionId)
                .getSingleResult();

        return ResponseEntity.ok(Map.of(
                "session_id", sessionId,
                "session_status", "ended",
                "present_students_count", count.intValue(),
                "message_ar", "تم إنهاء الحصة وحفظ تقرير الحضور في سجل المدرسة (" + count.intValue() + " طالب حاضر)"
        ));
    }

    /**
     * مزامنة سجلات الحضور المحفوظة محلياً عند انقطاع الإنترنت
     */
    @PostMapping("/attendance/sync")
    @Transactional
    public ResponseEntity<Map<String, Object>> syncOfflineAttendance(
            @Valid @RequestBody AttendanceSyncPayload payload,
            @AuthenticationPrincipal TaizUserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of(
                "synced_count", 0,
                "message_ar", "مزامنة الحضور دون اتصال غير مفعلة بعد؛ احتفظ بالسجلات المحلية"
        ));
    }

    /**
     * كشف الحضور المدرسي (للمدير والمعلم) أو السجل الشخصي (للطالب)
     */
    @GetMapping("/attendance/register")
    @PreAuthorize("hasAnyRole('LECTURER', 'SCHOOL_PRINCIPAL', 'STUDENT')")
    public List<Map<String, Object>> getAttendanceRegister(@AuthenticationPrincipal TaizUserPrincipal principal) {
        String sql = """
                SELECT ar.id, st.student_number, u.full_name_ar, vc.title_ar, ar.status, ar.recorded_at
                FROM attendance_records ar
                JOIN students st ON st.id = ar.student_id
                JOIN users u ON u.id = st.user_id
                JOIN live_sessions ls ON ls.id = ar.session_id
                JOIN virtual_classrooms vc ON vc.id = ls.classroom_id
                JOIN teachers t ON t.id=vc.lecturer_id
                WHERE ar.school_id=:schoolId AND u.tenant_id=:tid
                AND (:role='school_principal' OR (:role='lecturer' AND t.user_id=:uid)
                     OR (:role='student' AND st.user_id=:uid))
                ORDER BY ar.recorded_at DESC
                LIMIT 50
                """;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("schoolId", principal.schoolId())
                .setParameter("tid", principal.tenantId())
                .setParameter("uid", principal.userId())
                .setParameter("role", principal.roleCode())
                .getResultList();

        List<Map<String, Object>> list = new ArrayList<>();
        for (Object[] r : rows) {
            list.add(Map.of(
                    "id", r[0],
                    "student_number", r[1],
                    "student_name_ar", r[2],
                    "lesson_title_ar", r[3],
                    "status", r[4],
                    "recorded_at", r[5].toString()
            ));
        }
        return list;
    }
}
