package com.yunect.devflow.security.local;

import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One-time account initialization. This does not assign tenant or project permissions. */
public final class LocalAccountBootstrap {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final LocalAccountStore accounts;

    public LocalAccountBootstrap(DataSource source, LocalAccountStore accounts) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        this.accounts = Objects.requireNonNull(accounts);
    }

    public void createFirst(UUID id, String username, char[] password) {
        if (password == null || password.length < 12 || password.length > 1024)
            throw new IllegalArgumentException("password must have at least 12 characters");
        transactions.executeWithoutResult(status -> {
            Boolean completed = jdbc.queryForObject(
                    "SELECT completed FROM local_bootstrap_lock WHERE id=1 FOR UPDATE", Boolean.class);
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM local_accounts", Integer.class);
            if (!Boolean.FALSE.equals(completed) || count == null || count != 0)
                throw new IllegalStateException("local accounts are already initialized");
            accounts.create(id, username, password);
            jdbc.update("UPDATE local_bootstrap_lock SET completed=TRUE WHERE id=1");
        });
    }
    /** Offline operator action after first-account initialization; does not grant memberships. */
    public void createAdditional(UUID id, String username, char[] password) {
        if (password == null || password.length < 12 || password.length > 1024)
            throw new IllegalArgumentException("password must have at least 12 characters");
        transactions.executeWithoutResult(status -> {
            Boolean completed = jdbc.queryForObject(
                    "SELECT completed FROM local_bootstrap_lock WHERE id=1 FOR UPDATE", Boolean.class);
            if (!Boolean.TRUE.equals(completed)) throw new IllegalStateException("first account setup required");
            accounts.create(id, username, password);
        });
    }
}
