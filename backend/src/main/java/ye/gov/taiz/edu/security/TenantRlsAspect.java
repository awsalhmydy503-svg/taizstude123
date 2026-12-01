package ye.gov.taiz.edu.security;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * يمرر هوية المستخدم والدور والمديرية والمدرسة إلى جلسة PostgreSQL
 * لتفعيل سياسات العزل المؤسسي على مستوى الصفوف (Row-Level Security).
 */
@Aspect
@Component
public class TenantRlsAspect {

    @PersistenceContext
    private EntityManager entityManager;

    @Before("execution(* ye.gov.taiz.edu..*Repository.*(..))")
    public void setDatabaseTenantContext() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof TaizUserPrincipal principal) {
            entityManager.createNativeQuery("SELECT set_config('app.current_user_id', :uid, true)")
                    .setParameter("uid", principal.userId().toString())
                    .getSingleResult();
            entityManager.createNativeQuery("SELECT set_config('app.current_role', :role, true)")
                    .setParameter("role", principal.roleCode())
                    .getSingleResult();
            entityManager.createNativeQuery("SELECT set_config('app.current_district_id', :districtId, true)")
                    .setParameter("districtId", principal.districtId() != null ? principal.districtId().toString() : "")
                    .getSingleResult();
            entityManager.createNativeQuery("SELECT set_config('app.current_school_id', :schoolId, true)")
                    .setParameter("schoolId", principal.schoolId() != null ? principal.schoolId().toString() : "")
                    .getSingleResult();
        }
    }
}
