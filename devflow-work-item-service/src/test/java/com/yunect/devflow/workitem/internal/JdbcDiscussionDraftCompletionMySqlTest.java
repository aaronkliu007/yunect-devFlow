package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker=true)
class JdbcDiscussionDraftCompletionMySqlTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("draft_complete").withUsername("draft_complete").withPassword("test_password");
    static DriverManagerDataSource ds;
    @BeforeAll static void initialize(){
        ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        new ResourceDatabasePopulator(new ClassPathResource("db/discussion-draft/mysql/V1__discussion_draft.sql"),new ClassPathResource("db/discussion-draft/mysql/V2__discussion_draft_receipt.sql")).execute(ds);
    }
    private record Fixture(ProjectRef project,TrustedRequestContext actor,InMemoryProjectAccessService access,JdbcDiscussionDrafts drafts,JdbcWorkItemService items,UUID draft) { }
    private Fixture fixture(){
        var tenant=new TenantId("tenant-"+UUID.randomUUID());var project=new ProjectRef(tenant,"project");var subject=new SubjectRef("issuer","employee",true);
        var actor=new TrustedRequestContext(subject,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var drafts=new JdbcDiscussionDrafts(ds,access,Clock.systemUTC());var id=UUID.randomUUID();drafts.put(actor,"sid",new DiscussionDrafts.Input(id,project,"原讨论","room",List.of("m1")));
        return new Fixture(project,actor,access,drafts,new JdbcWorkItemService(ds,access),id);
    }
    @Test void confirmationPersistsDescriptionAndRetryNeverOverwritesLaterEdits(){
        var f=fixture();var service=new JdbcDiscussionDraftCompletion(ds,f.access,f.drafts,f.items,f.items,f.items);
        assertTrue(service.find(f.actor,"sid",f.project,f.draft).isEmpty());
        var id=service.confirm(f.actor,"sid",f.project,f.draft,"确认接口",WorkItemType.TASK,"整理后的内容");
        assertEquals(id,service.find(f.actor,"sid",f.project,f.draft).orElseThrow());
        assertThrows(SecurityException.class,()->service.find(f.actor,"other-session",f.project,f.draft));
        assertEquals("整理后的内容",f.items.details(f.actor,f.project,id).details().description());
        var item=f.items.get(f.actor,f.project,id);
        f.items.updateDetails(f.actor,f.project,id,item.version(),new WorkItemDetails("后续修改","","",""));
        assertEquals(id,service.confirm(f.actor,"sid",f.project,f.draft,"确认接口",WorkItemType.TASK,"整理后的内容"));
        assertEquals("后续修改",f.items.details(f.actor,f.project,id).details().description());
        assertThrows(WorkItemConflictException.class,()->service.confirm(f.actor,"sid",f.project,f.draft,"不同标题",WorkItemType.TASK,"整理后的内容"));
        f.access.grant(f.actor.subject(),f.project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        assertThrows(ProjectAccessDeniedException.class,()->service.confirm(f.actor,"sid",f.project,f.draft,"确认接口",WorkItemType.TASK,"整理后的内容"));
        assertThrows(ProjectAccessDeniedException.class,()->service.find(f.actor,"sid",f.project,f.draft));
    }
    @Test void committedReceiptSurvivesSessionChangeAndDraftExpiryButNotIdentityOrPermissionChanges(){
        var f=fixture();var service=new JdbcDiscussionDraftCompletion(ds,f.access,f.drafts,f.items,f.items,f.items);
        var item=service.confirm(f.actor,"sid",f.project,f.draft,"标题",WorkItemType.TASK,"内容");
        new JdbcTemplate(ds).update("UPDATE work_item_discussion_draft SET expires_epoch_ms=0 WHERE draft_id=?",f.draft.toString());
        var recovered=service.recover(f.actor,f.project,f.draft).orElseThrow();
        assertEquals(item,recovered.workItemId());assertEquals("room",recovered.conversationId());assertEquals(List.of("m1"),recovered.messageIds());
        new JdbcTemplate(ds).update("DELETE FROM work_item_discussion_draft WHERE draft_id=?",f.draft.toString());
        assertEquals(recovered,service.recover(f.actor,f.project,f.draft).orElseThrow());
        var other=new TrustedRequestContext(new SubjectRef("issuer","other",true),f.project.tenantId(),"request");
        f.access.grant(other.subject(),f.project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));
        assertTrue(service.recover(other,f.project,f.draft).isEmpty());
        var otherProject=new ProjectRef(f.project.tenantId(),"other");f.access.grant(f.actor.subject(),otherProject,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));
        assertTrue(service.recover(f.actor,otherProject,f.draft).isEmpty());
        f.access.revoke(f.actor.subject(),f.project);assertThrows(ProjectAccessDeniedException.class,()->service.recover(f.actor,f.project,f.draft));
    }
    @Test void detailFailureRollsBackWorkItemAndReceipt(){
        var f=fixture();WorkItemDetailsService broken=new WorkItemDetailsService(){
            public WorkItemDetailsView details(TrustedRequestContext a,ProjectRef p,WorkItemId i){throw new UnsupportedOperationException();}
            public WorkItemView updateDetails(TrustedRequestContext a,ProjectRef p,WorkItemId i,long v,WorkItemDetails d){throw new IllegalStateException("failure");}
            public List<WorkItemDetailHistoryEntry> detailHistory(TrustedRequestContext a,ProjectRef p,WorkItemId i){throw new UnsupportedOperationException();}
        };
        var service=new JdbcDiscussionDraftCompletion(ds,f.access,f.drafts,f.items,broken,f.items);
        assertThrows(IllegalStateException.class,()->service.confirm(f.actor,"sid",f.project,f.draft,"标题",WorkItemType.TASK,"内容"));
        var jdbc=new JdbcTemplate(ds);
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM work_items WHERE tenant_id=?",Integer.class,f.project.tenantId().value()));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_discussion_draft_receipt WHERE draft_id=?",Integer.class,f.draft.toString()));
    }
    @Test void concurrentConfirmationCreatesOnlyOneWorkItem() throws Exception {
        var f=fixture();var service=new JdbcDiscussionDraftCompletion(ds,f.access,f.drafts,f.items,f.items,f.items);
        var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->{start.await();return service.confirm(f.actor,"sid",f.project,f.draft,"标题",WorkItemType.TASK,"内容");});
            var b=pool.submit(()->{start.await();return service.confirm(f.actor,"sid",f.project,f.draft,"标题",WorkItemType.TASK,"内容");});
            start.countDown();assertEquals(a.get(),b.get());
            assertEquals(1,new JdbcTemplate(ds).queryForObject("SELECT COUNT(*) FROM work_items WHERE tenant_id=?",Integer.class,f.project.tenantId().value()));
        } finally {pool.shutdownNow();}
    }
}
