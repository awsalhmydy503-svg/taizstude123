package ye.gov.taiz.edu.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

@Component
@ConditionalOnProperty(name="taiz.demo.bootstrap.enabled",havingValue="true")
public class DemoAccountBootstrap implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final String password, secret, key;
    private final boolean isolated;
    @Value("${TAIZ_DEMO_ROTATE_CREDENTIALS:false}")
    private boolean rotateCredentials;
    public DemoAccountBootstrap(JdbcTemplate db, PasswordEncoder encoder,
        @Value("${TAIZ_DEMO_PASSWORD:}") String password,
        @Value("${TAIZ_DEMO_TOTP_SECRET_BASE64:}") String secret,
        @Value("${taiz.security.mfa-key:}") String key,
        @Value("${TAIZ_DEMO_ISOLATED_DATABASE:false}") boolean isolated) {
        this.db=db;this.encoder=encoder;this.password=password;this.secret=secret;this.key=key;this.isolated=isolated;
    }
    @Override @Transactional(rollbackFor=Exception.class)
    public void run(ApplicationArguments args) throws Exception {
        if(!isolated) throw new IllegalStateException("Demo bootstrap requires an explicitly isolated database");
        if(!"taiz_education_isolated_demo_db".equals(db.queryForObject("SELECT current_database()",String.class)))
            throw new IllegalStateException("Demo bootstrap is restricted to the designated preview database");
        db.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(72419021)) AS demo_lock",Integer.class);
        // Never overwrite a real account. An explicitly requested rotation is restricted to the existing synthetic tenant.
        var existing=db.queryForList("SELECT t.code FROM users u JOIN tenants t ON t.id=u.tenant_id WHERE u.username='demo.taiz'",String.class);
        if(!existing.isEmpty()) {
            if(existing.size()!=1 || !"TAIZ-DEMO".equals(existing.get(0))) throw new IllegalStateException("Demo username conflict");
            if(rotateCredentials) rotateExistingDemo();
            return;
        }
        int bytes=password.getBytes(StandardCharsets.UTF_8).length;
        if(bytes<24 || bytes>72 || password.chars().distinct().count()<12)
            throw new IllegalStateException("A strong private demo password is required");
        UUID tenant=UUID.randomUUID(), district=UUID.randomUUID(), school=UUID.randomUUID(), user=UUID.randomUUID();
        String encrypted=encrypt(user,secret,key);
        db.update("INSERT INTO tenants(id,code,name_ar,name_en) VALUES (?,'TAIZ-DEMO','بيئة عرض اصطناعية','Synthetic demo')",tenant);
        db.update("INSERT INTO districts(id,tenant_id,code,name_ar) VALUES (?,?,'TAIZ-DEMO-D','مديرية العرض')",district,tenant);
        db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES (?,?,?,'TAIZ-DEMO-S','مدرسة العرض','model','combined','active')",school,tenant,district);
        db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,mfa_enabled,mfa_secret_encrypted,account_status) VALUES (?,?,?,?,'demo.taiz','مستخدم العرض التجريبي',?,true,?,'active')",user,tenant,district,school,encoder.encode(password),encrypted);
        grant(user,tenant,"governorate","governorate_admin","central_ops","exam_committee","noc_soc_engineer");
        grant(user,district,"district","district_director","supervisor");
        grant(user,school,"school","school_principal","lecturer");
        grant(user,user,"self","student","guardian");
        seedAcademicDemo(tenant,district,school,user);
    }
    private void rotateExistingDemo() throws Exception {
        int bytes=password.getBytes(StandardCharsets.UTF_8).length;
        if(bytes<24 || bytes>72 || password.chars().distinct().count()<12)
            throw new IllegalStateException("A strong private demo password is required");
        var row=db.queryForMap("SELECT u.id,u.password_hash FROM users u JOIN tenants t ON t.id=u.tenant_id WHERE u.username='demo.taiz' AND t.code='TAIZ-DEMO' AND t.is_active AND u.account_status='active'");
        UUID user=(UUID)row.get("id");
        // On subsequent restarts, do not reset the MFA replay guard or rewrite credentials.
        if(encoder.matches(password,(String)row.get("password_hash"))) return;
        String encrypted=encrypt(user,secret,key);
        if(db.update("UPDATE users SET password_hash=?,mfa_enabled=true,mfa_secret_encrypted=?,mfa_last_step=NULL WHERE id=? AND username='demo.taiz' AND tenant_id=(SELECT id FROM tenants WHERE code='TAIZ-DEMO')",encoder.encode(password),encrypted,user)!=1)
            throw new IllegalStateException("Demo credential rotation did not update exactly one account");
    }
    // Called only inside the locked, isolated bootstrap transaction for a new demo identity.
    // The extra learner is a synthetic dependent, not a login account.
    private void seedAcademicDemo(UUID tenant,UUID district,UUID school,UUID user) {
        UUID year=UUID.randomUUID(), grade=UUID.randomUUID(), subject=UUID.randomUUID();
        UUID section=UUID.randomUUID(), course=UUID.randomUUID(), teacher=UUID.randomUUID();
        UUID student=UUID.randomUUID(), guardian=UUID.randomUUID(), childUser=UUID.randomUUID(), child=UUID.randomUUID();
        db.update("INSERT INTO academic_years(id,tenant_id,code,name_ar,start_date,end_date,is_current) VALUES (?,?,'DEMO-2026-2027','عام العرض التجريبي',CURRENT_DATE-INTERVAL '3 months',CURRENT_DATE+INTERVAL '9 months',true)",year,tenant);
        db.update("INSERT INTO grades(id,tenant_id,code,name_ar,stage,sort_order) VALUES (?,?,'DEMO-G09','الصف التاسع التجريبي','basic',9)",grade,tenant);
        db.update("INSERT INTO subjects(id,tenant_id,grade_id,code,name_ar) VALUES (?,?,?,'DEMO-MATH-G09','الرياضيات التجريبية')",subject,tenant,grade);
        db.update("INSERT INTO class_sections(id,school_id,academic_year_id,grade_id,section_name) VALUES (?,?,?,?,'الشعبة التجريبية أ')",section,school,year,grade);
        db.update("INSERT INTO teachers(id,user_id,school_id,employee_number,specialization) VALUES (?,?,?,'DEMO-EMP-001','الرياضيات')",teacher,user,school);
        db.update("INSERT INTO students(id,user_id,school_id,student_number,enrollment_status) VALUES (?,?,?,'DEMO-STU-001','active')",student,user,school);
        db.update("INSERT INTO guardians(id,user_id,verified_identity) VALUES (?,?,true)",guardian,user);
        db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status) VALUES (?,?,?,?,'demo.dependent','طالب اصطناعي للعرض','!LOCKED-NO-CREDENTIAL!','active')",childUser,tenant,district,school);
        db.update("INSERT INTO students(id,user_id,school_id,student_number,enrollment_status) VALUES (?,?,?,'DEMO-STU-002','active')",child,childUser,school);
        for(UUID learner:List.of(student,child)) {
            db.update("INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status,approved_at) VALUES (?,?,?,?,?,'approved',NOW())",learner,school,year,grade,section);
        }
        db.update("INSERT INTO guardian_student_links(guardian_id,student_id,school_id,relationship_type,verification_status,verified_at) VALUES (?,?,?,'legal_guardian','verified',NOW())",guardian,child,school);
        db.update("INSERT INTO courses(id,school_id,academic_year_id,subject_id,class_section_id,title_ar,is_active) VALUES (?,?,?,?,?,'الرياضيات — الصف التاسع التجريبي',true)",course,school,year,subject,section);
        db.update("INSERT INTO teacher_assignments(teacher_id,course_id) VALUES (?,?)",teacher,course);
        UUID slot=UUID.randomUUID();
        db.update("INSERT INTO timetable_slots(id,school_id,class_section_id,course_id,teacher_id,day_of_week,period_number,start_time,end_time) VALUES (?,?,?,?,?,'sunday',1,'08:00','08:45')",slot,school,section,course,teacher);
        seedLearningDemo(school,section,course,teacher,user,child,slot);
        seedOperationsDemo(school,user);
    }
    private void seedOperationsDemo(UUID school,UUID user) {
        UUID supervisor=UUID.randomUUID(), visit=UUID.randomUUID(), ticket=UUID.randomUUID();
        db.update("INSERT INTO supervisors(id,user_id,employee_code,specialty) VALUES (?,?,'DEMO-SUP-001','التوجيه التجريبي')",supervisor,user);
        db.update("INSERT INTO supervisor_assignments(supervisor_id,school_id) VALUES (?,?)",supervisor,school);
        db.update("INSERT INTO inspection_visits(id,supervisor_id,school_id,visit_type,scheduled_date,axes_scores,recommendations,evidence_notes,follow_up_date,completion_percentage,status) VALUES (?,?,?,'virtual',CURRENT_DATE,CAST(? AS jsonb),'توصية اصطناعية: مراجعة الخطة التعليمية','بيانات اختبار فقط',CURRENT_DATE+14,0,'completed')",visit,supervisor,school,"{\"study_regularity\":70,\"teaching_quality\":70,\"teacher_performance\":70,\"student_level\":70,\"tech_infrastructure\":70,\"stream_quality\":70,\"school_admin\":70,\"curriculum_execution\":70,\"exams_integrity\":70,\"learning_environment\":70}");
        db.update("INSERT INTO support_tickets(id,school_id,opened_by,category,priority,subject_ar,status,recorded_v2) VALUES (?,?,?,'school_network','P3','بلاغ اصطناعي لاختبار سير الدعم','open',true)",ticket,school,user);
    }
    private void seedLearningDemo(UUID school,UUID section,UUID course,UUID teacher,UUID user,UUID child,UUID slot) {
        UUID homework=UUID.randomUUID(), question=UUID.randomUUID(), quiz=UUID.randomUUID(), room=UUID.randomUUID();
        db.update("INSERT INTO school_homework(id,course_id,teacher_id,title,instructions,max_score,due_at) VALUES (?,?,?,'واجب تجريبي: المعادلات','أوجد قيمة س في المعادلة س + 5 = 12 مع توضيح خطوات الحل.',10,NOW()+INTERVAL '7 days')",homework,course,teacher);
        db.update("INSERT INTO homework_submissions(homework_id,student_id,answer,score,feedback,graded_at,graded_by,grade_revision) VALUES (?,?,'س = 7',10,'إجابة صحيحة — بيانات عرض اصطناعية',NOW(),?,1)",homework,child,user);
        db.update("INSERT INTO practice_questions(id,course_id,teacher_id,topic,prompt,kind,options,correct_index,explanation) VALUES (?,?,?,'المعادلات','ما قيمة س إذا كان س + 5 = 12؟','multiple',CAST(? AS jsonb),1,'نطرح 5 من الطرفين.')",question,course,teacher,"[\"5\",\"7\",\"12\",\"17\"]");
        db.update("INSERT INTO practice_quizzes(id,course_id,teacher_id,title) VALUES (?,?,?,'تدريب ذاتي تجريبي — المعادلات')",quiz,course,teacher);
        db.update("INSERT INTO practice_quiz_items(quiz_id,question_id,position) VALUES (?,?,1)",quiz,question);
        db.update("INSERT INTO practice_attempts(quiz_id,student_id,score,total,answers) VALUES (?,?,1,1,CAST(? AS jsonb))",quiz,child,"{\""+question+"\":1}");
        byte[] samplePdf="%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n5 0 obj\n<< /Length 177 >>\nstream\nBT /F1 20 Tf 50 740 Td (Synthetic demo - Mathematics) Tj 0 -32 Td /F1 12 Tf (Practice: solve x + 5 = 12.) Tj 0 -20 Td (This is a test document, not an official textbook.) Tj ET\nendstream\nendobj\nxref\n0 6\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000241 00000 n \n0000000311 00000 n \ntrailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n538\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        db.update("INSERT INTO school_library_books(school_id,title_ar,subject_ar,grade_code,semester,pdf_data,created_by) VALUES (?,'ورقة تدريب اصطناعية — ليست كتاباً رسمياً','الرياضيات','G09',1,?,?)",school,samplePdf,user);
        db.update("INSERT INTO virtual_classrooms(id,school_id,class_section_id,course_id,lecturer_id,room_scope,room_code,title_ar,stream_key_hash) VALUES (?,?,?,?,?,'school',?,'حصة تجريبية مجدولة — الرياضيات','unconfigured')",room,school,section,course,teacher,"DEMO-ROOM-"+room);
        var zone=java.time.ZoneId.of("Asia/Aden");
        var day=java.time.LocalDate.now(zone).with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SUNDAY));
        var start=day.atTime(8,0).atZone(zone).toOffsetDateTime();
        var end=day.atTime(8,45).atZone(zone).toOffsetDateTime();
        db.update("INSERT INTO live_sessions(classroom_id,scheduled_start,scheduled_end,session_status,timetable_slot_id,lesson_date) VALUES (?,?,?,'scheduled',?,?)",room,start,end,slot,day);
    }
    private void grant(UUID user,UUID scope,String type,String... roles) {
        for(String role:roles) {
            if(db.update("INSERT INTO user_roles(user_id,role_id,scope_type,scope_id) SELECT ?,id,?,? FROM roles WHERE code=?",user,type,scope,role)!=1)
                throw new IllegalStateException("Required demo role is missing");
        }
    }
    static String encrypt(UUID user,String secret,String key) throws java.security.GeneralSecurityException {
        byte[] raw=Base64.getDecoder().decode(secret), aes=Base64.getDecoder().decode(key);
        try {
            if(raw.length<20 || aes.length!=32) throw new java.security.GeneralSecurityException("Invalid MFA configuration");
            byte[] iv=new byte[12];new SecureRandom().nextBytes(iv);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,iv));
            cipher.updateAAD(user.toString().getBytes(StandardCharsets.UTF_8));
            byte[] encrypted=cipher.doFinal(raw);
            byte[] data=Arrays.copyOf(iv,iv.length+encrypted.length);
            System.arraycopy(encrypted,0,data,iv.length,encrypted.length);
            return "v1:"+Base64.getEncoder().encodeToString(data);
        } finally {Arrays.fill(raw,(byte)0);Arrays.fill(aes,(byte)0);}
    }
}
