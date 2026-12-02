package ye.gov.taiz.edu.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/account-readiness")
public class AccountReadinessController {
    private final JdbcTemplate db;
    private final ActiveRoleService activeRoles;
    public AccountReadinessController(JdbcTemplate db,ActiveRoleService activeRoles){this.db=db;this.activeRoles=activeRoles;}
    @GetMapping
    @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Map<String,Object> overview(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p==null||p.roleCode()==null||!Set.of("governorate_admin","central_ops","district_director","school_principal").contains(p.roleCode())||!activeRoles.isActive(p))
            throw new TenantAccessException("غير مخول بإدارة جاهزية الحسابات");
        var data=db.queryForList("""
            WITH scoped AS (
              SELECT s.id,s.name_ar,d.name_ar AS district_name,s.status
              FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
              WHERE s.tenant_id=? AND (? IN ('governorate_admin','central_ops')
                 OR (?='district_director' AND s.district_id=CAST(? AS uuid))
                 OR (?='school_principal' AND s.id=CAST(? AS uuid)))
            ), school_users AS (
              SELECT u.id,u.school_id,u.account_status,u.mfa_enabled,u.mfa_secret_encrypted IS NOT NULL AS has_mfa
              FROM users u JOIN scoped s ON s.id=u.school_id WHERE u.tenant_id=?
            ), grants AS (
              SELECT DISTINCT u.id,u.school_id,r.code
              FROM users u JOIN scoped s ON s.id=u.school_id
              JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
              WHERE u.tenant_id=? AND ur.valid_from<=NOW() AND (ur.valid_until IS NULL OR ur.valid_until>NOW())
                AND ((r.code='student' AND ur.scope_type='self' AND ur.scope_id=u.id)
                 OR (r.code IN ('lecturer','school_principal') AND ur.scope_type='school' AND ur.scope_id=u.school_id))
            ), counts AS (
              SELECT u.school_id,COUNT(*) AS accounts,
                COUNT(*) FILTER(WHERE u.account_status='active') AS active_accounts,
                COUNT(*) FILTER(WHERE u.account_status='pending_verification') AS pending_accounts,
                COUNT(*) FILTER(WHERE u.account_status IN ('locked','disabled')) AS inactive_accounts,
                COUNT(*) FILTER(WHERE u.account_status='active' AND NOT EXISTS(SELECT 1 FROM grants g WHERE g.id=u.id)) AS active_without_school_role,
                COUNT(*) FILTER(WHERE u.account_status='active' AND EXISTS(SELECT 1 FROM grants g WHERE g.id=u.id AND g.code='student')) AS student_accounts,
                COUNT(*) FILTER(WHERE u.account_status='active' AND EXISTS(SELECT 1 FROM grants g WHERE g.id=u.id AND g.code='lecturer')) AS teacher_accounts,
                COUNT(*) FILTER(WHERE u.account_status='active' AND EXISTS(SELECT 1 FROM grants g WHERE g.id=u.id AND g.code='school_principal')) AS principal_accounts,
                COUNT(*) FILTER(WHERE u.account_status='active' AND NOT(u.mfa_enabled AND u.has_mfa)
                   AND EXISTS(SELECT 1 FROM grants g WHERE g.id=u.id AND g.code IN ('lecturer','school_principal'))) AS staff_mfa_missing
              FROM school_users u GROUP BY u.school_id
            ), requests AS (
              SELECT e.school_id,COUNT(*) FILTER(WHERE e.request_status='pending') AS pending_requests,
                COUNT(*) FILTER(WHERE e.request_status='approved') AS approved_requests,
                COUNT(*) FILTER(WHERE e.request_status='returned_for_correction') AS returned_requests
              FROM enrollment_requests e JOIN scoped s ON s.id=e.school_id WHERE e.tenant_id=? GROUP BY e.school_id
            )
            SELECT s.id,s.name_ar,s.district_name,s.status,
              COALESCE(c.accounts,0) AS accounts,COALESCE(c.active_accounts,0) AS active_accounts,
              COALESCE(c.pending_accounts,0) AS pending_accounts,COALESCE(c.inactive_accounts,0) AS inactive_accounts,
              COALESCE(c.active_without_school_role,0) AS active_without_school_role,COALESCE(c.student_accounts,0) AS student_accounts,
              COALESCE(c.teacher_accounts,0) AS teacher_accounts,COALESCE(c.principal_accounts,0) AS principal_accounts,
              COALESCE(c.staff_mfa_missing,0) AS staff_mfa_missing,
              COALESCE(r.pending_requests,0) AS pending_requests,COALESCE(r.approved_requests,0) AS approved_requests,COALESCE(r.returned_requests,0) AS returned_requests
            FROM scoped s LEFT JOIN counts c ON c.school_id=s.id LEFT JOIN requests r ON r.school_id=s.id
            ORDER BY s.district_name,s.name_ar,s.id
            """,p.tenantId(),p.roleCode(),p.roleCode(),p.districtId(),p.roleCode(),p.schoolId(),p.tenantId(),p.tenantId(),p.tenantId());
        return Map.of("schools",data,"scope",p.roleCode());
    }
}
