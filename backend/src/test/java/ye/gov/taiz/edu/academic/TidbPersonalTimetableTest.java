package ye.gov.taiz.edu.academic;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="TAIZ_TEST_LOCAL_TIDB",matches="true")
class TidbPersonalTimetableTest {
    @Test void timetableRequiresCurrentRoleAndSchoolScope() {
        var source=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:14000/taiz_schema_fixture","root","");
        var db=new JdbcTemplate(source);
        var controller=new PersonalTimetableController(db);
        ReflectionTestUtils.setField(controller,"tidb",true);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            var fixture=db.queryForMap("SELECT id,tenant_id,district_id,school_id FROM users WHERE username='fixture.user'");
            String user=fixture.get("id").toString(), tenant=fixture.get("tenant_id").toString(),
                school=fixture.get("school_id").toString(), district=fixture.get("district_id").toString();
            db.update("UPDATE users SET account_status='active' WHERE id=?",user);
            db.update("UPDATE academic_years SET is_current=TRUE WHERE tenant_id=? AND code='Y1'",tenant);
            String section=UUID.randomUUID().toString(),course=UUID.randomUUID().toString();
            db.update("""
                INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name)
                SELECT ?,?,y.id,g.id,'جدول اختبار' FROM academic_years y JOIN grades g ON g.tenant_id=y.tenant_id
                WHERE y.tenant_id=? AND y.code='Y1' AND g.code='G1'
                """,section,school,tenant);
            db.update("""
                INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar)
                SELECT ?,cs.school_id,cs.academic_year_id,s.id,cs.id,'درس اختبار'
                FROM class_sections cs JOIN subjects s ON s.grade_id=cs.grade_id AND s.tenant_id=?
                WHERE cs.id=? AND s.code='MATH'
                """,course,tenant,section);
            db.update("""
                INSERT INTO timetable_slots(school_id,class_section_id,course_id,teacher_id,day_of_week,period_number,start_time,end_time)
                SELECT ?,?,?,t.id,'saturday',1,'08:00','08:45' FROM teachers t WHERE t.user_id=? AND t.school_id=?
                """,school,section,course,user,school);
            var principal=new TaizUserPrincipal(UUID.fromString(user),"fixture.user","اختبار","school_principal",
                UUID.fromString(tenant),UUID.fromString(district),UUID.fromString(school));
            assertTrue(controller.personal(principal).isEmpty(),"No role grant must deny access");
            db.update("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('school_principal','مدير المدرسة',3)");
            db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,'school',? FROM roles WHERE code='school_principal'",user,school);
            var rows=controller.personal(principal);
            assertEquals(1,rows.size());
            assertEquals("درس اختبار",rows.getFirst().get("course_title_ar"));
            var wrongSchool=new TaizUserPrincipal(principal.userId(),principal.username(),principal.fullNameAr(),principal.roleCode(),
                principal.tenantId(),principal.districtId(),UUID.randomUUID());
            assertTrue(controller.personal(wrongSchool).isEmpty());
            var wrongTenant=new TaizUserPrincipal(principal.userId(),principal.username(),principal.fullNameAr(),principal.roleCode(),
                UUID.randomUUID(),principal.districtId(),principal.schoolId());
            assertTrue(controller.personal(wrongTenant).isEmpty());
            db.update("DELETE FROM user_roles WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='school_principal')",user);
            assertTrue(controller.personal(principal).isEmpty(),"Revocation must take effect");
        });
    }
}
