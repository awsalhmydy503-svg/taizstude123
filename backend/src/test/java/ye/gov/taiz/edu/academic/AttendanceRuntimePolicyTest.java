package ye.gov.taiz.edu.academic;

import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.auth.DemoAccountBootstrap;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class AttendanceRuntimePolicyTest {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:17-alpine").withDatabaseName("taiz_education_isolated_demo_db");
    private record Lesson(UUID school,UUID section,UUID student,UUID session,UUID user){}
    @Test void actualRestrictedLoginEnforcesSessionRosterWritesAndAudit() {
        var owner=new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
        Flyway.configure().dataSource(owner).schemas("taiz_app").defaultSchema("taiz_app").load().migrate();
        String url=pg.getJdbcUrl()+(pg.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=taiz_app";
        var src=new DriverManagerDataSource(url,pg.getUsername(),pg.getPassword());
        var db=new JdbcTemplate(src);
        var bootstrap=new DemoAccountBootstrap(db,new BCryptPasswordEncoder(),"Isolated-test-password-12345",
            Base64.getEncoder().encodeToString(new byte[20]),Base64.getEncoder().encodeToString(new byte[32]),true);
        new TransactionTemplate(new DataSourceTransactionManager(src)).executeWithoutResult(s->{
            try {bootstrap.run(null);}catch(Exception e){throw new IllegalStateException(e);}
        });
        var ids=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='demo.taiz'");
        UUID user=(UUID)ids.get("id"),tenant=(UUID)ids.get("tenant_id"),district=(UUID)ids.get("district_id"),school=(UUID)ids.get("school_id");
        UUID session=db.queryForObject("SELECT ls.id FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id WHERE vc.school_id=?",UUID.class,school);
        UUID student=db.queryForObject("SELECT st.id FROM students st JOIN users u ON u.id=st.user_id WHERE u.username='demo.dependent'",UUID.class);
        UUID year=db.queryForObject("SELECT id FROM academic_years WHERE tenant_id=? AND is_current",UUID.class,tenant);
        UUID grade=db.queryForObject("SELECT id FROM grades WHERE tenant_id=? AND code='DEMO-G09'",UUID.class,tenant);
        UUID subject=db.queryForObject("SELECT id FROM subjects WHERE tenant_id=? AND code='DEMO-MATH-G09'",UUID.class,tenant);
        db.update("UPDATE live_sessions SET session_status='ended' WHERE id=?",session);
        Lesson peer=lesson(db,tenant,district,school,year,grade,subject);
        UUID otherSchool=UUID.randomUUID();
        db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES (?,?,?,?,?,'public','combined','active')",otherSchool,tenant,district,"TEST-"+otherSchool,"Other school");
        Lesson outside=lesson(db,tenant,district,otherSchool,year,grade,subject);
        String password=UUID.randomUUID().toString()+UUID.randomUUID();
        db.execute("CREATE ROLE taiz_attendance_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD '"+password+"'");
        new ResourceDatabasePopulator(new ClassPathResource("supabase/attendance-runtime-policy.sql")).execute(src);
        var runtimeSource=new DriverManagerDataSource(url+"&options=-c%20statement_timeout%3D15000%20-c%20lock_timeout%3D5000","taiz_attendance_runtime",password);
        var runtime=new JdbcTemplate(runtimeSource);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(runtimeSource));
        var active=new ActiveRoleService(runtime,new DemoAccountPolicy(false));
        org.springframework.test.util.ReflectionTestUtils.setField(active,"authTransactionScope",true);
        var ctl=new AttendanceManagementController(runtime,active);
        org.springframework.test.util.ReflectionTestUtils.setField(ctl,"attendanceTransactionScope",true);
        var lecturer=new TaizUserPrincipal(user,"demo.taiz","Fixture","lecturer",tenant,district,school);
        var principal=new TaizUserPrincipal(user,"demo.taiz","Fixture","school_principal",tenant,district,school);
        assertEquals("taiz_attendance_runtime",runtime.queryForObject("SELECT session_user",String.class));
        assertFalse(runtime.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",Boolean.class));
        assertFalse(runtime.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','password_hash','SELECT')",Boolean.class));
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM attendance_records",Integer.class));
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM live_sessions",Integer.class));
        try {
            authenticate(lecturer);
            assertTrue(active.isActive(lecturer));
            assertEquals(List.of(session),tx.execute(s->ctl.sessions(lecturer).stream().map(m->m.get("id")).toList()));
            assertEquals(2,tx.execute(s->ctl.roster(session,lecturer)).size());
            assertThrows(TenantAccessException.class,()->tx.execute(s->ctl.roster(peer.session(),lecturer)));
            assertThrows(TenantAccessException.class,()->tx.execute(s->ctl.roster(outside.session(),lecturer)));
            assertThrows(TenantAccessException.class,()->tx.execute(s->ctl.mark(session,lecturer,new AttendanceManagementController.Mark(peer.student(),"present",null))));
            assertEquals("present",tx.execute(s->ctl.mark(session,lecturer,new AttendanceManagementController.Mark(student,"present",null))).get("status"));
            assertEquals("late",tx.execute(s->ctl.mark(session,lecturer,new AttendanceManagementController.Mark(student,"late","present"))).get("status"));
            assertDenied(()->tx.execute(s->{
                ctl.sessions(lecturer);
                return runtime.update("INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at) VALUES (?,?,?,'present',NOW())",peer.student(),school,session);
            }));
            assertDenied(()->tx.execute(s->{
                ctl.sessions(lecturer);
                return runtime.update("INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at) VALUES (?,?,?,'present',NOW())",peer.student(),school,peer.session());
            }));
            assertDenied(()->tx.execute(s->{
                ctl.sessions(lecturer);
                return runtime.update("INSERT INTO attendance_records(student_id,school_id,session_id,status,recorded_at) VALUES (?,?,?,'present',NOW())",outside.student(),otherSchool,outside.session());
            }));
            assertDenied(()->tx.execute(s->{
                ctl.sessions(lecturer);
                return runtime.update("UPDATE live_sessions SET scheduled_start=NOW() WHERE id=?",session);
            }));
            authenticate(principal);
            assertEquals(2,tx.execute(s->ctl.sessions(principal)).size());
            assertEquals("absent",tx.execute(s->ctl.mark(peer.session(),principal,new AttendanceManagementController.Mark(peer.student(),"absent",null))).get("status"));
            assertThrows(TenantAccessException.class,()->tx.execute(s->ctl.roster(outside.session(),principal)));
            db.update("UPDATE live_sessions SET session_status='live' WHERE id=?",peer.session());
            assertDenied(()->tx.execute(s->{
                ctl.sessions(principal);
                return runtime.update("UPDATE attendance_records SET status='excused' WHERE session_id=?",peer.session());
            }));
            assertEquals(3,db.queryForObject("SELECT count(*)::int FROM audit_logs WHERE action_code='ATTENDANCE_MARKED'",Integer.class));
            db.update("UPDATE users SET account_status='locked' WHERE id=?",user);
            assertThrows(TenantAccessException.class,()->tx.execute(s->ctl.sessions(principal)));
        } finally {SecurityContextHolder.clearContext();}
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM attendance_records",Integer.class));
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM live_sessions",Integer.class));
        assertEquals(2,db.queryForObject("SELECT count(*)::int FROM attendance_records WHERE school_id=?",Integer.class,school));
        assertEquals(0,db.queryForObject("SELECT count(*)::int FROM attendance_records WHERE school_id=?",Integer.class,otherSchool));
        db.execute("ALTER ROLE taiz_attendance_runtime NOLOGIN");
        db.update("UPDATE users SET account_status='active' WHERE id=?",user);
        var ownerRoles=new ActiveRoleService(db,new DemoAccountPolicy(false));
        var routed=new AttendanceManagementController(db,ownerRoles);
        org.springframework.test.util.ReflectionTestUtils.setField(routed,"scopedRuntimeRoles",true);
        var routedTx=new TransactionTemplate(new DataSourceTransactionManager(src));
        try{
            authenticate(lecturer);
            routedTx.executeWithoutResult(s->{
                assertEquals(List.of(session),routed.sessions(lecturer).stream().map(m->m.get("id")).toList());
                assertEquals("taiz_attendance_runtime",db.queryForObject("SELECT current_user",String.class));
            });
            assertThrows(TenantAccessException.class,()->routedTx.execute(s->routed.roster(outside.session(),lecturer)));
            assertEquals("present",routedTx.execute(s->routed.mark(session,lecturer,new AttendanceManagementController.Mark(student,"present","late"))).get("status"));
            assertEquals(pg.getUsername(),db.queryForObject("SELECT current_user",String.class));
        }finally{SecurityContextHolder.clearContext();}
    }

    private static void assertDenied(org.junit.jupiter.api.function.Executable action) {
        var failure=assertThrows(DataAccessException.class,action);
        var cause=failure.getMostSpecificCause();
        assertInstanceOf(java.sql.SQLException.class,cause);
        assertEquals("42501",((java.sql.SQLException)cause).getSQLState(),"Expected permission denial, not a timeout or unrelated SQL error");
    }

    private static Lesson lesson(JdbcTemplate db,UUID tenant,UUID district,UUID school,UUID year,UUID grade,UUID subject) {
        UUID actor=UUID.randomUUID(),learner=UUID.randomUUID(),teacher=UUID.randomUUID(),student=UUID.randomUUID(),
            section=UUID.randomUUID(),course=UUID.randomUUID(),room=UUID.randomUUID(),session=UUID.randomUUID(),slot=UUID.randomUUID();
        for(UUID uid:List.of(actor,learner))
            db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status) VALUES (?,?,?,?,?,'Fixture','!LOCKED-NO-CREDENTIAL!','active')",uid,tenant,district,school,"fixture."+uid);
        db.update("INSERT INTO teachers(id,user_id,school_id,employee_number,specialization) VALUES (?,?,?,?, 'Math')",teacher,actor,school,"EMP-"+teacher);
        db.update("INSERT INTO students(id,user_id,school_id,student_number,enrollment_status) VALUES (?,?,?,?,'active')",student,learner,school,"STU-"+student);
        db.update("INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name) VALUES (?,?,?,?,?)",section,school,year,grade,"Fixture-"+section.toString().substring(0,8));
        db.update("INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status,approved_at) VALUES (?,?,?,?,?,'approved',NOW())",student,school,year,grade,section);
        db.update("INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar,is_active) VALUES (?,?,?,?,?,'Fixture',true)",course,school,year,subject,section);
        db.update("INSERT INTO teacher_assignments(teacher_id,course_id) VALUES (?,?)",teacher,course);
        db.update("INSERT INTO timetable_slots(id,school_id,class_section_id,course_id,teacher_id,day_of_week,period_number,start_time,end_time) VALUES (?,?,?,?,?,'sunday',1,'08:00','08:45')",slot,school,section,course,teacher);
        db.update("INSERT INTO virtual_classrooms(id,school_id,class_section_id,course_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash) VALUES (?,?,?,?,?,'school',?,'Fixture','unconfigured')",room,school,section,course,teacher,"ROOM-"+room);
        var day=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Aden")).with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SUNDAY));
        var start=day.atTime(8,0).atZone(java.time.ZoneId.of("Asia/Aden")).toOffsetDateTime();
        db.update("INSERT INTO live_sessions(id,classroom_id,scheduled_start,scheduled_end,session_status,timetable_slot_id,lesson_date) VALUES (?,?,?,?,'ended',?,?)",session,room,start,start.plusMinutes(45),slot,day);
        return new Lesson(school,section,student,session,actor);
    }
    private static void authenticate(TaizUserPrincipal p) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
}
