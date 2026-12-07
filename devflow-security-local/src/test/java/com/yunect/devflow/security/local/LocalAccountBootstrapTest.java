package com.yunect.devflow.security.local;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class LocalAccountBootstrapTest {
    @Container static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13").withDatabaseName("local_bootstrap");
    @Test void createsOnlyTheFirstAccountAndAuthenticatesIt() {
        var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        LocalAccountSchema.migrate(source);
        var store = new LocalAccountStore(source, new Pbkdf2PasswordHasher());
        var bootstrap = new LocalAccountBootstrap(source, store);
        var id = UUID.randomUUID(); var password = "devflow-test-2026".toCharArray();
        assertThrows(RuntimeException.class, () -> bootstrap.createFirst(UUID.randomUUID(), "weak", "only-letters".toCharArray()));
        bootstrap.createFirst(id, "owner", password);
        assertEquals(id, store.authenticate("owner", password).orElseThrow());
        assertThrows(IllegalStateException.class, () -> bootstrap.createFirst(UUID.randomUUID(), "other", password));
        assertTrue(store.authenticate("other", password).isEmpty());
        new org.springframework.jdbc.core.JdbcTemplate(source).update("DELETE FROM local_accounts WHERE id=?", id.toString());
        assertThrows(IllegalStateException.class, () -> bootstrap.createFirst(UUID.randomUUID(), "other", password));
    }
}
