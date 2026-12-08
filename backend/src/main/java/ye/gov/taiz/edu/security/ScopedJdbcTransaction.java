package ye.gov.taiz.edu.security;

import javax.sql.DataSource;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Opt-in PostgreSQL scope boundary. Use the same DataSource for role validation.
 * Only synchronous SQL through the supplied template is supported. */
public final class ScopedJdbcTransaction {
    private final JdbcTemplate db;
    private final ActiveRoleService roles;
    private final TransactionTemplate transaction;

    public ScopedJdbcTransaction(DataSource source, ActiveRoleService roles) {
        this.db = new JdbcTemplate(Objects.requireNonNull(source));
        this.roles = Objects.requireNonNull(roles);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    public <T> T execute(Function<JdbcTemplate,T> operation) {
        Objects.requireNonNull(operation);
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
            || !(auth.getPrincipal() instanceof TaizUserPrincipal p)
            || p.userId() == null || p.tenantId() == null
            || p.roleCode() == null || p.roleCode().isBlank()) {
            throw new AccessDeniedException("Authenticated scoped principal required");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
            || TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Scoped JDBC requires its own transaction boundary");
        }
        return transaction.execute(status -> {
            install(null);
            if (!roles.isActive(p)) throw new AccessDeniedException("Inactive account or scope");
            install(p);
            return operation.apply(db);
        });
    }

    private void install(TaizUserPrincipal p) {
        db.queryForObject("""
            SELECT set_config('app.current_user_id', ?, true),
                   set_config('app.current_tenant_id', ?, true),
                   set_config('app.current_role', ?, true),
                   set_config('app.current_district_id', ?, true),
                   set_config('app.current_school_id', ?, true)
            """, (rs, row) -> Boolean.TRUE,
            p == null ? "" : id(p.userId()),
            p == null ? "" : id(p.tenantId()),
            p == null ? "" : p.roleCode(),
            p == null ? "" : id(p.districtId()),
            p == null ? "" : id(p.schoolId()));
    }

    private static String id(UUID id) { return id == null ? "" : id.toString(); }
}
