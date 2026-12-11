package com.yunect.devflow.security.local;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

@Testcontainers
class AdditionalLocalAccountTest {
    @Container
    static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13").withDatabaseName("additional_account");

    @Test
    void createsAnotherAccountOnlyAfterBootstrapWithoutOverwritingOthers() {
        var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        LocalAccountSchema.migrate(source);
        var store = new LocalAccountStore(source, new Pbkdf2PasswordHasher());
        var bootstrap = new LocalAccountBootstrap(source, store);
        char[] password = "valid-password-2026".toCharArray();
        assertThrows(
                IllegalStateException.class, () -> bootstrap.createAdditional(UUID.randomUUID(), "second", password));
        var first = UUID.randomUUID();
        bootstrap.createFirst(first, "first", password);
        var second = UUID.randomUUID();
        bootstrap.createAdditional(second, "second", password);
        assertEquals(first, store.authenticate("first", password).orElseThrow());
        assertEquals(second, store.authenticate("second", password).orElseThrow());
        assertThrows(
                IllegalArgumentException.class,
                () -> bootstrap.createAdditional(UUID.randomUUID(), "second", password));
        assertThrows(
                IllegalArgumentException.class,
                () -> bootstrap.createAdditional(UUID.randomUUID(), "third", "weak".toCharArray()));
    }
}
