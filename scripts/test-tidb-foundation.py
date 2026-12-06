#!/usr/bin/env python3
"""Local disposable TiDB only. No cloud credentials, no production data."""
import os
import pathlib
import time
import pymysql

assert os.environ.get("GITHUB_ACTIONS") == "true", "CI-only destructive test"
connection = None
for _ in range(90):
    try:
        connection = pymysql.connect(host="127.0.0.1", port=14000, user="root",
                                     password="", autocommit=True, connect_timeout=2)
        break
    except pymysql.MySQLError:
        time.sleep(2)
assert connection is not None, "Local TiDB unavailable"
with connection:
    with connection.cursor() as c:
        c.execute("SELECT VERSION()")
        version = c.fetchone()[0]
        assert "TiDB" in version and "v8.5.3" in version, version
        c.execute("SET GLOBAL tidb_enable_check_constraint = ON")
        c.execute("SET SESSION foreign_key_checks = ON")
        c.execute("SET SESSION time_zone = '+00:00'")
        c.execute("CREATE DATABASE taiz_schema_fixture CHARACTER SET utf8mb4 COLLATE utf8mb4_bin")
        c.execute("USE taiz_schema_fixture")
        sql = pathlib.Path("database/tidb-candidate/001_foundation.sql").read_text(encoding="utf-8")
        for statement in sql.split(";"):
            if statement.strip():
                c.execute(statement)
        c.execute("SHOW TABLES")
        names = {row[0] for row in c.fetchall()}
        expected = {"tenants","administrative_units","districts","schools","roles","permissions","role_permissions",
                    "academic_years","grades","subjects","class_sections","courses"}
        assert names == expected, names
        c.execute("SELECT COUNT(*) FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
        assert c.fetchone()[0] == 18, "Foreign key metadata mismatch"
        c.execute("INSERT INTO tenants(code,name_ar) VALUES('FIXTURE','مؤسسة اختبار')")
        c.execute("SELECT id,name_ar FROM tenants WHERE code='FIXTURE'")
        tenant, name = c.fetchone()
        assert len(tenant)==36 and name=="مؤسسة اختبار"
        def rejects(sql, params=()):
            try:
                c.execute(sql, params)
            except pymysql.IntegrityError:
                return
            except pymysql.MySQLError as e:
                if e.args[0] in (3819, 4025): return
                raise
            raise AssertionError("Expected constraint rejection")
        rejects("INSERT INTO tenants(code,name_ar) VALUES('FIXTURE','duplicate')")
        rejects("INSERT INTO districts(tenant_id,code,name_ar) VALUES(%s,'BAD','foreign key')",
                ("00000000-0000-0000-0000-000000000000",))
        rejects("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('BAD','invalid',8)")
        c.execute("INSERT INTO districts(tenant_id,code,name_ar) VALUES(%s,'D1','مديرية اختبار')",(tenant,))
        c.execute("SELECT id FROM districts WHERE code='D1'")
        district = c.fetchone()[0]
        c.execute("INSERT INTO schools(tenant_id,district_id,ministry_code,name_ar,school_type,education_stage) VALUES(%s,%s,'S1','مدرسة اختبار','public','combined')",(tenant,district))
        rejects("DELETE FROM districts WHERE id=%s",(district,))
        rejects("INSERT INTO schools(tenant_id,district_id,ministry_code,name_ar,school_type,education_stage) VALUES(%s,%s,'BAD','invalid','invalid','combined')",(tenant,district))
        c.execute("SELECT status FROM schools WHERE ministry_code='S1'")
        assert c.fetchone()[0]=="active"
        print("PASS: 12 foundational tables, UUID defaults, Arabic text, uniqueness, FK metadata and enforcement, CHECK, restricted delete")

        # Apply only the candidate identity/admissions schema to the same local fixture.
        sql = pathlib.Path("database/tidb-candidate/002_identity_admissions.sql").read_text(encoding="utf-8")
        # The candidate file contains comments, including semicolons in comments.
        sql = "\n".join(line for line in sql.splitlines() if not line.lstrip().startswith("--"))
        for statement in sql.split(";"):
            if statement.strip():
                c.execute(statement)
        c.execute("SHOW TABLES")
        names = {row[0] for row in c.fetchall()}
        assert names == expected | {"users","user_roles","students","enrollments","guardians","guardian_student_links","teachers","teacher_assignments","enrollment_requests","guardian_link_reviews","account_roster_entries","account_registration_requests","account_roster_import_batches","account_activation_invites"}, names
        c.execute("SELECT COUNT(*) FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
        assert c.fetchone()[0] == 60, "Identity FK metadata mismatch"
        c.execute("SELECT id FROM schools WHERE ministry_code='S1'")
        school = c.fetchone()[0]
        c.execute("INSERT INTO users(tenant_id,district_id,school_id,username,full_name_ar,password_hash) VALUES(%s,%s,%s,'fixture.user','حساب اختبار','!unusable')",(tenant,district,school))
        c.execute("SELECT id,account_status FROM users WHERE username='fixture.user'")
        user,status = c.fetchone()
        assert status == "pending_verification"
        rejects("INSERT INTO users(tenant_id,username,full_name_ar,password_hash) VALUES(%s,'fixture.user','duplicate','!unusable')",(tenant,))
        rejects("UPDATE users SET account_status='invalid' WHERE id=%s",(user,))
        c.execute("INSERT INTO students(user_id,school_id,student_number) VALUES(%s,%s,'ST1')",(user,school))
        rejects("INSERT INTO students(user_id,school_id,student_number) VALUES(%s,%s,'ST2')",(user,school))
        rejects("INSERT INTO students(user_id,school_id,student_number) VALUES(%s,%s,'ST3')",("00000000-0000-0000-0000-000000000000",school))
        c.execute("INSERT INTO account_roster_entries(tenant_id,scope_type,scope_id,role_code,username,full_name_ar,normalized_name,imported_by) VALUES(%s,'school',%s,'student','fixture.student','طالب اختبار','طالب اختبار',%s)",(tenant,school,user))
        c.execute("SELECT id FROM account_roster_entries WHERE username='fixture.student'")
        roster=c.fetchone()[0]
        rejects("UPDATE account_roster_entries SET reviewed_at=NOW() WHERE id=%s",(roster,))
        def register(ref, digest):
            c.execute("INSERT INTO account_registration_requests(tenant_id,scope_type,scope_id,role_code,username,full_name_ar,normalized_name,tracking_hash) VALUES(%s,'school',%s,'student',%s,'طالب اختبار','طالب اختبار',%s)",(tenant,school,ref,digest))
            c.execute("SELECT id FROM account_registration_requests WHERE tracking_hash=%s",(digest,))
            return c.fetchone()[0]
        r1=register("fixture.student","a"*64)
        r2=register("fixture.second","b"*64)
        rejects("UPDATE account_registration_requests SET request_status='approved' WHERE id=%s",(r1,))
        c.execute("UPDATE account_registration_requests SET request_status='approved',reviewed_at=NOW(),reviewed_by=%s,reviewed_roster_id=%s,review_note='fixture' WHERE id=%s",(user,roster,r1))
        rejects("UPDATE account_registration_requests SET request_status='approved',reviewed_at=NOW(),reviewed_by=%s,reviewed_roster_id=%s,review_note='fixture' WHERE id=%s",(user,roster,r2))
        rejects("INSERT INTO account_activation_invites(request_id,token_hash,user_id,issued_by,issued_at,expires_at) VALUES(%s,%s,%s,%s,'2026-01-02','2026-01-01')",(r1,"c"*64,user,user))
        c.execute("INSERT INTO account_activation_invites(request_id,token_hash,user_id,issued_by,issued_at,expires_at) VALUES(%s,%s,%s,%s,'2026-01-01','2026-01-02')",(r1,"c"*64,user,user))
        rejects("INSERT INTO account_activation_invites(request_id,token_hash,user_id,issued_by,issued_at,expires_at) VALUES(%s,%s,%s,%s,'2026-01-01','2026-01-02')",(r1,"d"*64,user,user))
        rejects("INSERT INTO account_roster_import_batches(tenant_id,scope_type,scope_id,role_code,imported_by,row_count,inserted_count,duplicate_count) VALUES(%s,'school',%s,'student',%s,10,5,4)",(tenant,school,user))
        print("PASS: 14 identity/admissions candidate tables, pending users, unique roster claim, FK, invite expiry and import consistency")

        sql = pathlib.Path("database/tidb-candidate/003_learning.sql").read_text(encoding="utf-8")
        sql = "\n".join(line for line in sql.splitlines() if not line.lstrip().startswith("--"))
        for statement in sql.split(";"):
            if statement.strip():
                c.execute(statement)
        c.execute("SHOW TABLES")
        assert len(c.fetchall()) == 43
        c.execute("SELECT COUNT(*) FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
        assert c.fetchone()[0] == 96, "Learning FK metadata mismatch"
        c.execute("INSERT INTO teachers(user_id,school_id,employee_number,specialization) VALUES(%s,%s,'T1','اختبار')",(user,school))
        c.execute("SELECT id FROM teachers WHERE employee_number='T1'")
        teacher=c.fetchone()[0]
        c.execute("INSERT INTO virtual_classrooms(school_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash) VALUES(%s,%s,'school','ROOM1','حصة اختبار','!unusable')",(school,teacher))
        c.execute("SELECT id FROM virtual_classrooms WHERE room_code='ROOM1'")
        room=c.fetchone()[0]
        c.execute("INSERT INTO live_sessions(classroom_id,scheduled_start,scheduled_end) VALUES(%s,'2026-12-01 08:00:00','2026-12-01 09:00:00')",(room,))
        c.execute("SELECT id FROM live_sessions WHERE classroom_id=%s",(room,))
        session=c.fetchone()[0]
        rejects("UPDATE live_sessions SET lesson_date='2026-12-01' WHERE id=%s",(session,))
        c.execute("INSERT INTO lesson_interactions(session_id,student_user_id,kind,question) VALUES(%s,%s,'hand','')",(session,user))
        rejects("INSERT INTO lesson_interactions(session_id,student_user_id,kind,question) VALUES(%s,%s,'hand','')",(session,user))
        c.execute("UPDATE lesson_interactions SET status='dismissed' WHERE session_id=%s",(session,))
        c.execute("INSERT INTO lesson_interactions(session_id,student_user_id,kind,question) VALUES(%s,%s,'hand','')",(session,user))
        rejects("INSERT INTO lesson_video_archive(session_id,youtube_video_id,submitted_by) VALUES(%s,'bad',%s)",(session,user))
        c.execute("INSERT INTO lesson_whiteboards(session_id,revision,drawing) VALUES(%s,1,'[]')",(session,))
        rejects("UPDATE lesson_whiteboards SET drawing='{}' WHERE session_id=%s",(session,))
        print("PASS: 17 learning tables, FKs, session pairing, pending hand uniqueness, JSON and video checks")

        for filename in ("004_assessments.sql", "005_operations.sql"):
            sql = (pathlib.Path("database/tidb-candidate") / filename).read_text(encoding="utf-8")
            for statement in sql.split(";"):
                if statement.strip():
                    c.execute(statement)
        c.execute("SHOW TABLES")
        assert len(c.fetchall()) == 67
        c.execute("INSERT INTO grades(tenant_id,code,name_ar,stage,sort_order) VALUES(%s,'G1','الأول','basic',1)", (tenant,))
        c.execute("INSERT INTO subjects(tenant_id,grade_id,code,name_ar) SELECT %s,id,'MATH','رياضيات' FROM grades WHERE code='G1'", (tenant,))
        c.execute("INSERT INTO academic_years(tenant_id,code,name_ar,start_date,end_date) VALUES(%s,'Y1','اختبار','2026-09-01','2027-06-01')", (tenant,))
        c.execute("""INSERT INTO exams(tenant_id,subject_id,academic_year_id,exam_scope,title_ar,duration_minutes,total_marks,created_by)
                     SELECT %s,s.id,y.id,'central','اختبار',30,20,%s FROM subjects s CROSS JOIN academic_years y
                     WHERE s.code='MATH' AND y.code='Y1'""", (tenant,user))
        c.execute("SELECT id FROM exams WHERE created_by=%s", (user,))
        exam = c.fetchone()[0]
        rejects("UPDATE exams SET approved_by=created_by WHERE id=%s", (exam,))
        rejects("UPDATE exams SET opens_at='2026-12-02',closes_at='2026-12-01' WHERE id=%s", (exam,))
        c.execute("INSERT INTO support_tickets(school_id,opened_by,category,priority,subject_ar) VALUES(%s,%s,'network','P2','انقطاع الاتصال')", (school,user))
        c.execute("SELECT id FROM support_tickets WHERE opened_by=%s", (user,))
        ticket = c.fetchone()[0]
        rejects("UPDATE support_tickets SET priority='P9' WHERE id=%s", (ticket,))
        c.execute("INSERT INTO support_ticket_history(ticket_id,actor_id,from_status,to_status,notes) VALUES(%s,%s,'open','assigned','متابعة')", (ticket,user))
        rejects("DELETE FROM support_tickets WHERE id=%s", (ticket,))
        c.execute("INSERT INTO audit_logs(actor_user_id,tenant_id,action_code,target_table,target_id,new_values,ip_address) VALUES(%s,%s,'assign','support_tickets',%s,%s,'::1')", (user,tenant,ticket,'{"status":"assigned"}'))
        c.execute("SELECT JSON_UNQUOTE(JSON_EXTRACT(new_values,'$.status')),ip_address FROM audit_logs WHERE target_id=%s", (ticket,))
        assert c.fetchone() == ("assigned","::1")
        print("PASS: assessments and operations schema, exam approval and windows, support ticket history and audit JSON")

        c.execute("SELECT id FROM students WHERE user_id=%s", (user,))
        student = c.fetchone()[0]
        c.execute("SELECT subject_id FROM exams WHERE id=%s", (exam,))
        subject = c.fetchone()[0]
        c.execute("INSERT INTO questions(subject_id,question_type,difficulty_level,created_by) VALUES(%s,'mcq',2,%s)", (subject,user))
        c.execute("SELECT id FROM questions WHERE subject_id=%s", (subject,))
        question = c.fetchone()[0]
        c.execute("INSERT INTO question_versions(question_id,version_number,question_body_encrypted,correct_answer_hash,marks) VALUES(%s,1,'fixture','fixture',20)", (question,))
        c.execute("SELECT id FROM question_versions WHERE question_id=%s", (question,))
        version_id = c.fetchone()[0]
        c.execute("INSERT INTO official_exam_items(exam_id,question_version_id,position) VALUES(%s,%s,1)", (exam,version_id))
        rejects("INSERT INTO official_exam_items(exam_id,question_version_id,position) VALUES(%s,%s,1)", (exam,version_id))
        c.execute("INSERT INTO exam_sessions(exam_id,student_id,school_id,deadline_at) VALUES(%s,%s,%s,'2026-12-10 09:30:00')", (exam,student,school))
        c.execute("SELECT id FROM exam_sessions WHERE exam_id=%s AND student_id=%s", (exam,student))
        attempt = c.fetchone()[0]
        c.execute("INSERT INTO exam_answers(exam_session_id,question_version_id,answer_payload) VALUES(%s,%s,%s)", (attempt,version_id,'{"choice":1}'))
        c.execute("INSERT INTO exam_grades(exam_session_id,student_id,school_id,final_score) VALUES(%s,%s,%s,20)", (attempt,student,school))
        c.execute("SELECT final_score,is_published FROM exam_grades WHERE exam_session_id=%s", (attempt,))
        assert c.fetchone() == (20, False)
        c.execute("INSERT INTO supervisors(user_id,employee_code,specialty) VALUES(%s,'SUP1','توجيه')", (user,))
        c.execute("SELECT id FROM supervisors WHERE employee_code='SUP1'")
        supervisor = c.fetchone()[0]
        c.execute("INSERT INTO supervisor_assignments(supervisor_id,school_id) VALUES(%s,%s)", (supervisor,school))
        c.execute("INSERT INTO inspection_visits(supervisor_id,school_id,visit_type,scheduled_date,axes_scores) VALUES(%s,%s,'field','2026-12-10','{}')", (supervisor,school))
        c.execute("SELECT id FROM inspection_visits WHERE supervisor_id=%s", (supervisor,))
        visit = c.fetchone()[0]
        c.execute("INSERT INTO inspection_followups(visit_id,state,action_taken,evidence_notes,submitted_by) VALUES(%s,'submitted','زيارة','محضر',%s)", (visit,user))
        rejects("UPDATE inspection_followups SET state='verified' WHERE visit_id=%s", (visit,))
        c.execute("UPDATE inspection_followups SET state='verified',reviewed_by=%s,reviewed_at=CURRENT_TIMESTAMP WHERE visit_id=%s", (user,visit))
        print("PASS: versioned question, official item, answer, unpublished grade and supervised visit review")
