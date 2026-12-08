package ye.gov.taiz.edu.org;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/school-platforms")
public class SchoolPlatformController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.school-platform-transaction-scope:false}")
    private boolean transactionScope;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.scoped-runtime-roles:false}")
    private boolean scopedRuntimeRoles;

    private void installScope(TaizUserPrincipal p) {
        if (!transactionScope && !scopedRuntimeRoles) return;
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if(p==null || p.userId()==null || p.tenantId()==null || p.roleCode()==null || auth==null || !auth.isAuthenticated() || !p.equals(auth.getPrincipal()))
            throw new TenantAccessException("نطاق المصادقة غير صالح");
        var source=java.util.Objects.requireNonNull(db.getDataSource());
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("School platform scope requires a transaction");
        db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            var target=org.springframework.jdbc.datasource.DataSourceUtils.getTargetConnection(connection);
            if(connection.getAutoCommit() || !org.springframework.jdbc.datasource.DataSourceUtils.isConnectionTransactional(target,source))
                throw new IllegalStateException("School platform scope requires the bound database connection");
            db.queryForObject("""
                SELECT set_config('app.login_lookup_username','',true),
                       set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),
                       set_config('app.current_role',?,true),set_config('app.current_district_id',?,true),set_config('app.current_school_id',?,true)
                """,(rs,n)->Boolean.TRUE,p.userId().toString(),p.tenantId().toString(),p.roleCode(),
                p.districtId()==null?"":p.districtId().toString(),p.schoolId()==null?"":p.schoolId().toString());
            return true;
        });
        if(scopedRuntimeRoles) ye.gov.taiz.edu.security.ScopedRuntimeRole.SCHOOL_PLATFORM.activate(db);
    }
    public SchoolPlatformController(JdbcTemplate db, AuditLogService audit) {
        this.db = db;
        this.audit = audit;
    }
    public record ExternalLink(@NotBlank @Size(max=500) String url) {}

    // The public school directory is not an authorization boundary.
    // Each platform query explicitly checks tenant and administrative scope.
    static boolean mayManage(TaizUserPrincipal p, UUID tenant, UUID district) {
        if (p == null || tenant == null || !tenant.equals(p.tenantId())) return false;
        return switch (p.roleCode()) {
            case "governorate_admin", "central_ops" -> true;
            case "district_director" -> district != null && district.equals(p.districtId());
            default -> false;
        };
    }
    static boolean mayRead(TaizUserPrincipal p, UUID tenant, UUID district, UUID school) {
        return mayManage(p, tenant, district) ||
                (p != null && tenant.equals(p.tenantId()) && school.equals(p.schoolId())
                        && "school_principal".equals(p.roleCode()));
    }
    static String validatedUrl(String raw) {
        try {
            URI u = URI.create(raw.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null ||
                    u.getUserInfo() != null || u.getFragment() != null || u.getQuery() != null ||
                    (u.getPort() != -1 && u.getPort() != 443) || raw.length() > 500)
                throw new IllegalArgumentException();
            return u.toASCIIString();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("أدخل عنوان HTTPS صالحاً للمنصة دون بيانات دخول أو معاملات");
        }
    }

    private static final String SELECT = """
        SELECT s.id AS school_id, s.tenant_id, s.district_id, s.name_ar, s.ministry_code,
               s.education_stage, s.status, p.created_at AS provisioned_at,
               e.platform_url, e.verification_status
        FROM schools s JOIN school_platforms p ON p.school_id=s.id
        LEFT JOIN school_external_platforms e ON e.school_id=s.id
        """;

    @GetMapping
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p) {
        installScope(p);
        if ("district_director".equals(p.roleCode())) {
            if (p.districtId() == null) throw new TenantAccessException("الحساب غير مرتبط بمديرية");
            return db.queryForList(SELECT+" WHERE s.tenant_id=? AND s.district_id=? ORDER BY s.name_ar",p.tenantId(),p.districtId());
        }
        return db.queryForList(SELECT+" WHERE s.tenant_id=? ORDER BY s.name_ar",p.tenantId());
    }

    private Map<String,Object> load(UUID id, TaizUserPrincipal p, boolean manage) {
        List<Map<String,Object>> rows = db.queryForList(SELECT+" WHERE s.id=? AND s.tenant_id=?",id,p.tenantId());
        if (rows.isEmpty()) throw new TenantAccessException("المنصة غير متاحة ضمن نطاق الحساب");
        Map<String,Object> s = rows.getFirst();
        UUID tenant = (UUID)s.get("tenant_id"), district = (UUID)s.get("district_id");
        if (!(manage ? mayManage(p,tenant,district) : mayRead(p,tenant,district,id)))
            throw new TenantAccessException("المنصة خارج نطاق الصلاحية");
        return s;
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Map<String,Object> detail(@PathVariable UUID id, @AuthenticationPrincipal TaizUserPrincipal p) {
        installScope(p);
        Map<String,Object> school = load(id,p,false);
        return Map.of("platform",school,
                "studios",db.queryForList("SELECT stage, enabled FROM school_studios WHERE school_id=? AND enabled ORDER BY CASE stage WHEN 'primary' THEN 1 WHEN 'middle' THEN 2 ELSE 3 END",id),
                "libraryProvisioned",Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM school_libraries WHERE school_id=?)",Boolean.class,id)));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Map<String,Object> own(@AuthenticationPrincipal TaizUserPrincipal p) {
        if (p.schoolId()==null) throw new TenantAccessException("الحساب غير مرتبط بمدرسة");
        return detail(p.schoolId(),p);
    }

    @PostMapping("/{id}/external-link")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR')")
    @Transactional
    public Map<String,Object> register(@PathVariable UUID id, @Valid @RequestBody ExternalLink req,
                                       @AuthenticationPrincipal TaizUserPrincipal p) {
        installScope(p);
        load(id,p,true);
        String url=validatedUrl(req.url());
        db.update("""
            INSERT INTO school_external_platforms(school_id,platform_url,registered_by)
            VALUES (?,?,?)
            ON CONFLICT (school_id) DO UPDATE SET platform_url=EXCLUDED.platform_url,
              registered_by=EXCLUDED.registered_by, verification_status='pending_review',updated_at=NOW()
            """,id,url,p.userId());
        audit.log(p.userId(),p.tenantId(),id,"EXTERNAL_PLATFORM_REGISTERED","school_external_platforms",id,"{}",null);
        return Map.of("verification_status","pending_review","message_ar","تم تسجيل رابط المنصة للمراجعة؛ لم يتم تفعيل التكامل بعد");
    }
}
