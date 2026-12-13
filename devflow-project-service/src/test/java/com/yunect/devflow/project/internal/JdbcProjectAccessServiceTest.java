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
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcProjectAccessServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("project_test").withUsername("project_test").withPassword("test_password");

    @Test void batchRequiresEveryGrantAndPreservesGuestAndTenantChecks() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
        var tenantId=new TenantId("batch-tenant");var first=new ProjectRef(tenantId,"batch-a");var second=new ProjectRef(tenantId,"batch-b");
        var actor=new SubjectRef("issuer","batch-user",true);var ctx=new TrustedRequestContext(actor,tenantId,"batch");
        TenantRegistryPort tenants=id->Optional.of(new TenantRecord(id,"A",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));
        var members=new AtomicBoolean(true);TenantMembershipPort membership=(who,id)->members.get();var jdbc=new JdbcTemplate(ds);
        jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantId.value(),first.localId(),actor.issuer(),actor.subject(),"VIEW");
        jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantId.value(),second.localId(),actor.issuer(),actor.subject(),"VIEW");
        var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),tenants,membership);
        assertDoesNotThrow(()->access.requireAccessAll(ctx,List.of(first,second),ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class,()->access.requireAccessAll(ctx,List.of(first,new ProjectRef(tenantId,"batch-B")),ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class,()->access.requireAccessAll(ctx,List.of(first,second),ProjectAction.UPDATE_WORK_ITEM));
        assertThrows(RuntimeException.class,()->access.requireAccessAll(ctx,List.of(first,new ProjectRef(new TenantId("other"),"batch-b")),ProjectAction.VIEW));
        jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=?",tenantId.value(),second.localId());
        assertThrows(ProjectAccessDeniedException.class,()->access.requireAccessAll(ctx,List.of(first,second),ProjectAction.VIEW));
        var withGuest=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),tenants,membership,(who,p,a)->p.equals(second)&&a==ProjectAction.VIEW);
        assertDoesNotThrow(()->withGuest.requireAccessAll(ctx,List.of(first,second),ProjectAction.VIEW));
        members.set(false);assertThrows(ProjectAccessDeniedException.class,()->access.requireAccessAll(ctx,List.of(first,second),ProjectAction.VIEW));
        members.set(true);jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantId.value(),second.localId(),actor.issuer(),actor.subject(),"VIEW");
        var checks=new AtomicInteger();var revoked=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),tenants,(who,id)->checks.getAndIncrement()==0);
        assertThrows(ProjectAccessDeniedException.class,()->revoked.requireAccessAll(ctx,List.of(first,second),ProjectAction.VIEW));
    }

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
