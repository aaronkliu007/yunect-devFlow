package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.DuplicateTenantException;
import com.yunect.devflow.tenant.api.RegisterTenantCommand;
import com.yunect.devflow.tenant.api.TenantStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class JdbcTenantRegistryRepositoryTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("devflow_tenant")
            .withUsername("devflow_tenant")
            .withPassword("devflow_test_password");

    private static DataSource dataSource;
    private static JdbcTenantRegistryRepository repository;

    @BeforeAll
    static void migrateSchema() {
        dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TenantSchemaMigrator.migrate(dataSource);
        repository = new JdbcTenantRegistryRepository(dataSource);
    }

    @BeforeEach
    void cleanTable() {
        new JdbcTemplate(dataSource).update("DELETE FROM tenant_registry");
    }

    @Test
    void migrationCreatesTenantTableAndRepositoryStoresUtf8mb4Name() {
        var tenantId = new TenantId("rd-center-a");

        var created = repository.register(new RegisterTenantCommand(tenantId, "研发中心一部·云基智研"));

        assertThat(created.id()).isEqualTo(tenantId);
        assertThat(created.displayName()).isEqualTo("研发中心一部·云基智研");
        assertThat(created.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(created.createdAt()).isNotNull();
        assertThat(repository.findById(tenantId)).contains(created);
    }

    @Test
    void databaseUniqueConstraintRejectsDuplicateTenant() {
        var command = new RegisterTenantCommand(new TenantId("rd-center-a"), "研发中心一部");
        repository.register(command);

        assertThatThrownBy(() -> repository.register(command))
                .isInstanceOf(DuplicateTenantException.class)
                .hasMessageContaining("rd-center-a");
    }

    @Test
    void updatesTenantStatusWithoutReplacingCreatedTimestamp() {
        var tenantId = new TenantId("rd-center-a");
        var created = repository.register(new RegisterTenantCommand(tenantId, "研发中心一部"));

        var suspended = repository.updateStatus(tenantId, TenantStatus.SUSPENDED);

        assertThat(suspended.status()).isEqualTo(TenantStatus.SUSPENDED);
        assertThat(suspended.createdAt()).isEqualTo(created.createdAt());
        assertThat(suspended.updatedAt()).isAfterOrEqualTo(created.updatedAt());
    }
}
