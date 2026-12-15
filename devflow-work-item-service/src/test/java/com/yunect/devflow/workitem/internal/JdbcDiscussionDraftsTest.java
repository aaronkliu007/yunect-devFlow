package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

class JdbcDiscussionDraftsTest {
    private static final Instant NOW=Instant.parse("2026-12-02T00:00:00Z");
    @Test void storesOnlyForTheOwnerSessionAndRequiresCurrentProjectPermissions() throws Exception {
        var ds=database();var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"project");
        var alice=new SubjectRef("https://identity.example","alice",true);var bob=new SubjectRef("https://identity.example","bob",true);
        var a=new TrustedRequestContext(alice,tenant,"a");var b=new TrustedRequestContext(bob,tenant,"b");
        access.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));access.grant(bob,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var drafts=new JdbcDiscussionDrafts(ds,access,Clock.fixed(NOW,ZoneOffset.UTC));var id=UUID.randomUUID();
        var input=new DiscussionDrafts.Input(id,project,"整理后的讨论","room",List.of("m1","m2"));
        drafts.put(a,"session-a",input);drafts.put(a,"session-a",input);
        var ownerHash=new org.springframework.jdbc.core.JdbcTemplate(ds).queryForObject("SELECT owner_hash FROM work_item_discussion_draft WHERE draft_id=?",String.class,id.toString());
        assertNotNull(ownerHash);assertFalse(ownerHash.contains("session-a"));
        var result=drafts.find(a,"session-a",project,id).orElseThrow();
        assertEquals("整理后的讨论",result.text());assertEquals(List.of("m1","m2"),result.messageIds());
        assertTrue(drafts.find(a,"session-b",project,id).isEmpty());assertTrue(drafts.find(b,"session-a",project,id).isEmpty());
        assertThrows(WorkItemConflictException.class,()->drafts.put(a,"session-a",new DiscussionDrafts.Input(id,project,"不同内容","room",List.of("m1","m2"))));
        assertThrows(WorkItemConflictException.class,()->drafts.put(b,"session-a",input));
        access.grant(alice,project,Set.of(ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class,()->drafts.find(a,"session-a",project,id));
        access.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var later=new JdbcDiscussionDrafts(ds,access,Clock.fixed(NOW.plus(Duration.ofHours(24)),ZoneOffset.UTC));
        assertTrue(later.find(a,"session-a",project,id).isEmpty());
    }
    @Test void rejectsInvalidSourcesAndCrossTenantBeforeWriting() throws Exception {
        var ds=database();var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var t=new TenantId("tenant");var project=new ProjectRef(t,"p");
        var subject=new SubjectRef("issuer","alice",true);var actor=new TrustedRequestContext(subject,t,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var drafts=new JdbcDiscussionDrafts(ds,access,Clock.fixed(NOW,ZoneOffset.UTC));var id=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->drafts.put(actor,"sid",new DiscussionDrafts.Input(id,project,"内容","room",List.of("m1","m1"))));
        assertThrows(IllegalArgumentException.class,()->drafts.put(actor,"",new DiscussionDrafts.Input(id,project,"内容","room",List.of("m1"))));
        var other=new ProjectRef(new TenantId("other"),"p");
        assertThrows(RuntimeException.class,()->drafts.put(actor,"sid",new DiscussionDrafts.Input(id,other,"内容","room",List.of("m1"))));
        assertTrue(drafts.find(actor,"sid",project,id).isEmpty());
    }
    @Test void concurrentRetriesKeepOneCompleteOrderedDraft() throws Exception {
        var ds=database();var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var t=new TenantId("tenant");var project=new ProjectRef(t,"p");
        var subject=new SubjectRef("issuer","alice",true);var actor=new TrustedRequestContext(subject,t,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var drafts=new JdbcDiscussionDrafts(ds,access,Clock.fixed(NOW,ZoneOffset.UTC));var id=UUID.randomUUID();
        var input=new DiscussionDrafts.Input(id,project,"内容","room",List.of("m2","m1"));
        var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->{start.await();drafts.put(actor,"sid",input);return null;});
            var second=pool.submit(()->{start.await();drafts.put(actor,"sid",input);return null;});
            start.countDown();first.get();second.get();
            assertEquals(List.of("m2","m1"),drafts.find(actor,"sid",project,id).orElseThrow().messageIds());
            var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_discussion_draft",Integer.class));
            assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_discussion_draft_message",Integer.class));
        } finally {pool.shutdownNow();}
    }
    private static DriverManagerDataSource database() throws Exception {
        var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1","sa","");
        try(var c=ds.getConnection();var in=JdbcDiscussionDraftsTest.class.getResourceAsStream("/db/discussion-draft/h2/V1__discussion_draft.sql")) {
            org.h2.tools.RunScript.execute(c,new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));
        } return ds;
    }
}
