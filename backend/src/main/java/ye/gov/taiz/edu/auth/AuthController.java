package ye.gov.taiz.edu.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.DemoAccountPolicy;
import ye.gov.taiz.edu.security.TotpService;
import java.util.Map;
import java.util.UUID;

@RestController
public class AuthController {

    @Value("${taiz.database.tidb:false}")
    private boolean tidb;

    @PersistenceContext
    private EntityManager entityManager;

    @Value("${taiz.security.auth-transaction-scope:false}")
    private boolean authTransactionScope;

    // PostgreSQL rehearsal only. This lookup context does not establish
    // an authenticated identity; credentials and MFA must still pass.
    private void installLoginLookupScope(String username) {
        if (!authTransactionScope) return;
        if (tidb || !org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
            || !entityManager.isJoinedToTransaction()) {
            throw new IllegalStateException("Auth scope requires an active PostgreSQL transaction");
        }
        entityManager.createNativeQuery("""
            SELECT set_config('app.login_lookup_username', :username, true),
                   set_config('app.current_user_id', '', true),
                   set_config('app.current_tenant_id', '', true),
                   set_config('app.current_role', '', true),
                   set_config('app.current_district_id', '', true),
                   set_config('app.current_school_id', '', true)
            """).setParameter("username", username).getSingleResult();
    }

    private void installAuthenticatedLoginScope(TaizUserPrincipal p) {
        if (!authTransactionScope) return;
        entityManager.createNativeQuery("""
            SELECT set_config('app.login_lookup_username', '', true),
                   set_config('app.current_user_id', :uid, true),
                   set_config('app.current_tenant_id', :tenant, true),
                   set_config('app.current_role', :role, true),
                   set_config('app.current_district_id', :district, true),
                   set_config('app.current_school_id', :school, true)
            """).setParameter("uid",p.userId().toString())
            .setParameter("tenant",p.tenantId().toString())
            .setParameter("role",p.roleCode())
            .setParameter("district",p.districtId()==null?"":p.districtId().toString())
            .setParameter("school",p.schoolId()==null?"":p.schoolId().toString())
            .getSingleResult();
    }


    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuditLogService auditLogService;
    private final TotpService totp;
    private final boolean requirePrivilegedMfa;
    private final String dummyPasswordHash;
    private final LoginRateLimiter loginRateLimiter;
    private final DemoAccountPolicy demoPolicy;

