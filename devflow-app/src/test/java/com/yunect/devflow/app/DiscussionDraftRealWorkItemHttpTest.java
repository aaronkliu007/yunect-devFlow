package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.oidc.FoundationOidcAutoConfiguration;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 本机临时 MySQL 和模拟 Identity；实际执行 DevFlow 工作项与草稿服务。 */
@EnabledIfSystemProperty(named="devflow.real-draft-http-test",matches="true")
class DiscussionDraftRealWorkItemHttpTest {
    @Test void confirmationCreatesARealWorkItemAndRecoveryHonorsCurrentPermission() throws Exception {
        DiscussionDraftSecurityTest.active.set(true);DiscussionDraftSecurityTest.available.set(true);
        try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("draft_http_test").withUsername("draft_http_test").withPassword("temporary_test_password")) {
            mysql.start();var ds=new DriverManagerDataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword());
            WorkItemSchemaMigrator.migrate(ds);
            new ResourceDatabasePopulator(new ClassPathResource("db/discussion-draft/mysql/V1__discussion_draft.sql"),
                new ClassPathResource("db/discussion-draft/mysql/V2__discussion_draft_receipt.sql")).execute(ds);
            new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(FoundationOidcAutoConfiguration.class))
                .withUserConfiguration(DiscussionDraftSecurityTest.Fixture.class,RealCompletion.class)
                .withBean("realDataSource",DataSource.class,()->ds,definition->definition.setPrimary(true))
                .withPropertyValues("devflow.discussion-draft.enabled=true","yun.oidc.mode=resource-server",
                    "yun.oidc.issuer="+DiscussionDraftSecurityTest.ISSUER,"yun.oidc.audience=devflow",
                    "yun.oidc.jwk-set-uri="+DiscussionDraftSecurityTest.ISSUER+"/jwks")
                .run(context->{
                    assertNull(context.getStartupFailure());var grants=context.getBean(InMemoryProjectAccessService.class);
                    var project=new ProjectRef(new TenantId("tenant"),"project");
                    var alice=new SubjectRef(DiscussionDraftSecurityTest.ISSUER,"alice",true);
                    var bob=new SubjectRef(DiscussionDraftSecurityTest.ISSUER,"bob",true);
                    grants.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
                    grants.grant(bob,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
                    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();var id=UUID.randomUUID();
                    String path="/api/v1/tenants/tenant/projects/project/discussion-drafts/"+id;
                    String draft="{\"text\":\"source text\",\"conversationId\":\"room\",\"messageIds\":[\"m1\"]}";
                    String confirmation="{\"title\":\"Review item\",\"type\":\"TASK\",\"description\":\"edited content\"}";
                    String token=DiscussionDraftSecurityTest.token("alice","devflow","session-a");
                    mvc.perform(put(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(draft)).andExpect(status().isNoContent());
                    var response=mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(confirmation))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    assertFalse(response.contains("source text"));assertFalse(response.contains("edited content"));
                    var item=UUID.fromString(tools.jackson.databind.json.JsonMapper.shared().readTree(response).get("workItemId").asString());
                    mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(confirmation))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.workItemId").value(item.toString()));
                    assertEquals(1,new JdbcTemplate(ds).queryForObject("SELECT count(*) FROM work_items WHERE id=?",Integer.class,item.toString()));
                    assertEquals("Review item",new JdbcTemplate(ds).queryForObject("SELECT title FROM work_items WHERE id=?",String.class,item.toString()));
                    assertEquals("edited content",new JdbcTemplate(ds).queryForObject("SELECT description FROM work_item_details WHERE item_id=?",String.class,item.toString()));
                    mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(confirmation.replace("Review item","Another item")))
                        .andExpect(status().isConflict());
                    mvc.perform(get(path+"/completion").header("Authorization","Bearer "+DiscussionDraftSecurityTest.token("alice","devflow","another-session")))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.workItemId").value(item.toString()))
                        .andExpect(jsonPath("$.conversationId").value("room")).andExpect(jsonPath("$.messageIds[0]").value("m1"));
                    mvc.perform(get(path+"/completion").header("Authorization","Bearer "+DiscussionDraftSecurityTest.token("bob","devflow","session-a"))).andExpect(status().isNotFound());
                    grants.revoke(alice,project);
                    mvc.perform(get(path+"/completion").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
                });
        }
    }
    @Configuration(proxyBeanMethods=false) static class RealCompletion {
        @Bean @Primary DiscussionDraftCompletion realCompletion(DataSource source,InMemoryProjectAccessService access,DiscussionDrafts drafts){
            var items=new JdbcWorkItemService(source,access);return new JdbcDiscussionDraftCompletion(source,access,drafts,items,items,items);
        }
    }
}
