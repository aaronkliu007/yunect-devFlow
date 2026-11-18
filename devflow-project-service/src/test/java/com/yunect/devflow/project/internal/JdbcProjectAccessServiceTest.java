package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcProjectAccessServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("project_test").withUsername("project_test").withPassword("test_password");

    @Test void persistedGrantIsCaseSensitiveAndRechecksMembership() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ProjectSchemaMigrator.migrate(ds);
        var project = new ProjectRef(new TenantId("a"), "p");
        var subject = new SubjectRef("issuer", "Alice", true);
        var ctx = new TrustedRequestContext(subject, project.tenantId(), "req");
        var member = new AtomicBoolean(true);
        TenantRegistryPort tenants = id -> Optional.of(new TenantRecord(id, "A", TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        TenantMembershipPort members = (who, id) -> member.get();
        var service = new JdbcProjectAccessService(ds, new TenantBoundaryGuard(), tenants, members);
        assertThrows(ProjectAccessDeniedException.class, () -> service.requireAccess(ctx, project, ProjectAction.VIEW));
        new JdbcTemplate(ds).update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "a", "p", "issuer", "Alice", "VIEW");
        assertDoesNotThrow(() -> service.requireAccess(ctx, project, ProjectAction.VIEW));
        var otherCase = new TrustedRequestContext(new SubjectRef("issuer", "alice", true), project.tenantId(), "req2");
        assertThrows(ProjectAccessDeniedException.class, () -> service.requireAccess(otherCase, project, ProjectAction.VIEW));
        var trailingSpace = new TrustedRequestContext(new SubjectRef("issuer", "Alice ", true), project.tenantId(), "req3");
        assertThrows(ProjectAccessDeniedException.class, () -> service.requireAccess(trailingSpace, project, ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> service.requireAccess(ctx, new ProjectRef(project.tenantId(), "p "), ProjectAction.VIEW));
        member.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> service.requireAccess(ctx, project, ProjectAction.VIEW));
    }
}
