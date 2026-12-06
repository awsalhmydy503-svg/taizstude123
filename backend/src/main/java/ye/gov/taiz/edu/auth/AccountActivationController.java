package ye.gov.taiz.edu.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

@RestController
@RequestMapping("/account-activation")
public class AccountActivationController {
    private final JdbcTemplate db;
    private final AccountRosterController rosters;
    private final AuditLogService audit;
    private final LoginRateLimiter limiter;
    private final PasswordEncoder encoder;
    private final SecureRandom random=new SecureRandom();
    public AccountActivationController(JdbcTemplate db,AccountRosterController rosters,AuditLogService audit,LoginRateLimiter limiter,PasswordEncoder encoder){
        this.db=db;this.rosters=rosters;this.audit=audit;this.limiter=limiter;this.encoder=encoder;
    }
    public record Issue(@NotNull UUID requestId,UUID sectionId,@Size(max=50) String studentNumber,boolean verified){}
    public record Redeem(@NotBlank @Pattern(regexp="[a-fA-F0-9]{64}") String trackingCode,
        @NotBlank @Pattern(regexp="[a-fA-F0-9]{64}") String activationCode,@NotBlank @Size(min=12,max=72) String password){}
    private String token(){byte[] b=new byte[32];random.nextBytes(b);return HexFormat.of().formatHex(b);}
    private void schoolScope(TaizUserPrincipal p,String role,UUID school){
        if(p==null||!"school_principal".equals(p.roleCode())||!Set.of("student","guardian").contains(role))
            throw new TenantAccessException("الإصدار الحالي للطلاب وأولياء الأمور من إدارة المدرسة فقط");
        rosters.requireScope(p,role,school);
    }
    @GetMapping("/sections")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Map<String,Object> sections(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam UUID scopeId){
        schoolScope(p,"student",scopeId);
        return Map.of("sections",db.queryForList("""
            SELECT cs.id,cs.section_name,g.name_ar AS grade_name,ay.name_ar AS academic_year
            FROM class_sections cs JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current
            JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=ay.tenant_id
            JOIN schools s ON s.id=cs.school_id AND s.tenant_id=ay.tenant_id
            WHERE s.id=? AND s.tenant_id=? AND (s.education_stage='combined' OR s.education_stage=g.stage)
            ORDER BY g.sort_order,cs.section_name
            """,scopeId,p.tenantId()));
    }
    @PostMapping("/issue")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String,Object>> issue(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,@RequestParam UUID scopeId,@Valid @RequestBody Issue request){
        schoolScope(p,role,scopeId);
        if(!request.verified())throw new IllegalArgumentException("يجب التحقق حضورياً من الهوية والقيد قبل إصدار رمز التفعيل");
        var applications=db.queryForList("""
            SELECT a.username,a.full_name_ar,a.normalized_name,a.reviewed_roster_id FROM account_registration_requests a
            JOIN account_roster_entries e ON e.id=a.reviewed_roster_id AND e.tenant_id=a.tenant_id AND e.scope_type=a.scope_type
              AND e.scope_id=a.scope_id AND e.role_code=a.role_code AND e.username=a.username AND e.normalized_name=a.normalized_name
            WHERE a.id=? AND a.tenant_id=? AND a.scope_type='school' AND a.scope_id=? AND a.role_code=? AND a.request_status='approved'
            FOR UPDATE OF a
            """,request.requestId(),p.tenantId(),scopeId,role);
        if(applications.size()!=1)throw new IllegalArgumentException("الطلب غير معتمد أو خارج النطاق");
        var a=applications.getFirst();String username=(String)a.get("username");
        if(username.length()>100||username.equals(p.username()))throw new IllegalArgumentException("اسم المستخدم غير صالح للإصدار");
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_activation_invites WHERE request_id=?)",Boolean.class,request.requestId())))
            throw new IllegalArgumentException("سبق إصدار رمز لهذا الطلب؛ يلزم إجراء استعادة إداري منفصل");
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE username=?)",Boolean.class,username)))
            throw new IllegalArgumentException("اسم المستخدم موجود؛ لا يسمح هذا المسار بتغيير حساب سابق");
        UUID district=db.queryForObject("SELECT district_id FROM schools WHERE id=? AND tenant_id=?",UUID.class,scopeId,p.tenantId());
        UUID userId=UUID.randomUUID();
        UUID year=null,grade=null;
        if("student".equals(role)){
            if(request.sectionId()==null||request.studentNumber()==null||request.studentNumber().isBlank()||request.studentNumber().chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("أدخل رقم الطالب المسجل واختر الشعبة الحالية");
            var sections=db.queryForList("""
                SELECT cs.academic_year_id,cs.grade_id FROM class_sections cs
                JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.is_current AND ay.tenant_id=?
                JOIN grades g ON g.id=cs.grade_id AND g.tenant_id=ay.tenant_id
                JOIN schools s ON s.id=cs.school_id AND s.tenant_id=ay.tenant_id
                WHERE cs.id=? AND s.id=? AND (s.education_stage='combined' OR s.education_stage=g.stage)
                """,p.tenantId(),request.sectionId(),scopeId);
            if(sections.size()!=1)throw new IllegalArgumentException("الشعبة غير متاحة في العام الحالي");
            year=(UUID)sections.getFirst().get("academic_year_id");grade=(UUID)sections.getFirst().get("grade_id");
            if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM students WHERE student_number=?)",Boolean.class,request.studentNumber().strip())))
                throw new IllegalArgumentException("رقم الطالب موجود؛ راجع السجل بدلاً من إنشاء قيد مكرر");
        }
        // Unusable random initial password; no default or administrator-known password.
        db.update("""
            INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status)
            VALUES(?,?,?,?,?,?,?,'pending_verification')
            """,userId,p.tenantId(),district,scopeId,username,a.get("full_name_ar"),encoder.encode(token()));
        int grant=db.update("""
            INSERT INTO user_roles(user_id,role_id,scope_type,scope_id,granted_by)
            SELECT ?,id,'self',?,? FROM roles WHERE code=?
            """,userId,userId,p.userId(),role);
        if(grant!=1)throw new IllegalStateException("الدور غير مهيأ");
        if("student".equals(role)){
            UUID studentId=UUID.randomUUID();
            db.update("INSERT INTO students(id,user_id,school_id,student_number,enrollment_status) VALUES(?,?,?,?,'active')",studentId,userId,scopeId,request.studentNumber().strip());
            db.update("""
                INSERT INTO enrollments(student_id,school_id,academic_year_id,grade_id,class_section_id,status,approved_by,approved_at)
                VALUES(?,?,?,?,?,'approved',?,NOW())
                """,studentId,scopeId,year,grade,request.sectionId(),p.userId());
        }else{
            // Identity verified in person; this does not create a guardian-child link.
            db.update("INSERT INTO guardians(user_id,verified_identity) VALUES(?,TRUE)",userId);
        }
        String secret=token();
        db.update("""
            INSERT INTO account_activation_invites(request_id,token_hash,user_id,issued_by,expires_at)
            VALUES(?,?,?,?,NOW()+INTERVAL '24 hours')
            """,request.requestId(),AccountRegistrationController.digest(secret),userId,p.userId());
        audit.log(p.userId(),p.tenantId(),scopeId,"ACCOUNT_INVITATION_ISSUED","users",userId,"{}",null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("activation_code",secret,"message_ar","تم إصدار رمز خاص لمدة 24 ساعة؛ سلّمه حضورياً لصاحب الطلب بعد التحقق"));
    }
    public record Reissue(@NotNull UUID requestId,boolean verified){}
    @PostMapping("/reissue")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String,Object>> reissue(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,@RequestParam UUID scopeId,@Valid @RequestBody Reissue request){
        schoolScope(p,role,scopeId);
        if(!request.verified())throw new IllegalArgumentException("تحقق حضورياً من هوية صاحب الطلب مجدداً");
        var rows=db.queryForList("""
            SELECT i.id,i.user_id FROM account_activation_invites i
            JOIN account_registration_requests a ON a.id=i.request_id AND a.request_status='approved'
            JOIN users u ON u.id=i.user_id AND u.tenant_id=a.tenant_id AND u.school_id=a.scope_id AND u.username=a.username
            WHERE a.id=? AND a.tenant_id=? AND a.scope_type='school' AND a.scope_id=? AND a.role_code=?
              AND i.consumed_at IS NULL AND i.expires_at<=NOW() AND u.account_status='pending_verification'
              AND NOT u.mfa_enabled AND u.mfa_secret_encrypted IS NULL
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id
                 AND r.code=a.role_code AND ur.scope_type='self' AND ur.scope_id=u.id AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
              AND NOT EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.code<>a.role_code)
            FOR UPDATE OF i,u
            """,request.requestId(),p.tenantId(),scopeId,role);
        if(rows.size()!=1)throw new IllegalArgumentException("لا يوجد رمز منتهٍ قابل للتجديد في هذا النطاق");
        var row=rows.getFirst();String secret=token();
        db.update("UPDATE account_activation_invites SET token_hash=?,issued_by=?,issued_at=NOW(),expires_at=NOW()+INTERVAL '24 hours' WHERE id=?",
            AccountRegistrationController.digest(secret),p.userId(),row.get("id"));
        audit.log(p.userId(),p.tenantId(),scopeId,"ACCOUNT_INVITATION_REISSUED","users",(UUID)row.get("user_id"),"{}",null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("activation_code",secret,"message_ar","تم تجديد الرمز لمدة 24 ساعة وإلغاء الرمز السابق"));
    }
    @PostMapping("/redeem")
    @Transactional
    public ResponseEntity<Map<String,Object>> redeem(@Valid @RequestBody Redeem request,HttpServletRequest http){
        var decision=limiter.admitRegistration(http.getRemoteAddr(),"activate");
        if(decision!=LoginRateLimiter.Decision.ALLOWED)return ResponseEntity.status(decision==LoginRateLimiter.Decision.LIMITED?429:503)
            .header("Retry-After","60").cacheControl(CacheControl.noStore()).body(Map.of("message_ar","خدمة التفعيل غير متاحة مؤقتاً"));
        if(request.password().getBytes(StandardCharsets.UTF_8).length>72||request.password().isBlank())throw new IllegalArgumentException("كلمة المرور طويلة جداً أو غير صالحة");
        var rows=db.queryForList("""
            SELECT i.id,i.user_id,u.tenant_id,u.school_id FROM account_activation_invites i
            JOIN account_registration_requests a ON a.id=i.request_id AND a.request_status='approved' AND a.role_code IN ('student','guardian')
            JOIN users u ON u.id=i.user_id AND u.tenant_id=a.tenant_id AND u.school_id=a.scope_id AND u.username=a.username
            JOIN schools s ON s.id=u.school_id AND s.tenant_id=u.tenant_id AND s.status='active' AND s.district_id=u.district_id
            JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id AND d.is_active
            JOIN tenants t ON t.id=u.tenant_id AND t.is_active
            WHERE i.token_hash=? AND a.tracking_hash=? AND i.consumed_at IS NULL AND i.expires_at>NOW()
              AND u.account_status='pending_verification' AND NOT u.mfa_enabled AND u.mfa_secret_encrypted IS NULL
              AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id
                  AND r.code=a.role_code AND ur.scope_type='self' AND ur.scope_id=u.id AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW()))
              AND NOT EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.code<>a.role_code)
              AND ((a.role_code='guardian' AND EXISTS(SELECT 1 FROM guardians gd WHERE gd.user_id=u.id AND gd.verified_identity))
                OR (a.role_code='student' AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id AND e.school_id=st.school_id
                   JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=u.tenant_id AND ay.is_current
                   WHERE st.user_id=u.id AND st.school_id=u.school_id AND st.enrollment_status='active' AND e.status='approved')))
            FOR UPDATE OF i,u
            """,AccountRegistrationController.digest(request.activationCode().toLowerCase(Locale.ROOT)),AccountRegistrationController.digest(request.trackingCode().toLowerCase(Locale.ROOT)));
        if(rows.size()!=1)return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("message_ar","تعذر التفعيل؛ تحقق من الرمزين وصلاحيتهما أو راجع المدرسة"));
        var row=rows.getFirst();UUID user=(UUID)row.get("user_id");
        db.update("UPDATE users SET password_hash=?,account_status='active',updated_at=NOW() WHERE id=?",encoder.encode(request.password()),user);
        db.update("UPDATE account_activation_invites SET consumed_at=NOW() WHERE id=?",row.get("id"));
        audit.log(user,(UUID)row.get("tenant_id"),(UUID)row.get("school_id"),"ACCOUNT_INVITATION_REDEEMED","users",user,"{}",null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("message_ar","تم تفعيل الحساب؛ يمكنك الآن تسجيل الدخول بكلمة المرور الخاصة بك"));
    }
}
