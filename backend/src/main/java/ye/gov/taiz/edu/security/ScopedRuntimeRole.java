package ye.gov.taiz.edu.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.Objects;

/**
 * Switch only the database role for a verified service transaction.
 * The caller has already verified the authenticated principal and installed
 * transaction-local identity. The role is never derived from a request.
 * SET LOCAL is reverted by commit or rollback. No privileged fallback.
 */
public enum ScopedRuntimeRole {
    SCHOOL_PLATFORM("taiz_school_platform_runtime"),
    LIBRARY("taiz_library_runtime"),
    ATTENDANCE("taiz_attendance_runtime");

    private final String databaseRole;
    ScopedRuntimeRole(String databaseRole){this.databaseRole=databaseRole;}

    public void activate(JdbcTemplate db){
        var source=Objects.requireNonNull(db.getDataSource());
        if(!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Scoped runtime requires a bound transaction");
        db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            var target=DataSourceUtils.getTargetConnection(connection);
            if(connection.getAutoCommit() || !DataSourceUtils.isConnectionTransactional(target,source))
                throw new IllegalStateException("Scoped runtime requires the same JDBC transaction");
            // Fail closed on a legacy/public schema or an incorrectly provisioned role.
            Boolean ready=db.queryForObject("""
                SELECT current_schema()='taiz_app'
                    AND NULLIF(current_setting('app.current_user_id',true),'') IS NOT NULL
                    AND NULLIF(current_setting('app.current_tenant_id',true),'') IS NOT NULL
                    AND NULLIF(current_setting('app.current_role',true),'') IS NOT NULL
                    AND EXISTS(SELECT 1 FROM pg_roles WHERE rolname=?
                        AND NOT (rolcanlogin OR rolsuper OR rolbypassrls OR rolcreaterole OR rolcreatedb))
                """,Boolean.class,databaseRole);
            if(!Boolean.TRUE.equals(ready))throw new IllegalStateException("Scoped runtime role or identity is not ready");
            try(var statement=connection.createStatement()){
                statement.execute("SET LOCAL ROLE "+databaseRole);
            }
            if(!databaseRole.equals(db.queryForObject("SELECT current_user",String.class)))
                throw new IllegalStateException("Scoped runtime role activation failed");
            return true;
        });
    }
}
