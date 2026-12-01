package ye.gov.taiz.edu.auth;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.JwtTokenProvider;
import ye.gov.taiz.edu.security.TaizUserPrincipal;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class AuthController {

    @PersistenceContext
    private EntityManager entityManager;

    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuditLogService auditLogService;

    public AuthController(PasswordEncoder passwordEncoder,
                          JwtTokenProvider jwtTokenProvider,
                          AuditLogService auditLogService) {
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.auditLogService = auditLogService;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password, String mfaCode) {}

    @PostMapping("/auth/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest req, HttpServletRequest httpReq) {
        String sql = "SELECT u.id, u.username, u.full_name_ar, u.password_hash, u.mfa_enabled, " +
                     "u.account_status, u.tenant_id, u.district_id, u.school_id, r.code " +
                     "FROM users u " +
                     "JOIN user_roles ur ON ur.user_id = u.id " +
                     "JOIN roles r ON r.id = ur.role_id " +
                     "WHERE u.username = :username LIMIT 1";

        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(sql)
                .setParameter("username", req.username().trim())
                .getResultList();

        if (rows.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "INVALID_CREDENTIALS",
                    "message_ar", "اسم المستخدم أو كلمة المرور غير صحيحة"
            ));
        }

        Object[] row = rows.get(0);
        UUID userId = (UUID) row[0];
        String username = (String) row[1];
        String fullNameAr = (String) row[2];
        String passwordHash = (String) row[3];
        boolean mfaEnabled = (Boolean) row[4];
        String accountStatus = (String) row[5];
        UUID tenantId = (UUID) row[6];
        UUID districtId = (UUID) row[7];
        UUID schoolId = (UUID) row[8];
        String roleCode = (String) row[9];

        if (!"active".equals(accountStatus)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", "ACCOUNT_NOT_ACTIVE",
                    "message_ar", "الحساب قيد التحقق والاعتماد من الجهة المختصة"
            ));
        }

        if (!passwordEncoder.matches(req.password(), passwordHash)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "INVALID_CREDENTIALS",
                    "message_ar", "اسم المستخدم أو كلمة المرور غير صحيحة"
            ));
        }

        if (mfaEnabled && (req.mfaCode() == null || req.mfaCode().length() != 6)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "MFA_REQUIRED",
                    "message_ar", "يتطلب هذا الحساب الحساس إدخال رمز المصادقة الثنائية (MFA) المكون من 6 أرقام"
            ));
        }

        TaizUserPrincipal principal = new TaizUserPrincipal(
                userId, username, fullNameAr, roleCode, tenantId, districtId, schoolId
        );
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

    @GetMapping("/users/me")
    public ResponseEntity<?> me(@AuthenticationPrincipal TaizUserPrincipal principal) {
        return ResponseEntity.ok(principal);
    }
}
