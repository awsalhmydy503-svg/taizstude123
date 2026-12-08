package ye.gov.taiz.edu.org;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/control-center")
public class ControlCenterController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public ControlCenterController(JdbcTemplate db, AuditLogService audit) {
        this.db=db; this.audit=audit;
    }
    private static UUID scope(TaizUserPrincipal p) {
        if(p==null || p.tenantId()==null) throw new TenantAccessException("الحساب خارج نطاق الإدارة");
        return switch(p.roleCode()){
            case "governorate_admin","central_ops" -> null;
            case "district_director" -> {
                if(p.districtId()==null) throw new TenantAccessException("الحساب غير مرتبط بمديرية");
                yield p.districtId();
            }
            default -> throw new TenantAccessException("غير مصرح بإدارة المنصات");
        };
    }

    @GetMapping("/overview")
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR')")
    @Transactional(readOnly=true)
    public Map<String,Object> overview(@AuthenticationPrincipal TaizUserPrincipal p) {
        UUID district=scope(p);
        var districts=db.queryForList("""
            SELECT id,code,name_ar,is_active FROM districts
            WHERE tenant_id=? AND (CAST(? AS uuid) IS NULL OR id=CAST(? AS uuid))
            ORDER BY code
            """,p.tenantId(),district,district);
        var schools=db.queryForList("""
            SELECT s.id,s.district_id,d.name_ar AS district_name,s.ministry_code,s.name_ar,
              s.school_type,s.education_stage,s.status,(sp.school_id IS NOT NULL) AS platform_provisioned,
              (l.school_id IS NOT NULL) AS library_provisioned,
              COALESCE(st.studios,0) AS studios,COALESCE(b.books,0) AS books,
              COALESCE(a.student_accounts,0) AS student_accounts,COALESCE(a.teacher_accounts,0) AS teacher_accounts,
              COALESCE(a.principal_accounts,0) AS principal_accounts,
              e.verification_status AS external_status
            FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
            LEFT JOIN school_platforms sp ON sp.school_id=s.id
            LEFT JOIN school_libraries l ON l.school_id=s.id
            LEFT JOIN school_external_platforms e ON e.school_id=s.id
            LEFT JOIN LATERAL (SELECT COUNT(*) AS studios FROM school_studios WHERE school_id=s.id AND enabled) st ON TRUE
            LEFT JOIN LATERAL (SELECT COUNT(*) AS books FROM school_library_books WHERE school_id=s.id) b ON TRUE
            LEFT JOIN LATERAL (
              SELECT COUNT(DISTINCT u.id) FILTER(WHERE r.code='student' AND ur.scope_type='self' AND ur.scope_id=u.id) AS student_accounts,
                COUNT(DISTINCT u.id) FILTER(WHERE r.code='lecturer' AND ur.scope_type='school' AND ur.scope_id=s.id) AS teacher_accounts,
                COUNT(DISTINCT u.id) FILTER(WHERE r.code='school_principal' AND ur.scope_type='school' AND ur.scope_id=s.id) AS principal_accounts
              FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
              WHERE u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active'
                AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW())
            ) a ON TRUE
            WHERE s.tenant_id=? AND (CAST(? AS uuid) IS NULL OR s.district_id=CAST(? AS uuid))
            ORDER BY d.code,s.name_ar,s.id
            """,p.tenantId(),district,district);
        return Map.of("districts",districts,"schools",schools,
            "canApprove","governorate_admin".equals(p.roleCode()),
            "scope",district==null?"governorate":"district",
            "emergency_units",EmergencyUnits.forPrincipal(p));
    }

    @PostMapping("/schools/{id}/approve")
    @PreAuthorize("hasRole('GOVERNORATE_ADMIN')")
    @Transactional
    public Map<String,Object> approve(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p) {
        scope(p);
        if(!"governorate_admin".equals(p.roleCode())) throw new TenantAccessException("اعتماد المدارس من صلاحية الإدارة العليا فقط");
        int changed=db.update("""
            UPDATE schools SET status='active',updated_at=NOW()
            WHERE id=? AND tenant_id=? AND status='pending'
              AND EXISTS(SELECT 1 FROM school_platforms WHERE school_id=schools.id)
              AND EXISTS(SELECT 1 FROM districts d WHERE d.id=schools.district_id AND d.tenant_id=schools.tenant_id AND d.is_active)
            """,id,p.tenantId());
        if(changed!=1) throw new IllegalArgumentException("تعذر الاعتماد: المدرسة ليست قيد المراجعة أو لا تتبع نطاقك أو لم تهيأ");
        audit.log(p.userId(),p.tenantId(),id,"SCHOOL_APPROVED","schools",id,"{\"status\":\"active\"}",null);
        return Map.of("message_ar","تم اعتماد المدرسة","status","active");
    }
}
