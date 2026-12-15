package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.DiscussionDrafts;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker=true)
class JdbcDiscussionDraftsMySqlTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("draft_test").withUsername("draft_test").withPassword("test_password");
    @Test void persistsUnicodeAndEnforcesExactOwnerOnMySql() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        new ResourceDatabasePopulator(new ClassPathResource("db/discussion-draft/mysql/V1__discussion_draft.sql")).execute(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"项目");
        var alice=new SubjectRef("issuer","Alice",true);var other=new SubjectRef("issuer","alice",true);
        var actor=new TrustedRequestContext(alice,tenant,"a");var otherActor=new TrustedRequestContext(other,tenant,"b");
        access.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var service=new JdbcDiscussionDrafts(ds,access,Clock.systemUTC());var id=UUID.randomUUID();
        var input=new DiscussionDrafts.Input(id,project,"中文内容与表情 🚀","讨论",List.of("消息一","消息二"));
        service.put(actor,"session",input);service.put(actor,"session",input);
        var saved=service.find(actor,"session",project,id).orElseThrow();
        assertEquals(input.text(),saved.text());assertEquals(input.messageIds(),saved.messageIds());
        assertTrue(service.find(otherActor,"session",project,id).isEmpty());
    }
}
