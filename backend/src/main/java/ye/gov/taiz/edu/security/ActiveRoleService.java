package ye.gov.taiz.edu.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class ActiveRoleService {
    @Value("${taiz.database.tidb:false}")
    private boolean tidb;

    @Value("${taiz.security.auth-transaction-scope:false}")
    private boolean authTransactionScope;


    private Object uuidParameter(UUID id) {
        return tidb && id != null ? id.toString() : id;
    }

    public static final String VALID_SCOPE = """
        ur.valid_from <= CURRENT_TIMESTAMP(6) AND (ur.valid_until IS NULL OR ur.valid_until > CURRENT_TIMESTAMP(6))
        AND (u.district_id IS NULL OR EXISTS(SELECT 1 FROM districts d WHERE d.id=u.district_id AND d.tenant_id=u.tenant_id AND d.is_active))
        AND (u.school_id IS NULL OR EXISTS(SELECT 1 FROM schools s JOIN districts d ON d.id=s.district_id
            WHERE s.id=u.school_id AND s.tenant_id=u.tenant_id AND s.status='active'
            AND s.district_id=u.district_id AND d.tenant_id=u.tenant_id AND d.is_active))
        AND ((r.code IN ('governorate_admin','central_ops','exam_committee','noc_soc_engineer')
              AND ur.scope_type='governorate' AND ur.scope_id=u.tenant_id)
          OR (r.code IN ('district_director','supervisor') AND ur.scope_type='district' AND ur.scope_id=u.district_id)
          OR (r.code IN ('school_principal','lecturer') AND ur.scope_type='school' AND ur.scope_id=u.school_id)
          OR (r.code IN ('student','guardian') AND ur.scope_type='self' AND ur.scope_id=u.id))
        """;
    private final JdbcTemplate db;
    private final DemoAccountPolicy demoPolicy;
    public ActiveRoleService(JdbcTemplate db, DemoAccountPolicy demoPolicy){this.db=db;this.demoPolicy=demoPolicy;}
    public static boolean privileged(String role){return !"student".equals(role)&&!"guardian".equals(role);}
    public boolean isActive(TaizUserPrincipal p) {
        if(p==null || p.userId()==null || p.tenantId()==null || p.roleCode()==null)return false;
        if(!demoPolicy.permits(p.username()))return false;
        if (!authTransactionScope) return queryActive(p);
        if (tidb) throw new IllegalStateException("Scoped role validation requires PostgreSQL");
        var source = java.util.Objects.requireNonNull(db.getDataSource());
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            return validateWithinTransaction(p, source);
        }
        var transaction = new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
        transaction.setReadOnly(true);
        return Boolean.TRUE.equals(transaction.execute(status -> validateWithinTransaction(p, source)));
    }

    // Savepoint rollback restores the prior transaction-local context, whether
    // the role query succeeds or fails. Never trust a candidate JWT as an
    // authenticated role before this lookup returns true.
    private boolean validateWithinTransaction(TaizUserPrincipal p, javax.sql.DataSource source) {
        return Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            // JdbcTemplate passes a close-suppressing ConnectionProxy; Spring binds its target.
            var target = org.springframework.jdbc.datasource.DataSourceUtils.getTargetConnection(connection);
            if (connection.getAutoCommit()
                || !org.springframework.jdbc.datasource.DataSourceUtils.isConnectionTransactional(target, source)) {
                throw new IllegalStateException("Role validation requires the same bound JDBC transaction");
            }
            var savepoint = connection.setSavepoint();
            try {
                db.queryForObject("""
                    SELECT set_config('app.login_lookup_username','',true),
                           set_config('app.current_user_id',?,true),
                           set_config('app.current_tenant_id',?,true),
                           set_config('app.current_role','',true),
                           set_config('app.current_district_id','',true),
                           set_config('app.current_school_id','',true)
                    """,(rs,n)->Boolean.TRUE,p.userId().toString(),p.tenantId().toString());
                return queryActive(p);
            } finally {
                connection.rollback(savepoint);
                connection.releaseSavepoint(savepoint);
            }
        }));
    }

    private boolean queryActive(TaizUserPrincipal p) {
        String sameScope = tidb ? "<=> ?" : "IS NOT DISTINCT FROM CAST(? AS uuid)";
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM users u JOIN tenants ten ON ten.id=u.tenant_id
              JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
              WHERE u.id=? AND u.tenant_id=? AND u.account_status='active' AND ten.is_active
              AND u.district_id %s
              AND u.school_id %s AND r.code=?
              AND u.username=?
              AND
            """.formatted(sameScope, sameScope)+VALID_SCOPE+")",Boolean.class,uuidParameter(p.userId()),uuidParameter(p.tenantId()),uuidParameter(p.districtId()),uuidParameter(p.schoolId()),p.roleCode(),p.username()));
    }
}
