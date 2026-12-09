package ye.gov.taiz.edu.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Donor presentation fixtures: never operate on the production database. */
@Component
@ConditionalOnProperty(name="taiz.demo.donor-fixtures.enabled",havingValue="true")
public class DonorDemoFixtures {
    private static final Logger log=LoggerFactory.getLogger(DonorDemoFixtures.class);
    private final JdbcTemplate db;
    public DonorDemoFixtures(JdbcTemplate db){this.db=db;}
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void populate() {
        if(!"taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class)))
            throw new IllegalStateException("Donor fixtures require the isolated demo database");
        db.execute(SQL);
        db.execute(CURRICULUM_SQL);
        log.info("TAIZ_DONOR_FIXTURES districts={} schools={} synthetic_students={}",
          db.queryForObject("SELECT count(*) FROM districts d JOIN tenants t ON t.id=d.tenant_id WHERE t.code='TAIZ-DEMO' AND (d.code='TAIZ-DEMO-D' OR d.code LIKE 'DONOR-D%')",Long.class),
          db.queryForObject("SELECT count(*) FROM schools s JOIN tenants t ON t.id=s.tenant_id WHERE t.code='TAIZ-DEMO' AND (s.ministry_code='TAIZ-DEMO-S' OR s.ministry_code LIKE 'DONOR-D%')",Long.class),
          db.queryForObject("SELECT count(*) FROM students st JOIN users u ON u.id=st.user_id JOIN tenants t ON t.id=u.tenant_id WHERE t.code='TAIZ-DEMO' AND u.username LIKE 'donor.%'",Long.class));
    }
    static final String CURRICULUM_SQL = """
        DO $curriculum$
        DECLARE
         tid uuid; yr uuid;
         grade_num int;
         gid uuid;
         gname text;
         base_names text[] := ARRAY['الأول','الثاني','الثالث','الرابع','الخامس','السادس','السابع','الثامن','التاسع'];
         secondary_names text[] := ARRAY['الأول','الثاني','الثالث'];
         subject_names text[];
         subject_name text;
         subject_key text;
         school_row record;
         section_id uuid;
         section_label text;
         section_labels text[];
         sid uuid;
        BEGIN
         IF current_database() <> 'taiz_education_isolated_demo_db' THEN
            RAISE EXCEPTION 'Curriculum fixture requires isolated demo database';
         END IF;
         PERFORM pg_advisory_xact_lock(72419021);
         SELECT id INTO STRICT tid FROM tenants WHERE code='TAIZ-DEMO' AND is_active;
         SELECT id INTO STRICT yr FROM academic_years WHERE tenant_id=tid AND code='DEMO-2026-2027';
         FOR grade_num IN 1..12 LOOP
          gname := CASE WHEN grade_num<=9 THEN 'الصف '||base_names[grade_num]||' الأساسي' ELSE 'الصف '||secondary_names[grade_num-9]||' الثانوي' END;
          INSERT INTO grades(tenant_id,code,name_ar,stage,sort_order)
          VALUES(tid,'DEMO-G'||lpad(grade_num::text,2,'0'),gname,CASE WHEN grade_num<=9 THEN 'basic' ELSE 'secondary' END,grade_num)
          ON CONFLICT(code) DO NOTHING;
          SELECT id INTO STRICT gid FROM grades WHERE tenant_id=tid AND code='DEMO-G'||lpad(grade_num::text,2,'0');
          -- Teaching subjects, not individual book parts. Catalog remains a donor demonstration.
          subject_names:=CASE
           WHEN grade_num<=2 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم والتربية الإسلامية','العلوم']
           WHEN grade_num=3 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم والتربية الإسلامية','العلوم','الاجتماعيات']
           WHEN grade_num=4 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم','التربية الإسلامية','العلوم','الاجتماعيات']
           WHEN grade_num<=6 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم','التربية الإسلامية','العلوم','التاريخ','الجغرافيا','التربية الوطنية']
           WHEN grade_num<=9 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم','التربية الإسلامية','العلوم','التاريخ','الجغرافيا','التربية الوطنية','اللغة الإنجليزية']
           WHEN grade_num=10 THEN ARRAY['اللغة العربية','الرياضيات','القرآن الكريم','التربية الإسلامية','اللغة الإنجليزية','الفيزياء','الكيمياء','الأحياء','التاريخ','الجغرافيا','الحاسوب','المجتمع اليمني']
           ELSE ARRAY['اللغة العربية','الرياضيات (علمي)','الرياضيات (أدبي)','القرآن الكريم','التربية الإسلامية','اللغة الإنجليزية','الفيزياء','الكيمياء','الأحياء','التاريخ','الجغرافيا','الحاسوب','الاقتصاد','علم الاجتماع','علم النفس','الفلسفة'] END;
          FOREACH subject_name IN ARRAY subject_names LOOP
           -- Retain the existing ninth-grade mathematics record and its references.
           IF grade_num=9 AND subject_name='الرياضيات' THEN CONTINUE; END IF;
           subject_key:='DEMO-C'||lpad(grade_num::text,2,'0')||'-'||substr(md5(subject_name),1,16);
           INSERT INTO subjects(tenant_id,grade_id,code,name_ar) VALUES(tid,gid,subject_key,subject_name) ON CONFLICT(code) DO NOTHING;
          END LOOP;
          FOR school_row IN SELECT id,ministry_code FROM schools WHERE tenant_id=tid AND status='active' AND (ministry_code='TAIZ-DEMO-S' OR ministry_code LIKE 'DONOR-D%') AND (education_stage='combined' OR (education_stage='basic' AND grade_num<=9) OR (education_stage='secondary' AND grade_num>=10)) LOOP
           section_labels:=CASE WHEN school_row.ministry_code='TAIZ-DEMO-S' AND grade_num IN (1,2,3) THEN ARRAY['أ','ب'] ELSE ARRAY['أ'] END;
           FOREACH section_label IN ARRAY section_labels LOOP
            IF grade_num=9 AND section_label='أ' THEN
             SELECT id INTO section_id FROM class_sections WHERE school_id=school_row.id AND academic_year_id=yr AND grade_id=gid ORDER BY id LIMIT 1;
            ELSE section_id:=NULL;
            END IF;
            IF section_id IS NULL THEN
             INSERT INTO class_sections(school_id,academic_year_id,grade_id,section_name)
               VALUES(school_row.id,yr,gid,section_label) ON CONFLICT(school_id,academic_year_id,grade_id,section_name) DO NOTHING;
             SELECT id INTO STRICT section_id FROM class_sections WHERE school_id=school_row.id AND academic_year_id=yr AND grade_id=gid AND section_name=section_label;
            END IF;
            FOR sid IN SELECT id FROM subjects WHERE tenant_id=tid AND grade_id=gid LOOP
              INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar)
               SELECT md5('donor-curriculum-'||section_id::text||'-'||sid::text)::uuid,school_row.id,yr,sid,section_id,s.name_ar FROM subjects s
               WHERE s.id=sid AND NOT EXISTS(SELECT 1 FROM courses c WHERE c.school_id=school_row.id AND c.academic_year_id=yr AND c.subject_id=sid AND c.class_section_id=section_id)
               ON CONFLICT(id) DO NOTHING;
            END LOOP;
           END LOOP;
          END LOOP;
         END LOOP;
        END $curriculum$;
                """;
    static final String SQL = """
        DO $fixtures$
        #variable_conflict use_column
        DECLARE
            tenant uuid; actor uuid; home_district uuid; home_school uuid;
            yr uuid; grade uuid; subject uuid; home_teacher uuid; home_student uuid; home_guardian uuid; home_supervisor uuid;
            d uuid; s uuid; section_id uuid; teacher_id uuid; teacher_user uuid; learner uuid; learner_user uuid;
            course_id uuid; slot_id uuid; room_id uuid; session_id uuid; future_session uuid; homework_id uuid;
            quiz_id uuid; question_id uuid; visit_id uuid; supervisor_id uuid;
            district_name text; school_name text; prefix text; school_prefix text;
            district_names text[] := ARRAY['المظفر','القاهرة','صالة','التعزية','الشمايتين','الصلو','المخا','المسراخ','المعافر','المواسط','الوازعية','ذباب','جبل حبشي','حيفان','خدير','سامع','شرعب الرونة','شرعب السلام','صبر الموادم','ماوية','مشرعة وحدنان','مقبنة','موزع'];
            given_names text[] := ARRAY['أحمد','مريم','يوسف','سارة'];
            family_names text[] := ARRAY['النور','الأمل','النهضة','المستقبل'];
            k integer; j integer; n integer; day_date date; next_day date;
        BEGIN
            IF current_database() <> 'taiz_education_isolated_demo_db' THEN
                RAISE EXCEPTION 'Donor fixtures require the designated isolated demo database';
            END IF;
            PERFORM pg_advisory_xact_lock(72419021);
            SELECT t.id,u.id,u.district_id,u.school_id INTO STRICT tenant,actor,home_district,home_school
              FROM tenants t JOIN users u ON u.tenant_id=t.id
              WHERE t.code='TAIZ-DEMO' AND t.is_active AND u.username='demo.taiz' AND u.account_status='active';
            IF NOT EXISTS (SELECT 1 FROM districts WHERE id=home_district AND tenant_id=tenant AND code='TAIZ-DEMO-D')
               OR NOT EXISTS (SELECT 1 FROM schools WHERE id=home_school AND tenant_id=tenant AND district_id=home_district AND ministry_code='TAIZ-DEMO-S') THEN
                RAISE EXCEPTION 'Synthetic account scope did not match reserved demo directory';
            END IF;
            SELECT id INTO STRICT yr FROM academic_years WHERE tenant_id=tenant AND code='DEMO-2026-2027';
            SELECT id INTO STRICT grade FROM grades WHERE tenant_id=tenant AND code='DEMO-G09';
            SELECT id INTO STRICT subject FROM subjects WHERE tenant_id=tenant AND grade_id=grade AND code='DEMO-MATH-G09';
            SELECT id INTO STRICT home_teacher FROM teachers WHERE user_id=actor AND school_id=home_school;
            SELECT id INTO STRICT home_student FROM students WHERE user_id=actor AND school_id=home_school;
            SELECT id INTO STRICT home_guardian FROM guardians WHERE user_id=actor;
            SELECT id INTO STRICT home_supervisor FROM supervisors WHERE user_id=actor;
            UPDATE districts SET name_ar='المظفر' WHERE id=home_district AND tenant_id=tenant AND code='TAIZ-DEMO-D'
              AND name_ar IN ('مديرية العرض','مديرية العرض التجريبي');
            UPDATE schools SET name_ar='مدرسة العرض النموذجية – المظفر (تجريبية)' WHERE id=home_school AND tenant_id=tenant
              AND ministry_code='TAIZ-DEMO-S' AND name_ar IN ('مدرسة العرض','مدرسة العرض التجريبي');
            day_date := CURRENT_DATE - 1;
            next_day := CURRENT_DATE + (7 - EXTRACT(DOW FROM CURRENT_DATE)::int) % 7 + 1;
        
            FOR k IN 1..array_length(district_names,1) LOOP
              district_name:=district_names[k]; prefix:='DONOR-D' || lpad(k::text,2,'0');
              IF k=1 THEN d:=home_district;
              ELSE
                INSERT INTO districts(id,tenant_id,code,name_ar,is_active)
                VALUES (md5(prefix)::uuid,tenant,prefix,district_name,true) ON CONFLICT(code) DO NOTHING;
                SELECT id INTO STRICT d FROM districts WHERE code=prefix AND tenant_id=tenant AND name_ar=district_name;
              END IF;
              FOR j IN 1..2 LOOP
                school_prefix:=prefix || '-S' || j;
                IF k=1 AND j=1 THEN s:=home_school;
                ELSE
                  school_name:=CASE
                    WHEN k=1 AND j=2 THEN 'مدرسة 26 سبتمبر – نموذج عرض'
                    WHEN k=2 AND j=1 THEN 'مدرسة أروى – نموذج عرض'
                    WHEN j=1 THEN 'مدرسة الأفق – '||district_name||' (افتراضية)'
                    ELSE 'مدرسة المستقبل – '||district_name||' (افتراضية)' END;
                  INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
                  VALUES (md5(school_prefix)::uuid,tenant,d,school_prefix,school_name,'model','combined','active')
                  ON CONFLICT(ministry_code) DO NOTHING;
                  SELECT id INTO STRICT s FROM schools WHERE ministry_code=school_prefix AND tenant_id=tenant AND district_id=d;
                END IF;
        
                IF s=home_school THEN
                  SELECT class_section_id INTO STRICT section_id FROM enrollments
                    WHERE student_id=home_student AND academic_year_id=yr AND school_id=s;
                  teacher_id:=home_teacher; teacher_user:=actor; supervisor_id:=home_supervisor;
                ELSE
                  section_id:=md5(school_prefix||'-section')::uuid;
                  INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name)
                    VALUES(section_id,s,yr,grade,'التاسع أ – عرض') ON CONFLICT(id) DO NOTHING;
                  teacher_user:=md5(school_prefix||'-teacher-user')::uuid;
                  INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status)
                    VALUES(teacher_user,tenant,d,s,'donor.'||lower(school_prefix)||'.teacher','معلم العرض – '||district_name,
                    '!LOCKED-NO-CREDENTIAL!','active') ON CONFLICT(id) DO NOTHING;
                  teacher_id:=md5(school_prefix||'-teacher')::uuid;
                  INSERT INTO teachers(id,user_id,school_id,employee_number,specialization)
                    VALUES(teacher_id,teacher_user,s,school_prefix||'-EMP','الرياضيات') ON CONFLICT(id) DO NOTHING;
                  supervisor_id:=CASE WHEN d=home_district THEN home_supervisor ELSE md5(school_prefix||'-supervisor')::uuid END;
                  IF d<>home_district THEN
                    INSERT INTO supervisors(id,user_id,employee_code,specialty)
                      VALUES(supervisor_id,teacher_user,school_prefix||'-SUP','متابعة تعليمية افتراضية') ON CONFLICT(id) DO NOTHING;
                  END IF;
                END IF;
        
                course_id:=md5(school_prefix||'-course')::uuid;
                INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar,is_active)
                  VALUES(course_id,s,yr,subject,section_id,'رياضيات التاسع – تطبيقات المعادلات (عرض)',true) ON CONFLICT(id) DO NOTHING;
                INSERT INTO teacher_assignments(teacher_id,course_id) VALUES(teacher_id,course_id) ON CONFLICT(teacher_id,course_id) DO NOTHING;
                slot_id:=md5(school_prefix||'-slot')::uuid;
                INSERT INTO timetable_slots(id,school_id,class_section_id,course_id,teacher_id,day_of_week,period_number,start_time,end_time)
                  VALUES(slot_id,s,section_id,course_id,teacher_id,'monday',3,'09:30','10:15')
                  ON CONFLICT(school_id,class_section_id,day_of_week,period_number) DO NOTHING;
                SELECT id INTO STRICT slot_id FROM timetable_slots WHERE timetable_slots.school_id=s AND timetable_slots.class_section_id=section_id
                  AND day_of_week='monday' AND period_number=3 AND timetable_slots.course_id=md5(school_prefix||'-course')::uuid;
                room_id:=md5(school_prefix||'-room')::uuid;
                INSERT INTO virtual_classrooms(id,school_id,class_section_id,course_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash)
                  VALUES(room_id,s,section_id,course_id,teacher_id,'school',school_prefix||'-ROOM','حصة الرياضيات – عرض تجريبي','unconfigured') ON CONFLICT(id) DO NOTHING;
                session_id:=md5(school_prefix||'-past')::uuid; future_session:=md5(school_prefix||'-future')::uuid;
                INSERT INTO live_sessions(id,classroom_id,scheduled_start,scheduled_end,actual_start,actual_end,session_status,peak_concurrent_viewers)
                  VALUES(session_id,room_id,(day_date+time '09:30') AT TIME ZONE 'Asia/Aden',(day_date+time '10:15') AT TIME ZONE 'Asia/Aden',
                         (day_date+time '09:30') AT TIME ZONE 'Asia/Aden',(day_date+time '10:15') AT TIME ZONE 'Asia/Aden','ended',4)
                  ON CONFLICT(id) DO NOTHING;
                INSERT INTO live_sessions(id,classroom_id,scheduled_start,scheduled_end,session_status,timetable_slot_id,lesson_date)
                  VALUES(future_session,room_id,(next_day+time '09:30') AT TIME ZONE 'Asia/Aden',(next_day+time '10:15') AT TIME ZONE 'Asia/Aden','scheduled',slot_id,next_day)
                  ON CONFLICT(id) DO NOTHING;
                homework_id:=md5(school_prefix||'-homework')::uuid;
                INSERT INTO school_homework(id,course_id,teacher_id,title,instructions,max_score,due_at)
                  VALUES(homework_id,course_id,teacher_id,'تطبيقات المعادلات – واجب عرض','حل المعادلة 2س + 4 = 16 مع كتابة خطوات الحل.',20,NOW()+INTERVAL '10 days')
                  ON CONFLICT(id) DO NOTHING;
                question_id:=md5(school_prefix||'-question')::uuid; quiz_id:=md5(school_prefix||'-quiz')::uuid;
                INSERT INTO practice_questions(id,course_id,teacher_id,topic,prompt,kind,options,correct_index,explanation)
                  VALUES(question_id,course_id,teacher_id,'المعادلات','ما قيمة س إذا كان 2س + 4 = 16؟','multiple','["4","6","8","10"]'::jsonb,1,'نطرح 4 ثم نقسم على 2.')
                  ON CONFLICT(id) DO NOTHING;
                INSERT INTO practice_quizzes(id,course_id,teacher_id,title)
                  VALUES(quiz_id,course_id,teacher_id,'تدريب قصير – المعادلات (عرض)') ON CONFLICT(id) DO NOTHING;
                INSERT INTO practice_quiz_items(quiz_id,question_id,position) VALUES(quiz_id,question_id,1) ON CONFLICT DO NOTHING;
                FOR n IN 1..4 LOOP
                  learner_user:=md5(school_prefix||'-student-user-'||n)::uuid;
                  learner:=md5(school_prefix||'-student-'||n)::uuid;
                  INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status)
                    VALUES(learner_user,tenant,d,s,'donor.'||lower(school_prefix)||'.student.'||n,
                      given_names[n]||' '||family_names[(k+j+n)%4+1]||' (افتراضي)','!LOCKED-NO-CREDENTIAL!','active') ON CONFLICT(id) DO NOTHING;
                  INSERT INTO students(id,user_id,school_id,student_number,gender,enrollment_status)
                    VALUES(learner,learner_user,s,school_prefix||'-STU-'||n,CASE WHEN n%2=0 THEN 'female' ELSE 'male' END,'active') ON CONFLICT(id) DO NOTHING;
                  INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status,approved_at)
                    VALUES(learner,s,yr,grade,section_id,'approved',NOW()) ON CONFLICT(student_id,academic_year_id) DO NOTHING;
                  INSERT INTO attendance_records(student_id,school_id,session_id,status)
                    VALUES(learner,s,session_id,CASE WHEN n=4 THEN 'absent' WHEN n=3 THEN 'late' ELSE 'present' END) ON CONFLICT(student_id,session_id) DO NOTHING;
                  IF n<=3 THEN
                    INSERT INTO homework_submissions(homework_id,student_id,answer,score,feedback,graded_at,graded_by,grade_revision)
                      VALUES(homework_id,learner,'س = 6 بعد ترتيب المعادلة',20-n,'إجابة نموذجية من بيانات العرض',NOW(),teacher_user,1)
                      ON CONFLICT(homework_id,student_id) DO NOTHING;
                    INSERT INTO practice_attempts(quiz_id,student_id,score,total,answers)
                      VALUES(quiz_id,learner,1,1,jsonb_build_object(question_id::text,1)) ON CONFLICT(quiz_id,student_id) DO NOTHING;
                  END IF;
                  IF s=home_school AND n=1 THEN
                    INSERT INTO guardian_student_links(guardian_id,student_id,school_id,relationship_type,verification_status,verified_at)
                      VALUES(home_guardian,learner,s,'legal_guardian','verified',NOW()) ON CONFLICT(guardian_id,student_id) DO NOTHING;
                  END IF;
                END LOOP;
                IF s=home_school THEN
                  INSERT INTO attendance_records(student_id,school_id,session_id,status) VALUES(home_student,s,session_id,'present') ON CONFLICT(student_id,session_id) DO NOTHING;
                  INSERT INTO homework_submissions(homework_id,student_id,answer,score,feedback,graded_at,graded_by,grade_revision)
                    VALUES(homework_id,home_student,'س = 6',18,'عمل تجريبي – أحسنت',NOW(),actor,1) ON CONFLICT(homework_id,student_id) DO NOTHING;
                  INSERT INTO practice_attempts(quiz_id,student_id,score,total,answers)
                    VALUES(quiz_id,home_student,1,1,jsonb_build_object(question_id::text,1)) ON CONFLICT(quiz_id,student_id) DO NOTHING;
                END IF;
                INSERT INTO exams(id,tenant_id,school_id,subject_id,academic_year_id,exam_scope,title_ar,duration_minutes,total_marks,status,created_by)
                  VALUES(md5(school_prefix||'-exam')::uuid,tenant,s,subject,yr,'school','مسودة اختبار الرياضيات – عرض تجريبي',45,50,'draft',teacher_user) ON CONFLICT(id) DO NOTHING;
                INSERT INTO supervisor_assignments(supervisor_id,school_id) VALUES(supervisor_id,s) ON CONFLICT(supervisor_id,school_id) DO NOTHING;
                visit_id:=md5(school_prefix||'-visit')::uuid;
                INSERT INTO inspection_visits(id,supervisor_id,school_id,visit_type,scheduled_date,axes_scores,recommendations,evidence_notes,follow_up_date,completion_percentage,status)
                  VALUES(visit_id,supervisor_id,s,'virtual',day_date,
                    '{"study_regularity":85,"teaching_quality":82,"teacher_performance":88,"student_level":79,"tech_infrastructure":72,"stream_quality":81,"school_admin":86,"curriculum_execution":84,"exams_integrity":90,"learning_environment":80}'::jsonb,
                    'توصية محاكاة: تعزيز المتابعة الأسبوعية','تقييم اصطناعي لأغراض العرض فقط',CURRENT_DATE+14,70,'completed') ON CONFLICT(id) DO NOTHING;
                INSERT INTO support_tickets(id,school_id,opened_by,category,priority,subject_ar,status,recorded_v2)
                  VALUES(md5(school_prefix||'-ticket')::uuid,s,teacher_user,'school_network','P3','طلب دعم افتراضي – تحسين جودة الاتصال','open',true) ON CONFLICT(id) DO NOTHING;
              END LOOP;
            END LOOP;
            INSERT INTO exams(id,tenant_id,subject_id,academic_year_id,exam_scope,title_ar,duration_minutes,total_marks,status,created_by)
              VALUES(md5('DONOR-CENTRAL-EXAM')::uuid,tenant,subject,yr,'central','مسودة اختبار مركزي – بيانات عرض فقط',60,100,'draft',actor)
              ON CONFLICT(id) DO NOTHING;
        END $fixtures$;
        """;
}
