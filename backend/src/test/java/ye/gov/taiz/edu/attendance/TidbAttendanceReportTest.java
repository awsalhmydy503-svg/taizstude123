package ye.gov.taiz.edu.attendance;

import java.time.LocalDate;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfEnvironmentVariable(named="TAIZ_TEST_LOCAL_TIDB",matches="true")
class TidbAttendanceReportTest {
    @Test void reportPreservesYemenDateCountsArabicSearchAndScope() {
        var source=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:14000/taiz_schema_fixture","root","");
        var db=new JdbcTemplate(source);
        var controller=new AttendanceReportController(db,mock(AuditLogService.class));
        ReflectionTestUtils.setField(controller,"tidb",true);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            var fixture=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='fixture.user'");
            String user=fixture.get("id").toString(), tenant=fixture.get("tenant_id").toString(),
                school=fixture.get("school_id").toString(), district=fixture.get("district_id").toString();
            db.update("UPDATE users SET account_status='active' WHERE id=?",user);
            db.update("UPDATE academic_years SET is_current=TRUE WHERE tenant_id=? AND code='Y1'",tenant);
            String section=UUID.randomUUID().toString(),course=UUID.randomUUID().toString(),room=UUID.randomUUID().toString();
            db.update("""
                INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name)
                SELECT ?,?,y.id,g.id,'حضور اختبار' FROM academic_years y JOIN grades g ON g.tenant_id=y.tenant_id
                WHERE y.tenant_id=? AND y.code='Y1' AND g.code='G1'
                """,section,school,tenant);
            db.update("""
                INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar)
                SELECT ?,cs.school_id,cs.academic_year_id,s.id,cs.id,'درس حضور'
                FROM class_sections cs JOIN subjects s ON s.grade_id=cs.grade_id AND s.tenant_id=?
                WHERE cs.id=? AND s.code='MATH'
                """,course,tenant,section);
            db.update("""
                INSERT INTO virtual_classrooms(id,school_id,course_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash,class_section_id)
                SELECT ?,?,?,id,'school','ATT-FIXTURE','درس حضور','!unusable',? FROM teachers WHERE user_id=? AND school_id=?
                """,room,school,course,section,user,school);
            String student=db.queryForObject("SELECT id FROM students WHERE user_id=?",String.class,user);
            db.update("UPDATE students SET enrollment_status='active' WHERE id=?",student);
            db.update("""
                INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status)
                SELECT ?,school_id,academic_year_id,grade_id,id,'approved' FROM class_sections WHERE id=?
                """,student,section);
            String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();
            db.update("INSERT INTO live_sessions(id,classroom_id,scheduled_start,scheduled_end,session_status) VALUES(?,?,'2026-12-06 21:30:00','2026-12-06 22:00:00','ended'),(?,?,'2026-12-07 09:00:00','2026-12-07 10:00:00','ended')",first,room,second,room);
            db.update("INSERT INTO attendance_records(student_id,school_id,session_id,status) VALUES(?,?,?,'present')",student,school,first);
            var principal=new TaizUserPrincipal(UUID.fromString(user),"fixture.user","اختبار","school_principal",UUID.fromString(tenant),UUID.fromString(district),UUID.fromString(school));
            LocalDate day=LocalDate.of(2026,12,7);
            assertTrue(((List<?>)controller.report(principal,day,"day",null,"",0).get("rows")).isEmpty());
            db.update("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('school_principal','مدير',3)");
            db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,'school',? FROM roles WHERE code='school_principal'",user,school);
            var report=controller.report(principal,day,"day",null,"اختبار",0);
            var counts=(Map<?,?>)report.get("counts");
            assertEquals(2,((Number)counts.get("total")).intValue());
            assertEquals(1,((Number)counts.get("present_count")).intValue());
            assertEquals(1,((Number)counts.get("unreviewed_count")).intValue());
            assertEquals(0,((Number)counts.get("absent_count")).intValue());
            var other=new TaizUserPrincipal(principal.userId(),principal.username(),principal.fullNameAr(),principal.roleCode(),UUID.randomUUID(),principal.districtId(),principal.schoolId());
            assertTrue(((List<?>)controller.report(other,day,"day",null,"",0).get("rows")).isEmpty());
            db.update("DELETE FROM user_roles WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='school_principal')",user);
            assertTrue(((List<?>)controller.report(principal,day,"day",null,"",0).get("rows")).isEmpty());
        });
    }
}