    public AuthController(PasswordEncoder passwordEncoder,
                          JwtTokenProvider jwtTokenProvider,
                          AuditLogService auditLogService, TotpService totp, LoginRateLimiter loginRateLimiter, DemoAccountPolicy demoPolicy,
                          @Value("${taiz.security.require-privileged-mfa:true}") boolean requirePrivilegedMfa) {
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.auditLogService = auditLogService;
        this.totp=totp;
        this.loginRateLimiter=loginRateLimiter;
        this.demoPolicy=demoPolicy;
        this.requirePrivilegedMfa=requirePrivilegedMfa;
        this.dummyPasswordHash=passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public record LoginRequest(@NotBlank @Size(max=128) String username, @NotBlank @Size(max=256) String password, @Size(max=16) String mfaCode, @Size(max=64) String roleCode) {
        public LoginRequest(String username,String password,String mfaCode){this(username,password,mfaCode,null);}
    }

    @PostMapping("/auth/login")
    @Transactional
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest req, HttpServletRequest httpReq) {
        var admission = loginRateLimiter.admit(httpReq.getRemoteAddr(), req.username().trim());
        if (admission == LoginRateLimiter.Decision.UNAVAILABLE) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After","30")
                .body(Map.of("code","LOGIN_TEMPORARILY_UNAVAILABLE","message_ar","خدمة تسجيل الدخول غير متاحة مؤقتاً؛ حاول لاحقاً"));
        }
        if (admission == LoginRateLimiter.Decision.LIMITED) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After","60")
                .body(Map.of("code","LOGIN_RATE_LIMITED","message_ar","محاولات دخول كثيرة؛ يرجى المحاولة لاحقاً"));
        }
        if (!demoPolicy.permits(req.username().trim())) {
            passwordEncoder.matches(req.password(), dummyPasswordHash);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                "code","INVALID_CREDENTIALS","message_ar","اسم المستخدم أو كلمة المرور غير صحيحة"));
        }
        installLoginLookupScope(req.username().trim());
        String requestedRole=req.roleCode()==null || req.roleCode().isBlank() ? null : req.roleCode().trim();
        String sql = "SELECT u.id, u.username, u.full_name_ar, u.password_hash, u.mfa_enabled, " +
                     "u.account_status, u.tenant_id, u.district_id, u.school_id, r.code, u.mfa_secret_encrypted " +
                     "FROM users u " +
                     "JOIN user_roles ur ON ur.user_id = u.id " +
                     "JOIN roles r ON r.id = ur.role_id " +
                     "JOIN tenants ten ON ten.id=u.tenant_id AND ten.is_active " +
                     "WHERE u.username = :username AND " + ActiveRoleService.VALID_SCOPE +
                     (tidb ? (requestedRole==null ? "" : " AND r.code = :requestedRole") : " AND (CAST(:requestedRole AS varchar) IS NULL OR r.code = :requestedRole)") +
                     " ORDER BY r.hierarchy_level, r.code LIMIT 1";

        var query=entityManager.createNativeQuery(sql).setParameter("username", req.username().trim());
        if(!tidb || requestedRole!=null)query.setParameter("requestedRole",requestedRole);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        if (rows.isEmpty()) {
            passwordEncoder.matches(req.password(), dummyPasswordHash);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "INVALID_CREDENTIALS",
                    "message_ar", "اسم المستخدم أو كلمة المرور غير صحيحة"
            ));
        }

        Object[] row = rows.get(0);
        UUID userId = databaseUuid(row[0]);
        String username = (String) row[1];
        String fullNameAr = (String) row[2];
        String passwordHash = (String) row[3];
        boolean mfaEnabled = databaseBoolean(row[4]);
        String accountStatus = (String) row[5];
        UUID tenantId = databaseUuid(row[6]);
        UUID districtId = databaseUuid(row[7]);
        UUID schoolId = databaseUuid(row[8]);
        String roleCode = (String) row[9];

        if (!passwordEncoder.matches(req.password(), passwordHash)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "INVALID_CREDENTIALS",
                    "message_ar", "اسم المستخدم أو كلمة المرور غير صحيحة"
            ));
        }

        if (!"active".equals(accountStatus)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", "ACCOUNT_NOT_ACTIVE",
                    "message_ar", "الحساب قيد التحقق والاعتماد من الجهة المختصة"
            ));
        }

        if ((requirePrivilegedMfa && ActiveRoleService.privileged(roleCode)) || mfaEnabled) {
            if (!mfaEnabled || row[10] == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code","MFA_SETUP_REQUIRED","message_ar","يجب تهيئة المصادقة الثنائية لهذا الحساب عبر المسؤول المخول"));
            }
            if (!totp.verifyAndConsume(userId,(String)row[10],req.mfaCode())) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code","MFA_INVALID","message_ar","رمز المصادقة غير صالح أو مستخدم مسبقاً"));
            }
        }

        TaizUserPrincipal principal = new TaizUserPrincipal(
                userId, username, fullNameAr, roleCode, tenantId, districtId, schoolId
        );
        installAuthenticatedLoginScope(principal);
        String token = jwtTokenProvider.generateToken(principal);

        auditLogService.log(userId, tenantId, schoolId,
                "USER_LOGIN_SUCCESS", "users", userId,
                "{\"role\":\"" + roleCode + "\"}", httpReq.getRemoteAddr());

        return ResponseEntity.ok(Map.of(
                "access_token", token,
                "expires_in", 3600,
                "user", Map.of(
                        "id", userId,
                        "username", username,
                        "full_name_ar", fullNameAr,
                        "role_code", roleCode,
                        "tenant_id", tenantId,
                        "district_id", districtId != null ? districtId : "",
                        "school_id", schoolId != null ? schoolId : ""
                )
        ));
    }

    static UUID databaseUuid(Object value) {
        if(value==null)return null;
        if(value instanceof UUID uuid)return uuid;
        if(value instanceof String text)return UUID.fromString(text);
        throw new IllegalArgumentException("Unsupported database UUID");
    }

    static boolean databaseBoolean(Object value) {
        if(value instanceof Boolean flag)return flag;
        if(value instanceof Number number){
            int flag=number.intValue();
            if(flag==0||flag==1)return flag==1;
        }
        throw new IllegalArgumentException("Unsupported database boolean");
    }

    @GetMapping("/users/me")
    public ResponseEntity<?> me(@AuthenticationPrincipal TaizUserPrincipal principal) {
        return ResponseEntity.ok(principal);
    }
}
