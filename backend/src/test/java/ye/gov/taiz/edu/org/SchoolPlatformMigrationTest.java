package ye.gov.taiz.edu.org;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class SchoolPlatformMigrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    // Use an independent synthetic row and real PostgreSQL connections. NOWAIT
    // verifies conflict behavior without an unbounded wait or timing assumptions.
    @Test
    void sharedJoinLocksPermitReadersAndExcludeSessionManager() throws Exception {
        try(var setup=java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
            var ddl=setup.createStatement()){
            ddl.execute("CREATE TABLE streaming_lock_fixture (id int PRIMARY KEY, state text NOT NULL)");
            try {
                ddl.execute("INSERT INTO streaming_lock_fixture VALUES (1,'live')");
                try(var first=java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
                    var second=java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
                    var manager=java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
                    var a=first.createStatement();var b=second.createStatement();var m=manager.createStatement()){
                    first.setAutoCommit(false);
                    second.setAutoCommit(false);
                    manager.setAutoCommit(false);
                    try {
                        try(var row=a.executeQuery("SELECT state FROM streaming_lock_fixture WHERE id=1 FOR SHARE NOWAIT")){
                            assertTrue(row.next());
                            assertEquals("live",row.getString(1));
                        }
                        try(var row=b.executeQuery("SELECT state FROM streaming_lock_fixture WHERE id=1 FOR SHARE NOWAIT")){
                            assertTrue(row.next());
                            assertEquals("live",row.getString(1));
                        }
                        var blocked=assertThrows(java.sql.SQLException.class,()->m.executeQuery(
                            "SELECT state FROM streaming_lock_fixture WHERE id=1 FOR UPDATE NOWAIT"));
                        assertEquals("55P03",blocked.getSQLState());
                        manager.rollback();
                        first.rollback();
                        second.rollback();
                        try(var row=m.executeQuery("SELECT state FROM streaming_lock_fixture WHERE id=1 FOR UPDATE NOWAIT")){
                            assertTrue(row.next());
                        }
                        var blockedJoin=assertThrows(java.sql.SQLException.class,()->a.executeQuery(
                            "SELECT state FROM streaming_lock_fixture WHERE id=1 FOR SHARE NOWAIT"));
                        assertEquals("55P03",blockedJoin.getSQLState());
                        first.rollback();
                        assertEquals(1,m.executeUpdate("UPDATE streaming_lock_fixture SET state='ended' WHERE id=1"));
                        manager.commit();
                        try(var row=b.executeQuery("SELECT state FROM streaming_lock_fixture WHERE id=1 FOR SHARE NOWAIT")){
                            assertTrue(row.next());
                            assertEquals("ended",row.getString(1));
                        }
                    } finally {
                        first.rollback();
                        second.rollback();
                        manager.rollback();
                    }
                }
            } finally {
                ddl.execute("DROP TABLE streaming_lock_fixture");
            }
        }
    }

    @Test
    void upgradeFromV8BackfillsAndProvisionsNewSchoolsAtomically() {
        var source = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var db = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target(MigrationVersion.fromVersion("8")).load().migrate();
        int existing = db.queryForObject("SELECT COUNT(*) FROM schools", Integer.class);
        assertTrue(existing > 0, "V8 must contain seed schools");

        Flyway.configure().dataSource(source).load().migrate();
        assertEquals(existing, db.queryForObject("SELECT COUNT(*) FROM school_platforms",Integer.class));
        assertEquals(existing, db.queryForObject("SELECT COUNT(*) FROM school_libraries",Integer.class));
        assertEquals(0, db.queryForObject("""
            SELECT COUNT(*) FROM schools s WHERE
            (SELECT COUNT(*) FROM school_studios st WHERE st.school_id=s.id AND st.enabled)
                <> CASE s.education_stage WHEN 'combined' THEN 3 WHEN 'basic' THEN 2 ELSE 1 END
            """,Integer.class));

        UUID school=UUID.randomUUID();
        db.update("""
            INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
            SELECT ?,tenant_id,id,?,'مدرسة اختبار','public','combined','active'
            FROM districts ORDER BY code LIMIT 1
            """,school,"TEST-"+school);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_platforms WHERE school_id=?",Integer.class,school));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_libraries WHERE school_id=?",Integer.class,school));
        assertEquals(3,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,school));

        db.update("UPDATE schools SET education_stage='secondary' WHERE id=?",school);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,school));
        assertEquals("secondary",db.queryForObject("SELECT stage FROM school_studios WHERE school_id=? AND enabled",String.class,school));

        UUID rolledBack = UUID.randomUUID();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status -> {
            db.update("""
                INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
                SELECT ?,tenant_id,id,?,'مدرسة اختبار التراجع','public','basic','pending'
                FROM districts ORDER BY code LIMIT 1
                """,rolledBack,"TEST-"+rolledBack);
            assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=? AND enabled",Integer.class,rolledBack));
            status.setRollbackOnly();
        });
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_platforms WHERE school_id=?",Integer.class,rolledBack));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_libraries WHERE school_id=?",Integer.class,rolledBack));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM school_studios WHERE school_id=?",Integer.class,rolledBack));

        // Exercise V10 using seeded active users bound to their actual schools.
        var principals=db.queryForList("""
            SELECT u.id,u.tenant_id,u.school_id,u.district_id FROM users u
            JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
            JOIN schools s ON s.id=u.school_id
            WHERE r.code='school_principal' AND u.account_status='active' AND s.status='active'
            ORDER BY u.id
            """);
        assertFalse(principals.isEmpty());
        var a=principals.getFirst();
        var principal=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)a.get("id"),db.queryForObject("SELECT username FROM users WHERE id=?",String.class,a.get("id")),"اختبار","school_principal",(UUID)a.get("tenant_id"),(UUID)a.get("district_id"),(UUID)a.get("school_id"));
        var ctl=new ye.gov.taiz.edu.library.SchoolLibraryController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        String grade=db.queryForObject("SELECT CASE education_stage WHEN 'secondary' THEN 'G10' ELSE 'G01' END FROM schools WHERE id=?",String.class,principal.schoolId());
        byte[] bytes="%PDF-1.4 test fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var file=new org.springframework.mock.web.MockMultipartFile("file","fixture.pdf","application/pdf",bytes);
        UUID id=tx.execute(status -> {
            try{return (UUID)ctl.upload(principal,"كتاب تجريبي","رياضيات",grade,1,file).getBody().get("id");}
            catch(java.io.IOException e){throw new RuntimeException(e);}
        });
        assertTrue(ctl.list(principal).stream().anyMatch(b->id.equals(b.get("id"))));
        assertArrayEquals(bytes,ctl.download(principal,id).getBody());
        var other=new ye.gov.taiz.edu.security.TaizUserPrincipal(principal.userId(),principal.username(),"اختبار","school_principal",principal.tenantId(),principal.districtId(),school);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->ctl.download(other,id));
        tx.executeWithoutResult(status->ctl.remove(principal,id));
        assertFalse(ctl.list(principal).stream().anyMatch(b->id.equals(b.get("id"))));

        var governor=db.queryForMap("SELECT id,tenant_id FROM users WHERE username='admin.taiz'");
        var admin=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)governor.get("id"),"admin.taiz","اختبار","governorate_admin",(UUID)governor.get("tenant_id"),null,null);
        var center=new ControlCenterController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var all=(java.util.List<?>)center.overview(admin).get("schools");
        assertEquals(existing+1,all.size());
        UUID districtId=db.queryForObject("SELECT district_id FROM schools WHERE id=?",UUID.class,school);
        var director=new ye.gov.taiz.edu.security.TaizUserPrincipal(UUID.randomUUID(),"dir","اختبار","district_director",admin.tenantId(),districtId,null);
        var scoped=(java.util.List<java.util.Map<String,Object>>)center.overview(director).get("schools");
        assertFalse(scoped.isEmpty());
        assertTrue(scoped.stream().allMatch(row->districtId.equals(row.get("district_id"))));
        var outside=new ye.gov.taiz.edu.security.TaizUserPrincipal(UUID.randomUUID(),"other","اختبار","governorate_admin",UUID.randomUUID(),null,null);
        assertTrue(((java.util.List<?>)center.overview(outside).get("schools")).isEmpty());
        db.update("UPDATE schools SET status='pending' WHERE id=?",school);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->center.approve(school,director));
        assertThrows(IllegalArgumentException.class,()->center.approve(school,outside));
        tx.executeWithoutResult(status->center.approve(school,admin));
        assertEquals("active",db.queryForObject("SELECT status FROM schools WHERE id=?",String.class,school));
        assertThrows(IllegalArgumentException.class,()->center.approve(school,admin));

        var management=new ye.gov.taiz.edu.academic.SchoolManagementController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var schoolData=management.overview(principal);
        assertEquals(principal.schoolId(),((java.util.Map<?,?>)schoolData.get("school")).get("id"));
        assertFalse(((java.util.List<?>)schoolData.get("grades")).isEmpty());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->management.overview(other));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->management.overview(admin));
        var subjects=(java.util.List<java.util.Map<String,Object>>)schoolData.get("subjects");
        var sections=(java.util.List<java.util.Map<String,Object>>)schoolData.get("sections");
        assertFalse(sections.isEmpty());
        var section=sections.getFirst();
        var subject=subjects.stream().filter(x->x.get("grade_id").equals(section.get("grade_id"))).findFirst().orElseThrow();
        UUID sectionId=(UUID)section.get("id"), subjectId=(UUID)subject.get("id");
        var req=new ye.gov.taiz.edu.academic.SchoolManagementController.CourseRequest(sectionId,subjectId);
        db.update("UPDATE courses SET subject_id=subject_id WHERE class_section_id=?",sectionId);
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->management.createCourse(principal,new ye.gov.taiz.edu.academic.SchoolManagementController.CourseRequest(UUID.randomUUID(),subjectId))));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->management.createCourse(other,req)));
        var candidates=db.queryForList("SELECT sub.id FROM subjects sub JOIN class_sections cs ON cs.grade_id=sub.grade_id WHERE cs.id=? AND NOT EXISTS(SELECT 1 FROM courses c WHERE c.class_section_id=cs.id AND c.subject_id=sub.id)",sectionId);
        if(!candidates.isEmpty()){
            var fresh=new ye.gov.taiz.edu.academic.SchoolManagementController.CourseRequest(sectionId,(UUID)candidates.getFirst().get("id"));
            UUID courseId=(UUID)tx.execute(status->management.createCourse(principal,fresh)).get("id");
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM courses WHERE id=? AND school_id=?",Integer.class,courseId,principal.schoolId()));
            assertThrows(IllegalArgumentException.class,()->tx.execute(status->management.createCourse(principal,fresh)));
        }



        var timetable=new ye.gov.taiz.edu.academic.TimetableService(db,management,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var assigned=db.queryForList("""
            SELECT c.id AS course_id,c.class_section_id,t.id AS teacher_id
            FROM courses c JOIN teacher_assignments ta ON ta.course_id=c.id
            JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=c.school_id
            JOIN users u ON u.id=t.user_id AND u.account_status='active'
            JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current
            WHERE c.school_id=? AND c.is_active ORDER BY c.id LIMIT 1
            """,principal.schoolId());
        assertFalse(assigned.isEmpty());
        var item=assigned.getFirst();
        var payload=new ye.gov.taiz.edu.academic.AcademicController.CreateTimetableSlotPayload((UUID)item.get("class_section_id"),(UUID)item.get("course_id"),(UUID)item.get("teacher_id"),"thursday",8,"20:00","20:45");
        var created=tx.execute(status->timetable.create(principal,payload));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM timetable_slots WHERE id=? AND school_id=?",Integer.class,created.get("id"),principal.schoolId()));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->timetable.create(principal,payload)));
        var overlap=new ye.gov.taiz.edu.academic.AcademicController.CreateTimetableSlotPayload(payload.classSectionId(),payload.courseId(),payload.teacherId(),"thursday",7,"20:30","21:00");
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->timetable.create(principal,overlap)));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->timetable.create(other,payload)));
        var invalid=new ye.gov.taiz.edu.academic.AcademicController.CreateTimetableSlotPayload(payload.classSectionId(),payload.courseId(),payload.teacherId(),"thursday",7,"25:00","26:00");
        assertThrows(IllegalArgumentException.class,()->ye.gov.taiz.edu.academic.TimetableService.validate(invalid));


        var scheduling=new ye.gov.taiz.edu.academic.LessonSchedulingService(db,management,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        UUID slot=(UUID)created.get("id");
        var next=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Aden")).with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.THURSDAY));
        // Keep the seeded academic year valid for deterministic CI runs in later calendar years.
        db.update("UPDATE academic_years SET end_date=GREATEST(end_date,?),start_date=LEAST(start_date,?) WHERE tenant_id=? AND is_current",next,next,principal.tenantId());
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->scheduling.schedule(principal,slot,next.minusDays(1))));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->scheduling.schedule(other,slot,next)));
        var session=tx.execute(status->scheduling.schedule(principal,slot,next));
        assertEquals("scheduled",session.get("session_status"));
        assertEquals(session.get("session_id"),tx.execute(status->scheduling.schedule(principal,slot,next)).get("session_id"));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM live_sessions WHERE timetable_slot_id=? AND lesson_date=?",Integer.class,slot,next));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id WHERE ls.id=? AND vc.school_id=? AND vc.lecturer_id=? AND ls.actual_start IS NULL",Integer.class,session.get("session_id"),principal.schoolId(),payload.teacherId()));


        UUID sessionId=(UUID)session.get("session_id");
        var teacherRow=db.queryForMap("SELECT u.id,u.tenant_id,u.district_id,u.school_id FROM teachers t JOIN users u ON u.id=t.user_id WHERE t.id=?",payload.teacherId());
        var lecturer=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)teacherRow.get("id"),db.queryForObject("SELECT username FROM users WHERE id=?",String.class,teacherRow.get("id")),"اختبار","lecturer",(UUID)teacherRow.get("tenant_id"),(UUID)teacherRow.get("district_id"),(UUID)teacherRow.get("school_id"));
        var videos=new ye.gov.taiz.edu.academic.LessonVideoController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var video=new ye.gov.taiz.edu.academic.LessonVideoController.Video("AbCdEf12345");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->videos.submit(lecturer,sessionId,video)));
        db.update("UPDATE live_sessions SET session_status='ended' WHERE id=?",sessionId);
        tx.execute(status->videos.submit(lecturer,sessionId,video));
        assertEquals("pending",db.queryForObject("SELECT review_status FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));
        var publish=new ye.gov.taiz.edu.academic.LessonVideoController.Review("published",true,video.videoId());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->videos.review(other,sessionId,publish)));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->videos.review(principal,sessionId,new ye.gov.taiz.edu.academic.LessonVideoController.Review("published",false,video.videoId()))));
        // The teacher replaced the link after the principal reviewed the original.
        var replacement=new ye.gov.taiz.edu.academic.LessonVideoController.Video("ZyXwVu98765");
        tx.execute(status->videos.submit(lecturer,sessionId,replacement));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->videos.review(principal,sessionId,publish)));
        assertEquals("pending",db.queryForObject("SELECT review_status FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));
        assertEquals(replacement.videoId(),db.queryForObject("SELECT youtube_video_id FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->videos.review(principal,sessionId,new ye.gov.taiz.edu.academic.LessonVideoController.Review("published",true,null))));
        var publishReplacement=new ye.gov.taiz.edu.academic.LessonVideoController.Review("published",true,replacement.videoId());
        tx.execute(status->videos.review(principal,sessionId,publishReplacement));
        assertEquals("published",db.queryForObject("SELECT review_status FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->videos.submit(lecturer,sessionId,video)));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->videos.review(principal,sessionId,new ye.gov.taiz.edu.academic.LessonVideoController.Review("withdrawn",false,video.videoId()))));
        assertEquals("published",db.queryForObject("SELECT review_status FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));
        tx.execute(status->videos.review(principal,sessionId,new ye.gov.taiz.edu.academic.LessonVideoController.Review("withdrawn",false,replacement.videoId())));
        assertEquals("withdrawn",db.queryForObject("SELECT review_status FROM lesson_video_archive WHERE session_id=?",String.class,sessionId));


        var board=new ye.gov.taiz.edu.academic.WhiteboardController(db,new com.fasterxml.jackson.databind.ObjectMapper());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->board.read(sessionId,lecturer));
        db.update("UPDATE live_sessions SET session_status='live' WHERE id=?",sessionId);
        assertEquals(0,board.read(sessionId,lecturer).revision());
        var stroke=new ye.gov.taiz.edu.academic.WhiteboardController.Stroke("#0B2D5B",3,java.util.List.of(new ye.gov.taiz.edu.academic.WhiteboardController.Point(100,100),new ye.gov.taiz.edu.academic.WhiteboardController.Point(200,200)));
        var update=new ye.gov.taiz.edu.academic.WhiteboardController.Update(0,java.util.List.of(stroke));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->board.save(sessionId,principal,update)));
        var savedBoard=tx.execute(status->board.save(sessionId,lecturer,update));
        assertEquals(1,savedBoard.revision());
        assertEquals(savedBoard,board.read(sessionId,principal));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->tx.execute(status->board.save(sessionId,lecturer,update)));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->board.read(sessionId,other));
        var bad=new ye.gov.taiz.edu.academic.WhiteboardController.Update(1,java.util.List.of(new ye.gov.taiz.edu.academic.WhiteboardController.Stroke("#0B2D5B",3,java.util.List.of(new ye.gov.taiz.edu.academic.WhiteboardController.Point(-1,0)))));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->board.save(sessionId,lecturer,bad)));
        tx.execute(status->board.save(sessionId,lecturer,new ye.gov.taiz.edu.academic.WhiteboardController.Update(1,java.util.List.of())));
        assertTrue(board.read(sessionId,lecturer).strokes().isEmpty());
        db.update("UPDATE live_sessions SET session_status='ended' WHERE id=?",sessionId);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->board.read(sessionId,lecturer));


        var interactions=new ye.gov.taiz.edu.academic.LessonInteractionController(db);
        var studentRows=db.queryForList("""
            SELECT u.id,u.tenant_id,u.district_id,u.school_id FROM students st JOIN users u ON u.id=st.user_id
            JOIN enrollments e ON e.student_id=st.id WHERE e.class_section_id=? AND e.status='approved'
            ORDER BY u.id
            """,payload.classSectionId());
        assertTrue(studentRows.size()>=2);
        var sr=studentRows.getFirst();
        var sr2=studentRows.get(1);
        var learner=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)sr.get("id"),db.queryForObject("SELECT username FROM users WHERE id=?",String.class,sr.get("id")),"اختبار","student",(UUID)sr.get("tenant_id"),(UUID)sr.get("district_id"),(UUID)sr.get("school_id"));
        var peer=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)sr2.get("id"),db.queryForObject("SELECT username FROM users WHERE id=?",String.class,sr2.get("id")),"اختبار","student",(UUID)sr2.get("tenant_id"),(UUID)sr2.get("district_id"),(UUID)sr2.get("school_id"));
        // PostgreSQL constraint and status semantics, isolated from later test fixtures.
        tx.executeWithoutResult(status->{
            UUID studentId=db.queryForObject("SELECT id FROM students WHERE user_id=?",UUID.class,learner.userId());
            assertNotNull(studentId);
            for(String recorded:java.util.List.of("present","late","absent","excused")){
                db.update("DELETE FROM attendance_records WHERE student_id=? AND session_id=?",studentId,sessionId);
                assertEquals(1,db.update("""
                    INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at)
                    VALUES (?,?,?,?,NOW())
                    """,studentId,learner.schoolId(),sessionId,recorded));
                var before=db.queryForMap("SELECT id,status,recorded_at FROM attendance_records WHERE student_id=? AND session_id=?",studentId,sessionId);
                assertEquals(0,db.update("""
                    INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at)
                    VALUES (?,?,?,'present',NOW())
                    ON CONFLICT (student_id,session_id) DO NOTHING
                    """,studentId,learner.schoolId(),sessionId));
                assertEquals(before,db.queryForMap("SELECT id,status,recorded_at FROM attendance_records WHERE student_id=? AND session_id=?",studentId,sessionId));
                assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM attendance_records WHERE student_id=? AND session_id=?",Integer.class,studentId,sessionId));
                String presenceSql="SELECT EXISTS(SELECT 1 FROM attendance_records WHERE student_id=? AND session_id=? AND school_id=? AND status IN ('present','late'))";
                assertEquals(java.util.List.of("present","late").contains(recorded),db.queryForObject(presenceSql,Boolean.class,studentId,sessionId,learner.schoolId()));
                assertEquals(Boolean.FALSE,db.queryForObject(presenceSql,Boolean.class,studentId,sessionId,UUID.randomUUID()));
            }
            status.setRollbackOnly();
        });
        var attendanceRoles=new ye.gov.taiz.edu.security.ActiveRoleService(db,new ye.gov.taiz.edu.security.DemoAccountPolicy(true));
        var attendance=new ye.gov.taiz.edu.academic.AttendanceManagementController(db,attendanceRoles);
        UUID markedStudent=db.queryForObject("SELECT id FROM students WHERE user_id=?",UUID.class,learner.userId());
        assertTrue(attendance.sessions(lecturer).stream().anyMatch(r->sessionId.equals(r.get("id"))));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->attendance.roster(sessionId,other));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->attendance.roster(sessionId,learner));
        tx.executeWithoutResult(status->{
            var row=attendance.roster(sessionId,principal).stream().filter(r->markedStudent.equals(r.get("student_id"))).findFirst().orElseThrow();
            String previous=(String)row.get("status");
            String next="excused".equals(previous)?"late":"excused";
            var mark=new ye.gov.taiz.edu.academic.AttendanceManagementController.Mark(markedStudent,next,previous);
            assertEquals(next,attendance.mark(sessionId,lecturer,mark).get("status"));
            assertEquals(next,db.queryForObject("SELECT status FROM attendance_records WHERE student_id=? AND session_id=?",String.class,markedStudent,sessionId));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->attendance.mark(sessionId,principal,mark));
            assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->attendance.mark(sessionId,principal,new ye.gov.taiz.edu.academic.AttendanceManagementController.Mark(UUID.randomUUID(),"present",null)));
            status.setRollbackOnly();
        });
        var hand=new ye.gov.taiz.edu.academic.LessonInteractionController.Submission("hand","");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->interactions.submit(sessionId,learner,hand)));
        db.update("UPDATE live_sessions SET session_status='live' WHERE id=?",sessionId);
        var handResult=tx.execute(status->interactions.submit(sessionId,learner,hand));
        UUID handId=(UUID)handResult.get("id");
        assertEquals(handId,tx.execute(status->interactions.submit(sessionId,learner,hand)).get("id"));
        assertTrue(interactions.list(sessionId,peer).isEmpty());
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->interactions.cancel(sessionId,handId,peer)));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->interactions.list(sessionId,other));
        var answer=new ye.gov.taiz.edu.academic.LessonInteractionController.Resolution("answered","تمت الإجابة");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->interactions.resolve(sessionId,handId,learner,answer)));
        assertEquals(1,interactions.list(sessionId,lecturer).size());
        tx.execute(status->interactions.resolve(sessionId,handId,lecturer,answer));
        assertEquals("answered",interactions.list(sessionId,learner).getFirst().get("status"));
        assertEquals("تمت الإجابة",interactions.list(sessionId,learner).getFirst().get("reply"));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->interactions.resolve(sessionId,handId,lecturer,answer)));
        db.update("UPDATE lesson_interactions SET created_at=NOW()-INTERVAL '10 seconds' WHERE id=?",handId);
        var q=new ye.gov.taiz.edu.academic.LessonInteractionController.Submission("question","ما الإجابة؟");
        UUID qid=(UUID)tx.execute(status->interactions.submit(sessionId,learner,q)).get("id");
        tx.execute(status->interactions.cancel(sessionId,qid,learner));
        assertEquals("cancelled",db.queryForObject("SELECT status FROM lesson_interactions WHERE id=?",String.class,qid));
        db.update("UPDATE live_sessions SET session_status='ended' WHERE id=?",sessionId);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->interactions.list(sessionId,learner));


        var homework=new ye.gov.taiz.edu.academic.HomeworkController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var newHomework=new ye.gov.taiz.edu.academic.HomeworkController.Create(payload.courseId(),"واجب تجريبي","أجب عن السؤال",10,java.time.OffsetDateTime.now().plusDays(1));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->homework.create(learner,newHomework)));
        assertFalse(homework.courses(lecturer).isEmpty());
        UUID homeworkId=(UUID)tx.execute(status->homework.create(lecturer,newHomework)).get("id");
        assertTrue(homework.list(learner).stream().anyMatch(row->homeworkId.equals(row.get("id"))));
        var hwAnswer=new ye.gov.taiz.edu.academic.HomeworkController.Answer("إجابة الطالب");
        tx.execute(status->homework.submit(homeworkId,learner,hwAnswer));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.submit(homeworkId,learner,hwAnswer)));
        assertNull(homework.list(peer).stream().filter(row->homeworkId.equals(row.get("id"))).findFirst().orElseThrow().get("answer"));
        var hwSubmission=homework.submissions(homeworkId,lecturer).getFirst();
        UUID submissionId=(UUID)hwSubmission.get("id");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->homework.submissions(homeworkId,learner));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.grade(homeworkId,submissionId,lecturer,new ye.gov.taiz.edu.academic.HomeworkController.Grade(11,""))));
        tx.execute(status->homework.grade(homeworkId,submissionId,lecturer,new ye.gov.taiz.edu.academic.HomeworkController.Grade(9,"جيد")));
        assertEquals(9,homework.list(learner).stream().filter(row->homeworkId.equals(row.get("id"))).findFirst().orElseThrow().get("score"));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.grade(homeworkId,submissionId,lecturer,new ye.gov.taiz.edu.academic.HomeworkController.Grade(8,""))));
        var revision=new ye.gov.taiz.edu.academic.HomeworkController.Revision(10,"ممتاز","إعادة مراجعة الحل",1);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->homework.revise(homeworkId,submissionId,learner,revision)));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.revise(homeworkId,submissionId,lecturer,new ye.gov.taiz.edu.academic.HomeworkController.Revision(8,"","",1))));
        tx.execute(status->homework.revise(homeworkId,submissionId,lecturer,revision));
        assertEquals(10,homework.list(learner).stream().filter(row->homeworkId.equals(row.get("id"))).findFirst().orElseThrow().get("score"));
        assertEquals(9,homework.history(homeworkId,submissionId,learner).getFirst().get("previous_score"));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.revise(homeworkId,submissionId,lecturer,revision)));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->homework.history(homeworkId,submissionId,peer));
        var photoHomework=(UUID)tx.execute(status->homework.create(lecturer,newHomework)).get("id");
        var imageBuffer=new java.io.ByteArrayOutputStream();
        try{javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(20,20,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",imageBuffer);}catch(java.io.IOException e){throw new AssertionError(e);}
        var photo=new org.springframework.mock.web.MockMultipartFile("images","test.png","image/png",imageBuffer.toByteArray());
        var invalidPhoto=new org.springframework.mock.web.MockMultipartFile("images","fake.png","image/png",new byte[]{1,2,3});
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.submitImages(photoHomework,learner,"",java.util.List.of(invalidPhoto))));
        UUID photoSubmission=(UUID)tx.execute(status->homework.submitImages(photoHomework,learner,"",java.util.List.of(photo,photo))).get("submission_id");
        assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM homework_images WHERE submission_id=?",Integer.class,photoSubmission));
        assertEquals(org.springframework.http.MediaType.IMAGE_JPEG,homework.image(photoHomework,photoSubmission,1,lecturer).getHeaders().getContentType());
        assertTrue(homework.image(photoHomework,photoSubmission,2,learner).getBody().length>0);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->homework.image(photoHomework,photoSubmission,1,peer));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->homework.submitImages(photoHomework,learner,"",java.util.List.of(photo))));
        db.update("UPDATE school_homework SET due_at=NOW()-INTERVAL '1 minute' WHERE id=?",homeworkId);
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->homework.submit(homeworkId,peer,hwAnswer)));


        var practice=new ye.gov.taiz.edu.academic.PracticeController(db,new com.fasterxml.jackson.databind.ObjectMapper(),org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        var question1=new ye.gov.taiz.edu.academic.PracticeController.Question(payload.courseId(),"الجبر","كم يساوي 2+2؟","multiple",java.util.List.of("1","2","3","4"),3,"الجمع");
        var question2=new ye.gov.taiz.edu.academic.PracticeController.Question(payload.courseId(),"الجبر","العدد 4 زوجي","boolean",java.util.List.of("صواب","خطأ"),0,"يقبل القسمة على اثنين");
        UUID pq1=(UUID)tx.execute(status->practice.createQuestion(lecturer,question1)).get("id");
        UUID pq2=(UUID)tx.execute(status->practice.createQuestion(lecturer,question2)).get("id");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->practice.bank(payload.courseId(),learner));
        assertEquals(2,practice.bank(payload.courseId(),lecturer).size());
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->practice.publish(lecturer,new ye.gov.taiz.edu.academic.PracticeController.Publish(payload.courseId(),"مكرر",java.util.List.of(pq1,pq1)))));
        UUID quiz=(UUID)tx.execute(status->practice.publish(lecturer,new ye.gov.taiz.edu.academic.PracticeController.Publish(payload.courseId(),"تدريب",java.util.List.of(pq1,pq2)))).get("id");
        assertEquals(2,practice.questions(quiz,learner).size());
        assertFalse(practice.questions(quiz,learner).getFirst().containsKey("correct_index"));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->practice.result(quiz,learner));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->practice.questions(quiz,other));
        var invalidAttempt=new ye.gov.taiz.edu.academic.PracticeController.Submission(java.util.Map.of(pq1.toString(),9,pq2.toString(),0));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->practice.submit(quiz,learner,invalidAttempt)));
        var attempt=new ye.gov.taiz.edu.academic.PracticeController.Submission(java.util.Map.of(pq1.toString(),3,pq2.toString(),1));
        assertEquals(1,tx.execute(status->practice.submit(quiz,learner,attempt)).get("score"));
        assertEquals(1,practice.result(quiz,learner).get("score"));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->practice.result(quiz,peer));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->practice.submit(quiz,learner,attempt)));


        var official=new ye.gov.taiz.edu.exams.OfficialExamManagement(db,new com.fasterxml.jackson.databind.ObjectMapper(),org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        UUID officialSubject=db.queryForObject("SELECT subject_id FROM courses WHERE id=?",UUID.class,payload.courseId());
        var opening=java.time.OffsetDateTime.now().plusHours(1);
        var closing=opening.plusHours(2);
        db.update("UPDATE academic_years SET end_date=GREATEST(end_date,?),start_date=LEAST(start_date,?) WHERE tenant_id=? AND is_current",closing.atZoneSameInstant(java.time.ZoneId.of("Asia/Aden")).toLocalDate(),opening.atZoneSameInstant(java.time.ZoneId.of("Asia/Aden")).toLocalDate(),lecturer.tenantId());
        var officialItem=new ye.gov.taiz.edu.exams.OfficialExamManagement.Item("2+2=4","true_false",java.util.List.of("صواب","خطأ"),0,10);
        var officialCreate=new ye.gov.taiz.edu.exams.OfficialExamManagement.Create(officialSubject,"اختبار تجريبي",45,opening,closing,java.util.List.of(officialItem));
        UUID officialId=(UUID)tx.execute(status->official.create(lecturer,officialCreate)).get("id");
        assertEquals("under_review",db.queryForObject("SELECT status FROM exams WHERE id=?",String.class,officialId));
        assertEquals(1,official.paper(officialId,principal).size());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->official.paper(officialId,other));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->official.publish(officialId,lecturer));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->official.publish(officialId,principal)));
        // Set up an approved, expired session to exercise independent publication.
        db.update("UPDATE exams SET status='active',approved_by=?,opens_at=NOW()-INTERVAL '2 hours',closes_at=NOW()-INTERVAL '1 hour' WHERE id=?",principal.userId(),officialId);
        UUID officialStudent=db.queryForObject("SELECT id FROM students WHERE user_id=?",UUID.class,learner.userId());
        UUID officialSession=UUID.randomUUID();
        db.update("INSERT INTO exam_sessions(id,exam_id,student_id,school_id,started_at,deadline_at,remaining_seconds) VALUES (?,?,?,?,NOW()-INTERVAL '2 hours',NOW()-INTERVAL '1 hour',0)",officialSession,officialId,officialStudent,learner.schoolId());
        UUID officialVersion=db.queryForObject("SELECT question_version_id FROM official_exam_items WHERE exam_id=?",UUID.class,officialId);
        db.update("INSERT INTO exam_answers(exam_session_id,question_version_id,answer_payload,saved_at) VALUES (?,?,jsonb_build_object(\'selected\',\'0\'),NOW()-INTERVAL \'90 minutes\')",officialSession,officialVersion);
        var published=tx.execute(status->official.publish(officialId,principal));
        assertEquals(1,published.get("published_count"));
        assertEquals(1,published.get("finalized_count"));
        assertEquals(10,db.queryForObject("SELECT final_score FROM exam_grades WHERE exam_session_id=?",java.math.BigDecimal.class,officialSession).intValueExact());
        assertTrue(db.queryForObject("SELECT is_published FROM exam_grades WHERE exam_session_id=?",Boolean.class,officialSession));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->official.publish(officialId,principal)));


        var guardianRow=db.queryForMap("SELECT id,tenant_id FROM users WHERE username='guardian.ali'");
        var guardianPrincipal=new ye.gov.taiz.edu.security.TaizUserPrincipal((UUID)guardianRow.get("id"),"guardian.ali","اختبار","guardian",(UUID)guardianRow.get("tenant_id"),null,null);
        var guardians=new ye.gov.taiz.edu.guardian.GuardianController(db,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        UUID guardianId=db.queryForObject("SELECT id FROM guardians WHERE user_id=?",UUID.class,guardianPrincipal.userId());
        UUID childId=db.queryForObject("SELECT id FROM students WHERE user_id=?",UUID.class,learner.userId());
        String childNumber=db.queryForObject("SELECT student_number FROM students WHERE id=?",String.class,childId);
        db.update("DELETE FROM guardian_student_links WHERE guardian_id=? AND student_id=?",guardianId,childId);
        var linkRequest=new ye.gov.taiz.edu.guardian.GuardianController.LinkChildPayload(childNumber,"father");
        var response=tx.execute(status->guardians.requestChildLink(linkRequest,guardianPrincipal));
        assertEquals(response,tx.execute(status->guardians.requestChildLink(new ye.gov.taiz.edu.guardian.GuardianController.LinkChildPayload("UNKNOWN-TEST","father"),guardianPrincipal)));
        UUID link=db.queryForObject("SELECT id FROM guardian_student_links WHERE guardian_id=? AND student_id=?",UUID.class,guardianId,childId);
        assertFalse(guardians.getMyVerifiedChildren(guardianPrincipal).stream().anyMatch(c->childId.equals(c.get("student_id"))));
        var reviewLink=new ye.gov.taiz.edu.guardian.GuardianController.Review("verified",true,"وثائق تجريبية");
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->tx.execute(status->guardians.review(link,reviewLink,other)));
        assertThrows(IllegalArgumentException.class,()->tx.execute(status->guardians.review(link,new ye.gov.taiz.edu.guardian.GuardianController.Review("verified",false,""),principal)));
        tx.execute(status->guardians.review(link,reviewLink,principal));
        var child=guardians.getMyVerifiedChildren(guardianPrincipal).stream().filter(c->childId.equals(c.get("student_id"))).findFirst().orElseThrow();
        assertFalse(((java.util.List<?>)child.get("homework")).isEmpty());
        assertFalse(((java.util.List<?>)child.get("practice")).isEmpty());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM guardian_link_reviews WHERE link_id=?",Integer.class,link));
        tx.execute(status->guardians.review(link,new ye.gov.taiz.edu.guardian.GuardianController.Review("revoked",false,"إلغاء تجريبي"),principal));
        assertFalse(guardians.getMyVerifiedChildren(guardianPrincipal).stream().anyMatch(c->childId.equals(c.get("student_id"))));


        var reports=new ye.gov.taiz.edu.reports.LearningReportController(db);
        var report=reports.schools(principal,"all");
        var reportRows=(java.util.List<java.util.Map<String,Object>>)report.get("schools");
        assertEquals(1,reportRows.size());
        assertEquals(principal.schoolId(),reportRows.getFirst().get("id"));
        assertTrue(((Number)reportRows.getFirst().get("enrolled_students")).longValue()>=2);
        assertTrue(((Number)reportRows.getFirst().get("homework_graded")).longValue()>=1);
        assertTrue(((Number)reportRows.getFirst().get("practice_attempts")).longValue()>=1);
        assertNull(reportRows.getFirst().get("marks_earned"));
        assertEquals("all",report.get("attendance_period"));
        var schoolReport=reportRows.getFirst();
        long statuses=java.util.stream.Stream.of("present_records","late_records","absent_records","excused_records")
            .mapToLong(k->((Number)schoolReport.get(k)).longValue()).sum();
        assertEquals(((Number)schoolReport.get("attendance_records")).longValue(),statuses);
        assertEquals("day",reports.schools(principal,"day").get("attendance_period"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->reports.schools(principal,"invalid"));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->reports.schools(other,"all"));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->reports.schools(learner,"all"));
        assertFalse(((java.util.List<?>)reports.schools(admin,"all").get("schools")).isEmpty());


        var roles=new ye.gov.taiz.edu.security.ActiveRoleService(db,new ye.gov.taiz.edu.security.DemoAccountPolicy(true));
        assertTrue(roles.isActive(principal));
        assertTrue(roles.isActive(lecturer));
        assertTrue(roles.isActive(learner));
        assertFalse(roles.isActive(other));
        assertFalse(roles.isActive(new ye.gov.taiz.edu.security.TaizUserPrincipal(
            principal.userId(),"incorrect-synthetic-username","اختبار",principal.roleCode(),principal.tenantId(),principal.districtId(),principal.schoolId())));
        var productionRoles=new ye.gov.taiz.edu.security.ActiveRoleService(db,new ye.gov.taiz.edu.security.DemoAccountPolicy(false));
        assertFalse(productionRoles.isActive(admin));
        // Real PostgreSQL role-state checks; every mutation is rolled back.
        assertFalse(roles.isActive(new ye.gov.taiz.edu.security.TaizUserPrincipal(
            principal.userId(),principal.username(),"اختبار","school_principal",UUID.randomUUID(),principal.districtId(),principal.schoolId())));
        assertFalse(roles.isActive(new ye.gov.taiz.edu.security.TaizUserPrincipal(
            principal.userId(),principal.username(),"اختبار","school_principal",principal.tenantId(),UUID.randomUUID(),principal.schoolId())));
        assertFalse(roles.isActive(new ye.gov.taiz.edu.security.TaizUserPrincipal(
            principal.userId(),principal.username(),"اختبار","governorate_admin",principal.tenantId(),null,null)));
        for(String accountState:java.util.List.of("locked","disabled","pending_verification")){
            tx.executeWithoutResult(status->{
                assertEquals(1,db.update("UPDATE users SET account_status=? WHERE id=?",accountState,principal.userId()));
                assertFalse(roles.isActive(principal));
                assertTrue(roles.isActive(lecturer));
                status.setRollbackOnly();
            });
            assertTrue(roles.isActive(principal));
        }
        tx.executeWithoutResult(status->{
            assertTrue(db.update("""
                UPDATE user_roles SET valid_from=NOW()-INTERVAL '2 days',valid_until=NOW()-INTERVAL '1 day'
                WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='school_principal')
                """,principal.userId())>0);
            assertFalse(roles.isActive(principal));
            assertTrue(roles.isActive(lecturer));
            status.setRollbackOnly();
        });
        assertTrue(roles.isActive(principal));
        tx.executeWithoutResult(status->{
            assertTrue(db.update("""
                UPDATE user_roles SET valid_from=NOW()+INTERVAL '1 day',valid_until=NULL
                WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='school_principal')
                """,principal.userId())>0);
            assertFalse(roles.isActive(principal));
            status.setRollbackOnly();
        });
        assertTrue(roles.isActive(principal));
        tx.executeWithoutResult(status->{
            assertTrue(db.update("""
                UPDATE user_roles SET scope_id=gen_random_uuid()
                WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='school_principal')
                """,principal.userId())>0);
            assertFalse(roles.isActive(principal));
            status.setRollbackOnly();
        });
        assertTrue(roles.isActive(principal));
        tx.executeWithoutResult(status->{
            assertEquals(1,db.update("UPDATE tenants SET is_active=FALSE WHERE id=?",principal.tenantId()));
            assertFalse(roles.isActive(principal));
            assertFalse(roles.isActive(lecturer));
            assertFalse(roles.isActive(learner));
            assertFalse(roles.isActive(admin));
            status.setRollbackOnly();
        });
        assertTrue(roles.isActive(principal));
        assertTrue(roles.isActive(admin));
        var readiness=new ye.gov.taiz.edu.auth.AccountReadinessController(db,roles);
        var readyRows=(java.util.List<java.util.Map<String,Object>>)readiness.overview(principal).get("schools");
        assertEquals(1,readyRows.size());
        assertEquals(principal.schoolId(),readyRows.getFirst().get("id"));
        assertTrue(((Number)readyRows.getFirst().get("student_accounts")).longValue()>=2);
        assertTrue(((Number)readyRows.getFirst().get("teacher_accounts")).longValue()>=1);
        assertFalse(((java.util.List<?>)readiness.overview(admin).get("schools")).isEmpty());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->readiness.overview(other));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->readiness.overview(learner));
        tx.executeWithoutResult(status->{
            db.update("UPDATE schools SET status='suspended' WHERE id=?",principal.schoolId());
            assertFalse(roles.isActive(principal));
            assertFalse(roles.isActive(lecturer));
            assertFalse(roles.isActive(learner));
            assertTrue(roles.isActive(admin));
            status.setRollbackOnly();
        });
        assertTrue(roles.isActive(principal));
        tx.executeWithoutResult(status->{
            db.update("UPDATE districts SET is_active=FALSE WHERE id=?",principal.districtId());
            assertFalse(roles.isActive(principal));
            assertFalse(roles.isActive(learner));
            status.setRollbackOnly();
        });


        var alerts=new ye.gov.taiz.edu.notifications.LearningAlertsController(db,roles);
        var studentAlerts=alerts.alerts(learner);
        assertTrue(studentAlerts.stream().anyMatch(alertRow->"grade".equals(alertRow.get("kind"))&&submissionId.toString().equals(alertRow.get("event_id"))));
        assertFalse(alerts.alerts(peer).stream().anyMatch(alertRow->submissionId.toString().equals(alertRow.get("event_id"))));
        assertFalse(alerts.alerts(guardianPrincipal).stream().anyMatch(alertRow->submissionId.toString().equals(alertRow.get("event_id"))));
        assertTrue(alerts.alerts(lecturer).stream().anyMatch(alertRow->"review".equals(alertRow.get("kind"))));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->alerts.alerts(other));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->alerts.alerts(admin));


        var studyGuide=new ye.gov.taiz.edu.academic.StudyGuideController(db,roles);
        var study=studyGuide.guide(learner);
        assertEquals(false,study.get("blocked"));
        var studyTopics=(java.util.List<java.util.Map<String,Object>>)study.get("topics");
        assertTrue(studyTopics.stream().anyMatch(topicRow->"الجبر".equals(topicRow.get("topic"))&&((Number)topicRow.get("answered")).intValue()==2&&((Number)topicRow.get("correct")).intValue()==1));
        assertEquals(1,((java.util.List<?>)study.get("reviews")).size());
        assertTrue(((java.util.List<?>)studyGuide.guide(peer).get("reviews")).isEmpty());
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->studyGuide.guide(lecturer));
        assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->studyGuide.guide(other));
        tx.executeWithoutResult(status->{
            db.update("UPDATE exams SET status='active' WHERE id=?",officialId);
            db.update("UPDATE exam_sessions SET session_state='in_progress',deadline_at=NOW()+INTERVAL '10 minutes' WHERE id=?",officialSession);
            assertEquals(true,studyGuide.guide(learner).get("blocked"));
            status.setRollbackOnly();
        });

        var supSeed=db.queryForMap("SELECT u.id,u.username,u.tenant_id,sup.id AS supervisor_id FROM users u JOIN supervisors sup ON sup.user_id=u.id WHERE u.tenant_id=? AND u.account_status='active' LIMIT 1",principal.tenantId());
        UUID supUser=(UUID)supSeed.get("id"),supId=(UUID)supSeed.get("supervisor_id");
        tx.executeWithoutResult(status->{
            db.update("UPDATE users SET district_id=? WHERE id=?",principal.districtId(),supUser);
            db.update("UPDATE user_roles SET scope_id=? WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='supervisor')",principal.districtId(),supUser);
            db.update("INSERT INTO supervisor_assignments(supervisor_id,school_id) VALUES (?,?) ON CONFLICT DO NOTHING",supId,principal.schoolId());
            var followSupervisor=new ye.gov.taiz.edu.security.TaizUserPrincipal(supUser,(String)supSeed.get("username"),"اختبار","supervisor",principal.tenantId(),principal.districtId(),null);
            UUID followVisit=UUID.randomUUID();
            db.update("INSERT INTO inspection_visits(id,supervisor_id,school_id,visit_type,scheduled_date,axes_scores,recommendations,follow_up_date,status) VALUES (?,?,?,'virtual',CURRENT_DATE,'{}'::jsonb,'توصية اختبار',CURRENT_DATE,'completed')",followVisit,supId,principal.schoolId());
            var followups=new ye.gov.taiz.edu.supervision.InspectionFollowupController(db,roles,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
            assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->followups.submit(followVisit,other,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Submission("إجراء","شاهد",0)));
            followups.submit(followVisit,principal,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Submission("إجراء","شاهد",0));
            assertThrows(IllegalArgumentException.class,()->followups.submit(followVisit,principal,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Submission("إجراء","شاهد",0)));
            followups.review(followVisit,followSupervisor,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Review("returned","استكمال",1));
            followups.submit(followVisit,principal,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Submission("إجراء ثان","شاهد ثان",2));
            followups.review(followVisit,followSupervisor,new ye.gov.taiz.edu.supervision.InspectionFollowupController.Review("verified","تم التحقق",3));
            assertEquals(100,db.queryForObject("SELECT completion_percentage FROM inspection_visits WHERE id=?",Integer.class,followVisit));
            assertEquals(4,db.queryForObject("SELECT COUNT(*) FROM inspection_followup_history WHERE visit_id=?",Integer.class,followVisit));
            status.setRollbackOnly();
        });

        var operations=new ye.gov.taiz.edu.ops.OperationsNocController(db,roles,org.mockito.Mockito.mock(ye.gov.taiz.edu.audit.AuditLogService.class));
        tx.executeWithoutResult(status->{
            var ticket=(UUID)operations.openSupportTicket(new ye.gov.taiz.edu.ops.OperationsNocController.CreateSupportTicketPayload("school_network","P3","بلاغ اختبار"),principal).getBody().get("ticket_id");
            assertTrue(operations.listTickets(principal).stream().anyMatch(ticketRow->ticket.equals(ticketRow.get("id"))));
            assertFalse(operations.listTickets(learner).stream().anyMatch(ticketRow->ticket.equals(ticketRow.get("id"))));
            assertThrows(ye.gov.taiz.edu.common.TenantAccessException.class,()->operations.transition(ticket,new ye.gov.taiz.edu.ops.OperationsNocController.Transition("assigned","بدء",0),learner));
            operations.transition(ticket,new ye.gov.taiz.edu.ops.OperationsNocController.Transition("assigned","بدء",0),admin);
            assertThrows(IllegalArgumentException.class,()->operations.transition(ticket,new ye.gov.taiz.edu.ops.OperationsNocController.Transition("resolved","إصلاح",0),admin));
            operations.transition(ticket,new ye.gov.taiz.edu.ops.OperationsNocController.Transition("resolved","إصلاح",1),admin);
            operations.transition(ticket,new ye.gov.taiz.edu.ops.OperationsNocController.Transition("closed","تحقق",2),admin);
            assertEquals(3,db.queryForObject("SELECT COUNT(*) FROM support_ticket_history WHERE ticket_id=?",Integer.class,ticket));
            assertEquals("not_configured",operations.getNocDashboard(admin).get("telemetry_status"));
            status.setRollbackOnly();
        });

    }
}
