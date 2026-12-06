package ye.gov.taiz.edu.enrollment;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class StudentAdmission {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    @org.springframework.beans.factory.annotation.Value("${taiz.database.tidb:false}")
    private boolean tidb;

    private Object uuidParameter(UUID value) {
        return tidb && value != null ? value.toString() : value;
    }
    StudentAdmission(JdbcTemplate db, PasswordEncoder encoder) {
        this.db = db;
        this.encoder = encoder;
    }
    String hash(String password) { return encoder.encode(password); }

    void activate(EnrollmentRequestEntity request, UUID reviewer) { activate(request,reviewer,null); }

    void activate(EnrollmentRequestEntity request, UUID reviewer, UUID classSectionId) {
        var user=UUID.randomUUID();
        int inserted;
        try {
            // Never use INSERT IGNORE: it can suppress errors other than duplicate keys.
            inserted=db.update("""
                INSERT INTO users(id,tenant_id,district_id,school_id,username,phone,full_name_ar,password_hash,account_status)
                VALUES(?,?,?,?,?,?,?,?,'active')
                """+(tidb ? "" : " ON CONFLICT DO NOTHING"),
                uuidParameter(user),uuidParameter(request.getTenantId()),uuidParameter(request.getDistrictId()),
                uuidParameter(request.getSchoolId()),request.getPhone(),request.getPhone(),
                request.getFullNameAr(),request.registrationPasswordHash());
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new IllegalArgumentException("رقم الهاتف مرتبط بحساب قائم. تحقق من هوية صاحب الطلب");
        }
        if(inserted!=1) throw new IllegalArgumentException("رقم الهاتف مرتبط بحساب قائم. تحقق من هوية صاحب الطلب");
        String role=request.getRequestedRole();
        String scope=switch(role) {
            case "student","guardian" -> "self";
            case "school_principal","lecturer" -> "school";
            case "supervisor" -> "district";
            case "governorate_admin" -> "governorate";
            default -> throw new IllegalArgumentException("صفة غير معتمدة");
        };
        UUID scopeId=switch(scope) {
            case "self" -> user;
            case "school" -> request.getSchoolId();
            case "district" -> request.getDistrictId();
            default -> request.getTenantId();
        };
        db.update("""
            INSERT INTO user_roles(user_id,role_id,scope_type,scope_id,granted_by)
            VALUES(?,(SELECT id FROM roles WHERE code=?),?,?,?)
            """,uuidParameter(user),role,scope,uuidParameter(scopeId),uuidParameter(reviewer));
        if(role.equals("lecturer")) db.update("INSERT INTO teachers(user_id,school_id,employee_number,specialization) VALUES(?,?,?,?)",uuidParameter(user),uuidParameter(request.getSchoolId()),user.toString(),"غير محدد");
        if(role.equals("guardian")) db.update("INSERT INTO guardians(user_id) VALUES(?)",uuidParameter(user));
        if(!role.equals("student")) return;
        String sectionScope = tidb ? " AND (? IS NULL OR cs.id=?) " :
                " AND (CAST(? AS uuid) IS NULL OR cs.id=CAST(? AS uuid)) ";
        var sections = db.queryForList("""
            SELECT cs.id, cs.academic_year_id, cs.grade_id FROM class_sections cs
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=ay.tenant_id
            WHERE cs.school_id=? AND ay.tenant_id=? AND g.sort_order=?
            """+sectionScope+" ORDER BY cs.section_name,cs.id LIMIT 1",
            uuidParameter(request.getSchoolId()),uuidParameter(request.getTenantId()),
            Integer.parseInt(request.getRequestedGradeCode().substring(1)),
            uuidParameter(classSectionId),uuidParameter(classSectionId));
        if(sections.isEmpty()) throw new IllegalArgumentException(classSectionId==null?"أضف شعبة لهذا الصف في السنة الحالية قبل قبول الطالب":"الشعبة المختارة ليست ضمن صف الطالب ومدرسته في السنة الدراسية الحالية");
        var section=sections.get(0);
        var student=UUID.randomUUID();
        db.update("""
            INSERT INTO students(id,user_id,school_id,student_number,gender,enrollment_status)
            VALUES(?,?,?,?,?,'active')
            """,uuidParameter(student),uuidParameter(user),uuidParameter(request.getSchoolId()),student.toString(),request.getGender());
        db.update("""
            INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status,approved_by,approved_at)
            VALUES(?,?,?,?,?,'approved',?,now())
            """,uuidParameter(student),uuidParameter(request.getSchoolId()),section.get("academic_year_id"),section.get("grade_id"),section.get("id"),uuidParameter(reviewer));
    }
}
