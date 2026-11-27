package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class ManualDecompositionConcurrencyTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("decomposition_test").withUsername("decomposition_test").withPassword("test_password");

    @Test void competingLinkCannotBeOverwrittenBetweenCreationAndAssociation() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var tenant=new TenantId("concurrent-decomposition");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var source=UUID.randomUUID();var competing=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        var work=new JdbcWorkItemService(ds,access,(person,scope)->true,(ctx,scope,requirement,version)->{});
        var requirements=mock(RequirementReadPort.class);when(requirements.getCurrent(actor,project,source)).thenReturn(new RequirementVersion(source,project,1,"需求","内容"));
        var links=mock(WorkItemRequirementLinkService.class);when(links.requirementLink(actor,project,id)).thenAnswer(inv->work.requirementLink(actor,project,id));when(links.requirementLinkHistory(actor,project,id)).thenAnswer(inv->work.requirementLinkHistory(actor,project,id));
        var ready=new CountDownLatch(1);var finished=new CountDownLatch(1);
        when(links.linkRequirement(actor,project,id,1,source,1)).thenAnswer(inv->{ready.countDown();if(!finished.await(10,TimeUnit.SECONDS))throw new AssertionError("competing write timed out");return work.linkRequirement(actor,project,id,1,source,1);});
        var executor=Executors.newSingleThreadExecutor();
        try {
            var other=executor.submit(()->{if(!ready.await(10,TimeUnit.SECONDS))throw new AssertionError("decomposition timed out");try{return work.linkRequirement(actor,project,id,1,competing,1);}finally{finished.countDown();}});
            var result=new ManualDecomposition(requirements,links,work).create(actor,project,source,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
            assertEquals(2,other.get(10,TimeUnit.SECONDS).version());assertEquals(ManualDecomposition.Outcome.LINK_CONFLICT,result.getFirst().outcome());
            assertEquals(new WorkItemRequirementLink(competing,1),work.requirementLink(actor,project,id));assertEquals(1,work.requirementLinkHistory(actor,project,id).size());
            assertEquals(ManualDecomposition.Outcome.LINK_CONFLICT,new ManualDecomposition(requirements,links,work).create(actor,project,source,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务"))).getFirst().outcome());
        } finally {executor.shutdownNow();}
    }
}
