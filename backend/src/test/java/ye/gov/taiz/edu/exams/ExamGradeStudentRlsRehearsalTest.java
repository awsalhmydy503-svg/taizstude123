package ye.gov.taiz.edu.exams;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.util.UUID;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class ExamGradeStudentRlsRehearsalTest {
    @Container static final PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:17-alpine");

    @Test void studentSeesOnlyPublishedOwnGradesAndCanInsertOnlyValidPendingGrade() {
        var source = new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
        var db = new JdbcTemplate(source);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        db.execute("CREATE SCHEMA taiz_app");
        db.execute("CREATE ROLE taiz_exam_runtime_rehearsal NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
        db.execute("CREATE TABLE taiz_app.schools(id uuid PRIMARY KEY, tenant_id uuid NOT NULL)");
        db.execute("CREATE TABLE taiz_app.students(id uuid PRIMARY KEY, user_id uuid NOT NULL, school_id uuid NOT NULL)");
        db.execute("CREATE TABLE taiz_app.exams(id uuid PRIMARY KEY, tenant_id uuid NOT NULL, school_id uuid, exam_scope text NOT NULL, status text NOT NULL, total_marks numeric NOT NULL)");
        db.execute("CREATE TABLE taiz_app.exam_sessions(id uuid PRIMARY KEY, exam_id uuid NOT NULL, student_id uuid NOT NULL, school_id uuid NOT NULL, session_state text NOT NULL, submitted_at timestamptz)");
        db.execute("CREATE TABLE taiz_app.exam_grades(id uuid PRIMARY KEY DEFAULT gen_random_uuid(), exam_session_id uuid UNIQUE NOT NULL, student_id uuid NOT NULL, school_id uuid NOT NULL, auto_score numeric NOT NULL, manual_score numeric NOT NULL, final_score numeric NOT NULL, is_published boolean NOT NULL)");
        db.execute("GRANT USAGE ON SCHEMA taiz_app TO taiz_exam_runtime_rehearsal");
        db.execute("GRANT SELECT ON taiz_app.students,taiz_app.schools,taiz_app.exams,taiz_app.exam_sessions TO taiz_exam_runtime_rehearsal");
        db.execute("GRANT SELECT,INSERT ON taiz_app.exam_grades TO taiz_exam_runtime_rehearsal");
        new ResourceDatabasePopulator(new ClassPathResource("supabase/exam-grade-student-policy.sql")).execute(source);

        UUID tenant=UUID.randomUUID(), school=UUID.randomUUID(), user=UUID.randomUUID(),
             student=UUID.randomUUID(), other=UUID.randomUUID(), otherUser=UUID.randomUUID(),
             publishedExam=UUID.randomUUID(), activeExam=UUID.randomUUID(),
             ownPublished=UUID.randomUUID(), otherPublished=UUID.randomUUID(), ownPending=UUID.randomUUID(),
             ownNew=UUID.randomUUID(), otherNew=UUID.randomUUID();
        db.update("INSERT INTO taiz_app.schools VALUES(?,?)",school,tenant);
        db.update("INSERT INTO taiz_app.students VALUES(?,?,?),(?,?,?)",student,user,school,other,otherUser,school);
        db.update("INSERT INTO taiz_app.exams VALUES(?,?,?,'school','published',100),(?,?,?,'school','active',100)",publishedExam,tenant,school,activeExam,tenant,school);
        for(UUID sid : new UUID[]{ownPublished,otherPublished,ownPending,ownNew,otherNew}) {
            boolean isOther=sid.equals(otherPublished)||sid.equals(otherNew);
            UUID exam=sid.equals(ownPublished)||sid.equals(otherPublished)?publishedExam:activeExam;
            db.update("INSERT INTO taiz_app.exam_sessions VALUES(?,?,?,?,'submitted',clock_timestamp())",sid,exam,isOther?other:student,school);
        }
        String insert="INSERT INTO taiz_app.exam_grades(exam_session_id,student_id,school_id,auto_score,manual_score,final_score,is_published) VALUES(?,?,?,80,0,80,?)";
        db.update(insert,ownPublished,student,school,true);
        db.update(insert,otherPublished,other,school,true);
        db.update(insert,ownPending,student,school,false);

        Supplier<Integer> count=()->db.queryForObject("SELECT count(*)::int FROM taiz_app.exam_grades",Integer.class);
        assertEquals(Integer.valueOf(0),tx.execute(status->{
            db.execute("SET LOCAL ROLE taiz_exam_runtime_rehearsal");
            return count.get();
        }));
        assertEquals(Integer.valueOf(1),scope(db,tx,user,tenant,school,count));
        assertEquals(ownPublished,scope(db,tx,user,tenant,school,()->db.queryForObject("SELECT exam_session_id FROM taiz_app.exam_grades",UUID.class)));
        assertEquals(Integer.valueOf(0),scope(db,tx,user,UUID.randomUUID(),school,count));
        assertThrows(DataAccessException.class,()->scope(db,tx,user,tenant,school,()->db.update(insert,otherNew,other,school,false)));
        assertThrows(DataAccessException.class,()->scope(db,tx,user,tenant,school,()->db.update(insert,ownNew,student,school,true)));
        assertThrows(DataAccessException.class,()->scope(db,tx,user,tenant,school,()->db.update(insert.replace("80,0,80","101,0,101"),ownNew,student,school,false)));
        assertEquals(Integer.valueOf(1),scope(db,tx,user,tenant,school,()->db.update(insert,ownNew,student,school,false)));
        assertEquals(Integer.valueOf(1),scope(db,tx,user,tenant,school,count));
        assertThrows(DataAccessException.class,()->scope(db,tx,user,tenant,school,()->db.update("UPDATE taiz_app.exam_grades SET is_published=true")));
        assertEquals(4,db.queryForObject("SELECT count(*)::int FROM taiz_app.exam_grades",Integer.class));
    }

    private static <T> T scope(JdbcTemplate db,TransactionTemplate tx,UUID user,UUID tenant,UUID school,Supplier<T> action) {
        return tx.execute(status->{
            db.execute("SET LOCAL ROLE taiz_exam_runtime_rehearsal");
            db.queryForObject("SELECT set_config('app.current_role','student',true),set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),set_config('app.current_school_id',?,true)",(rs,n)->Boolean.TRUE,user.toString(),tenant.toString(),school.toString());
            return action.get();
        });
    }
}
