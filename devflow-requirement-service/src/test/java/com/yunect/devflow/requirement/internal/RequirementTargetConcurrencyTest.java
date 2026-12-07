package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementTargetConcurrencyTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("target_race").withUsername("target_race").withPassword("test_password");

    @Test void milestoneAndReleaseChangesCannotRaceRequirementLinks() throws Exception {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ProjectSchemaMigrator.migrate(ds); RequirementSchemaMigrator.migrate(ds);
        var tenant = new TenantId("race"); var project = new ProjectRef(tenant,"p");
        var subject = new SubjectRef("iss","manager",true); var actor = new TrustedRequestContext(subject,tenant,"r");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));
        var requirements = new RequirementService(access,new JdbcRequirementStore(ds));
        var milestones = new JdbcProjectMilestone(ds,access); var releases = new JdbcProjectReleaseVersion(ds,access);
        var milestoneLinks = new RequirementMilestoneService(ds,access,requirements,milestones);
        var releaseLinks = new RequirementTargetVersionService(ds,access,requirements,releases);
        var requirement = UUID.randomUUID(); requirements.create(actor,requirement,project,"requirement","");
        var milestone = UUID.randomUUID(); milestones.create(actor,project,milestone,"milestone",LocalDate.of(2026,12,31));
        var release = UUID.randomUUID(); releases.create(actor,project,release,"release",LocalDate.of(2026,12,31));
        assertBlockedAndRejected(ds,"project_milestones","CANCELLED",milestone,() -> milestoneLinks.change(actor,project,requirement,1,0,UUID.randomUUID(),milestone,1L));
        assertNull(milestoneLinks.get(actor,project,requirement).targetId());
        assertBlockedAndRejected(ds,"project_delivery_versions","ARCHIVED",release,() -> releaseLinks.change(actor,project,requirement,1,0,UUID.randomUUID(),release,1L));
        assertNull(releaseLinks.get(actor,project,requirement).targetId());
    }

    private static void assertBlockedAndRejected(DriverManagerDataSource ds,String table,String targetStatus,UUID id,Callable<?> action) throws Exception {
        var pool=Executors.newSingleThreadExecutor();
        try(var connection=ds.getConnection()) {
            connection.setAutoCommit(false);
            try(var update=connection.prepareStatement("UPDATE "+table+" SET status=?,revision=2 WHERE id=?")) { update.setString(1,targetStatus); update.setString(2,id.toString()); assertEquals(1,update.executeUpdate()); }
            var started=new CountDownLatch(1); var future=pool.submit(() -> { started.countDown(); return action.call(); });
            assertTrue(started.await(5,TimeUnit.SECONDS));
            try { assertThrows(TimeoutException.class,() -> future.get(1,TimeUnit.SECONDS)); }
            finally { connection.commit(); }
            var failure=assertThrows(ExecutionException.class,() -> future.get(10,TimeUnit.SECONDS));
            assertInstanceOf(RequirementConflictException.class,failure.getCause());
        } finally { pool.shutdownNow(); }
    }
}
