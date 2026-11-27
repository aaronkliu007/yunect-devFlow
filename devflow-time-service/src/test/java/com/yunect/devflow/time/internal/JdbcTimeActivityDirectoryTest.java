package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTimeActivityDirectoryTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("time_activity").withUsername("time_test").withPassword("test_password");
    @Test void activitiesAreProjectScopedVersionedAndManagerControlled() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("t");var p=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("issuer","manager",true);var member=new SubjectRef("issuer","member",true);var cm=new TrustedRequestContext(manager,tenant,"m");var cu=new TrustedRequestContext(member,tenant,"u");
        access.grant(manager,p,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(member,p,Set.of(ProjectAction.VIEW));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
        var service=new JdbcTimeActivityDirectory(ds,access);var id=UUID.randomUUID();var created=service.create(cm,p,id,"研发");assertEquals("研发",created.name());assertTrue(created.active());assertEquals(1,created.version());assertEquals(created,service.create(cm,p,id,"研发"));
        assertThrows(RuntimeException.class,()->service.create(cu,p,UUID.randomUUID(),"测试"));assertThrows(RuntimeException.class,()->service.create(cm,p,id,"设计"));assertThrows(RuntimeException.class,()->service.create(cm,p,UUID.randomUUID(),"研发"));
        var disabled=service.setActive(cm,p,id,1,false);assertFalse(disabled.active());assertEquals(2,disabled.version());assertThrows(RuntimeException.class,()->service.setActive(cm,p,id,1,true));assertEquals(1,service.list(cu,p).size());assertTrue(service.list(cm,other).isEmpty());
        access.revoke(member,p);assertThrows(ProjectAccessDeniedException.class,()->service.list(cu,p));
    }
    @Test void concurrentPolicyChangesCannotBothOverwriteTheSameVersion() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("concurrent-policy");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
        var service=new JdbcTimeActivityDirectory(ds,access);service.create(actor,project,UUID.randomUUID(),"研发");var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{var first=pool.submit(()->{start.await();try{service.setStrict(actor,project,0,true);return true;}catch(com.yunect.devflow.time.api.TimeActivityConflictException conflict){return false;}});var second=pool.submit(()->{start.await();try{service.setStrict(actor,project,0,true);return true;}catch(com.yunect.devflow.time.api.TimeActivityConflictException conflict){return false;}});start.countDown();assertNotEquals(first.get(10,java.util.concurrent.TimeUnit.SECONDS),second.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,service.policy(actor,project).version());assertTrue(service.policy(actor,project).strict());}finally{pool.shutdownNow();}
    }
    @Test void concurrentDisablingCannotLeaveStrictPolicyWithoutAnActiveType() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("concurrent-last-types");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
        var service=new JdbcTimeActivityDirectory(ds,access);var a=service.create(actor,project,UUID.randomUUID(),"研发");var b=service.create(actor,project,UUID.randomUUID(),"测试");service.setStrict(actor,project,0,true);
        var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try { java.util.concurrent.Callable<Boolean> first=()->{start.await();try{service.setActive(actor,project,a.id(),a.version(),false);return true;}catch(IllegalArgumentException rejected){return false;}};java.util.concurrent.Callable<Boolean> second=()->{start.await();try{service.setActive(actor,project,b.id(),b.version(),false);return true;}catch(IllegalArgumentException rejected){return false;}};var x=pool.submit(first);var y=pool.submit(second);start.countDown();assertNotEquals(x.get(10,java.util.concurrent.TimeUnit.SECONDS),y.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,service.list(actor,project).stream().filter(activity->activity.active()).count());assertTrue(service.policy(actor,project).strict());} finally {pool.shutdownNow();}
    }
    @Test void strictPolicyCannotDisableTheLastActiveType() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("last-active");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
        var service=new JdbcTimeActivityDirectory(ds,access);var first=service.create(actor,project,UUID.randomUUID(),"研发");service.setStrict(actor,project,0,true);assertThrows(IllegalArgumentException.class,()->service.setActive(actor,project,first.id(),1,false));assertTrue(service.list(actor,project).getFirst().active());
        var second=service.create(actor,project,UUID.randomUUID(),"测试");assertFalse(service.setActive(actor,project,first.id(),1,false).active());service.setStrict(actor,project,1,false);assertFalse(service.setActive(actor,project,second.id(),1,false).active());
    }
    @Test void configurationHistoryIsScopedAndDoesNotDuplicateIdempotentCreate() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("activity-audit");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("issuer","manager",true);var member=new SubjectRef("issuer","member",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(member,tenant,"r");access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(member,project,Set.of(ProjectAction.VIEW));
        var service=new JdbcTimeActivityDirectory(ds,access);var id=UUID.randomUUID();service.create(actor,project,id,"研发");service.create(actor,project,id,"研发");service.setStrict(actor,project,0,true);service.setStrict(actor,project,1,false);service.setActive(actor,project,id,1,false);
        var first=service.history(actor,project,null,2);assertEquals(2,first.items().size());assertNotNull(first.nextBefore());assertEquals("TYPE_DISABLED",first.items().getFirst().action());assertEquals("manager",first.items().getFirst().actorSubject());var second=service.history(actor,project,first.nextBefore(),2);assertEquals(2,second.items().size());assertEquals("TYPE_CREATED",second.items().getLast().action());assertNull(second.nextBefore());assertTrue(service.history(actor,other,null,10).items().isEmpty());assertThrows(ProjectAccessDeniedException.class,()->service.history(viewer,project,null,10));
    }
}
